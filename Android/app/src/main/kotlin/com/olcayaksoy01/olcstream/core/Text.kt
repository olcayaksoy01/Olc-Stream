package com.olcayaksoy01.olcstream.core

import java.text.Normalizer
import java.util.Locale

/** Sağlayıcıların kaliteyi yazarken kullandığı süslü harfler. */
private val fancyLetters = mapOf(
    'ᴀ' to 'A', 'ʙ' to 'B', 'ᴄ' to 'C', 'ᴅ' to 'D', 'ᴇ' to 'E', 'ꜰ' to 'F', 'ғ' to 'F', 'ʜ' to 'H', 'ᴋ' to 'K', 'ᴘ' to 'P',
    'ǫ' to 'Q', 'ʀ' to 'R', 'ꜱ' to 'S', 'ᴛ' to 'T', 'ᴜ' to 'U', 'ᴠ' to 'V', 'ᴡ' to 'W', 'ᴰ' to 'D', 'ᴴ' to 'H', 'ᴷ' to 'K',
    'ᵁ' to 'U', 'ᴿ' to 'R', 'ᴬ' to 'A', 'ᵂ' to 'W', 'ᶠ' to 'F', 'ˢ' to 'S', 'ᵖ' to 'P', '⁴' to '4', '⁸' to '8', '⁵' to '5',
    '⁶' to '6', '⁰' to '0', 'ɪ' to 'I', 'ɴ' to 'N', 'ᴍ' to 'M', 'ʟ' to 'L', 'ɢ' to 'G', 'ᴏ' to 'O', 'ᴊ' to 'J', 'ʏ' to 'Y', 'ᴢ' to 'Z',
)

/** "ASPOR ʜᴅ" ve "ASPOR ᴴᴰ" → "ASPOR HD". */
val String.plainLetters: String
    get() = if (any { it in fancyLetters }) map { fancyLetters[it] ?: it }.joinToString("") else this

/** "İSTANBUL", "Istanbul" ve "ıstanbul" aynı anahtarı verir. */
val String.searchKey: String
    get() {
        // Adların çoğu düz harflidir, on binlerce adda boşuna ayrıştırma yapılmaz.
        if (all { it.code < 128 }) return lowercase(Locale.ROOT)
        val result = StringBuilder(length)
        for (character in Normalizer.normalize(replace('ı', 'i').replace('İ', 'I'), Normalizer.Form.NFD)) {
            if (Character.getType(character) != Character.NON_SPACING_MARK.toInt()) result.append(character.lowercaseChar())
        }
        return result.toString()
    }

/** Her harfin `searchKey` içindeki karşılığı. Ötesindeki harfler tek tek ayrıştırılır. */
private val folded = CharArray(0x250) { code -> code.toChar().toString().let { if (code < 128) it.lowercase(Locale.ROOT) else Normalizer.normalize(it.replace('ı', 'i').replace('İ', 'I'), Normalizer.Form.NFD).lowercase(Locale.ROOT) }[0] }

/** `searchKey` içinde `word` geçiyor mu. Yüz binlerce adda metin kurmadan bakar. `word` de bir `searchKey` olmalı. */
fun CharSequence.hasKey(word: String): Boolean {
    if (any { it.code >= folded.size }) return word in toString().searchKey
    for (start in 0..length - word.length) {
        var index = 0
        while (index < word.length && folded[this[start + index].code] == word[index]) index++
        if (index == word.length) return true
    }
    return false
}

/** Noktalama, büyük harf ve aksan farkını yok sayan ad. */
val String.titleKey: String get() = searchKey.filter { it.isLetterOrDigit() }

internal fun String.wordsKeeping(extra: String = ""): List<String> {
    val words = ArrayList<String>()
    var start = -1
    for (index in indices) {
        val belongs = this[index].isLetterOrDigit() || this[index] in extra
        if (belongs && start < 0) start = index
        if (!belongs && start >= 0) { words += substring(start, index); start = -1 }
    }
    if (start >= 0) words += substring(start)
    return words
}

private val qualityWords = setOf(
    "sd", "hd", "fhd", "qhd", "uhd", "2k", "4k", "8k", "hevc", "h264", "h265", "2160p", "1440p", "1080p", "720p", "576p", "480p",
    "2160", "1440", "1080", "720", "576", "480", "1080i", "720i", "576i", "480i", "fullhd", "ultrahd", "hdr", "hdr10", "x264", "x265",
    "fps", "25fps", "30fps", "50fps", "60fps", "raw", "yedek", "backup", "cihaz", "alternatif",
)
private val resolutions = setOf("2160", "1440", "1080", "720", "576", "480")

