package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Xtream ve M3U dışındaki hesap türleri. */
enum class AccountType(val id: String, val title: String) {
    Stalker("stalker", tr("Stalker portalı")), Media("media", tr("Jellyfin veya Emby")), Plex("plex", "Plex"), Addon("addon", tr("Eklenti"));
    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id } }
}

/** Atlanabilecek bölüm, milisaniye olarak. */
data class SkipSpan(val title: String, val start: Long, val end: Long)

/** Yayın adresini ancak içerik açılırken veren sunucular. Öğenin sunucudaki kimliği `direct` alanında durur. */
interface MediaServer {
    val kinds: List<MediaKind> get() = listOf(MediaKind.Movie, MediaKind.Series)
    suspend fun check()
    suspend fun catalog(kind: MediaKind): RawCatalog
    suspend fun details(item: MediaItem): Details
    /** Sırayla denenecek adresler. Anahtar taşıyabilirler, hiçbir yere kaydedilmezler. */
    suspend fun streams(item: MediaItem, episode: Episode?): List<String>
    suspend fun programmes(item: MediaItem): List<Programme> = emptyList()
    suspend fun skips(item: MediaItem, episode: Episode?): List<SkipSpan> = emptyList()

    companion object {
        /** Adresler içerik açılırken sorulur, plana önce bunlar yazılır: "sunucu:0", "sunucu:1". */
        const val PENDING = "sunucu:"
        fun open(account: Account): MediaServer? = when (account.type) {
            AccountType.Stalker -> Stalker(account)
            AccountType.Media -> Jellyfin(account)
            AccountType.Plex -> Plex(account)
            AccountType.Addon -> Addon(account)
            null -> null
        }
    }
}

private fun minutes(value: Long?) = value?.let { tr("{1} dk", max(it, 1)) }
private fun List<String>.text(limit: Int = Int.MAX_VALUE) = take(limit).joinToString().ifEmpty { null }
private fun JsonElement?.texts(key: String? = null): List<String> = when (this) {
    is JsonArray -> mapNotNull { if (key == null) (it as? JsonPrimitive)?.contentOrNull else (it as? JsonObject)?.text(key) }
    else -> emptyList()
}
private fun Account.item(kind: MediaKind, id: String, name: String, artwork: String?, category: String, genre: String?, added: Long = 0, remoteId: Int = 0, direct: String? = id, rating: String? = null) =
    MediaItem("${this.id}/${kind.name}-$id", this.id, kind, name, artwork, category, remoteId, genre = genre, addedAt = added, direct = direct, rating = rating?.toDoubleOrNull()?.takeIf { it > 0 })

/** Jellyfin ile Emby aynı kökten gelir, kullanılan adresler ikisinde de aynıdır. Parola saklanmaz, alınan izin saklanır. */
class Jellyfin(private val account: Account, private val fetcher: Fetcher = Http) : MediaServer {
    private val user get() = account.username

    private suspend fun fetch(path: String) = fetcher.jsonObject(account.server + path, headers(account.extra, account.password))

    override suspend fun check() { fetch("/Users/$user/Views") }

    override suspend fun catalog(kind: MediaKind): RawCatalog {
        if (kind == MediaKind.Live) return RawCatalog(emptyList(), emptyList())
        // Türü yazmayan kitaplık karışıktır, iki bölümde de bakılır.
        val views = fetch("/Users/$user/Views")["Items"].objects().filter { it.text("CollectionType") in setOf(if (kind == MediaKind.Movie) "movies" else "tvshows", null, "mixed") }
        val items = ArrayList<MediaItem>()
        val filled = ArrayList<Category>()
        for (view in views) {
            val library = view.text("Id") ?: continue
            var start = 0
            while (true) {
                val page = fetch(address("/Items", "UserId" to user, "ParentId" to library, "Recursive" to true, "IncludeItemTypes" to if (kind == MediaKind.Movie) "Movie" else "Series",
                    "Fields" to "Genres,DateCreated", "SortBy" to "SortName", "StartIndex" to start, "Limit" to 500))
                val records = page["Items"].objects()
                records.mapNotNullTo(items) { record ->
                    val id = record.text("Id") ?: return@mapNotNullTo null
                    // Saniyenin kesri sunucuya göre değişir, yalnızca ilk 19 harf okunur.
                    account.item(kind, id, record.text("Name") ?: tr("Adsız içerik"), "${account.server}/Items/$id/Images/Primary?maxWidth=400", library, record["Genres"].texts().text(),
                        record.text("DateCreated")?.let { "${it.take(19)}Z".seconds() } ?: 0)
                }
                start += records.size
                if (records.isEmpty() || start >= (page.integer("TotalRecordCount") ?: 0)) break
            }
            if (start > 0) filled += Category(library, view.text("Name") ?: tr("Kitaplık"))
        }
        return RawCatalog(filled, items)
    }

