package com.olcayaksoy01.olcstream.core

/** Canlı kanalların sade ana kategorileri. Hesabın kendi kategorileri bunların altında kalır. */
enum class LiveGroup(val turkish: String) {
    National("Ulusal"), Sport("Spor"), News("Haber"), Movies("Film ve Dizi"), Documentary("Belgesel"), Kids("Çocuk"), Music("Müzik"),
    Religion("Dini"), Local("Yerel"), Radio("Radyo"), Abroad("Yurt Dışı");

    /** [turkish] iPhone yedeğindeki addır, ekranda bu görünür. */
    val title get() = tr(turkish)

    companion object {
        private val sportStems = listOf("spor", "futbol", "football", "soccer", "formula", "f1", "motogp")
        private val stems = listOf(
            National to listOf("ulusal", "national"),
            Sport to sportStems + listOf("bein"),
            News to listOf("haber", "news"),
            Movies to listOf("film", "sinema", "dizi", "movie", "cine", "sine", "seriler", "series", "serial", "yesilcam", "boxoffice", "vod"),
            Documentary to listOf("belgesel", "documentar"),
            Kids to listOf("cocuk", "kids", "cizgi"),
            Music to listOf("muzik", "music"),
            Religion to listOf("dini", "islam", "religio"),
            Local to listOf("yerel", "bolgesel"),
        )
        private val adultStems = listOf("xxx", "adult", "yetiskin", "erotik", "porn")
        private val countryCodes = setOf(
            "de", "ger", "uk", "gb", "us", "usa", "fr", "nl", "be", "ch", "es", "pt", "ru", "ar", "az", "bg", "ro",
            "pl", "gr", "se", "dk", "ir", "ca", "br", "exyu",
        )
        private val countryStems = listOf(
            "yurtdisi", "almanya", "german", "deutsch", "arap", "arab", "avrupa", "europe", "azerbaycan", "azerbaijan",
            "fransa", "france", "french", "hollanda", "netherland", "ingiltere", "english", "ispanya", "spain", "italya",
            "italy", "rusya", "russia", "yunan", "greece", "bulgar", "iran", "balkan",
        )

        /** Bilinen kanallar. Harf ve rakam ayrı yazılır: "TV8.5", "tv 8 5" olur. */
        private val channels: Map<String, LiveGroup> = listOf(
            National to listOf(
            "trt 1", "atv", "a tv", "kanal d", "show", "show tv", "star", "star tv", "now", "now tv", "fox", "fox tv", "tv 8", "tv 8 5",
            "tv 8 int", "kanal 7", "beyaz tv", "teve 2", "tv 360", "360", "360 tv", "a 2", "a 2 tv", "trt 2", "trt turk", "trt avaz",
            "trt kurdi", "trt 4 k", "euro d", "eurostar", "euro star", "atv avrupa", "show turk", "tv 4", "flash tv", "dmax", "tlc",
            "kanal 7 avrupa",
            ),
            Sport to listOf(
            "nba tv", "fb tv", "gs tv", "bjk tv", "ts tv", "tjk tv", "tay tv", "bein max", "fenerbahce tv", "galatasaray tv",
            ),
            News to listOf(
            "ntv", "tv 100", "halk tv", "tele 1", "sozcu", "sozcu tv", "a para", "ekoturk", "krt", "krt tv", "ulke tv", "24 tv", "tv 24",
            "tvnet", "tv net", "benguturk", "bengu turk", "tv 5", "al jazeera", "trt world", "ekol tv", "cnbc e",
            ),
            Documentary to listOf("nat geo", "da vinci", "love nature", "bbc earth", "yaban tv", "iz tv", "animal planet"),
            Kids to listOf("trt diyanet cocuk", "duck tv", "disney junior", "disney channel", "disney jr", "nick jr"),
            Music to listOf("kral tv", "kral pop", "power tv", "number one", "number 1", "nr 1", "dream turk", "dream tv", "tatlises tv"),
            Movies to listOf("box office", "epic drama", "fx"),
            Religion to listOf("semerkand", "semerkand tv", "diyanet tv", "trt diyanet", "lalegul tv", "rehber tv", "dost tv", "kudus tv", "kabe tv", "mekke tv", "medine tv", "hilal tv", "meltem tv", "vav tv"),
        ).flatMap { (group, names) -> names.map { it to group } }.reversed().toMap()

        private val channelStems = listOf(
            Kids to listOf("cocuk", "cizgi", "kids", "cartoon", "minika", "nickelodeon", "nicktoon", "boomerang", "baby", "pepee", "moonbug", "jimjam", "zarok"),
            Documentary to listOf("belgesel", "documentar", "discovery", "geographic", "history", "viasat", "docubox"),
            Movies to listOf("sinema", "film", "movie", "cine", "yesilcam", "dizi", "series", "netflix", "hbo", "axn"),
            Sport to listOf("spor", "eurosport", "ssport", "futbol", "football", "soccer", "ufc", "wwe", "formula", "f1", "motogp"),
            News to listOf("haber", "news", "cnn", "bloomberg"),
            Music to listOf("muzik", "music", "powerturk", "mtv", "mezzo", "vh1", "kralpop", "akustik", "konser"),
        )

        /** Filmleri kesintisiz yayınlanan oyuncular ile yapımlar. Kanala adları verilir ("Kemal Sunal HD"). */
        private val actors = setOf(
            "adile nasit", "ahmet kural", "ata demirer", "ayhan isik", "aydemir akbas", "bulut aras", "cem yilmaz", "cuneyt arkin",
            "demet akbag", "ediz hun", "engin gunaydin", "fatma girik", "fikret hakan", "filiz akin", "haluk bilginer",
            "hababam sinifi", "halit akcatepe", "hulya kocyigit", "ilyas salman", "kadir inanir", "kartal tibet", "kemal sunal",
            "levent kirca", "metin akpinar", "munir ozkul", "murat cemcir", "necati sasmaz", "nejat uygur",
            "ozcan deniz", "recep ivedik", "sadri alisik", "sahan gokbakar", "sener sen", "sevket altug", "tarik akan", "turkan soray",
            "eyyvah eyvah", "eyvah eyvah", "kurtlar vadisi", "arka sokaklar", "avrupa yakasi", "dugun dernek", "organize isler", "vizontele",
            "kolpacino", "cakallarla dans", "deli yurek", "cennet mahallesi", "akasya duragi", "yaprak dokumu", "cocuklar duymasin", "leyla ile",
            "vahi oz", "yilmaz erdogan", "yilmaz guney", "zeki alasya", "zeki metin", "malkocoglu", "kara murat", "turist omer", "battal gazi",
            "adam sandler", "al pacino", "angelina jolie", "antonio banderas", "arnold schwarzenegger", "ben affleck", "ben stiller", "brad pitt",
            "bruce lee", "bruce willis", "bud spencer", "cameron diaz", "charlie chaplin", "christian bale", "chuck norris", "clint eastwood",
            "daniel craig", "denzel washington", "dolph lundgren", "donnie yen", "dwayne johnson", "eddie murphy", "gerard butler",
            "harrison ford", "hugh jackman", "jackie chan", "james bond", "jason momoa", "jason statham", "jean claude", "jennifer aniston",
            "jennifer lopez", "jet li", "jim carrey", "john travolta", "john wayne", "johnny depp", "julia roberts", "keanu reeves",
            "kevin costner", "kevin hart", "leonardo dicaprio", "liam neeson", "louis de funes", "mark wahlberg", "matt damon", "matthew mcconaughey",
            "mel gibson", "michael caine", "morgan freeman", "mr bean", "nicolas cage", "owen wilson", "robert de", "robert downey", "robin williams",
            "russell crowe", "ryan gosling", "ryan reynolds", "samuel l", "sandra bullock", "scarlett johansson", "sean connery", "steven seagal",
            "sylvester stallone", "terence hill", "tom cruise", "tom hanks", "tom hardy", "van damme", "vin diesel", "will smith",
            "aamir khan", "salman khan", "shah rukh", "shahrukh khan",
        )
        private val noise = setOf("tr", "hd", "fhd", "uhd", "sd", "hevc", "h", "265", "raw", "vip", "yedek", "full", "hq", "lq", "1080", "720", "p")
        private val broadcasters = listOf(
            "tv", "trt", "bein", "digiturk", "dsmart", "smart", "tivibu", "blutv", "exxen", "gain", "tabii", "salon", "paramount", "warner", "amc",
            "sundance", "sony", "tnt", "syfy", "universal", "starz", "showtime", "tcm", "sky", "fox", "disney", "star", "comedy", "epic", "box",
        )

        /** Sonunda "TV" yazsa da yazmasa da aynı olan kanallar: "Now" ile "Now TV". */
        internal val namesWithOptionalTV: Set<String> = channels.keys
            .filter { it.endsWith(" tv") && channels[it.removeSuffix(" tv")] == channels[it] }.map { it.replace(" ", "") }.toSet()

        private val platforms = setOf("netflix", "prime", "amazon", "disney", "hbo", "blutv", "exxen", "gain", "tod", "tabii", "paramount", "hulu", "mubi")
        private val maskedBein = Regex("\\bb[e*][i*]n\\b")
        private val maskedSport = Regex("\\bs[p*][o*]r")
        private val allDay = Regex("(^|\\D)(7\\s?[/-]\\s?24|24\\s?[/-]\\s?7)(\\D|$)")

        /** Bazı hesaplar kanal adının harflerini yıldızla gizler: "B**n Sp*rts". */
        private fun words(name: String): List<String> {
            var key = name.plainLetters.searchKey
            if ('*' in key) key = key.replace(maskedBein, "bein").replace(maskedSport, "spor")
            return key.wordsKeeping()
        }

        private fun has(words: List<String>, stems: List<String>) = words.any { word -> stems.any(word::startsWith) }

        /** Önüne ülke veya paket adı bitişik yazılmış olabilir: "TRSinema", "PlusFilm". */
        private fun namesFilms(word: String) = "sinema" in word || "film" in word || "yesilcam" in word

        private fun isAllDay(name: String) = '7' in name && "24" in name && allDay.containsMatchIn(name)

        /** Kategori adının uyduğu gruplar, adda geçiş sırasıyla. Bilinmiyorsa boştur. */
        fun candidates(category: String): List<LiveGroup> {
            val words = words(category.replace("yurt dışı", "yurtdisi", ignoreCase = true).replace("yurt disi", "yurtdisi", ignoreCase = true))
            if (has(words, adultStems)) return emptyList()
            if (has(words, listOf("radyo", "radio"))) return listOf(Radio)
            // "DE: Spor" bir spor kategorisi olsa da Türkiye'deki kanallarla karışmaz.
            if (words.size > 1 && words[0] in countryCodes) return listOf(Abroad)
            if (has(words, countryStems)) return listOf(Abroad)
            val found = LinkedHashSet<LiveGroup>()
            for (word in words) for ((group, stems) in stems) {
                if (stems.any(word::startsWith) || (group == Movies && namesFilms(word))) found += group
            }
            // "beIN" tek başına spordur, "Sinema: beIN" ise film kanallarıdır.
            if (found.size > 1 && !has(words, sportStems)) found -= Sport
            if (found.isEmpty() && (Genre.all(category).isNotEmpty() || words.any(platforms::contains) || has(words, listOf("oyuncu", "actor")) || isAllDay(category))) found += Movies
            return found.toList()
        }

        /** Adından türü anlaşılan kanal. Emin olunamazsa boştur. */
        fun ofChannel(name: String): LiveGroup? {
            val words = words(name)
            if (has(words, adultStems)) return null
            val mark = name.indexOfFirst { it in ":|]" }
            if (mark >= 0 && name.substring(0, mark).searchKey.filter(Char::isLetter) in countryCodes) return Abroad
            if (has(words, listOf("radyo", "radio"))) return Radio
            channelStems.firstOrNull { has(words, it.second) }?.let { return it.first }
            var parts = words.flatMap(::parts)
            while (parts.isNotEmpty() && (parts[0] in noise || (parts[0] == "4" && parts.getOrNull(1) == "k"))) parts = parts.drop(if (parts[0] == "4") 2 else 1)
            while (parts.isNotEmpty() && (parts.last() in noise || (parts.last() == "k" && parts.size > 4 && parts[parts.size - 2] == "4"))) {
                parts = parts.dropLast(if (parts.last() == "k") 2 else 1)
            }
            // Ulusal kanalın adı bütünüyle uymalı ("Star" ama "Star Gurme" değil), ötekilerin adı uzayabilir ("NBA TV 2").
            channels[parts.joinToString(" ")]?.let { return it }
            for (length in minOf(3, parts.size - 1) downTo 2) {
                channels[parts.take(length).joinToString(" ")]?.takeIf { it != National }?.let { return it }
            }
            if (parts.any(actors::contains) || parts.zipWithNext().any { (a, b) -> "$a $b" in actors }) return Movies
            if (isAllDay(name)) return Movies
            if (parts.size == 2 && parts[0] == "bein" && parts[1].toIntOrNull() != null) return Sport
            return null
        }

        /** Sağlayıcının kendi hazırladığı film kanalı: "Kemal Sunal", "7/24 Komedi". Aynı adla her hesapta başka film oynar, birleştirilmez. */
        fun isMadeByProvider(name: String): Boolean {
            val words = words(name)
            val parts = words.flatMap(::parts)
            return isAllDay(name) || parts.any(actors::contains) || parts.zipWithNext().any { (a, b) -> "$a $b" in actors }
                || (ofChannel(name) == null && !has(words, broadcasters))
        }

        /** "tv8" → "tv", "8". */
        private fun parts(word: String): List<String> {
            val parts = ArrayList<String>()
            var start = 0
            for (index in 1..word.length) if (index == word.length || word[index].isDigit() != word[index - 1].isDigit()) {
                parts += word.substring(start, index)
                start = index
            }
            return parts
        }
    }
}
