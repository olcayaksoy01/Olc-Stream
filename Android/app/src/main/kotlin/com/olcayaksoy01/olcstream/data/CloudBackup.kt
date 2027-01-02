package com.olcayaksoy01.olcstream.data

import android.content.Context
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AppBackup
import com.olcayaksoy01.olcstream.core.CloudBackupName
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.PCloudClient
import com.olcayaksoy01.olcstream.core.PCloudException
import com.olcayaksoy01.olcstream.core.PCloudFile
import com.olcayaksoy01.olcstream.core.PCloudSession
import com.olcayaksoy01.olcstream.core.lenientJson
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.ui.isTelevision
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

/** Yedeği kullanıcının kendi pCloud hesabına koyar. Dosya cihazdan çıkmadan şifrelenir. */
class CloudBackup(private val app: OlcStreamApp) {
    data class State(
        val isReady: Boolean = false, val isConnected: Boolean = false, val email: String? = null, /** Uygulamadan çıktıkça yedek yenilenir. */ val isAutomatic: Boolean = false,
        val savedAt: Long = 0, val files: List<PCloudFile> = emptyList(), /** Son işin sorunu. */ val problem: String? = null)

    /** Paroladan üretilen anahtar saklanır, parolanın kendisi saklanmaz. */
    @Serializable
    private data class Secret(val session: PCloudSession, val key: AppBackup.Key? = null)

