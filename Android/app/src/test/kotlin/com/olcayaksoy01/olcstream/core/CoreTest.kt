package com.olcayaksoy01.olcstream.core

import java.io.File
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gerçek sunucu yerine `action` değerine göre hazır yanıt döner. */
private class FakeServer(private vararg val responses: Pair<String, String>) : Fetcher {
    override suspend fun <T> fetch(url: String, read: (InputStream) -> T): T {
        val action = Regex("action=([a-z_]+)").find(url)?.groupValues?.get(1) ?: "login"
        val body = responses.toMap()[action] ?: throw SourceException("404")
        return read(body.byteInputStream())
    }
}

private val account = Account("a", "Ev", "http://ornek.test:8080", "ali", "gizli")
private fun item(account: String, number: Int, name: String, category: String, kind: MediaKind = MediaKind.Live, genre: String? = null, added: Long = 0) =
    MediaItem("$account/$kind-$number", account, kind, name, category = category, remoteId = number, genre = genre, addedAt = added)

class AccountTest {
    @Test fun sunucuAdresiDuzeltilir() {
        for ((input, expected) in listOf(
            "ornek.test:8080" to "https://ornek.test:8080", " http://ornek.test:8080/ " to "http://ornek.test:8080",
            "HTTP://ornek.test/player_api.php?username=x&password=y" to "http://ornek.test", "https://ornek.test/panel/" to "https://ornek.test/panel",
            "http://ornek.test:80" to "http://ornek.test:80",
        )) assertEquals(expected, Account.normalizedServer(input))
        for (input in listOf("", "ftp://ornek.test", "http://", "iki kelime")) assertThrows(SourceException::class.java) { Account.normalizedServer(input) }
    }

    @Test fun ozelHarflerKodlanir() {
        val account = Account("1", "x", "http://ornek.test", "a@b", "p/ş&?+#1")
        assertEquals("http://ornek.test/live/a%40b/p%2F%C5%9F%26%3F%2B%231/7.ts", account.live(7, "ts"))
        assertEquals("http://ornek.test/player_api.php?username=a%40b&password=p%2F%C5%9F%26%3F%2B%231&action=x", account.api("x"))
        assertFalse("$account".contains("p/ş"))
    }

    @Test fun listeBaglantisiHesabaDoner() {
        val found = Account.fromPlaylistLink("1", "x", "http://ornek.test:8080/get.php?username=ali&password=p%26q&type=m3u_plus")!!
        assertEquals(listOf("http://ornek.test:8080", "ali", "p&q"), listOf(found.server, found.username, found.password))
        assertNull(Account.fromPlaylistLink("1", "x", "http://ornek.test/liste.m3u"))
    }
}

class TextTest {
    @Test fun aramaAnahtari() {
        for (text in listOf("İSTANBUL", "Istanbul", "ıstanbul")) assertEquals("istanbul", text.searchKey)
        assertEquals("cocuk", "ÇOCUK".searchKey)
    }

    @Test fun kanalAnahtari() {
        for (name in listOf("TR: TRT 1 FHD", "TRT1 HD", "TRT 1", "TRT 1 ᴴᴰ", "TRT 1 1080 p", "TR | TRT 1 50 FPS")) assertEquals(name, "trt1", name.channelKey)
        assertEquals("trt11", "TRT 11".channelKey)
        assertEquals("beIN Sports 1".channelKey, "TR: beIN Sport 1 Full HD".channelKey)
        assertEquals("Now TV".channelKey, "NOW HD".channelKey)
    }

    @Test fun filmAdi() {
        assertEquals(ProviderTitle("Dune", 2021), ProviderTitle.of("TR | Dune (2021) 4K"))
        assertEquals(ProviderTitle("Dune: Part Two", 2024), ProviderTitle.of("Dune: Part Two - 2024"))
        assertEquals(ProviderTitle("Molly", 1999), ProviderTitle.of("Molly | 1999 | TR-EN"))
        assertEquals(ProviderTitle("2012", null), ProviderTitle.of("2012"))
        assertEquals(ProviderTitle("CSI: Miami", null), ProviderTitle.of("CSI: Miami"))
    }

