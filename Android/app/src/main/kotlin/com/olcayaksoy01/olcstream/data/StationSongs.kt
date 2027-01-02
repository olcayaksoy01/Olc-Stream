package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.RadioStation
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import okio.BufferedSource

/** Listede görünen radyolarda o an çalan şarkılar. Radyo çalınmaz, yalnızca yayının başındaki ad okunur. */
class StationSongs {
    private val mutableSongs = MutableStateFlow<Map<String, String>>(emptyMap())
    val songs: StateFlow<Map<String, String>> = mutableSongs
    /** Aynı anda birkaç radyoya sorulur, hızla kaydırırken internet boğulmaz. */
    private val gate = Semaphore(4)
    private val client by lazy { Http.client.newBuilder().connectTimeout(6, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS).build() }

    /** Satır ekranda kaldığı sürece çalışır. Kaydırırken geçilen satırlar sorulmaz. */
    suspend fun follow(station: RadioStation) {
        if (station.accountItem != null) return
        delay(600)
        while (true) {
            val song = gate.withPermit { current(station.url) }
            // Ad göndermeyen radyoya yeniden sorulmaz.
            if (song == null) { mutableSongs.update { it - station.id }; return }
            mutableSongs.update { it + (station.id to song) }
            delay(90_000)
        }
    }

    private suspend fun current(url: String): String? = withContext(Dispatchers.IO) {
        // HLS radyolar adı başka biçimde taşır.
        if (".m3u8" in url) return@withContext null
        try {
            client.newCall(Request.Builder().url(url).header("Icy-MetaData", "1").build()).execute().use { response ->
                val interval = response.header("icy-metaint")?.toLongOrNull()?.takeIf { it in 1..1_000_000 } ?: return@use null
                title(response.body.source(), interval)
            }
        } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    companion object {
        /** Yayında her `interval` baytta bir uzunluk baytı ve "StreamTitle='…';" gelir. Boş gelenler atlanır. */
        fun title(source: BufferedSource, interval: Long): String? {
            repeat(3) {
                source.skip(interval)
                val bytes = source.readByteArray((source.readByte().toInt() and 0xFF) * 16L)
                if (bytes.isNotEmpty()) {
                    val text = try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() } catch (_: CharacterCodingException) { String(bytes, charset("windows-1254")) }
                    return Regex("StreamTitle='(.*?)';").find(text)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                }
            }
            return null
        }
    }
}