    private suspend fun record(id: String) = fetch(address("/Items", "UserId" to user, "Ids" to id, "Fields" to "Overview,Genres,People,MediaSources"))["Items"].objects().firstOrNull()
        ?: throw SourceException(tr("Bu içerik sunucuda bulunamadı."))

    override suspend fun details(item: MediaItem): Details {
        val id = item.direct ?: return Details()
        val record = record(id)
        var number = 0
        val seasons = if (item.kind != MediaKind.Series) emptyList() else fetch(address("/Shows/$id/Episodes", "UserId" to user, "Fields" to "Overview"))["Items"].objects()
            .groupBy { it.integer("ParentIndexNumber")?.toInt() ?: 0 }.toSortedMap().map { (season, list) ->
                Season(season, list.map { Episode(++number, season, it.integer("IndexNumber")?.toInt() ?: 0, it.text("Name") ?: tr("Bölüm"), "", minutes(it.integer("RunTimeTicks")?.div(600_000_000)), it.text("Overview"), it.text("Id")) })
            }
        return Details(record.text("Overview"), record["Genres"].texts().text(), record.text("ProductionYear"), minutes(record.integer("RunTimeTicks")?.div(600_000_000)),
            record["People"].objects().filter { it.text("Type") == "Actor" }.mapNotNull { it.text("Name") }.text(12), record["People"].objects().firstOrNull { it.text("Type") == "Director" }?.text("Name"), seasons)
    }

    /** Önce dosyanın kendisi, sonra sunucunun dönüştürdüğü hâli. Oynatıcı başlık gönderemediği için anahtar adreste taşınır. */
    override suspend fun streams(item: MediaItem, episode: Episode?): List<String> {
        val id = (if (episode != null) episode.remote else item.direct) ?: return emptyList()
        val source = record(id)["MediaSources"].objects().firstOrNull()
        val shared = arrayOf<Pair<String, Any>>("MediaSourceId" to (source?.text("Id") ?: id), "DeviceId" to account.extra, "api_key" to account.password)
        // Sunucu bazen aynı kabın bütün adlarını yazar: "mov,mp4,m4a".
        val container = source?.text("Container")?.substringBefore(',') ?: "mp4"
        return listOf(
            address("${account.server}/Videos/$id/stream.$container", "static" to true, *shared),
            address("${account.server}/Videos/$id/master.m3u8", *shared, "PlaySessionId" to UUID.randomUUID(), "VideoCodec" to "h264", "AudioCodec" to "aac,ac3,eac3", "VideoBitrate" to 12_000_000,
                "AudioBitrate" to 384_000, "SegmentContainer" to "ts", "TranscodingMaxAudioChannels" to 6))
    }

    /** Jellyfin'in bildirdiği jenerik ve özetler. Emby'de bu adres yoktur, boş döner. */
    override suspend fun skips(item: MediaItem, episode: Episode?): List<SkipSpan> {
        val id = (if (episode != null) episode.remote else item.direct) ?: return emptyList()
        return quietly { fetch("/MediaSegments/$id") }?.get("Items").objects().mapNotNull {
            val title = when (it.text("Type")) { "Intro" -> tr("Jeneriği atla"); "Recap" -> tr("Özeti atla"); "Outro" -> tr("Bitişi atla"); else -> return@mapNotNull null }
            SkipSpan(title, (it.integer("StartTicks") ?: 0) / 10_000, (it.integer("EndTicks") ?: 0) / 10_000)
        }
    }

