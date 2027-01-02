package com.olcayaksoy01.olcstream.core

/** Geçiş süresi ayrı ayrı seçilen bölümler. Kimlikler iPhone'dakiyle aynıdır. */
enum class CardSection(val id: String, private val content: String) {
    Home("home", tr("program")), Movie("movie", tr("film")), Series("series", tr("bölüm")), Discover("discover", tr("film")), Radio("radio", tr("şarkı")), Camera("camera", "");

    /** Kamera yayını bitmez. */
    val choices get() = listOfNotNull(CardPace.OFF, CardPace.RANDOM, CardPace.UNTIL_END.takeIf { this != Camera }) + CardPace.seconds

    fun title(pace: Int) = when (pace) {
        CardPace.OFF -> tr("Kapalı")
        CardPace.RANDOM -> if (this == Camera) tr("Otomatik") else tr("Otomatik (rastgele)")
        CardPace.UNTIL_END -> tr("Otomatik ({1} bitince)", content)
        else -> CardPace.title(pace)
    }
}

/** Kartların ve radyonun ne kadar sonra sıradakine geçeceği. */
object CardPace {
    const val OFF = -1
    /** Her karta listedeki sürelerden rastgele biri. Seçim yapılmadıysa bu çalışır. */
    const val RANDOM = -2
    const val UNTIL_END = -3
    private val short = listOf(5, 10, 20, 30, 45, 60, 120, 180, 300)
    private val long = listOf(600, 1800, 2700, 3600, 7200, 10800, 14400, 18000, 28800)
    val seconds = short + long
    /** Uyku zamanlayıcısının süreleri, dakika. */
    val sleeps = listOf(15, 30, 45, 60, 120, 180, 240, 300, 480)

    fun title(seconds: Int) = if (seconds >= 3600) tr("{1} saat", seconds / 3600) else if (seconds >= 60) tr("{1} dakika", seconds / 60) else tr("{1} saniye", seconds)

    /** Saatlerce aynı kartta kalmak sık olmasın diye kısa süreler daha çok çıkar. */
    fun random() = (if ((0 until 100).random() < 85) short else long).random()

    /** Kartın süresi. Kapalıysa ve sonu beklenecekse boştur, sonu olmayan yayında rastgele sürer. */
    fun wait(pace: Int, isEndless: Boolean): Int? = when (pace) { OFF -> null; RANDOM -> random(); UNTIL_END -> if (isEndless) random() else null; else -> pace }

    /** iPhone yedeğindeki "home=-2;radio=30" metni. Listede olmayan süre alınmaz. */
    fun read(text: String): Map<String, Int> = text.split(';').mapNotNull { pair ->
        val section = CardSection.entries.firstOrNull { it.id == pair.substringBefore('=') } ?: return@mapNotNull null
        pair.substringAfter('=').toIntOrNull()?.takeIf { it in section.choices }?.let { section.id to it }
    }.toMap()
}

/** Çalan şarkının bittiğini, radyonun gönderdiği şarkı adının değişmesinden anlar. */
class SongWatch(private val unknownLength: Int = (120..240).random()) {
    private var first: String? = null

    /** `heard`: saniye olarak dinlenen süre. */
    fun isOver(song: String?, heard: Int): Boolean {
        // Adı hiç değişmeyen radyoda da sonsuza kadar kalınmaz.
        if (song == null) return heard >= (if (first == null) unknownLength else 7 * 60)
        // Açılışta bir önceki şarkının adı gelebilir, ilk 10 saniyedeki değişiklik sayılmaz.
        if (first == null || heard < 10) { first = song; return false }
        return song != first || heard >= 7 * 60
    }
}