    @Test fun kategoriler() {
        assertEquals("Spor".categoryKey, "[TR] SPOR".categoryKey)
        assertEquals("tabii", "TR: TABII 4K".sharedCategoryKey)
        assertEquals("TABII 4K", "TR: TABII 4K ★".sharedCategoryName)
        assertTrue("XXX | Adults".isAdultCategory)
        assertFalse("TR | Aile".isAdultCategory)
        assertEquals(listOf(LiveGroup.Sport), LiveGroup.candidates("TR | SPOR KANALLARI"))
        assertEquals(listOf(LiveGroup.Movies), LiveGroup.candidates("Sinema: beIN"))
        assertEquals(listOf(LiveGroup.Abroad), LiveGroup.candidates("DE: Sport"))
        assertEquals(LiveGroup.National, LiveGroup.ofChannel("TR: TV8.5 HD"))
        assertNull(LiveGroup.ofChannel("Star Gurme"))
    }
}

class XtreamTest {
    @Test fun giris() = runBlocking {
        val good = Xtream(account, FakeServer("login" to """{"user_info":{"auth":"1","status":"Active","exp_date":"1900000000","max_connections":"2","active_cons":0}}"""))
        assertEquals(AccountStatus(1900000000, 2, 0), good.authenticate().copy(delay = null))
        for (body in listOf("""{"user_info":{"auth":0}}""", """{"user_info":{"auth":1,"status":"Expired"}}""", """{"x":1}""", "<html>", "")) {
            assertThrows(body, SourceException::class.java) { runBlocking { Xtream(account, FakeServer("login" to body)).authenticate() } }
        }
    }

    @Test fun karisikKayitlar() = runBlocking {
        val server = FakeServer(
            "get_live_categories" to """[{"category_id":1,"category_name":"Ulusal"},{"category_id":"2","category_name":"Spor"}]""",
            "get_live_streams" to """ [{"stream_id":"7","name":"TRT 1","stream_icon":"http://x/a.png","category_id":"1","added":"5"},
                {"name":"numarasız"},null,{"stream_id":8,"name":null,"stream_icon":"","category_id":null,"category_ids":[9,2]}]""",
            "get_vod_categories" to "[]", "get_vod_streams" to """{"1":{"stream_id":2,"name":"B"},"0":{"stream_id":1,"name":"A","container_extension":"mkv"}}""",
            "get_series_categories" to "false", "get_series" to "null",
        )
        val live = Xtream(account, server).catalog(MediaKind.Live)
        assertEquals(listOf("TRT 1" to "1", "Adsız yayın" to "2"), live.items.map { it.name to it.category })
        assertEquals(listOf("http://x/a.png", null), live.items.map { it.artwork })
        assertEquals(listOf("A", "B"), Xtream(account, server).catalog(MediaKind.Movie).items.map { it.name })
        assertEquals(0, Xtream(account, server).catalog(MediaKind.Series).items.size)
    }

    @Test fun bolumlerVeAkis() = runBlocking {
        val server = FakeServer(
            "get_series_info" to """{"info":{"plot":"Konu"},"episodes":{"2":[{"id":"21","episode_num":1}],"1":[{"id":11,"episode_num":"1","title":"Başlangıç","container_extension":"mkv","info":[]}]}}""",
            "get_vod_info" to """{"info":[]}""",
            "get_short_epg" to """{"epg_listings":[{"title":"SGFiZXJsZXI=","start_timestamp":"200","stop_timestamp":"300"},{"title":"Düz metin","start_timestamp":100,"stop_timestamp":200}]}""",
        )
        val details = Xtream(account, server).series(1)
        assertEquals("Konu", details.plot)
        assertEquals(listOf(1, 2), details.seasons.map { it.number })
        assertEquals(listOf("Başlangıç", "1. bölüm"), details.seasons.map { it.episodes[0].title })
        assertEquals(Details(), Xtream(account, server).movie(1))
        assertEquals(listOf("Düz metin", "Haberler"), Xtream(account, server).programmes(1).map { it.title })
    }
}

