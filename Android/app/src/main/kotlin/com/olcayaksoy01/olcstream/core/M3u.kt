package com.olcayaksoy01.olcstream.core

import java.io.InputStream

/** M3U / M3U8 kanal listesi okuyucusu. */
object M3u {
    private val films = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "m4v")
    private val attribute = Regex("""([A-Za-z0-9-]+)="([^"]*)"""")

    fun read(account: String, stream: InputStream): Map<MediaKind, RawCatalog> {
        val categories = LinkedHashMap<MediaKind, LinkedHashSet<String>>()
        val items = HashMap<MediaKind, MutableList<MediaItem>>()
        val occurrences = HashMap<String, Int>()
        var attributes = emptyMap<String, String>()
        var title = ""
        var group: String? = null
        stream.bufferedReader().forEachLine { raw ->
            val line = raw.trim().trim('\uFEFF')
            when {
                line.isEmpty() -> Unit
                // Bu etiketler yalnızca tek bir yayının parça listesinde bulunur, kanal listesinde değil.
                line.startsWith("#EXT-X-TARGETDURATION") || line.startsWith("#EXT-X-STREAM-INF") -> throw notAPlaylist()
                line.startsWith("#EXTINF:") -> {
                    // Adı ayıran virgül, tırnak dışındaki ilk virgüldür.
                    var quoted = false
                    val comma = line.indexOfFirst { if (it == '"') quoted = !quoted; it == ',' && !quoted }
                    title = if (comma >= 0) line.substring(comma + 1).trim() else ""
                    attributes = attribute.findAll(if (comma >= 0) line.substring(0, comma) else line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
                }
                line.startsWith("#EXTGRP:") -> group = line.removePrefix("#EXTGRP:").trim()
                line.startsWith("#") -> Unit
                else -> {
                    if (line.startsWith("http://", true) || line.startsWith("https://", true)) {
                        val path = line.substringBefore('?')
                        val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
                        val kind = if ("/movie/" in path || "/series/" in path || extension in films) MediaKind.Movie else MediaKind.Live
                        val category = attributes["group-title"]?.ifEmpty { null } ?: group?.ifEmpty { null } ?: UNCATEGORIZED
                        val name = title.ifEmpty { attributes["tvg-name"].orEmpty() }.ifEmpty { "Adsız yayın" }
                        if (category != UNCATEGORIZED) categories.getOrPut(kind) { LinkedHashSet() } += category
                        val base = "$account/${kind.name}-$category|$name"
                        val count = occurrences.merge(base, 1, Int::plus)!!
                        items.getOrPut(kind) { ArrayList() } += MediaItem(
                            id = if (count == 1) base else "$base|$count", account = account, kind = kind, name = name,
                            artwork = attributes["tvg-logo"]?.takeIf { it.startsWith("http", true) }, category = category,
                            extension = extension.ifEmpty { null }, direct = line,
                        )
                    }
                    attributes = emptyMap(); title = ""; group = null
                }
            }
        }
        if (items.isEmpty()) throw notAPlaylist()
        return items.mapValues { (kind, list) -> RawCatalog(categories[kind].orEmpty().map { Category(it, it) }, list) }
    }

    private fun notAPlaylist() = SourceException(tr("Bu adreste kanal listesi bulunamadı."))
}
