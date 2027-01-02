package com.olcayaksoy01.olcstream.core

/** Hesapların kategori adlarında geçen dizi ve film platformları. Adlar aksansız ve küçük harfli, art arda gelen tam kelimelerdir. */
enum class Platform(val title: String, private vararg val names: String) {
    Netflix("Netflix", "netflix"), Prime("Prime Video", "prime", "primevideo", "amazon"), Disney("Disney+", "disney", "disneyplus"),
    Hbo("HBO Max", "hbo", "hbomax"), Apple("Apple TV+", "apple", "appletv"), BluTv("BluTV", "blutv", "blu tv"), Exxen("Exxen", "exxen"),
    Gain("GAİN", "gain", "gaintv"), Tod("TOD", "tod", "todtv"), Tabii("tabii", "tabii"), Paramount("Paramount+", "paramount", "paramountplus"),
    Hulu("Hulu", "hulu"), Discovery("discovery+", "discovery", "discoveryplus"), Mubi("MUBI", "mubi"), TvPlus("TV+", "turkcell", "tvplus"),
    Puhu("puhutv", "puhu", "puhutv"), Bein("beIN CONNECT", "bein", "beinconnect");

    companion object {
        /** "TR | NETFLIX DİZİLERİ" gibi bir kategori adındaki platformlar. */
        fun all(text: String): List<Platform> {
            val words = " " + text.searchKey.wordsKeeping().joinToString(" ") + " "
            return entries.filter { platform -> platform.names.any { " $it " in words } }
        }
    }
}