class JsonRecordsTest {
    private val fields = listOf("a", "b")
    private fun fast(text: String) = ArrayList<Map<String, Any>>().also { list -> JsonRecords(text.byteInputStream(), fields).read { list += HashMap(it) } }
    private fun slow(text: String) = lenientJson.parseToJsonElement(text).objects().map { record -> record.filter { it.key in fields && it.value !is kotlinx.serialization.json.JsonObject } }

    @Test fun hosgoruluOkuyucuylaAyni() {
        val text = """ [ {"a":"\u00dcmit \ud83d\ude00 \"x\" \/ \n","plot":{"b":[1,{"a":"}"}],"c":"\\"},"b":12}, null, 5, {}, {"b":[3,"4",[5]],"a":null}, {"a":"Şeker ğ😀","b":-1.5e3,"c":"]"} ] """
        fun shape(list: List<Map<String, Any>>) = list.map { record -> record.mapValues { it.value.toString().replace("\"12\"", "12").replace("\"-1.5e3\"", "-1.5e3").replace("\"3\"", "3").replace("\"5\"", "5") } }
        assertEquals(shape(slow(text)), shape(fast(text)))
        assertEquals(0, fast("[]").size)
        val long = List(5000) { """{"a":"${"ş".repeat(it % 90)}$it","z":"${"x".repeat(it % 70)}"}""" }.joinToString(",", "[", "]")
        assertEquals(slow(long), fast(long))
        for (bad in listOf("", "{}", "false", "[{\"a\":1", "[{\"a\" 1}]", "[{\"a\":1}{}]", "[{\"a\":,}]")) assertThrows(JsonRecords.Unexpected::class.java) { fast(bad) }
    }
}

class CatalogTest {
    @Test fun yeniler() {
        fun film(id: Int, name: String, at: Long) = MediaItem(id = "a/$id", account = "a", kind = MediaKind.Movie, name = name, artwork = null, category = "1", remoteId = id, extension = null, genre = null, addedAt = at, direct = null)
        val old = Catalog.merge(MediaKind.Movie, listOf("a" to RawCatalog(listOf(Category("1", "Filmler")), listOf(film(1, "Eski (2020)", 10), film(2, "Orta (2021)", 20)))))
        val new = old.withNewest(listOf(film(3, "Yeni (2026)", 30), film(4, "Orta (2021)", 25), film(1, "Eski (2020)", 10)))
        assertEquals(listOf("a/3", "a/2", "a/1"), new.newest.map { it.id })
        assertEquals(old.sections, new.sections)
        assertEquals(new, new.withNewest(emptyList()))
    }

    private val first = RawCatalog(
        listOf(Category("1", "TR | ULUSAL"), Category("2", "TR: Nostalji"), Category("3", "XXX Adult"), Category("4", "Sinema")),
        listOf(item("a", 1, "TRT 1 SD", "1"), item("a", 2, "Show TV HD", "1"), item("a", 3, "Tabii Özel", "2"), item("a", 4, "Gizli", "3"), item("a", 5, "Kemal Sunal", "4"), item("a", 1, "TRT 1 SD", "2")),
    )
    private val second = RawCatalog(
        listOf(Category("9", "Ulusal"), Category("8", "NOSTALJI KANALLARI HD"), Category("7", "Sinema")),
        listOf(item("b", 1, "TR: TRT 1 FHD", "9"), item("b", 2, "ATV", "9"), item("b", 3, "Tabii Spor 1", "8"), item("b", 4, "Kemal Sunal", "7"), item("b", 5, "Kategorisiz", "yok")),
    )

