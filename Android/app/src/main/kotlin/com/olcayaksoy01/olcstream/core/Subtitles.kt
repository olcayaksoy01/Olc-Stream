package com.olcayaksoy01.olcstream.core

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** Ekranda görünen bir altyazı satırı, milisaniyeyle. */
data class Cue(val start: Long, val end: Long, val text: String)

data class SubtitleOption(val id: String, val url: String, val language: String, val name: String)

/** SRT ve VTT dosyaları. */
object SubtitleFile {
    private val time = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{1,2})[.,](\\d{1,3})")
    private val tags = Regex("<[^>]*>|\\{\\\\[^}]*\\}")

    fun read(data: ByteArray): List<Cue> = parse(decode(data))

    /** Türkçe altyazıların çoğu eski Windows kodlamasıyla yazılmıştır. */
    private fun decode(data: ByteArray): String {
        if (data.size > 1 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte()) return String(data, Charsets.UTF_16LE).drop(1)
        if (data.size > 1 && data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte()) return String(data, Charsets.UTF_16BE).drop(1)
        return try { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString().removePrefix("\uFEFF") } catch (_: CharacterCodingException) { String(data, Charset.forName("windows-1254")) }
    }

    fun parse(text: String): List<Cue> {
        val cues = ArrayList<Cue>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var index = 0
        while (index < lines.size) {
            val line = lines[index++]
            if ("-->" !in line) continue
            val (start, end) = line.split("-->", limit = 2).map(::milliseconds)
            val body = ArrayList<String>()
            while (index < lines.size && lines[index].isNotBlank() && "-->" !in lines[index]) body += lines[index++]
            // Arada boş satır yoksa sonraki satırın sıra numarası da okunmuştur.
            if (index < lines.size && "-->" in lines[index] && body.lastOrNull()?.trim()?.toIntOrNull() != null) body.removeAt(body.lastIndex)
            val shown = body.joinToString("\n").replace(tags, "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&lrm;", "").trim()
            if (start != null && end != null && end > start && shown.isNotEmpty()) cues += Cue(start, end, shown)
        }
        return cues.sortedBy { it.start }
    }

    private fun milliseconds(text: String): Long? = time.find(text)?.destructured?.let { (hours, minutes, seconds, rest) ->
        ((hours.toLongOrNull() ?: 0) * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000 + rest.padEnd(3, '0').toLong()
    }

    /** O anda görünen yazı. Üst üste binen satırlar birlikte görünür. */
    fun at(cues: List<Cue>, position: Long): String? {
        var low = 0
        var high = cues.size
        while (low < high) { val middle = (low + high) / 2; if (cues[middle].start <= position) low = middle + 1 else high = middle }
        return (maxOf(0, low - 6) until low).map(cues::get).filter { position < it.end }.joinToString("\n") { it.text }.ifEmpty { null }
    }
}

/** OpenSubtitles'ın açık listesi. */
class SubtitleDirectory(private val fetcher: Fetcher = Http) {
    suspend fun options(imdb: String, season: Int?, episode: Int?): List<SubtitleOption> {
        val path = if (season != null && episode != null) "series/$imdb:$season:$episode" else "movie/$imdb"
        val all = fetcher.jsonObject("https://opensubtitles-v3.strem.io/subtitles/$path.json")["subtitles"].objects().mapNotNull { entry ->
            val (url, language) = (entry.web("url") ?: return@mapNotNull null) to (entry.text("lang") ?: return@mapNotNull null)
            SubtitleOption(entry.text("id") ?: url, url, language, entry.text("movieReleaseName") ?: entry.text("subtitleFileName") ?: "")
        }.distinctBy { it.url }
        val first = listOf("tur", "eng")
        return all.groupBy { it.language }.entries.sortedWith(compareBy({ first.indexOf(it.key).let { place -> if (place < 0) first.size else place } }, { it.key })).flatMap { it.value.take(15) }
    }

    suspend fun load(option: SubtitleOption): List<Cue> =
        SubtitleFile.read(fetcher.fetch(option.url, InputStream::readBytes)).ifEmpty { throw SourceException(tr("Altyazı okunamadı. Başka birini dene.")) }
}
