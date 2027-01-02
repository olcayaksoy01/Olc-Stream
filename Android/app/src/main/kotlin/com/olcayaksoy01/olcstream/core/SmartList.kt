package com.olcayaksoy01.olcstream.core

import java.text.Collator
import java.text.Normalizer
import java.util.BitSet
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Kuralı kullanıcının koyduğu film veya dizi listesi. İçeriği hesaplar yenilendikçe kendiliğinden değişir. */
@Serializable
data class SmartList(
    val id: String, val name: String, val kind: MediaKind, /** Sıfırsa puana bakılmaz. */ val rating: Double = 0.0, /** Boşsa bütün türler. */ val genres: List<Genre> = emptyList(),
    val firstYear: Int? = null, val lastYear: Int? = null, val onlyUltraHD: Boolean = false, /** Son kaç günde eklenenler. Sıfırsa eklenme gününe bakılmaz. */ val days: Int = 0,
    /** Adında geçmesi gereken söz. */ val word: String = "", val order: Order = Order.Newest,
) {
    enum class Order(val turkish: String) { Newest("Yeni eklenen"), Rating("Puan"), Year("Yapım yılı"), Name("Ad"); val title get() = tr(turkish) }

    /** Kurallara uyanlar. Hesabın bildirmediği bilgi istenmişse o yapım listeye girmez. */
    fun items(catalog: Catalog, now: Long = System.currentTimeMillis() / 1000): List<MediaItem> {
        val all = catalog.everything
        val own = if (genres.isEmpty()) null else BitSet().also { set -> for (section in catalog.genres) if (genres.any { it.name == section.id }) (section.items as? Picked)?.places?.forEach(set::set) }
        val words = word.searchKey.split(' ').filter { it.isNotEmpty() }
        val oldest = if (days > 0) now - days * 86_400L else null
        val needsYear = firstYear != null || lastYear != null || order == Order.Year
        val found = ArrayList<Pair<Int, Double>>()
        for ((index, place) in all.places.withIndex()) {
            Pace.rest(index)
            if (own != null && !own[place]) continue
            if (oldest != null && all.pool.addedAt(place) < oldest) continue
            val name = all.pool.name(place)
            if (words.isNotEmpty() && name.searchKey.let { key -> words.any { it !in key } }) continue
            if (onlyUltraHD && StreamQuality.of(name) != StreamQuality.UltraHD) continue
            val score = if (rating > 0 || order == Order.Rating) all.pool.rating(place) ?: 0.0 else 0.0
            if (score < rating) continue
            val year = if (needsYear) ProviderTitle.of(name).year else null
            if (firstYear != null && (year ?: 0) < firstYear || lastYear != null && (year ?: Int.MAX_VALUE) > lastYear) continue
            found += place to when (order) { Order.Newest -> all.pool.addedAt(place).toDouble(); Order.Rating -> score; Order.Year -> (year ?: 0).toDouble(); Order.Name -> 0.0 }
        }
        val sorted = if (order == Order.Name) Collator.getInstance(Locale.forLanguageTag("tr")).let { rule -> found.map { it.first to all.pool.name(it.first) }.sortedWith { one, other -> rule.compare(one.second, other.second) }.map { it.first } }
        else found.sortedByDescending { it.second }.map { it.first }
        return Picked(all.pool, sorted.toIntArray())
    }

    companion object {
        /** iPhone yedeğindeki hâli. */
        internal fun fromPhone(record: JsonObject): SmartList? {
            fun number(key: String) = record.text(key)?.toDoubleOrNull()
            return SmartList(
                record.text("id") ?: return null, record.text("name") ?: return null, MediaKind.entries.firstOrNull { it.name.equals(record.text("kind"), true) } ?: return null, number("minimumRating") ?: 0.0,
                (record["genres"] as? JsonArray).orEmpty().mapNotNull { value -> Genre.entries.firstOrNull { it.turkish == (value as? JsonPrimitive)?.contentOrNull } },
                number("firstYear")?.toInt(), number("lastYear")?.toInt(), record.text("onlyUltraHD") == "true", number("addedWithinDays")?.toInt() ?: 0, record.text("word").orEmpty(),
                Order.entries.firstOrNull { it.turkish == record.text("order") } ?: Order.Newest)
        }
    }
}

/** Harfin küçük ve işaretsiz hâli. Metnin boyu değişmez. */
private fun fold(letter: Char): Char = when {
    letter == 'ı' || letter == 'İ' -> 'i'
    letter.code < 128 -> letter.lowercaseChar()
    else -> Normalizer.normalize(letter.toString(), Normalizer.Form.NFD)[0].lowercaseChar()
}

/** Kullanıcının istemediği sözler çıkarılmış ad. Geriye bir şey kalmazsa adın kendisi döner. */
fun String.removingWords(words: List<String>): String {
    var text = this
    for (word in words.map { it.trim() }.filter { it.isNotEmpty() }) {
        val key = String(CharArray(word.length) { fold(word[it]) })
        var start = 0
        while (true) {
            val at = String(CharArray(text.length) { fold(text[it]) }).indexOf(key, start)
            if (at < 0) break
            val end = at + key.length
            // "HD", "HDR" içinden silinmez.
            if (key.first().isLetterOrDigit() && text.getOrNull(at - 1)?.isLetterOrDigit() == true || key.last().isLetterOrDigit() && text.getOrNull(end)?.isLetterOrDigit() == true) { start = end; continue }
            text = text.removeRange(at, end)
            start = at
        }
    }
    if (text == this) return this
    text = text.replace(Regex("""\(\s*\)|\[\s*]"""), "").split(Regex("\\s+")).joinToString(" ").trim(' ', '-', '|', ':', '•', '·', '_')
    return if (text.any { it.isLetterOrDigit() }) text else this
}

fun fromPhoneLists(text: String): List<SmartList> = try {
    (kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(SmartList::fromPhone) }
} catch (_: kotlinx.serialization.SerializationException) { emptyList() }
