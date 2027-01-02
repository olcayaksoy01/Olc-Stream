package com.olcayaksoy01.olcstream.core

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Uygulamanın dili. Yazılar kodda Türkçe durur, öteki diller `assets/diller` klasöründeki dosyalardan gelir. */
enum class AppLanguage(val code: String, private val ownName: String) {
    System("", "Sistem dili"), Turkish("tr", "Türkçe"), English("en", "English"), German("de", "Deutsch"), Spanish("es", "Español"),
    Russian("ru", "Русский"), Arabic("ar", "العربية"), Portuguese("pt", "Português"), Bulgarian("bg", "Български");

    /** Dilin kendi adı: yanlış dile geçen de kendininkini bulur. */
    val title get() = if (this == System) tr("Sistem dili") else ownName
    val isRightToLeft get() = this == Arabic

    companion object {
        /** iPhone'daki anahtar, yedekte de bu adla durur. */
        const val KEY = "uygulamaDili"
        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: System

        /** Cihazın dillerinden ilk bilinen. Hiçbiri yoksa İngilizce. */
        fun preferred(languages: List<String>) = languages.firstNotNullOfOrNull { one -> entries.firstOrNull { it != System && it.code == one.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT) } } ?: English

        @Volatile private var words = emptyMap<String, String>()
        /** Şu an kullanılan dil, hiçbir zaman [System] değildir. */
        @Volatile var current = Turkish; private set
        /** Tarih ve sayıların yazılacağı yer. */
        @Volatile var locale: Locale = Locale.forLanguageTag("tr-TR"); private set

        /** [read] bir dosyanın metnini verir. Önce iPhone'la ortak çeviri, üstüne yalnızca Android'de olan yazılar okunur. */
        fun use(choice: AppLanguage, languages: List<String>, read: (String) -> String) {
            val language = if (choice == System) preferred(languages) else choice
            words = if (language == Turkish) emptyMap() else HashMap<String, String>(4096).apply { for (name in listOf("dil", "android")) putAll(parse(read("$name-${language.code}.json"))) }
            current = language
            // Arapçada da batı rakamları: yanındaki sayılar öyle yazılır.
            locale = Locale.forLanguageTag(if (language == Turkish) "tr-TR" else if (language == Arabic) "ar-u-nu-latn" else language.code)
        }

        fun parse(text: String) = lenientJson.parseToJsonElement(text).jsonObject.mapValues { it.value.jsonPrimitive.content }

        /** {1} gibi yerlere değerleri koyar. Değerin içindeki süslü ayraca dokunmaz. */
        fun fill(pattern: String, values: List<String>): String {
            if (values.isEmpty()) return pattern
            return buildString {
                var at = 0
                while (at < pattern.length) {
                    val open = pattern.indexOf('{', at)
                    if (open < 0) break
                    append(pattern, at, open)
                    val close = pattern.indexOf('}', open)
                    val value = if (close < 0) null else pattern.substring(open + 1, close).toIntOrNull()?.let { values.getOrNull(it - 1) }
                    if (value == null) { append('{'); at = open + 1 } else { append(value); at = close + 1 }
                }
                append(pattern, at.coerceAtMost(pattern.length), pattern.length)
            }
        }

        internal fun text(key: String) = words[key] ?: key

        /** Büyük sayılar gruplanır (25.431), yıl gibi kısa olanlar olduğu gibi kalır. */
        internal fun shown(value: Any?) = if (current != Turkish && (value is Int && (value >= 10_000 || value <= -10_000))) NumberFormat.getIntegerInstance(locale).format(value) else value.toString()

        /** Günün kısa adı, Pazartesiden başlayarak. */
        fun weekdays(style: TextStyle) = DayOfWeek.entries.map { it.getDisplayName(style, locale) }
    }
}

/** Yazının seçili dildeki hali, çevirisi yoksa Türkçesi. Anahtarda değerlerin yerinde {1}, {2} durur: çeviri sıralarını değiştirebilir. */
fun tr(key: String, vararg values: Any?): String = if (values.isEmpty()) AppLanguage.text(key) else AppLanguage.fill(AppLanguage.text(key), values.map(AppLanguage::shown))
