package com.olcayaksoy01.olcstream.core

import java.text.Collator
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromStream
import org.w3c.dom.Element
import org.xml.sax.SAXException

/** Sahibinin YouTube'da herkese açık yayınladığı video. `channel`: canlı yayının adresi değişirse kanalın o anki yayını buradan bulunur. */
@Serializable
data class WebVideo(val id: String, val name: String, val channel: String? = null) {
    val page get() = "https://www.youtube.com/watch?v=$id"
    val picture get() = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}

@Serializable
data class WebVideoList(val title: String, val videos: List<WebVideo>, val isLive: Boolean = false)

/** Hak sahibinin kendi resmî YouTube kanalında ücretsiz yayınladığı tam film. */
@Serializable
data class FreeFilm(val id: String, val title: String, val minutes: Int, val genres: List<String>, val owner: String) {
    val video get() = WebVideo(id, title)
}

@Serializable
data class OfficialChannel(val name: String, val channel: String, val owner: String? = null, val lists: List<WebVideoList> = emptyList())

/** Yayıncının kendi alan adından, şifresiz ve anahtarsız verdiği yayın ya da resmî sayfası. */
data class OpenChannel(val name: String, val address: String)

data class TrafficCamera(val id: String, val name: String, val place: String, val stream: String?, val picture: String? = null)

/** Hesap istemeyen, sahiplerinin açık verdiği yayınlar. Listeler iPhone sürümündekilerle aynıdır. */
class FreeContent(films: String, live: String, official: String) {
    val films: List<FreeFilm> = lenientJson.decodeFromString(films)
    private val live: List<WebVideoList> = lenientJson.decodeFromString<List<WebVideoList>>(live).map { it.copy(isLive = true) }
    val official: List<OfficialChannel> = lenientJson.decodeFromString(official)

    val genres: List<Pair<String, List<FreeFilm>>> = listOf(
        "Korku", "Gerilim", "Komedi", "Dram", "Romantik", "Aile", "Aksiyon", "Yeşilçam", "Yabancı (Türkçe dublaj)", "TV filmleri", "İngilizce filmler", "Diğer",
    ).map { genre -> genre to this.films.filter { genre in it.genres } }.filter { it.second.isNotEmpty() }

    /** Her türden bir film, her gün başkası. */
    fun featured(day: Long = System.currentTimeMillis() / 86_400_000): List<FreeFilm> {
        val shown = HashSet<String>()
        return genres.mapNotNull { (_, list) -> list.filter { it.id !in shown }.ifEmpty { null }?.let { it[(day % it.size).toInt()] }?.also { shown += it.id } }
    }

    fun films(channel: OfficialChannel): WebVideoList? =
        films.filter { it.owner == channel.owner }.map { it.video }.ifEmpty { null }?.let { WebVideoList("Filmler", it) }

    val broadcasts = this.live.filter { !it.title.startsWith("Kameralar") }
    private val cameras = this.live.filter { it.title.startsWith("Kameralar") }

    /** Adı "İl: Yer" olan kameralar il il: belediyenin kendi yayınları ve YouTube yayınları. */
    val provinces: List<Province> = run {
        val videos = cameras.firstOrNull { it.title == "Kameralar: Türkiye" }?.videos.orEmpty().groupBy { it.name.substringBefore(':') }
        val direct = turkishViews.groupBy { it.place }
        (videos.keys + direct.keys).sortedWith(turkishOrder).map { name ->
            Province(name, direct[name].orEmpty(), videos[name].orEmpty().map { it.copy(name = it.name.removePrefix("$name: ")) })
        }
    }

    /** Yurt dışı, YouTube'dan. "Diğer ülkeler" listesi ülkelerine ayrılır. */
    val abroad: List<WebVideoList> = cameras.filter { it.title != "Kameralar: Türkiye" }.flatMap { list ->
        if (list.title != "Kameralar: diğer ülkeler") listOf(list.copy(title = list.title.removePrefix("Kameralar: ").replaceFirstChar { it.uppercase(turkishLocale) }))
        // "Avusturya turu" Avusturya'nın altında durur, "Dünya turu" kendi başına.
        else list.videos.groupBy { video -> video.name.substringBefore(':').let { if (it.endsWith(" turu") && it != "Dünya turu") it.dropLast(5) else it } }
            .toSortedMap(turkishOrder).map { (country, videos) -> WebVideoList(country, videos, true) }
    }