    companion object {
        private fun headers(device: String, token: String?): Map<String, String> {
            val facts = "MediaBrowser Client=\"Olc Stream\", Device=\"Android\", DeviceId=\"$device\", Version=\"1.0\"" + if (token != null) ", Token=\"$token\"" else ""
            return mapOf("Accept" to "application/json", "Authorization" to facts, "X-Emby-Authorization" to facts) + if (token != null) mapOf("X-Emby-Token" to token) else emptyMap()
        }

        /** Ev ağındaki sunucular çoğunlukla şifresizdir, yazılmamışsa http varsayılır. */
        suspend fun signIn(id: String, name: String, server: String, username: String, password: String, fetcher: Fetcher = Http): Account {
            val base = server.trim().trimEnd('/').let { if ("://" in it) it else "http://$it" }
            if (base.toHttpUrlOrNull() == null) throw SourceException(tr("Sunucu adresi geçersiz. Örnek: 192.168.1.10:8096"))
            val device = UUID.randomUUID().toString()
            val body = buildJsonObject { put("Username", username); put("Pw", password) }.toString()
            val answer = fetcher.jsonObject("$base/Users/AuthenticateByName", headers(device, null), body)
            return Account(id, name, base, answer.child("User")?.text("Id") ?: throw SourceException(tr("Bu adreste Jellyfin veya Emby bulunamadı.")),
                answer.text("AccessToken") ?: throw SourceException(tr("Sunucu izin vermedi.")), kind = AccountType.Media.id, extra = device)
        }
    }
}

/** Plex. Kullanıcı Plex'in kendi sayfasında giriş yapar, uygulama yalnızca alınan izni saklar. */
class Plex(private val account: Account, private val fetcher: Fetcher = Http) : MediaServer {
    private class Connection(val server: String, val token: String)
    private var connection: Connection? = null
    private val lock = Mutex()

    private suspend fun connect(): Connection = lock.withLock {
        connection ?: run {
            val resource = resources(account.password, account.extra, fetcher).firstOrNull { it.text("clientIdentifier") == account.username } ?: throw SourceException(tr("Plex sunucusu kapalı veya hesapta yok."))
            val token = resource.text("accessToken") ?: account.password
            // Yakındaki adres hızlıysa o kullanılır, Plex'in aracı sunucusu en son denenir.
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            val server = resource["connections"].objects().asFlow().flatMapMerge(8) { record ->
                flow {
                    if (record.text("relay") == "true") delay(3_000)
                    val uri = record.web("uri")
                    emit(uri?.takeIf { quietly { container(fetcher.jsonObject("$it/identity", headers(account.extra, token))).text("machineIdentifier") } == account.username })
                }
            }.filterNotNull().firstOrNull() ?: throw SourceException(tr("Plex sunucusuna ulaşılamadı. Sunucunun açık olduğunu kontrol et."))
            server.toHttpUrlOrNull()?.let { artworkTokens["${it.host}:${it.port}"] = token }
            Connection(server, token).also { connection = it }
        }
    }

    private suspend fun fetch(path: String, more: Map<String, String> = emptyMap()): JsonObject {
        val connection = connect()
        return try { container(fetcher.jsonObject(connection.server + path, headers(account.extra, connection.token) + more)) } catch (error: SourceException) { this.connection = null; throw error }
    }

    override suspend fun check() { connect() }

    override suspend fun catalog(kind: MediaKind): RawCatalog {
        if (kind == MediaKind.Live) return RawCatalog(emptyList(), emptyList())
        val server = connect().server
        val sections = fetch("/library/sections")["Directory"].objects().filter { it.text("type") == if (kind == MediaKind.Movie) "movie" else "show" }
        val items = ArrayList<MediaItem>()
        for (section in sections) {
            val key = section.text("key") ?: continue
            var start = 0
            while (true) {
                val page = fetch("/library/sections/$key/all", mapOf("X-Plex-Container-Start" to "$start", "X-Plex-Container-Size" to "500"))
                val records = page["Metadata"].objects()
                records.mapNotNullTo(items) { account.item(kind, it.text("ratingKey") ?: return@mapNotNullTo null, it.text("title") ?: tr("Adsız içerik"), it.text("thumb")?.let { thumb -> server + thumb }, key, it["Genre"].texts("tag").text(), it.integer("addedAt") ?: 0) }
                start += records.size
                if (records.isEmpty() || start >= (page.integer("totalSize") ?: 0)) break
            }
        }
        return RawCatalog(sections.map { Category(it.text("key").orEmpty(), it.text("title") ?: tr("Kitaplık")) }, items)
    }