    @Test fun hesaplarBirlesir() {
        val catalog = Catalog.merge(MediaKind.Live, listOf("a" to first, "b" to second), hidesAdult = true)
        assertEquals(listOf("Ulusal", "Film ve Dizi", "Nostalji", "Kanallar"), catalog.liveSections.map { it.title })
        // SD olanın yerinde öteki hesaptaki görünür, kanal yine bir kez listelenir.
        assertEquals(listOf("TR: TRT 1 FHD", "Show TV HD", "ATV"), catalog.liveSections[0].items.map { it.name })
        assertEquals(listOf("TR: TRT 1 FHD", "TRT 1 SD"), catalog.variants(catalog.item("b/Live-1")!!).map { it.name })
        // Sağlayıcının kendi film kanalları hesaplar arasında birleşmez.
        assertEquals(2, catalog.liveSections[1].items.size)
        assertEquals(emptyList<MediaItem>(), catalog.search("gizli"))
        assertEquals(1, catalog.search("trt 1").size)
        assertEquals(1, Catalog.merge(MediaKind.Live, listOf("a" to first)).search("gizli").size)
    }

    @Test fun filmlerBirlesir() {
        val a = RawCatalog(listOf(Category("1", "Korku Filmleri")), listOf(item("a", 1, "Dune (2021)", "1", MediaKind.Movie, "Sci-Fi", 10), item("a", 2, "Dune (1984)", "1", MediaKind.Movie)))
        val b = RawCatalog(listOf(Category("5", "4K")), listOf(item("b", 1, "TR | Dune 2021 | 2021", "5", MediaKind.Movie), item("b", 2, "Dune [2020] 4K", "5", MediaKind.Movie, added = 20)))
        // Özetler dosyadan okununca da aynı sonuç çıkar.
        val notes = java.io.File.createTempFile("ozet", null)
        fun full() = Gathered.of(MediaKind.Movie, sequenceOf("a" to a, "b" to b)).full(notes).let { made -> made.sections.map { it.items } to made.series.map { it.title } }
        assertEquals(full(), full())
        assertEquals(Catalog.merge(MediaKind.Movie, listOf("a" to a, "b" to b)).sections.map { it.items }, full().first)
        val catalog = Catalog.merge(MediaKind.Movie, listOf("a" to a, "b" to b))
        assertEquals(listOf("a/Movie-1", "b/Movie-2"), catalog.variants(a.items[0]).map { it.id })
        assertEquals(1, catalog.variants(a.items[1]).size)
        assertEquals(listOf("Korku", "Bilim Kurgu"), catalog.genres.map { it.title })
        assertEquals(listOf("a/Movie-1"), catalog.newest.map { it.id })
    }

    @Test fun dosyayaYazilipOkunur() {
        val file = File.createTempFile("liste", null)
        CatalogFile.write(file, first)
        val back = CatalogFile.read(file, "a")!!
        assertEquals(first.items, back.items)
        assertEquals(first.categories, back.categories)
        file.writeBytes(file.readBytes().copyOf(40))
        assertNull(CatalogFile.read(file, "a"))
    }

    @Test fun buyukListe() {
        val items = List(60_000) { item("a", it, "TR | Film $it (20${it % 20 + 10})", "${it % 50}", MediaKind.Movie, "Aksiyon, Dram") }
        val raw = RawCatalog(List(50) { Category("$it", "Kategori $it") }, items)
        val start = System.nanoTime()
        assertEquals(60_000, Catalog.merge(MediaKind.Movie, listOf("a" to raw)).genres[0].items.size)
        println("60 bin film: ${(System.nanoTime() - start) / 1_000_000} ms")
    }
}

class M3uTest {
    @Test fun liste() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:-1 tvg-logo=\"http://x/a.png\" group-title=\"Ulusal, TR\",TRT 1\nhttp://x/1.ts\n#EXTINF:-1,Kanal, iki\n#EXTGRP:Spor\nhttp://x/2\n" +
            "#EXTINF:-1 group-title=\"Filmler\",Film\nhttp://x/movie/u/p/3.mkv?a=1\nrtmp://x/4\n#EXTINF:-1 group-title=\"Ulusal, TR\",TRT 1\nhttp://x/5"
        val lists = M3u.read("a", text.byteInputStream())
        assertEquals(listOf("TRT 1", "Kanal, iki", "TRT 1"), lists[MediaKind.Live]!!.items.map { it.name })
        assertEquals(listOf("Ulusal, TR", "Spor"), lists[MediaKind.Live]!!.categories.map { it.name })
        assertEquals(listOf("Film"), lists[MediaKind.Movie]!!.items.map { it.name })
        assertEquals(3, lists[MediaKind.Live]!!.items.map { it.id }.toSet().size)
        for (bad in listOf("", "<html>", "#EXTM3U\n#EXT-X-TARGETDURATION:6\nhttp://x/a.ts")) assertThrows(SourceException::class.java) { M3u.read("a", bad.byteInputStream()) }
    }
}