    class Province(val name: String, val direct: List<TrafficCamera>, val videos: List<WebVideo>) { val count get() = direct.size + videos.size }

    companion object {
        private val turkishLocale = Locale.forLanguageTag("tr")
        private val turkishOrder: Comparator<String> = Collator.getInstance(turkishLocale).let { collator -> Comparator { a, b -> collator.compare(a, b) } }

        val turkey = listOf(
            OpenChannel("TRT Haber", "https://tv-trthaber.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Spor", "https://tv-trtspor1.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Belgesel", "https://tv-trtbelgesel.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Müzik", "https://tv-trtmuzik.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Çocuk", "https://tv-trtcocuk.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Diyanet Çocuk", "https://tv-trtdiyanetcocuk.medya.trt.com.tr/master_720.m3u8"),
            OpenChannel("TRT Genç", "https://tv-trtgenc.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Türk", "https://tv-trtturk.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Avaz", "https://tv-trtavaz.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TRT Kurdî", "https://tv-trtkurdi.medya.trt.com.tr/master.m3u8"),
            OpenChannel("TBMM TV", "https://meclistv-live.ercdn.net/meclistv/meclistv.m3u8"),
            OpenChannel("TGRT Haber", "https://canli.tgrthaber.com/tgrt.m3u8"),
            OpenChannel("Ekotürk", "https://cdn.ekoturk.net/hls/master.m3u8"),
            OpenChannel("İlke TV", "https://stream.ilketv.com.tr/hls/ilkecanli.m3u8"),
            OpenChannel("Yol TV", "https://live.yoltv.com/hls/stream.m3u8"),
            OpenChannel("4U TV", "https://hls.4utv.live/hls/stream.m3u8"),
            OpenChannel("Edessa TV · Şanlıurfa", "https://canli.edessatv.com/hls/stream.m3u8"),
            OpenChannel("Sercem TV", "https://canli.sercemtv.com.tr/hls/0/stream.m3u8"),
            OpenChannel("TV 42 · Konya", "https://canliyayin.tv42.com.tr/memfs/0c8c4bc7-550a-4239-8e3d-6f4d768391bb.m3u8"),
            OpenChannel("Zarok TV", "https://zindikurmanci.zaroktv.com.tr/hls/stream.m3u8"),
        )
        val world = listOf(
            OpenChannel("Al Jazeera English", "https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8"),
            OpenChannel("Al Jazeera Arapça", "https://live-hls-apps-aja-fa.getaj.net/AJA/01.m3u8"),
            OpenChannel("ABC News Live · ABD", "https://abcnews-livestreams.akamaized.net/out/v1/42a9b78d0a1f4b6599bbdfb1ae512bc4/abcn-live-01-cmaf-manifest/abcn-live-01-index.m3u8"),
            OpenChannel("ABC News · Avustralya", "https://abc-news-dmd-streams-1.akamaized.net/out/v1/701126012d044971b3fa89406a440133/index.m3u8"),
            OpenChannel("Arirang · Güney Kore", "https://amdlive-ch01-ctnd-com.akamaized.net/arirang_1ch/smil:arirang_1ch.smil/playlist.m3u8"),
            OpenChannel("Bloomberg TV Europe", "https://bloomberg.com/media-manifest/streams/eu.m3u8"),
            OpenChannel("CGTN · Çin", "https://english-livetx.cgtn.com/hls/yypdyyctzb_hd.m3u8"),
            OpenChannel("DW English · Almanya", "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8"),
            OpenChannel("tagesschau24 · Almanya", "https://tagesschau.akamaized.net/hls/live/2020115/tagesschau/tagesschau_1/master.m3u8"),
            OpenChannel("France 24 English", "https://live.france24.com/hls/live/2037218-b/F24_EN_HI_HLS/master_5000.m3u8"),
            OpenChannel("France 24 Français", "https://live.france24.com/hls/live/2037179-b/F24_FR_HI_HLS/master_5000.m3u8"),
            OpenChannel("NHK World · Japonya", "https://media-tyo.hls.nhkworld.jp/hls/w/live/master.m3u8"),
            OpenChannel("Sky News Arabia", "https://live-stream.skynewsarabia.com/c-horizontal-channel/horizontal-stream/index.m3u8"),
        )
        /** Resmî canlı yayını yalnızca kendi sayfasında izlenebilenler. Sayfa olduğu gibi açılır. */
        val onlyOnSite = listOf(
            OpenChannel("TRT 1", "https://www.tabii.com/tr/watch/live/trt1"),
            OpenChannel("TV8", "https://www.tv8.com.tr/canli-yayin"),
            OpenChannel("Kanal 7", "https://www.kanal7.com/canli-izle"),
            OpenChannel("Beyaz TV", "https://m.beyaztv.com.tr/canli-yayin/"),
            OpenChannel("360", "https://www.tv360.com.tr/canli-yayin"),
            OpenChannel("TRT 2", "https://www.tabii.com/tr/watch/live/trt2"),
            OpenChannel("TRT Spor", "https://www.tabii.com/tr/watch/live/trtspor"),
            OpenChannel("TRT Belgesel", "https://www.tabii.com/tr/watch/live/trtbelgesel"),
            OpenChannel("Halk TV", "https://halktv.com.tr/canli-yayin"),
            OpenChannel("Kral Pop", "https://www.kralmuzik.com.tr/tv/kral-pop-tv"),
            OpenChannel("puhutv", "https://puhutv.com/"),
            OpenChannel("tabii", "https://www.tabii.com/tr"),
        )
        /** Kullanıcının üye olduğu platformlar. Giriş platformun kendi sitesinde yapılır. */
        val services = listOf(
            OpenChannel("Netflix", "https://www.netflix.com/browse"),
            OpenChannel("Prime Video", "https://www.primevideo.com/"),
            OpenChannel("Disney+", "https://www.disneyplus.com/browse/home"),
            OpenChannel("HBO Max", "https://play.hbomax.com/"),
            OpenChannel("tabii", "https://www.tabii.com/tr"),
            OpenChannel("Exxen", "https://www.exxen.com/tr"),
            OpenChannel("GAİN", "https://www.gain.tv/"),
            OpenChannel("TOD", "https://www.todtv.com.tr/"),
            OpenChannel("MUBI", "https://mubi.com/tr/tr"),
            OpenChannel("Apple TV", "https://tv.apple.com/tr"),
            OpenChannel("TV+", "https://tvplus.com.tr/"),
            OpenChannel("D-Smart GO", "https://www.dsmartgo.com.tr/"),
            OpenChannel("Tivibu", "https://www.tivibu.com.tr/"),
            OpenChannel("S Sport Plus", "https://www.ssportplus.com/"),
            OpenChannel("Crunchyroll", "https://www.crunchyroll.com/tr"),
        )
        /** Belediyelerin kendi sitesinde yayınladığı uzak manzaralar. Yüz veya plaka seçilebilen kameralar alınmaz. */
        val turkishViews = listOf(
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/kale.stream/playlist.m3u8", "Kale", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/kale.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/malik-ejder.stream/playlist.m3u8", "Malik Ejder Türbesi", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/malik-ejder.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/belediye.stream/playlist.m3u8", "Şehir merkezi", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/belediye.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/pekeller.stream/playlist.m3u8", "Dulkadiroğlu", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/pekeller.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/terasdogu.stream/playlist.m3u8", "Teras", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/terasdogu.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/yedikuyular.stream/playlist.m3u8", "Yedikuyular Kayak Merkezi", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/yedikuyular.stream/playlist.m3u8"),
            TrafficCamera("https://camstream.kahramanmaras.bel.tr/live/yedikuyularzirve.stream/playlist.m3u8", "Yedikuyular Kayak Merkezi, zirve", "Kahramanmaraş", "https://camstream.kahramanmaras.bel.tr/live/yedikuyularzirve.stream/playlist.m3u8"),
            TrafficCamera("https://kamera.kastamonu.bel.tr/hls/toklu.m3u8", "Şehir manzarası", "Kastamonu", "https://kamera.kastamonu.bel.tr/hls/toklu.m3u8"),
            TrafficCamera("https://broadcast.orbel.com.tr/memfs/59d4b594-5ee3-491f-ba48-3a6576f4a836.m3u8", "Boztepe Seyir Terası", "Ordu", "https://broadcast.orbel.com.tr/memfs/59d4b594-5ee3-491f-ba48-3a6576f4a836.m3u8"),
        )
    }
}