    override suspend fun details(item: MediaItem): Details {
        val id = item.direct ?: return Details()
        val record = fetch("/library/metadata/$id")["Metadata"].objects().firstOrNull() ?: throw SourceException(tr("Bu içerik sunucuda bulunamadı."))
        val seasons = if (item.kind != MediaKind.Series) emptyList() else fetch("/library/metadata/$id/allLeaves")["Metadata"].objects().groupBy { it.integer("parentIndex")?.toInt() ?: 0 }.toSortedMap().map { (season, list) ->
            Season(season, list.mapNotNull { Episode(it.integer("ratingKey")?.toInt() ?: return@mapNotNull null, season, it.integer("index")?.toInt() ?: 0, it.text("title") ?: tr("Bölüm"), "", minutes(it.integer("duration")?.div(60_000)), it.text("summary"), it.text("ratingKey")) })
        }
        return Details(record.text("summary"), record["Genre"].texts("tag").text(), record.text("year"), minutes(record.integer("duration")?.div(60_000)), record["Role"].texts("tag").text(12), record["Director"].texts("tag").firstOrNull(), seasons)
    }

    /** Önce dosyanın kendisi, açılmazsa sunucunun dönüştürdüğü yayın. */
    override suspend fun streams(item: MediaItem, episode: Episode?): List<String> {
        val id = (if (episode != null) episode.remote else item.direct) ?: return emptyList()
        val connection = connect()
        val token = "X-Plex-Token" to connection.token
        val part = fetch("/library/metadata/$id")["Metadata"].objects().firstOrNull()?.get("Media").objects().firstOrNull()?.get("Part").objects().firstOrNull()?.text("key")
        val session = UUID.randomUUID().toString()
        val converted = arrayOf<Pair<String, Any>>("path" to "/library/metadata/$id", "mediaIndex" to 0, "partIndex" to 0, "protocol" to "hls", "fastSeek" to 1, "directPlay" to 0, "directStream" to 1, "directStreamAudio" to 1,
            "session" to session, "transcodeSessionId" to session, "X-Plex-Session-Identifier" to session, "X-Plex-Client-Profile-Name" to "Generic",
            "X-Plex-Client-Profile-Extra" to "add-transcode-target(type=videoProfile&context=streaming&protocol=hls&container=mpegts&videoCodec=h264&audioCodec=aac,ac3,eac3)", *device(account.extra).toList().toTypedArray())
        return listOfNotNull(part?.let { address(connection.server + it, token) }, address("${connection.server}/video/:/transcode/universal/start.m3u8", *converted, token))
    }

    override suspend fun skips(item: MediaItem, episode: Episode?): List<SkipSpan> {
        val id = (if (episode != null) episode.remote else item.direct) ?: return emptyList()
        return quietly { fetch("/library/metadata/$id?includeMarkers=1") }?.get("Metadata").objects().flatMap { it["Marker"].objects() }.mapNotNull {
            val title = when (it.text("type")) { "intro" -> tr("Jeneriği atla"); "credits" -> tr("Bitişi atla"); else -> return@mapNotNull null }
            SkipSpan(title, it.integer("startTimeOffset") ?: 0, it.integer("endTimeOffset") ?: 0)
        }
    }

    companion object {
        /** Afişler anahtar ister. Anahtar listeye yazılmaz, resim istenirken başlığa eklenir. */
        val artworkTokens = ConcurrentHashMap<String, String>()
        private fun device(id: String) = mapOf("X-Plex-Client-Identifier" to id, "X-Plex-Product" to "Olc Stream", "X-Plex-Platform" to "Android", "X-Plex-Device" to "Android")
        private fun headers(device: String, token: String?) = device(device) + ("Accept" to "application/json") + if (token != null) mapOf("X-Plex-Token" to token) else emptyMap()
        private fun container(root: JsonObject) = root.child("MediaContainer") ?: throw SourceException(tr("Plex'in yanıtı okunamadı."))

        private suspend fun resources(token: String, device: String, fetcher: Fetcher) =
            fetcher.json("https://clients.plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", headers(device, token)).objects().filter { "server" in it.text("provides").orEmpty().split(',') }

        class Pin(val device: String, val id: Long, val code: String) {
            val page get() = "https://app.plex.tv/auth#?" + address("", "clientID" to device, "code" to code, "context[device][product]" to "Olc Stream").drop(1)
        }

        suspend fun pin(fetcher: Fetcher = Http): Pin {
            val device = UUID.randomUUID().toString()
            val answer = fetcher.jsonObject("https://plex.tv/api/v2/pins?strong=true", headers(device, null), method = "POST")
            return Pin(device, answer.integer("id") ?: throw SourceException(tr("Plex yanıt vermedi.")), answer.text("code") ?: throw SourceException(tr("Plex yanıt vermedi.")))
        }

        /** Kullanıcı Plex sayfasında onayladıysa sunucuları, onaylamadıysa `null`. */
        suspend fun accounts(pin: Pin, newId: () -> String, fetcher: Fetcher = Http): List<Account>? {
            val token = fetcher.jsonObject("https://plex.tv/api/v2/pins/${pin.id}", headers(pin.device, null)).text("authToken") ?: return null
            return resources(token, pin.device, fetcher).mapNotNull { Account(newId(), it.text("name") ?: "Plex", "", it.text("clientIdentifier") ?: return@mapNotNull null, token, kind = AccountType.Plex.id, extra = pin.device) }
        }
    }
}

