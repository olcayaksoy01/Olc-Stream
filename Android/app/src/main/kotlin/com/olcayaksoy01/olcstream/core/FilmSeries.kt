package com.olcayaksoy01.olcstream.core

import kotlin.math.abs

/**
 * Hesaplardaki aynı serinin filmleri ("Recep İvedik", "Recep İvedik 2") veya aynı evrenin dizileri ("CSI: Miami", "CSI: NY").
 * Seri adlardan anlaşılır. `films` izlenecek sıradadır.
 */
class FilmSeries(val id: String, val title: String, val films: List<MediaItem>) {
    companion object {
        /** Bu kadar çok filmi olan ortak ad bir seri değil, sağlayıcının koyduğu bir etikettir. */
        private const val LIMIT = 40

        /** En çok filmi olan başta. Kanallar sayılmaz. */
        fun all(items: List<MediaItem>): List<FilmSeries> {
            val groups = HashMap<String, MutableList<Film>>()
            for (item in items) {
                if (item.kind == MediaKind.Live) continue
                val film = Film(item, ProviderTitle.of(item.name))
                if (film.key.isNotEmpty()) groups.getOrPut(film.key) { ArrayList(2) } += film
            }
            return groups.mapNotNull { (key, members) ->
                if (members.size < 2 || members.none { it.isMarked }) return@mapNotNull null
                val kept = once(members)
                if (kept.size > LIMIT || kept.distinctBy { it.nameKey }.size < 2) return@mapNotNull null
                FilmSeries(key, title(members), ordered(kept).map { it.item })
            }.sortedWith(order)
        }

        val order: Comparator<FilmSeries> = compareByDescending<FilmSeries> { it.films.size }.thenBy { it.title.searchKey }

        /** Öğenin serisi. Seriye giremeyecek olanda boştur. */
        internal fun key(item: MediaItem, title: ProviderTitle): String = Film(item, title).key

        /** Hesaplar aynı filmi başka türlü yazar: "Orumcek Adam 2", "Örümcek Adam 2: Doktor Ahtapot (2004)". */
        private fun once(members: List<Film>): List<Film> {
            val kept = ArrayList<Film>()
            // Alt başlığı olmayan sona kalır, hangisinin aynısı olduğu ancak ötekiler bilinince anlaşılır.
            for (film in members.sortedBy { it.isBare }) {
                val same = kept.firstOrNull { it.isSame(film) }
                if (same == null) kept += film else if (same.year == null) same.year = film.year
            }
            return kept
        }

        /** Hesapların bir kısmı Türkçe harf kullanmaz. "Orumcek Adam" yerine "Örümcek Adam" seçilir. */
        private fun title(members: List<Film>): String = members.map { it.head }.minWith(
            compareBy<String>({ it == it.uppercase() }, { head -> -head.count { it.code > 127 } }, { it }))

        /** Yılların hepsi biliniyorsa yıl, yoksa addaki numara. */
        private fun ordered(films: List<Film>): List<Film> {
            fun part(film: Film) = film.part ?: if (film.nameKey == film.key) 1 else 99
            fun year(film: Film) = film.year ?: 0
            return if (films.all { it.year != null }) films.sortedWith(compareBy(::year, ::part, { it.nameKey }))
            else films.sortedWith(compareBy(::part, ::year, { it.nameKey }))
        }
    }

    private class Film(val item: MediaItem, title: ProviderTitle) {
        val nameKey: String
        var year: Int?
        val head: String
        val key: String
        val part: Int?
        /** Adında numara, alt başlık veya bilinen bir seri var. Tek başına aynı ad seri sayılmaz. */
        val isMarked: Boolean
        private val ownKey: String
        private val ownPart: Int?
        /** Adında seri ve numaradan başka bir şey yok. */
        val isBare: Boolean

        init {
            val found = SeriesName.of(title.name)
            nameKey = title.name.titleKey
            year = title.year
            part = found.part
            ownKey = found.head.titleKey
            ownPart = found.part ?: if (nameKey == ownKey) 1 else null
            isBare = nameKey == ownKey || nameKey == ownKey + (found.part ?: "")
            val family = SeriesName.family(nameKey, item.kind)
            if (family != null) {
                head = family
                key = family.titleKey
                isMarked = true
            } else {
                head = found.head
                // Tek harften seri olmaz. "Netflix: Ad" bir seri değil, platformdur.
                key = if (ownKey.length > 1 && (item.kind == MediaKind.Movie || Platform.all(found.head).isEmpty())) ownKey else ""
                isMarked = found.isMarked
            }
        }