/** Kameralarını anahtarsız açık veriyle yayınlayan yol idareleri. */
enum class CameraRegion(val title: String, private val address: String) {
    Delaware("ABD: Delaware", "https://tmc.deldot.gov/json/videocamera.json"),
    LosAngeles("ABD: Los Angeles", california(7)), OrangeCounty("ABD: Anaheim ve Orange", california(12)), SanDiego("ABD: San Diego", california(11)),
    Sacramento("ABD: Sacramento", california(3)), SanFrancisco("ABD: San Francisco", california(4)), Riverside("ABD: Riverside ve San Bernardino", california(8)),
    CentralCoast("ABD: Monterey ve Santa Barbara", california(5)), Fresno("ABD: Fresno ve Bakersfield", california(6)), Stockton("ABD: Stockton ve Modesto", california(10)),
    NewZealand("Yeni Zelanda", "https://trafficnz.info/service/traffic/rest/4/cameras/all?_type=json"),
    Iceland("İzlanda", "https://gagnaveita.vegagerdin.is/api/vefmyndavelar2014_1"),
    Iowa("ABD: Iowa", "https://services.arcgis.com/8lRhdTsQyJpO52F1/arcgis/rest/services/Traffic_Cameras_View/FeatureServer/0/query?where=1%3D1&outFields=ImageName,ImageURL,VideoURL,REGION&returnGeometry=false&f=json&resultRecordCount=2000"),
    London("İngiltere: Londra", "https://api.tfl.gov.uk/Place/Type/JamCam"),
    HongKong("Hong Kong", "https://static.data.gov.hk/td/traffic-snapshot-images/code/Traffic_Camera_Locations_En.xml");

