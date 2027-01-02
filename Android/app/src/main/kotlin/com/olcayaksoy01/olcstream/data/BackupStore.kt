package com.olcayaksoy01.olcstream.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AppBackup
import com.olcayaksoy01.olcstream.core.base64
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.toByteString

/** Hesapları, favorileri, geçmişi ve ayarları şifreli bir dosyaya yazar, istenirse o dosyayı kendisi günceller. */
class BackupStore(private val app: OlcStreamApp) {
    data class State(val file: String? = null, val savedAt: Long = 0, val hasFailed: Boolean = false)

    @Serializable
    private class Automatic(val file: String, val name: String, val key: AppBackup.Key)

    private val folder: File = app.filesDir
    private val preferences = app.getSharedPreferences("yedek", Context.MODE_PRIVATE)
    private val vault = Vault(File(folder, "yedekYeri"))
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState
    private var automatic: Automatic? = null

    init {
        app.library.scope.launch {
            automatic = withContext(Dispatchers.IO) { vault.read()?.let { Json.decodeFromString(Automatic.serializer(), it) } }
            mutableState.value = State(automatic?.name, preferences.getLong("tarih", 0), preferences.getBoolean("sorun", false))
        }
    }

    fun collect() = AppBackup(
        secrets = SECRETS.mapNotNull { name -> Vault(File(folder, name)).read()?.let { name to it } }.toMap(),
        files = folder.listFiles().orEmpty().filter { it.name.endsWith(".json") || it.name.endsWith(".m3u") }.associate { it.name to it.readBytes().toByteString().base64() },
        settings = SETTINGS.associateWith { name ->
            app.getSharedPreferences(name, Context.MODE_PRIVATE).all.mapNotNull { (key, value) ->
                key to when (value) {
                    is String -> AppBackup.Value(text = value)
                    is Int -> AppBackup.Value(whole = value)
                    is Long -> AppBackup.Value(long = value)
                    is Float -> AppBackup.Value(decimal = value)
                    is Boolean -> AppBackup.Value(switch = value)
                    is Set<*> -> AppBackup.Value(set = value.filterIsInstance<String>().toSet())
                    else -> return@mapNotNull null
                }
            }.toMap()
        })

    private fun write(target: Uri, key: AppBackup.Key) {
        val data = collect().seal(key)
        // "wt": kısalan dosyanın sonunda eskisinden parça kalmaz.
        (app.contentResolver.openOutputStream(target, "wt") ?: throw IOException("Dosya açılmadı")).use { it.write(data) }
    }

    /** Yedeği yazar. `updates` açıksa dosya sonradan da güncel tutulur. Yazılamazsa `IOException`. */
    suspend fun save(target: Uri, name: String, password: String, updates: Boolean) = withContext(Dispatchers.IO) {
        val key = withContext(Dispatchers.Default) { AppBackup.key(password) }
        try { write(target, key) } catch (error: SecurityException) { throw IOException(error) }
        if (updates) {
            try {
                app.contentResolver.takePersistableUriPermission(target, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (error: SecurityException) {
                throw IOException(error)
            }
            automatic = Automatic(target.toString(), name, key).also { vault.write(Json.encodeToString(Automatic.serializer(), it)) }
            finish(hasFailed = false)
        }
    }

    /** Uygulamadan çıkarken, en çok altı saatte bir. */
    fun refreshIfOn() {
        val target = automatic ?: return
        if (System.currentTimeMillis() - preferences.getLong("tarih", 0) < 6 * 3_600_000L) return
        app.library.scope.launch(Dispatchers.IO) {
            val hasFailed = try { write(target.file.toUri(), target.key); false } catch (_: IOException) { true } catch (_: SecurityException) { true }
            withContext(Dispatchers.Main) { finish(hasFailed) }
        }
    }

    private fun finish(hasFailed: Boolean) {
        if (!hasFailed) preferences.edit().putLong("tarih", System.currentTimeMillis()).apply()
        preferences.edit().putBoolean("sorun", hasFailed).apply()
        mutableState.value = State(automatic?.name, preferences.getLong("tarih", 0), hasFailed)
    }

    fun turnOff() {
        automatic = null
        File(folder, "yedekYeri").delete()
        preferences.edit().clear().apply()
        mutableState.value = State()
    }

    /** Buradakilerin yerine yedektekileri koyar. Bellektekiler üstüne yazmasın diye uygulama hemen yeniden başlatılmalıdır. */
    suspend fun restore(backup: AppBackup) = withContext(Dispatchers.IO) {
        for ((name, text) in backup.secrets) if (name in SECRETS) Vault(File(folder, name)).write(text)
        // Dosya adı yedekten gelir, başka klasöre çıkamaz.
        for ((name, text) in backup.files) if (name == File(name).name && (name.endsWith(".json") || name.endsWith(".m3u"))) base64(text)?.let { File(folder, name).writeAtomically(it) }
        for ((name, values) in backup.settings) if (name in SETTINGS) app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().run {
            clear()
            for ((key, value) in values) {
                value.text?.let { putString(key, it) }
                value.whole?.let { putInt(key, it) }
                value.long?.let { putLong(key, it) }
                value.decimal?.let { putFloat(key, it) }
                value.switch?.let { putBoolean(key, it) }
                value.set?.let { putStringSet(key, it) }
            }
            // Listeler yedekte yoktur, hemen alınsın.
            if (name == "ayarlar") remove("yenilendi")
            commit()
        }
    }

    fun restart() {
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.component?.let { app.startActivity(Intent.makeRestartActivityTask(it)) }
        Runtime.getRuntime().exit(0)
    }

    private companion object {
        val SECRETS = listOf("hesaplar", "akislar", "trakt")
        val SETTINGS = listOf("ayarlar", "hava", "ekler", "spor", "bildirimler")
    }
}