        fun isSame(other: Film): Boolean {
            // Ülkelerin vizyon tarihleri bir yıl oynayabilir.
            val years = year to other.year
            if (years.first != null && years.second != null && abs(years.first!! - years.second!!) > 1) return false
            if (nameKey == other.nameKey) return true
            // "Açlık Oyunları 3: Bölüm 1" ile "Bölüm 2" ayrı filmdir, bu yüzden birinin alt başlıksız olması gerekir.
            // Dizilerde numara sıra bildirmez.
            if (item.kind != MediaKind.Movie || !(isBare || other.isBare) || ownPart == null) return false
            return ownPart == other.ownPart && ownKey == other.ownKey
        }
    }
}

/** Film adının serisi ve kaçıncı film olduğu. */
internal data class SeriesName(val head: String, val part: Int?, val isMarked: Boolean) {
    private class Show(val name: String, val starts: List<String>, val names: Set<String> = emptySet())

    companion object {
        private val romans = mapOf("ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10)
        private val words = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "bir" to 1, "iki" to 2, "uc" to 3, "dort" to 4, "birinci" to 1, "ikinci" to 2, "ucuncu" to 3)
        private val marks = setOf("part", "bolum", "chapter", "vol", "volume", "kisim", "episode")

        /** Filmlerinin adında numara bulunmayan seriler. */
        private val families = listOf(
            "Harry Potter", "Fantastik Canavarlar", "Star Wars", "Yıldız Savaşları", "Indiana Jones", "Karayip Korsanları",
            "Yüzüklerin Efendisi", "Açlık Oyunları", "Avengers", "Yenilmezler", "Jurassic Park", "Jurassic World", "Narnia Günlükleri",
            "Alacakaranlık Efsanesi", "Maymunlar Cehennemi", "Hızlı ve Öfkeli", "Görevimiz Tehlike", "Transformers", "John Wick", "Buz Devri",
        ).map { it to it.titleKey }

        /** Aynı evrenin adları birbirine benzemeyen dizileri. `starts` adın başı, `names` adın tamamıdır. */
        private val shows = listOf(
            Show("Star Trek", listOf("startrek", "uzayyolu")),
            Show("Star Wars", listOf("starwars", "yildizsavaslari", "themandalorian", "mandalorian", "obiwankenobi", "thebookofbobafett"),
                setOf("andor", "ahsoka", "theacolyte", "skeletoncrew")),
            Show("Marvel", listOf("marvel", "agentsofshield", "shehulk", "agathaallalong", "wandavision", "daredevil", "jessicajones", "msmarvel"),
                setOf("loki", "moonknight", "hawkeye", "lukecage", "ironfist", "thepunisher", "thedefenders", "secretinvasion", "ironheart")),
            Show("Arrow evreni", listOf("legendsoftomorrow", "dcslegendsoftomorrow"), setOf("arrow", "theflash", "supergirl", "batwoman")),
            Show("The Walking Dead", listOf("thewalkingdead", "fearthewalkingdead", "talesofthewalkingdead")),
            Show("Game of Thrones", listOf("gameofthrones", "tahtoyunlari", "houseofthedragon", "aknightofthesevenkingdoms")),
            Show("Breaking Bad", listOf("bettercallsaul"), setOf("breakingbad")),
            Show("Yellowstone", emptyList(), setOf("yellowstone", "1883", "1923")),
            Show("The Vampire Diaries", listOf("thevampirediaries", "vampirgunlukleri"), setOf("theoriginals", "legacies")),
            Show("Dexter", listOf("dexternewblood", "dexteroriginalsin", "dexterresurrection"), setOf("dexter")),
            Show("One Chicago", emptyList(), setOf("chicagofire", "chicagopd", "chicagomed", "chicagojustice")),
            Show("FBI", listOf("fbimostwanted", "fbiinternational"), setOf("fbi")),
            Show("CSI", listOf("csi")),
            Show("NCIS", listOf("ncis")),
            Show("Law & Order", listOf("laworder", "lawandorder")),
            Show("The Big Bang Theory", listOf("thebigbangtheory", "georgieandmandysfirstmarriage", "georgiemandysfirstmarriage"), setOf("youngsheldon")),
            Show("The Witcher", listOf("thewitcher")),
            Show("La Casa de Papel", listOf("lacasadepapel", "moneyheist"), setOf("berlin")),
            Show("Power", listOf("powerbook"), setOf("power")),
            Show("The Boys", emptyList(), setOf("theboys", "genv")),
            Show("Grey's Anatomy", listOf("greysanatomy"), setOf("privatepractice", "station19")),
            Show("Vikings", listOf("vikingsvalhalla"), setOf("vikings")),
            Show("How I Met Your Mother", listOf("howimetyourmother", "howimetyourfather")),
            Show("Doctor Who", listOf("doctorwho"), setOf("torchwood")),
            Show("Stargate", listOf("stargate")),
            Show("American Horror Story", listOf("americanhorrorstor")),
            Show("Kurtlar Vadisi", listOf("kurtlarvadisi")),
            Show("Diriliş ve Kuruluş", listOf("dirilisertugrul", "kurulusosman", "kurulusorhan")),
            Show("Büyük Selçuklu", listOf("uyanisbuyukselcuklu", "alparslanbuyukselcuklu")),
            Show("Naruto", listOf("naruto", "boruto")),
            Show("Dragon Ball", listOf("dragonball")),
            Show("Pokémon", listOf("pokemon")),
            Show("Ben 10", listOf("ben10")),
        )

        fun family(nameKey: String, kind: MediaKind): String? =
            if (kind == MediaKind.Movie) families.firstOrNull { nameKey.startsWith(it.second) }?.first
            else shows.firstOrNull { show -> nameKey in show.names || show.starts.any(nameKey::startsWith) }?.name

        fun of(name: String): SeriesName {
            val cut = listOf(":", " - ", " – ").map { name.indexOf(it) to it }.filter { it.first >= 0 }.minByOrNull { it.first }
            val head = if (cut == null) name else name.substring(0, cut.first)
            val tail = if (cut == null) "" else name.substring(cut.first + cut.second.length)
            val parts = head.split(' ').filter { it.isNotEmpty() }
            var kept = parts
            var number: Int? = null
            val last = if (parts.size > 1) number(parts.last(), parts[parts.size - 2]) else null
            val ordinal = if (parts.size > 2 && parts.last().titleKey in marks) number(parts[parts.size - 2], parts.last()) else null
            if (last != null) {
                // "John Wick 2", "Kill Bill Vol. 2"
                number = last
                kept = parts.dropLast(1)
                if (kept.size > 1 && kept.last().titleKey in marks) kept = kept.dropLast(1)
            } else if (ordinal != null) {
                // "Yaşam 2. Bölüm"
                number = ordinal
                kept = parts.dropLast(2)
            } else {
                // "Transformers 3 Ay'ın Karanlık Yüzü"
                val index = parts.indices.drop(1).firstOrNull { parts[it].toIntOrNull() in 2..15 }
                if (index != null) { number = parts[index].toInt(); kept = parts.take(index) }
            }
            if (number == null) {
                // "Dune: Bölüm İki"
                val rest = tail.split(' ').filter { it.isNotEmpty() }
                if (rest.size > 1 && rest[0].titleKey in marks) number = number(rest[1], rest[0])
            }
            return SeriesName(kept.joinToString(" ").trim(' ', '-', '–', ':', ',', '.'), number, number != null || tail.isNotBlank())
        }

        /** Yazıyla olan sayılar yalnızca "Part", "Bölüm" gibi bir sözün yanında sayıdır. */
        private fun number(word: String, previous: String): Int? {
            val key = word.titleKey
            key.toIntOrNull()?.let { return it.takeIf { it in 1..99 } }
            romans[key]?.let { if (word == word.uppercase()) return it }
            return if (previous.titleKey in marks) words[key] else null
        }
    }
}