    /** Çalışan kameralar, önce yere sonra ada göre. */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun cameras(fetcher: Fetcher = Http): List<TrafficCamera> = try {
        val found = if (this == HongKong) fetcher.fetch(address) { hongKong(it.reader().readText()) }
        else fetcher.fetch(address) { stream -> read(lenientJson.decodeFromStream<JsonElement>(stream)) }
        found.distinctBy { it.id }.sortedWith(compareBy({ it.place.searchKey }, { it.name.searchKey }, { it.id }))
    } catch (_: SerializationException) { throw SourceException(tr("Kamera listesi okunamadı.")) }

    internal fun read(root: JsonElement): List<TrafficCamera> = when (this) {
        Delaware -> root.at("videoCameras").objects().mapNotNull { record ->
            val stream = (record["urls"] as? JsonObject)?.web("m3u8s") ?: return@mapNotNull null
            if (record.text("enabled") != "true" || record.text("status") != "Active") null
            else TrafficCamera(stream, record.text("title").orEmpty(), record.text("county").orEmpty(), stream)
        }
        Iowa -> root.at("features").objects().mapNotNull { (it["attributes"] as? JsonObject)?.let { record ->
            record.secure("VideoURL")?.let { stream -> TrafficCamera(stream, record.text("ImageName").orEmpty(), record.text("REGION").orEmpty(), stream, record.web("ImageURL")) }
        } }
        London -> root.objects().mapNotNull { record ->
            val values = record["additionalProperties"].objects().associate { it.text("key") to it.text("value") }
            if (values["available"] != "true") null
            else TrafficCamera(record.text("id") ?: return@mapNotNull null, record.text("commonName").orEmpty(), "", values["videoUrl"] ?: return@mapNotNull null, values["imageUrl"])
        }
        Iceland -> root.objects().mapNotNull { record ->
            val picture = record.secure("Slod") ?: return@mapNotNull null
            val place = record.text("Myndavel").orEmpty()
            TrafficCamera(picture, record.text("Skyring") ?: place, place, null, picture)
        }
        NewZealand -> root.at("response").at("camera").objects().mapNotNull { record ->
            if (record.text("offline") == "true" || record.text("underMaintenance") == "true") return@mapNotNull null
            val picture = "https://trafficnz.info" + (record.text("imageUrl") ?: return@mapNotNull null)
            TrafficCamera(picture, listOfNotNull(record.text("name"), record.text("direction")).joinToString(", "), (record["region"] as? JsonObject)?.text("name").orEmpty(), null, picture)
        }
        HongKong -> emptyList()
        else -> root.at("data").objects().mapNotNull { entry ->
            val record = entry["cctv"] as? JsonObject ?: return@mapNotNull null
            val place = record["location"] as? JsonObject ?: return@mapNotNull null
            val images = record["imageData"] as? JsonObject ?: return@mapNotNull null
            val stream = images.secure("streamingVideoURL") ?: return@mapNotNull null
            if (record.text("inService") != "true") return@mapNotNull null
            val raw = place.text("locationName").orEmpty()
            // "I-110 : (196) Avenue 26 Off Ramp" → "I-110: Avenue 26 Off Ramp"
            val name = raw.replace(bracketed, "").replace(" : ", ": ").trim()
            TrafficCamera(stream, name.ifEmpty { raw }, place.text("nearbyPlace").orEmpty(), stream, (images["static"] as? JsonObject)?.web("currentImageURL"))
        }
    }