/**
 * Stalker (Ministra) portalı. Portal, MAC adresine geçici bir anahtar verir ve yayın adresini ancak içerik açılırken oluşturur.
 * İçinde sunucu adresi ve kullanıcı bilgisi bulunan komutlar listeye yazılmaz, yalnızca bellekte durur.
 */
class Stalker(private val account: Account, private val fetcher: Fetcher = Http) : MediaServer {
    override val kinds get() = MediaKind.entries
    private val base = account.server.removeSuffix("/c")
    private val endpoints = listOf("$base/portal.php", "$base/server/load.php").let { if (base.endsWith("/stalker_portal")) it.reversed() else it + "$base/stalker_portal/server/load.php" }
    private var session: Pair<String, String>? = null
    private val lock = Mutex()
    private val commands = ConcurrentHashMap<String, String>()
    private val records = ConcurrentHashMap<String, JsonObject>()

    /** Yanıt çözülemezse `null`. */
    private suspend fun send(endpoint: String, token: String, type: String, action: String, parameters: Array<out Pair<String, Any>>): JsonElement? {
        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3", "X-User-Agent" to "Model: MAG250; Link: WiFi", "Referer" to "$base/c/",
            "Cookie" to "mac=${account.username.encoded}; stb_lang=en; timezone=Europe%2FIstanbul") + if (token.isEmpty()) emptyMap() else mapOf("Authorization" to "Bearer $token")
        val text = fetcher.send(address(endpoint, "type" to type, "action" to action, *parameters, "JsHttpRequest" to "1-xml"), headers) { it.reader().readText() }
        return try { (lenientJson.parseToJsonElement(text) as? JsonObject)?.get("js") } catch (_: kotlinx.serialization.SerializationException) { null }
    }

    private suspend fun connect(): Pair<String, String> = lock.withLock {
        session ?: run {
            var failure: SourceException? = null
            for (endpoint in endpoints) try {
                val token = (send(endpoint, "", "stb", "handshake", arrayOf("token" to "")) as? JsonObject)?.text("token") ?: continue
                return@run (endpoint to token).also { session = it }
            } catch (error: SourceException) { failure = error }
            throw failure ?: SourceException(tr("Bu adreste Stalker portalı bulunamadı."))
        }
    }

    private suspend fun ask(type: String, action: String, vararg parameters: Pair<String, Any>): JsonElement {
        val current = connect()
        send(current.first, current.second, type, action, parameters)?.let { return it }
        // Anahtarın süresi dolduğunda portal JSON yerine düz yazı döndürür. Bir kez yenilenir.
        if (session == current) session = null
        val fresh = connect()
        return send(fresh.first, fresh.second, type, action, parameters) ?: throw SourceException(tr("Portal bu MAC adresini kabul etmedi."))
    }

    /** Liste ya doğrudan ya da `data` alanında gelir. */
    private fun JsonElement.list() = ((this as? JsonObject)?.get("data") ?: this).objects()
    private suspend fun categories(type: String) = ask(type, if (type == "itv") "get_genres" else "get_categories").list().filter { it.text("id") != "*" }
        .mapNotNull { Category(it.text("id") ?: return@mapNotNull null, it.text("title") ?: it.text("name") ?: tr("Adsız kategori")) }

    override suspend fun check() {
        (ask("stb", "get_profile", "hd" to 1, "auth_second_step" to 1) as? JsonObject)?.text("block_msg")?.let { throw SourceException(tr("Hesap etkin değil ({1}).", it)) }
        if (categories("itv").isEmpty()) throw SourceException(tr("Portal bu MAC adresini kabul etmedi."))
    }

    override suspend fun catalog(kind: MediaKind): RawCatalog = coroutineScope {
        if (kind == MediaKind.Live) return@coroutineScope RawCatalog(categories("itv"), ask("itv", "get_all_channels").list().mapNotNull { item(it, kind, null) })
        val type = if (kind == MediaKind.Movie) "vod" else "series"
        val categories = categories(type)
        val items = ArrayList<MediaItem>()
        for (batch in categories.chunked(4)) items += batch.map { category ->
            async {
                // Bazı portallar dizileri film listesinin içinde verir, bunlar film gibi açılamaz.
                newest(type, category.id).filter { kind == MediaKind.Series || it.text("is_series") != "1" }.mapNotNull { item(it, kind, category.id) }
            }
        }.awaitAll().flatten()
        RawCatalog(categories, items.distinctBy { it.id })
    }

    /** Portal filmleri on dörder verir. Her kategoriden en yeni beş sayfa okunur. */
    private suspend fun newest(type: String, category: String): List<JsonObject> {
        val found = ArrayList<JsonObject>()
        for (page in 1..5) {
            val answer = ask(type, "get_ordered_list", "category" to category, "sortby" to "added", "p" to page)
            val list = answer.list()
            found += list
            if (list.isEmpty() || found.size >= ((answer as? JsonObject)?.integer("total_items") ?: Long.MAX_VALUE)) break
        }
        return found
    }

    private fun item(record: JsonObject, kind: MediaKind, category: String?): MediaItem? {
        val id = record.text("id") ?: return null
        val image = record.text("logo") ?: record.text("screenshot_uri")
        val artwork = when {
            image == null -> null
            image.startsWith("http", true) -> image
            image.startsWith("/") -> account.server.toHttpUrlOrNull()?.resolve(image)?.toString()
            else -> "$base/misc/logos/320/${image.encoded}"
        }
        val command = record.text("cmd").orEmpty()
        // Gerçek yayın adresi taşıyan komut parola içerebilir. Yerine yalnızca öğenin kimliği yazılır.
        val isSecret = address(command)?.let { it.toHttpUrlOrNull()?.host != "localhost" } == true
        val key = "${kind.name}-$id"
        if (isSecret) commands[key] = command
        if (kind != MediaKind.Live) records[key] = record
        return account.item(kind, id, record.text("name") ?: tr("Adsız yayın"), artwork, category ?: record.text("tv_genre_id") ?: UNCATEGORIZED, record.text("genres_str"), remoteId = if (kind == MediaKind.Live) id.toIntOrNull() ?: 0 else 0,
            direct = if (kind == MediaKind.Series) id else if (isSecret) "#$key" else command)
    }

    override suspend fun details(item: MediaItem): Details {
        val seasons = if (item.kind != MediaKind.Series) emptyList() else ask("series", "get_ordered_list", "movie_id" to item.direct.orEmpty(), "season_id" to 0, "episode_id" to 0, "p" to 1).list().mapIndexedNotNull { index, record ->
            val command = record.text("cmd") ?: return@mapIndexedNotNull null
            val number = Regex("\\d+").find(record.text("name").orEmpty())?.value?.toIntOrNull() ?: (index + 1)
            val episodes = (record["series"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toIntOrNull() }.sorted().ifEmpty { return@mapIndexedNotNull null }
            Season(number, episodes.map { Episode(number * 10_000 + it, number, it, tr("{1}. bölüm", it), "", null, null, command) })
        }.sortedBy { it.number }
        val record = records[item.id.substringAfter('/')]
        return Details(record?.text("description"), record?.text("genres_str"), record?.text("year"), minutes(record?.integer("time")), record?.text("actors"), record?.text("director"), seasons)
    }

    override suspend fun programmes(item: MediaItem): List<Programme> = ask("itv", "get_short_epg", "ch_id" to item.remoteId, "size" to 4).list().mapNotNull {
        val start = it.integer("start_timestamp") ?: return@mapNotNull null
        Programme(it.text("name") ?: return@mapNotNull null, start, it.integer("stop_timestamp")?.takeIf { end -> end > start } ?: return@mapNotNull null)
    }.sortedBy { it.start }

    override suspend fun streams(item: MediaItem, episode: Episode?): List<String> {
        var command = (if (episode != null) episode.remote else item.direct) ?: return emptyList()
        if (command.startsWith("#")) {
            val key = command.drop(1)
            // Uygulama yeni açıldıysa komut, liste yeniden okununca gelir.
            if (!commands.containsKey(key)) catalog(item.kind)
            command = commands[key] ?: return emptyList()
        }
        val answer = ask(if (item.kind == MediaKind.Live) "itv" else "vod", "create_link", "cmd" to command, "series" to (episode?.number ?: 0), "forced_storage" to 0, "disable_ad" to 0) as? JsonObject
        val url = answer?.text("cmd")?.let(::address)?.takeIf { it.toHttpUrlOrNull()?.host != "localhost" }
        return listOf(url ?: throw SourceException(tr("Portal yayın adresi vermedi{1}.", answer?.text("error")?.let { " ($it)" } ?: "")))
    }

    companion object {
        /** Komut "ffmpeg http://…" biçimindedir, baştaki sözcük kutunun oynatıcısını seçer. */
        internal fun address(command: String) = command.split(' ').firstOrNull { "://" in it }

        fun account(id: String, name: String, portal: String, mac: String): Account {
            val server = Account.normalizedServer(portal).let { address -> listOf("/index.html", "/portal.php", "/server/load.php").fold(address) { text, page -> text.removeSuffix(page) } }.trimEnd('/')
            val digits = mac.uppercase(Locale.ROOT).filter { !it.isWhitespace() && it !in ":-." }
            if (digits.length != 12 || digits.any { it !in "0123456789ABCDEF" }) throw SourceException(tr("MAC adresi geçersiz. Örnek: 00:1A:79:12:34:56"))
            return Account(id, name, server, digits.chunked(2).joinToString(":"), kind = AccountType.Stalker.id)
        }
    }
}

