package com.olcayaksoy01.olcstream.core

import java.util.Locale

private val countryTags = Locale.getISOCountries().toSet() + setOf("UK", "EN", "TUR", "USA", "ENG", "GER", "FRA", "ITA", "ESP")
private val qualityTags = setOf(
    "4k", "8k", "uhd", "fhd", "hd", "sd", "qhd", "fullhd", "2160p", "1440p", "1080p", "720p", "576p", "480p", "hevc", "h264", "h265", "h.264",
    "h.265", "x264", "x265", "hdr", "hdr10", "50fps", "60fps")
private val closings = mapOf('|' to '|', '[' to ']', '(' to ')')
private val spaces = Regex("\\s+")

/** "TR: Ad FHD", "|US| Ad 4K" yerine "Ad". Yalnızca baştaki ülke ve sondaki kalite etiketi silinir. */
fun String.withoutTags(): String {
    var text = trim()
    while (true) text = afterCountry(text) ?: break
    val words = text.split(spaces).filter { it.isNotEmpty() }.toMutableList()
    while (words.size > 1) {
        val word = words.last().trim('(', ')', '[', ']', '|').lowercase(Locale.ROOT)
        if (word.isNotEmpty() && word != "-" && word !in qualityTags) break
        // "TRT 4K" kanalın kendi adıdır.
        if (words.size == 2 && word in setOf("4k", "8k", "uhd")) break
        words.removeAt(words.lastIndex)
    }
    return words.joinToString(" ").takeIf { name -> name.any(Char::isLetterOrDigit) } ?: this
}

/** Ad ülke etiketiyle başlıyorsa kalanı. "IT" gibi gerçek adlar bozulmasın diye etiketin ardında ayraç aranır. */
private fun afterCountry(text: String): String? {
    val closing = text.firstOrNull()?.let(closings::get)
    val body = if (closing == null) text else text.drop(1).trimStart()
    val tag = body.takeWhile(Char::isLetter)
    if (tag !in countryTags) return null
    val rest = body.drop(tag.length).trimStart()
    val mark = rest.firstOrNull() ?: return null
    if (if (closing != null) mark != closing else mark != ':' && mark != '|') return null
    return rest.drop(1).dropWhile { it.isWhitespace() || it in "|:-" }.ifEmpty { null }
}