    private fun JsonElement?.at(key: String): JsonElement? = (this as? JsonObject)?.get(key)
    private fun JsonObject.secure(key: String) = web(key)?.takeIf { it.startsWith("https://") }
}

private fun california(district: Int) = "https://cwwp2.dot.ca.gov/data/d$district/cctv/cctvStatusD${district.toString().padStart(2, '0')}.json"

private val bracketed = Regex("""\([^)]*\)\s*""")
private val tail = Regex("""\s*\[[^\]]*]$""")

private fun hongKong(text: String) = text.split("<image>").drop(1).mapNotNull { record ->
    fun value(tag: String) = record.substringAfter("<$tag>", "").substringBefore("</$tag>").replace("&amp;", "&").ifEmpty { null }
    val picture = value("url") ?: return@mapNotNull null
    TrafficCamera(picture, value("description").orEmpty().replace(tail, ""), value("district").orEmpty(), null, picture)
}

/** Yayının şu an gerçekten görüntü verip vermediği. Listelerde "çalışıyor" yazan birçok kamera kapalıdır. */
suspend fun TrafficCamera.isOnAir(fetcher: Fetcher = Http): Boolean {
    val playlist = stream?.takeIf { it.substringBefore('?').endsWith(".m3u8") } ?: return true
    return withTimeoutOrNull(10_000) { hasSegments(playlist, fetcher, 0) } ?: false
}

private suspend fun hasSegments(playlist: String, fetcher: Fetcher, depth: Int): Boolean {
    if (depth > 2) return false
    val text = try { fetcher.fetch(playlist) { it.reader().readText() } } catch (_: SourceException) { return false }
    val entry = text.lines().lastOrNull { it.isNotBlank() && !it.startsWith("#") }
    if (!text.startsWith("#EXTM3U") || entry == null) return false
    // Ana liste, görüntü parçalarını gösteren alt listeye yönlendirir.
    return "#EXT-X-STREAM-INF" !in text || hasSegments(java.net.URI(playlist).resolve(entry.trim()).toString(), fetcher, depth + 1)
}

/** Yapımcıların resmî YouTube kanallarına sonradan eklenen filmler. Akış süre vermediği için tam filmler başlıktan ayırt edilir. */
class FilmFeed(private val fetcher: Fetcher = Http) {
    @Serializable
    data class Film(val id: String, val title: String, val published: String)

    /** Bir kanala ulaşılamazsa diğerleri yine gelir. */
    suspend fun newest(): List<Film> = coroutineScope {
        producers.map { channel ->
            async {
                try { videos(channel).filter { isFullFilm(it.title) }.map { it.copy(title = name(it.title)) } } catch (_: SourceException) { emptyList() }
            }
        }.awaitAll().flatten()
    }

    suspend fun videos(channel: String): List<Film> =
        fetcher.fetch("https://www.youtube.com/feeds/videos.xml?playlist_id=UULF${channel.drop(2)}") { read(it.readBytes()) }