/** Stremio eklenti protokolü: `manifest.json` ve ondan türeyen adresler. Eklenti cihaza kod yüklemez, yalnızca liste ve yayın adresi verir. */
class Addon(private val account: Account, private val fetcher: Fetcher = Http) : MediaServer {
    override val kinds get() = MediaKind.entries
    private class List1(val type: String, val id: String, val name: String?, val supportsPaging: Boolean, val required: List<String>, val defaultGenre: String?) {
        /** Eklentinin kendi bölümü: içinde hem film hem dizi olabilir. YouTube bölümlerinin videosunu açacak adres listede bulunmaz. */
        val isMixed get() = type !in setOf("movie", "series", "tv", "channel", "events") && "youtube" !in type.lowercase()
        val category get() = if (isMixed) "$type/$id" else id
        val title get() = if (isMixed && name != type) listOfNotNull(type, name).joinToString(": ") else name
    }
    private val base = account.server.removeSuffix("manifest.json")
    private var manifest: JsonObject? = null
    private val MediaKind.addonType get() = when (this) { MediaKind.Live -> "tv"; MediaKind.Movie -> "movie"; MediaKind.Series -> "series" }

    private suspend fun manifest(): JsonObject = manifest ?: fetcher.jsonObject(account.server).also {
        if (it.text("id") == null || it.text("name") == null) throw SourceException(tr("Bu adres bir eklenti değil."))
        if (it.child("behaviorHints")?.text("configurationRequired") == "true") throw SourceException(tr("Bu eklenti önce kendi sayfasında ayarlanmalı. Ayarlayınca verdiği adresi yapıştır."))
        manifest = it
    }

