package com.olcayaksoy01.olcstream.core

import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runInterruptible
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Bu işaretle alınan listeler en düşük öncelikle okunur, zayıf televizyonda gezinmeyi yavaşlatmaz. */
object Quiet : AbstractCoroutineContextElement(QuietKey)
object QuietKey : CoroutineContext.Key<Quiet>

/** İşi düşük öncelikle yapar, ardından iş parçacığını eski hâline getirir. */
inline fun <T> unhurried(isQuiet: Boolean, priority: Int = android.os.Process.THREAD_PRIORITY_BACKGROUND, work: () -> T): T {
    if (!isQuiet) return work()
    val before = android.os.Process.getThreadPriority(android.os.Process.myTid())
    android.os.Process.setThreadPriority(priority)
    try { return work() } finally { android.os.Process.setThreadPriority(before) }
}

/** Kumanda kullanılırken düşük öncelikli liste işleri durur: bellek temizliği ve işlemci gezinmeye kalır. */
object Pace {
    /** Açılışta saklanan listeler okunurken: gezinmenin gerisinde kalır ama tuşa basılınca durmaz, yoksa sayfalar yarım dakika boş kalır. */
    const val OPENING = android.os.Process.THREAD_PRIORITY_BACKGROUND - 1

    /** Son tuşun zamanı, yalnızca zayıf televizyonda tutulur. */
    @Volatile var touchedAt = 0L
    /** Kumanda bu kadar durunca iş sürer. Kendiliğinden yenilemede uzun tutulur: okumak için duraklayan kişinin sonraki tuşu işe denk gelmesin. */
    @Volatile var lull = SHORT
    const val SHORT = 2_500_000_000L
    const val LONG = 8_000_000_000L
    /** Arkada inen listeler önce buraya yazılır. Okuma durunca sunucu bağlantıyı kesmesin. Boşsa doğrudan okunur. */
    @Volatile var folder: java.io.File? = null

    fun isBusy(within: Long = lull) = touchedAt != 0L && System.nanoTime() - touchedAt < within

    /** Uzun döngülerde `index` ile çağrılır. Kumanda durunca iş sürer, hiç durmazsa da arada bir ilerler. */
    fun rest(index: Int) {
        if (index and 127 != 0 || !isBusy()) return
        if (android.os.Process.getThreadPriority(android.os.Process.myTid()) < android.os.Process.THREAD_PRIORITY_BACKGROUND) return
        val began = System.nanoTime()
        while (isBusy() && System.nanoTime() - began < 12 * lull) Thread.sleep(100)
    }
}

interface Fetcher {
    /** Yanıtı akış olarak verir: listeler onlarca megabayt olabilir, belleğe metin olarak alınmaz. */
    suspend fun <T> fetch(url: String, read: (InputStream) -> T): T

    /** Başlık isteyen servisler için. `body` verilirse JSON olarak gönderilir. */
    suspend fun <T> send(url: String, headers: Map<String, String>, body: String? = null, method: String? = null, read: (InputStream) -> T): T = fetch(url, read)
}

object Http : Fetcher {
    const val USER_AGENT = "OlcStream"
    /** Kullanıcı başka bir ad yazdıysa o, yoksa uygulamanın adı. */
    @Volatile var agent = USER_AGENT

    // Sunucuların çoğu yalnızca http sunar. Adresler parola içerdiği için yanıtlar önbelleklenmez.
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .dns(ChosenDns)
        .connectionSpecs(listOf(ConnectionSpec.COMPATIBLE_TLS, ConnectionSpec.CLEARTEXT))
        .build()

    override suspend fun <T> fetch(url: String, read: (InputStream) -> T): T = send(url, emptyMap(), read = read)

    override suspend fun <T> send(url: String, headers: Map<String, String>, body: String?, method: String?, read: (InputStream) -> T): T { val isQuiet = currentCoroutineContext()[QuietKey] != null; return runInterruptible(Dispatchers.IO) { unhurried(isQuiet) {
        val request = try {
            Request.Builder().url(url).header("User-Agent", agent).apply {
                for ((name, value) in headers) header(name, value)
                if (body != null || method != null) method(method ?: "POST", body?.toRequestBody("application/json".toMediaType()) ?: if (method == "GET" || method == "HEAD") null else ByteArray(0).toRequestBody())
            }.build()
        } catch (_: IllegalArgumentException) {
            throw SourceException(tr("Adres geçersiz."))
        }
        try {
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw SourceException(tr("Sunucu girişi kabul etmedi ({1}). Kullanıcı adı ve parolayı kontrol et.", response.code))
                if (!response.isSuccessful) throw SourceException(tr("Sunucu hata verdi ({1}).", response.code))
                val folder = Pace.folder?.takeIf { isQuiet } ?: return@use read(response.body.byteStream())
                val file = java.io.File.createTempFile("liste", null, folder)
                try {
                    file.outputStream().use { response.body.byteStream().copyTo(it, 1 shl 16) }
                    file.inputStream().use(read)
                } finally { file.delete() }
            }
        } catch (_: SSLException) {
            throw SourceException(tr("Güvenli bağlantı kurulamadı. Adresin başına http:// yazarak dene."))
        } catch (error: java.io.InterruptedIOException) {
            if (Thread.interrupted()) throw InterruptedException()
            throw SourceException(tr("Sunucu zamanında yanıt vermedi."))
        } catch (_: IOException) {
            throw SourceException(tr("Sunucuya ulaşılamadı. Adresi ve internet bağlantını kontrol et."))
        }
    } } }
}