    companion object {
        /** Kimlik oynatıcının sayfasına yazıldığı için yalnızca beklenen harfler kabul edilir. */
        val videoId = Regex("[A-Za-z0-9_-]{11}")

        internal fun read(data: ByteArray): List<Film> = try {
            val entries = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(data.inputStream()).getElementsByTagName("entry")
            (0 until entries.length).mapNotNull { index ->
                val entry = entries.item(index) as Element
                fun text(tag: String) = entry.getElementsByTagName(tag).item(0)?.textContent.orEmpty()
                Film(text("yt:videoId"), text("title"), text("published")).takeIf { videoId.matches(it.id) }
            }
        } catch (_: SAXException) { emptyList() }

        private val signs = listOf("film", "tek parca", "[4k]", "restorasyonlu", "full hd", "turkce dublaj")
        private val clips = listOf(
            "fragman", "bolum", "sahne", "sinema", "replik", "ozel", "kamera arkasi", "maraton", "anlari", "anlatiyor",
            "serisi", "film muzi", "sarki", "klip", "official", "erotik", "ciplak", "+18")
        internal fun isFullFilm(title: String) = title.searchKey.let { key -> signs.any { it in key } && clips.none { it in key } }

        private val separators = listOf(
            " | ", " I ", " (Full", " [4K", " (Restorasyonlu", " (19", " (20", " / ", " Türk Filmi", " - HD ", " Adlı Yerli", " : Türk", " ( Korku")

        /** "Siccin 9 I Full Film 4K I Türk Korku Filmi" → "Siccin 9" */
        internal fun name(title: String): String {
            // Küçük "i" ile ayrılmış sözcükler adın parçasıdır.
            val end = separators.map { title.indexOf(it, ignoreCase = it != " I ") }.filter { it >= 0 }.minOrNull() ?: title.length
            return title.take(end).trim(' ', '-', '–').ifEmpty { title }
        }

        private val producers = listOf(
            "UC2jiEsQcSHmgcEsWpNuRTMA", // Muhteşem Film
            "UCEz0vUNtEPYyxhM-xKhQ4EQ", // TAFF Pictures
            "UC1gCkRvxw-9QRkp0jBw0cog", // HM Productions
            "UCcpY8WNM1xHPb8t2rjjZmwg", // Avşar Film
            "UCUX_iQoFXw2nYzIuuYdeWhg", // Erler Film
            "UCz1UfNp9VFp9R1HEFn5PY5A", // Kurtlar Vadisi
            "UCfIf5PT-O5D6OjWMxGhF0kQ", // Fanatik Klasik Film
            "UCAJcU9SesgVqsJ8M0l7zYrA", // Fanatik Film - Yerli
            "UCq2sXHHjY9AYkxN93SWtzMQ", // Burç Film Arşivi
            "UCYaAScGUBCzuiVeroAK6gSA", // Boyut Film
            "UCXg94u0KA8tZKsB4pZif1Bw", // Sugarworkz
            "UCUALYmnkEmx8vlxIbpr2gmw", // Arzu Film
            "UChpw5ERAQlYT7-BV2F9iqTQ", // Murat Film
            "UCq48uEfBaDkNkPJj-RpdMSg", // CiNENET Türkiye
            "UCHumSHRFQ8skiHTY75sxytQ", // Gülşah Film
            "UCN2-7MQHxM-l0mgi00xsr1Q", // Özen Film
            "UCLcWLdQpT7b_ckwkr6K7KPQ", // MRT Film
            "UC569ivuu873r3P6POVH82jQ", // Enis Özkan Film
            "UCDpnylF7rZxbdKfJSRB28Ag", // REDMAX TV
            "UCtx8IL0v-JRafUCYqPxOVfw", // Formuna Film
            "UCZcrFBRznrUBGhfZdZ04-Gw", // FilmMedya
            "UCJZPVhecrE2L4uwPXnmvb1g", // Boyoz Akademi
            "UC8FMaFeuV2fxOlDur2eqBUQ", // W8 Yapım
            "UCNGlHFdWl2Vr9Lulq9WCXbw", // Cinemoon Film
            "UCgmAA24tjoS-tWifahGa1ew", // Union Sinema
            "UCzdkMmuz8KDrDLtmD7W571A", // Network Film
            "UCiaKjJZY8JXNyUKNavXtrLA", // Weco Film
            "UCPevkZnu1wCLM2y5Kzm10EQ", // Film Şimdi
        )
    }
}