    private suspend fun lists(kind: MediaKind) = manifest()["catalogs"].objects().mapNotNull { record ->
        val extras = record["extra"].objects()
        val required = extras.filter { it.text("isRequired") == "true" }.mapNotNull { it.text("name") } + record["extraRequired"].texts()
        val genre = if ("genre" in required) extras.firstOrNull { it.text("name") == "genre" }?.get("options").texts().firstOrNull() else null
        List1(record.text("type") ?: return@mapNotNull null, record.text("id") ?: return@mapNotNull null, record.text("name"), "skip" in extras.mapNotNull { it.text("name") } + record["extraSupported"].texts(),
            required.filter { it != "genre" || genre == null }, genre)
    }.filter { it.required.isEmpty() && (it.type == kind.addonType || it.isMixed && kind != MediaKind.Live) }

    override suspend fun check() { if (MediaKind.entries.all { lists(it).isEmpty() }) throw SourceException(tr("Bu eklentide gösterilecek liste yok.")) }
    suspend fun name() = manifest().text("name") ?: tr("Eklenti")

    private suspend fun fetch(vararg path: String?) = fetcher.jsonObject(base + path.filterNotNull().joinToString("/") + ".json")

    /** Eklentinin her listesi bir kategori olur. Yanıt vermeyen liste diğerlerini engellemez. */
    override suspend fun catalog(kind: MediaKind): RawCatalog = coroutineScope {
        val lists = lists(kind)
        val loaded = lists.map { list -> async { quietly { items(list, kind) } } }.awaitAll()
        if (lists.isNotEmpty() && loaded.all { it == null }) throw SourceException(tr("Eklenti yanıt vermedi."))
        RawCatalog(lists.zip(loaded).filter { !it.second.isNullOrEmpty() }.map { Category(it.first.category, it.first.title ?: account.name) }, loaded.filterNotNull().flatten())
    }