/** Kaliteyi yanındaki sözle birlikte anlatan söz: "1080 p", "Full HD", "H.265". */
private fun isQuality(word: String, previous: String, next: String) = when (word) {
    "p", "i" -> previous in resolutions
    "full", "ultra" -> next == "hd" || next == "uhd"
    "h", "x" -> next == "264" || next == "265"
    "264", "265" -> previous == "h" || previous == "x"
    else -> false
}

/** Ülke öneki ve görüntü kalitesi çıkarılmış ad. */
internal val String.channelWords: List<String>
    get() {
        val words = plainLetters.wordsKeeping("+&")
        val keys = words.map { it.searchKey }
        val name = ArrayList<String>()
        for ((index, word) in words.withIndex()) {
            val key = keys[index]
            if (isQuality(key, keys.getOrElse(index - 1) { "" }, keys.getOrElse(index + 1) { "" })) continue
            // "50 FPS" içindeki sayı kanal numarası değildir.
            if (key == "fps" && name.lastOrNull()?.all(Char::isDigit) == true) name.removeAt(name.lastIndex)
            if (key !in qualityWords) name += word
        }
        if (name.size > 1 && name[0].searchKey == "tr") name.removeAt(0)
        return name.ifEmpty { words }
    }

/** "TR: TRT 1 FHD", "TRT1 HD" ve "TRT 1" aynı anahtarı verir. "TRT 1" ile "TRT 11" ayrı kalır. */
val String.channelKey: String?
    get() {
        val words = channelWords
        if (words.isEmpty()) return null
        var key = words.joinToString("").searchKey
        if (key.startsWith("beinsport") && !key.startsWith("beinsports")) key = "beinsports" + key.removePrefix("beinsport")
        return if (key in LiveGroup.namesWithOptionalTV) key.dropLast(2) else key
    }

/** "DE | Sport" → "de". Türkiye ve öneksiz kategoriler boştur. */
internal val String.countryPrefix: String
    get() {
        val words = wordsKeeping()
        val first = words.firstOrNull() ?: return ""
        if (first.length != 2 || !first.all(Char::isUpperCase) || words.size < 2) return ""
        val key = first.searchKey
        return if (key == "tr" || key in qualityWords) "" else key
    }

/** "TR | SPOR", "[TR] Spor" ve "spor" aynı anahtarı verir. "DE: Spor" ayrı bir kategoridir. */
val String.categoryKey: String?
    get() {
        var words = searchKey.wordsKeeping("+&")
        if (words.size > 1 && words[0] == "tr") words = words.drop(1)
        return words.joinToString("").ifEmpty { null }
    }

private val categoryFillers = setOf("tr", "kanal", "kanallar", "kanallari", "channel", "channels", "paket", "paketi")

/** Hesapların aynı kategorisini birleştiren ad: "TR: TABII 4K", "Tabii Kanalları" ve "TABII" için "tabii". */
val String.sharedCategoryKey: String?
    get() {
        val telling = plainLetters.searchKey.wordsKeeping("+&").filter { it !in categoryFillers }
        return telling.filter { it !in qualityWords }.ifEmpty { telling }.joinToString("").ifEmpty { categoryKey }
    }

/** Kategorinin ekranda görünen adı, başındaki "TR:" ve süsler olmadan. */
val String.sharedCategoryName: String
    get() {
        fun trimmed(text: String) = text.dropWhile { !it.isLetterOrDigit() }.dropLastWhile { !(it.isLetterOrDigit() || it in "+)!") }
        var name = trimmed(this)
        if (name.take(2).equals("tr", ignoreCase = true) && name.length > 2 && !name[2].isLetterOrDigit()) {
            name = trimmed(name.drop(2)).ifEmpty { name }
        }
        return name.ifEmpty { this }
    }

private val adultWords = setOf("xxx", "adult", "adults", "yetiskin", "yetiskinler", "porn", "porno", "erotik", "erotic", "18+", "+18")

/** Adında yetişkinler için olduğu yazan kategori: "XXX | Adults", "Yetişkin +18". */
val String.isAdultCategory: Boolean get() = searchKey.wordsKeeping("+").any { it in adultWords }

private val childWords = setOf("cocuk", "cocuklar", "kids", "kid", "children", "bebek", "baby", "cizgi", "animasyon", "animation", "masal", "minik")

