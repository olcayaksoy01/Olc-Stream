package com.olcayaksoy01.olcstream.core

/** Film ve dizi türü. Yalnızca hesabın verdiği tür veya kategori adından okunur, tahmin edilmez. */
enum class Genre(val turkish: String, private vararg val stems: String) {
    Horror("Korku", "korku", "horror"),
    Thriller("Gerilim", "gerilim", "thriller"),
    Action("Aksiyon", "aksiyon", "action"),
    Comedy("Komedi", "komedi", "comedy", "komodie"),
    Drama("Dram", "dram"),
    Romance("Romantik", "romantik", "romance", "romantic"),
    Family("Aile", "aile", "family"),
    Animation("Animasyon", "animasyon", "animation", "anime"),
    Adventure("Macera", "macera", "adventure"),
    ScienceFiction("Bilim Kurgu", "bilimkurgu", "scifi", "sciencefiction"),
    Fantasy("Fantastik", "fantastik", "fantasy", "fantezi"),
    Crime("Suç", "suc", "crime", "polisiye"),
    Mystery("Gizem", "gizem", "mystery"),
    War("Savaş", "savas", "war"),
    Western("Western", "western"),
    History("Tarih", "tarih", "history"),
    Documentary("Belgesel", "belgesel", "documentary"),
    Music("Müzik", "muzik", "music");

    /** [turkish] iPhone yedeğindeki addır, ekranda bu görünür. */
    val title get() = if (this == History && AppLanguage.current != AppLanguage.Turkish) tr("Tarih filmi") else tr(turkish)

    companion object {
        /** Kısa kökler başka kelimelerle karışmasın diye tam kelime aranır ("war" ile "warner"). */
        private val wholeWords = setOf("war", "suc")
        private val cache = java.util.concurrent.ConcurrentHashMap<String, List<Genre>>()

        private val gaps = Regex("[^\\p{L}]+")

        /** "Drama, Sci-Fi & Fantasy" gibi bir metindeki bütün türler. Aynı metin on binlerce içerikte geçer, bir kez okunur. */
        fun all(text: String): List<Genre> = cache.getOrPut(text) {
            val words = text.searchKey.replace("bilim kurgu", "bilimkurgu").replace("bilim-kurgu", "bilimkurgu")
                .replace("sci-fi", "scifi").replace("science fiction", "sciencefiction")
                .split(gaps)
            entries.filter { genre -> genre.stems.any { stem -> words.any { if (stem in wholeWords) it == stem else it.startsWith(stem) } } }
        }
    }
}