class PhoneBackupTest {
    /** Dosya, iPhone'daki düzenle (PBKDF2 600 bin, AES-GCM, "OLCY1") Python'da hazırlandı. */
    @Test fun iPhoneYedegi() {
        val data = javaClass.getResourceAsStream("/yedek.olc")!!.readBytes()
        val result = PhoneBackup.open(data, "şifre-123")
        assertEquals(1, result.skipped)
        assertEquals(listOf(Account("11", "Ev", "http://ornek.test:8080", "ali", "p&q"), Account("22", "Liste", playlist = "http://ornek.test/l.m3u")), result.accounts)
        assertThrows(SourceException::class.java) { PhoneBackup.open(data, "yanlış") }
        assertThrows(SourceException::class.java) { PhoneBackup.open("başka dosya".toByteArray(), "x") }
    }
}

class FilmSeriesTest {
    private fun films(vararg names: String, kind: MediaKind = MediaKind.Movie) = names.mapIndexed { index, name -> MediaItem("a/$index", "a", kind, name) }
    private fun names(list: List<MediaItem>) = FilmSeries.all(list).map { it.title to it.films.map(MediaItem::name) }

    @Test fun numaraliFilmlerSirayla() = assertEquals(
        listOf("Recep İvedik" to listOf("Recep İvedik", "Recep İvedik 2", "Recep İvedik 3")), names(films("Recep İvedik 3", "Recep İvedik", "Recep İvedik 2", "Ayla")))

    @Test fun ayniFilmBirKez() = assertEquals(
        listOf("Örümcek Adam" to listOf("Örümcek Adam (2002)", "Örümcek Adam 2: Doktor Ahtapot (2004)")),
        names(films("Orumcek Adam 2", "Örümcek Adam 2: Doktor Ahtapot (2004)", "Örümcek Adam (2002)")))

    @Test fun ayniEvreninDizileri() {
        assertEquals(listOf("CSI"), FilmSeries.all(films("CSI: Miami", "CSI: NY", kind = MediaKind.Series)).map { it.title })
        assertEquals(emptyList<FilmSeries>(), FilmSeries.all(films("Netflix: Ad", "Netflix: Başka", kind = MediaKind.Series)))
    }

    @Test fun numaralar() {
        assertEquals(SeriesName("Kill Bill", 2, true), SeriesName.of("Kill Bill Vol. 2"))
        assertEquals(SeriesName("Yaşam", 2, true), SeriesName.of("Yaşam 2. Bölüm"))
        assertEquals(SeriesName("Dune", 2, true), SeriesName.of("Dune: Bölüm İki"))
        assertEquals(SeriesName("Rocky", 4, true), SeriesName.of("Rocky IV"))
        assertEquals(SeriesName("Ayla", null, false), SeriesName.of("Ayla"))
    }
}

class PropertyListTest {
    @Test fun ayarlarOkunur() {
        val text = """<?xml version="1.0" encoding="UTF-8"?><!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict><key>kanalSiralari</key><dict><key>Spor</key><string>own</string></dict>
            <key>filmKanallariBasta</key><array><string>A/live-1</string></array><key>x</key><data>
            YWI=
            </data><key>acik</key><true/><key>n</key><integer>3</integer></dict></plist>"""
        val read = PropertyList.read(text.toByteArray())
        assertEquals(mapOf("Spor" to "own"), read["kanalSiralari"])
        assertEquals(listOf("A/live-1"), read["filmKanallariBasta"])
        assertEquals("ab", String(read["x"] as ByteArray))
        assertEquals(true, read["acik"])
        assertEquals(3L, read["n"])
        assertEquals("A/Live-1", PhoneBackup.localId("A/live-1"))
    }
}