/** Adında çocuklar için olduğu yazan kategori: "TR | Çocuk", "Çizgi Film". */
val String.isChildCategory: Boolean get() = !isAdultCategory && searchKey.wordsKeeping("+").any { it in childWords }

/** Sağlayıcının yayının adına yazdığı görüntü kalitesi. */
enum class StreamQuality(val label: String) {
    Standard("SD"), HD("HD"), FullHD("Full HD"), UltraHD("4K");

    companion object {
        fun of(name: String): StreamQuality? {
            val words = name.plainLetters.searchKey.wordsKeeping().toSet()
            fun any(vararg keys: String) = keys.any { it in words }
            return when {
                any("4k", "uhd", "2160p", "2160", "8k", "ultrahd") || ("ultra" in words && "hd" in words) -> UltraHD
                any("fhd", "1080p", "1080i", "1080", "fullhd") || ("full" in words && "hd" in words) -> FullHD
                any("hd", "720p", "720") -> HD
                "sd" in words -> Standard
                else -> null
            }
        }
    }
}

/** Sağlayıcının yazdığı addan ayıklanmış ad ve yıl: "TR | Dune (2021) 4K" → "Dune", 2021. */
data class ProviderTitle(val name: String, val year: Int?) {
    companion object {
        private val noise = setOf(
            "4k", "uhd", "fhd", "hd", "sd", "2160p", "1080p", "720p", "480p", "hevc", "x264", "x265", "h264", "h265", "hdr", "hdr10",
            "bluray", "brrip", "bdrip", "webrip", "webdl", "dublaj", "dublajli", "dual", "altyazi", "altyazili", "imax",
        )
        private val languages = setOf(
            "tr", "en", "tur", "eng", "de", "ger", "fr", "fra", "ar", "ru", "es", "it", "turkce", "ingilizce", "multi", "sub", "dub",
        )

        private fun isTag(text: String) = text.wordsKeeping().all { word -> word.searchKey.let { it in languages || it in noise } }

        private fun year(text: String): Int? = text.trim()
            .takeIf { it.length == 4 && (it.startsWith("19") || it.startsWith("20")) }?.toIntOrNull()

        fun of(raw: String): ProviderTitle {
            var text = raw
            // "TR | Ad", "NF: Ad", "[TR] Ad". Uzun bölümler adın parçasıdır ("Dune: Part Two").
            while (true) {
                val mark = text.indexOfFirst { it in "|:]" }
                if (mark < 0) break
                val label = text.substring(0, mark).trim(' ', '[')
                val isLabel = label.isBlank() || (label.length <= 3 && label.all { it.isUpperCase() || it.isDigit() })
                if (!isLabel && label.searchKey !in noise) break
                if (text[mark] == ':' && (label == "CSI" || label == "FBI")) break
                // "IT | 2017 | TR-EN": ardından yıl geliyorsa kısa söz adın kendisidir.
                if (text[mark] == '|' && label.isNotEmpty() && year(text.substring(mark + 1).substringBefore('|')) != null) break
                text = text.substring(mark + 1)
            }
            var year: Int? = null
            if ('|' in text) {
                val kept = ArrayList<String>()
                for (part in text.split('|')) {
                    val found = year(part)
                    if (kept.isNotEmpty() && found != null) year = found
                    else if (kept.isEmpty() || !isTag(part)) kept += part
                }
                text = kept.joinToString("|")
            }
            val plain = StringBuilder()
            var rest = text
            while (true) {
                val open = rest.indexOfFirst { it == '(' || it == '[' }
                if (open < 0) break
                val close = rest.indexOfAny(charArrayOf(')', ']'), open)
                if (close < 0) break
                year = year(rest.substring(open + 1, close)) ?: year
                plain.append(rest, 0, open).append(' ')
                rest = rest.substring(close + 1)
            }
            text = plain.append(rest).toString()
            val dash = text.indexOfLast { it == '-' || it == '–' }
            if (year == null && dash > 0 && text[dash - 1].isWhitespace()) {
                year(text.substring(dash + 1))?.let { year = it; text = text.substring(0, dash) }
            }
            val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
            while (words.size > 1 && (words.last().searchKey in noise || words.last().none(Char::isLetterOrDigit))) words.removeAt(words.lastIndex)
            val name = words.joinToString(" ").trim(' ', '-', '–', '|', ':')
            return ProviderTitle(name.ifEmpty { raw.trim() }, year)
        }
    }
}
