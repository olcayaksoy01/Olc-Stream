package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.Account
import com.olcayaksoy01.olcstream.core.AccountType
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.data.PlayerChoice

enum class Tool { Exo, Vlc, Mpv, System }

/** Oynatılacak adres ve onu açacak oynatıcı. */
data class Attempt(val url: String, val tool: Tool) {
    /** Adreste parola bulunur, günlüklere yazılmaz. */
    override fun toString() = "Attempt($tool)"
}

/** Aynı yayının bir hesaptaki karşılığı. */
data class Source(val id: String, val label: String, val urls: List<String>)

/** Yayın açılmazsa sırayla nelerin deneneceği. */
class Plan(sources: List<Source>, choice: PlayerChoice, /** VLC bozuk HLS listesinde bütün uygulamayı kapatır, o listeleri mpv açar. */ private val guardsHls: Boolean = false, /** Cihaza büyük geldiği bilinen yayınlar hiç denenmez. */ isTooBig: (String) -> Boolean = { false }, startsWithVlc: (String) -> Boolean = { false }) {
    private fun vlc(url: String) = Attempt(url, if (guardsHls && ".m3u8" in url) Tool.Mpv else Tool.Vlc)

    private val attempts: List<Pair<Int, Attempt>> = sources.flatMapIndexed { index, source ->
        val exo = source.urls.map { Attempt(it, Tool.Exo) }
        // VLC ham yayını ve HLS'i aynı çözücüyle açar, ilk adres yeter.
        val vlc = source.urls.take(1).map(::vlc)
        when (choice) {
            PlayerChoice.Exo -> exo
            PlayerChoice.Vlc -> source.urls.map(::vlc)
            // Bunların açamadığını ötekiler dener.
            PlayerChoice.Mpv -> source.urls.map { Attempt(it, Tool.Mpv) } + exo + vlc
            PlayerChoice.System -> source.urls.map { Attempt(it, Tool.System) } + exo + vlc
            PlayerChoice.Automatic -> if (startsWithVlc(source.id)) vlc + exo else exo + vlc
        }.filter { !isTooBig(source.id) }.map { index to it }
    }
    private var place = 0

    val current: Attempt? get() = attempts.getOrNull(place)?.second
    val source: Int get() = attempts.getOrNull(place)?.first ?: 0

    /** Aynı kanalın daha denenmemiş, kapalı olduğu bilinmeyen hesabı. */
    fun hasLaterSource(isClosed: (Int) -> Boolean) = (place + 1 until attempts.size).any { attempts[it].first != source && !isClosed(attempts[it].first) }

    /** Sıradaki denemeye geçer. Kalmadıysa `false`. */
    fun advance(failure: Failure): Boolean {
        val (source, attempt) = attempts.getOrNull(place) ?: return false
        val rest = (place + 1 until attempts.size)
        place = when (failure) {
            // Biçimi açamayan oynatıcıyla aynı yayının öteki adresi de açılmaz.
            Failure.Format -> rest.firstOrNull { attempts[it].first != source || attempts[it].second.tool != attempt.tool }
            Failure.Refused -> rest.firstOrNull()
            Failure.TooBig -> rest.firstOrNull { attempts[it].first != source }
            Failure.Unreachable -> rest.firstOrNull { attempts[it].first != source } ?: rest.firstOrNull { attempts[it].second.tool != attempt.tool }
        } ?: attempts.size
        return place < attempts.size
    }

    companion object {
        /** Full HD'nin biraz üstü. Bundan büyüğünü zayıf cihaz ancak video çipiyle açar. */
        const val LARGEST = 2048 * 1152

        /** Bu sunucuların adresi açılırken sorulur. */
        fun pending(account: Account): List<String> = List(when (account.type) { AccountType.Stalker, null -> 1; AccountType.Addon -> 3; else -> 2 }) { MediaServer.PENDING + it }

        /** Yayının adresleri, açılma olasılığı yüksek olandan başlayarak. */
        fun urls(item: MediaItem, account: Account?, hlsFirst: Boolean = false): List<String> = when {
            account?.type != null -> pending(account)
            item.direct != null -> listOf(item.direct)
            account == null -> emptyList()
            item.kind == MediaKind.Live -> listOf(account.live(item.remoteId, "ts"), account.live(item.remoteId, "m3u8")).let { if (hlsFirst) it.reversed() else it }
            else -> listOf(account.movie(item.remoteId, item.extension ?: "mp4"))
        }
    }
}