    private val preferences = app.getSharedPreferences("pcloud", Context.MODE_PRIVATE)
    private val file = File(app.filesDir, "pcloud")
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState
    private var secret: Secret? = null
    private val writing = Mutex()
    // İzin beklerken sunucu yanıtı dakikalarca tutar.
    private val http by lazy { Http.client.newBuilder().readTimeout(150, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build() }
    private val client = PCloudClient { url, body ->
        val call = http.newCall(Request.Builder().url(url).header("User-Agent", Http.USER_AGENT).apply { if (body != null) post(body) }.build())
        suspendCancellableCoroutine { next ->
            next.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { next.resumeWithException(e) }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        val data = response.use { if (!it.isSuccessful) throw PCloudException(PCloudException.Kind.Refused, it.code); it.body.bytes() }
                        next.resume(data)
                    } catch (error: Exception) { next.resumeWithException(error) }
                }
            })
        }
    }

    init {
        app.library.scope.launch {
            secret = withContext(Dispatchers.IO) { Vault(file).read() }?.let { try { lenientJson.decodeFromString(Secret.serializer(), it) } catch (_: SerializationException) { null } }
            mutableState.value = State(true, secret != null, preferences.getString("mail", null), secret?.key != null, preferences.getLong("tarih", 0), problem = preferences.getString("sorun", null))
        }
    }

    private suspend fun keep(new: Secret?) {
        secret = new
        withContext(Dispatchers.IO) { if (new == null) file.delete() else Vault(file).write(lenientJson.encodeToString(Secret.serializer(), new)) }
        mutableState.update { it.copy(isConnected = new != null, isAutomatic = new?.key != null) }
    }

    private fun report(text: String?) {
        preferences.edit().putString("sorun", text).apply()
        mutableState.update { it.copy(problem = text) }
    }

    // Bağlanma

    /** Açılacak giriş sayfası. Uygulama bu arada bellekten atılabilir, beklenen cevap bu yüzden saklanır. */
    fun page(): String {
        val state = UUID.randomUUID().toString()
        preferences.edit().putString("istek", state).apply()
        return PCloudClient.page(state)
    }

    /** pCloud'un sayfası uygulamaya geri döndü. Beklenmeyen cevaba bakılmaz. */
    fun answer(address: String) {
        if (!address.startsWith(PCloudClient.REDIRECT)) return
        val state = preferences.getString("istek", null) ?: return
        app.library.scope.launch {
            mutableState.first { it.isReady }
            try {
                val session = PCloudClient.session(address, state)
                preferences.edit().remove("istek").apply()
                connect(session)
            } catch (error: PCloudException) {
                report(error.text)
            } catch (_: IOException) {
                report(OFFLINE)
            }
        }
    }

    /** Koddaki sayfada, başka cihazda izin verilmesini bekler. Hesabın hangi sunucuda olduğu bilinmediği için ikisine de sorulur. */
    suspend fun waitElsewhere(request: String) {
        val found = coroutineScope {
            val granted = Channel<PCloudSession>(Channel.CONFLATED)
            val waits = PCloudClient.hosts.map { host ->
                launch {
                    while (true) {
                        val began = System.nanoTime()
                        try { client.waiting(host, request)?.let { granted.send(it); return@launch } } catch (_: IOException) { } catch (_: PCloudException) { }
                        // Sunucu hemen yanıt verirse art arda sorulmaz.
                        if (System.nanoTime() - began < 5_000_000_000L) delay(4_000)
                    }
                }
            }
            granted.receive().also { waits.forEach { it.cancel() } }
        }
        try { withContext(NonCancellable) { connect(found) } } catch (error: PCloudException) { report(error.text) } catch (_: IOException) { report(OFFLINE) }
    }

    private suspend fun connect(session: PCloudSession) {
        val email = client.email(session)
        preferences.edit().putString("mail", email).apply()
        mutableState.update { it.copy(email = email) }
        keep(Secret(session))
        report(null)
        refresh()
    }

    /** Cihazdaki bağlantıyı siler. pCloud'daki yedekler kalır. */
    suspend fun disconnect() {
        keep(null)
        preferences.edit().clear().apply()
        mutableState.value = State(isReady = true)
    }

    // Yedek

    suspend fun turnOn(password: String) {
        val session = secret?.session ?: throw PCloudException(PCloudException.Kind.SignedOut)
        val key = withContext(Dispatchers.Default) { AppBackup.key(password) }
        write(session, key)
        keep(Secret(session, key))
        refresh()
    }

    suspend fun turnOff() {
        secret?.let { keep(it.copy(key = null)) }
        preferences.edit().remove("tarih").remove("ozet").apply()
        mutableState.update { it.copy(savedAt = 0) }
        report(null)
    }

    suspend fun backUpNow() {
        val now = secret ?: throw PCloudException(PCloudException.Kind.SignedOut)
        write(now.session, now.key ?: return)
        refresh()
    }

    /** Uygulamadan çıkarken. Bir şey değişmediyse ya da az önce alındıysa bir şey yapmaz. */
    fun refreshIfOn() {
        val key = secret?.key ?: return
        val session = secret?.session ?: return
        if (System.currentTimeMillis() - preferences.getLong("tarih", 0) < 10 * 60_000L || writing.isLocked) return
        // Yeni kurulmuş boş uygulama, dolu yedeğin yerine geçmesin.
        if (app.library.accounts.value.isEmpty() && app.library.favorites.value.isEmpty()) return
        app.library.scope.launch {
            try { write(session, key, onlyChanged = true) } catch (error: PCloudException) { report(error.text) } catch (_: IOException) {
                // İnternet yokken sorun sayılmaz, bir sonraki çıkışta yeniden denenir.
            }
        }
    }

    private suspend fun write(session: PCloudSession, key: AppBackup.Key, onlyChanged: Boolean = false) = writing.withLock {
        withContext(Dispatchers.IO) {
            val backup = app.backup.collect()
            val digest = backup.digest()
            if (onlyChanged && digest == preferences.getString("ozet", null)) return@withContext
            val isTv = app.isTelevision()
            client.upload(session, CloudBackupName.name(LocalDate.now(), isTv), backup.seal(key))
            val now = System.currentTimeMillis()
            preferences.edit().putString("ozet", digest).putLong("tarih", now).apply()
            mutableState.update { it.copy(savedAt = now) }
            report(null)
            // Eskiler silinemezse yedek yine de alınmıştır.
            try { for (old in CloudBackupName.expired(client.backups(session), isTv)) client.delete(session, old) } catch (_: IOException) { } catch (_: PCloudException) { }
        }
    }

    // Geri yükleme

    suspend fun refresh() {
        val session = secret?.session ?: return
        val files = client.backups(session)
        mutableState.update { it.copy(files = files) }
    }

    suspend fun download(file: PCloudFile): ByteArray = client.download(secret?.session ?: throw PCloudException(PCloudException.Kind.SignedOut), file)

    companion object { val OFFLINE get() = tr("Sunucuya ulaşılamadı. Adresi ve internet bağlantını kontrol et.") }
}