    private suspend fun items(list: List1, kind: MediaKind): List<MediaItem> {
        val items = ArrayList<MediaItem>()
        val known = HashSet<String>()
        // Bazı eklentilerin listesi sonsuza kadar sürer, en fazla beş sayfa okunur.
        for (page in 0 until 5) {
            val extra = listOfNotNull(list.defaultGenre?.let { "genre=${it.encoded}" }, if (page == 0) null else "skip=${known.size}").joinToString("&").ifEmpty { null }
            val metas = try { fetch("catalog", list.type.encoded, list.id.encoded, extra)["metas"].objects() } catch (error: SourceException) { if (page == 0) throw error else break }
            val fresh = metas.filter { meta -> meta.text("id")?.let(known::add) == true }
            fresh.filter { !list.isMixed || it.text("type") == kind.addonType }.mapTo(items) { meta ->
                val id = meta.text("id")!!
                // Aynı film eklentinin birden fazla listesinde bulunabilir.
                account.item(kind, "${list.category}/$id", meta.text("name") ?: tr("Adsız içerik"), meta.web("poster"), list.category, meta["genres"].texts().ifEmpty { meta["genre"].texts() }.text(), direct = id, rating = meta.text("imdbRating"))
            }
            if (fresh.isEmpty() || !list.supportsPaging) break
        }
        return items
    }

    override suspend fun details(item: MediaItem): Details {
        val meta = fetch("meta", item.kind.addonType, item.direct.orEmpty().encoded).child("meta") ?: return Details()
        // Özel bölümler (0. sezon) en sonda durur.
        val seasons = meta["videos"].objects().withIndex().groupBy { it.value.integer("season")?.toInt() ?: 1 }.toSortedMap(compareBy { if (it == 0) Int.MAX_VALUE else it }).map { (season, videos) ->
            Season(season, videos.mapIndexedNotNull { position, (index, video) ->
                val number = (video.integer("episode") ?: video.integer("number"))?.toInt() ?: (position + 1)
                Episode(index, season, number, video.text("title") ?: video.text("name") ?: tr("{1}. bölüm", number), "", video.text("runtime"), video.text("overview"), video.text("id") ?: return@mapIndexedNotNull null)
            }.sortedBy { it.number })
        }
        return Details(meta.text("description"), meta["genres"].texts().ifEmpty { meta["genre"].texts() }.text(), meta.text("releaseInfo"), meta.text("runtime"), meta["cast"].texts().text(), meta["director"].texts().text(), if (item.kind == MediaKind.Series) seasons else emptyList())
    }

    override suspend fun streams(item: MediaItem, episode: Episode?): List<String> {
        if (manifest()["resources"].let { list -> "stream" !in list.texts() + list.texts("name") }) throw SourceException(tr("Bu eklenti yalnızca liste veriyor, içerik hesaplarında bulunamadı."))
        val streams = fetch("stream", item.kind.addonType, ((if (episode != null) episode.remote else item.direct) ?: return emptyList()).encoded)["streams"].objects()
        return streams.filter { it.child("behaviorHints")?.child("proxyHeaders")?.child("request").isNullOrEmpty() }.mapNotNull { it.web("url") }.ifEmpty {
            throw SourceException(if (streams.any { "infoHash" in it }) tr("Bu eklenti yalnızca torrent veriyor, uygulama torrent açmaz.") else if (streams.isEmpty()) tr("Eklentide bu içeriğin yayını yok.") else tr("Bu yayın yalnızca kendi sayfasında izlenebilir."))
        }
    }

    companion object {
        /** `stremio://` adreslerini ve sonunda `manifest.json` olmayan adresleri de kabul eder. */
        suspend fun account(id: String, name: String, address: String): Account {
            val text = address.trim().let { if (it.startsWith("stremio://", true)) "https://" + it.drop(10) else if ("://" in it) it else "https://$it" }.substringBefore('?').substringBefore('#').trimEnd('/')
            if (text.toHttpUrlOrNull() == null) throw SourceException(tr("Eklenti adresi geçersiz."))
            val account = Account(id, name, if (text.endsWith("/manifest.json")) text else "$text/manifest.json", kind = AccountType.Addon.id)
            return if (name.isEmpty()) account.copy(name = Addon(account).name()) else account
        }
    }
}
