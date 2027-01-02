package com.olcayaksoy01.olcstream.core

import java.io.InputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.decodeToSequence

// Xtream sunucuları aynı alanı kimi zaman sayı, kimi zaman metin olarak gönderir ve boş listeleri
// `null`, `{}` veya `false` ile anlatır. Buradaki yardımcılar bunları hoş görür.

internal val lenientJson = Json { isLenient = true; ignoreUnknownKeys = true }

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }
internal fun JsonObject.integer(key: String): Long? = text(key)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
internal fun JsonObject.web(key: String): String? = text(key)?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }

/** Liste, numaralı sözlük olarak da gelebilir. */
internal fun JsonElement?.objects(): List<JsonObject> = when (this) {
    is JsonArray -> filterIsInstance<JsonObject>()
    is JsonObject -> entries.mapNotNull { (key, value) -> key.toIntOrNull()?.let { number -> (value as? JsonObject)?.let { number to it } } }.sortedBy { it.first }.map { it.second }
    else -> emptyList()
}

data class AccountStatus(val expiresAt: Long?, val maxConnections: Int?, val activeConnections: Int?, /** Sunucunun yanıt süresi, milisaniye. */ val delay: Long? = null) {
    /** "0 / 1": şu an izleyen ve izin verilen cihaz sayısı. */
    val devices get() = maxConnections?.let { "${activeConnections ?: 0} / $it" }
}

class Xtream(private val account: Account, private val fetcher: Fetcher = Http) {
    /** Hesabın geçerli ve etkin olduğunu doğrular. */
    suspend fun authenticate(): AccountStatus {
        val start = System.nanoTime()
        val root = fetch(account.api()) as? JsonObject
        val delay = (System.nanoTime() - start) / 1_000_000
        if (root == null || "user_info" !in root) throw SourceException(tr("Bu adreste Xtream sunucusu bulunamadı."))
        val user = root["user_info"] as? JsonObject
        if (user == null || user.integer("auth") != 1L) throw SourceException(tr("Kullanıcı adı veya parola yanlış."))
        val status = user.text("status")
        if (status != null && status.lowercase() !in setOf("active", "trial")) throw SourceException(tr("Hesap etkin değil ({1}).", status))
        return AccountStatus(user.integer("exp_date"), user.integer("max_connections")?.toInt(), user.integer("active_cons")?.toInt(), delay)
    }

    suspend fun catalog(kind: MediaKind): RawCatalog {
        val (categoryAction, itemAction) = when (kind) {
            MediaKind.Live -> "get_live_categories" to "get_live_streams"
            MediaKind.Movie -> "get_vod_categories" to "get_vod_streams"
            MediaKind.Series -> "get_series_categories" to "get_series"
        }
        val categories = fetch(account.api(categoryAction)).objects().mapNotNull { record ->
            record.text("category_id")?.let { Category(it, record.text("category_name") ?: tr("Adsız kategori")) }
        }
        val known = categories.mapTo(HashSet()) { it.id }
        fun items(read: ((JsonObject) -> Unit) -> Unit) = Packer(account.id).apply { read { record -> item(record, kind, known)?.let(::add) } }.packed()
        val address = account.api(itemAction)
        val items = try { fetcher.fetch(address) { stream -> items(JsonRecords(stream, FIELDS)::read) } }
        catch (_: JsonRecords.Unexpected) { fetcher.fetch(address) { stream -> items { records(stream, it) } } }
        return RawCatalog(categories, items)
    }

    private companion object { val FIELDS = listOf("stream_id", "series_id", "category_id", "category_ids", "name", "stream_icon", "cover", "container_extension", "genre", "added", "last_modified", "rating") }

    /** Alışılmadık yazılmış listeler. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun records(stream: InputStream, use: (JsonObject) -> Unit) {
        val input = stream.buffered(1 shl 16)
        input.mark(64)
        var first = input.read()
        while (first >= 0 && (first.toChar().isWhitespace() || first == 0xEF || first == 0xBB || first == 0xBF)) { input.mark(64); first = input.read() }
        input.reset()
        try {
            if (first == '['.code) {
                for ((index, element) in lenientJson.decodeToSequence<JsonElement>(input, DecodeSequenceMode.ARRAY_WRAPPED).withIndex()) {
                    (element as? JsonObject)?.let(use)
                    Pace.rest(index)
                }
            } else lenientJson.decodeFromStream<JsonElement>(input).objects().forEach(use)
        } catch (_: SerializationException) {
            throw SourceException(tr("Sunucunun yanıtı anlaşılamadı."))
        }
    }

    private fun item(record: JsonObject, kind: MediaKind, categories: Set<String>): MediaItem? {
        val id = (record.integer("stream_id") ?: record.integer("series_id"))?.toInt() ?: return null
        val own = record.text("category_id")
        // Bazı sunucular yayının kategorisini yalnızca `category_ids` içinde bildirir.
        val category = own?.takeIf { it in categories }
            ?: (record["category_ids"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(categories::contains) }
        return MediaItem(
            id = "${account.id}/${kind.name}-$id",
            account = account.id,
            kind = kind,
            name = record.text("name") ?: tr("Adsız yayın"),
            artwork = record.web("stream_icon") ?: record.web("cover"),
            category = category ?: UNCATEGORIZED,
            remoteId = id,
            extension = record.text("container_extension"),
            genre = record.text("genre"),
            addedAt = record.integer("added") ?: record.integer("last_modified") ?: 0,
            rating = record.text("rating")?.toDoubleOrNull()?.takeIf { it > 0 },
        )
    }

    suspend fun movie(id: Int): Details = details(fetch(account.api("get_vod_info", "vod_id" to "$id")))

    suspend fun series(id: Int): Details = details(fetch(account.api("get_series_info", "series_id" to "$id")))

    private fun details(element: JsonElement): Details {
        val root = element as? JsonObject ?: return Details()
        val info = root["info"] as? JsonObject ?: JsonObject(emptyMap())
        // Bölümler ya {"1": [...]} biçiminde sezon numarasıyla ya da düz [[...], [...]] olarak gelir.
        val numbered: List<Pair<Int, List<JsonObject>>> = when (val episodes = root["episodes"]) {
            is JsonObject -> episodes.mapNotNull { (key, value) -> key.toIntOrNull()?.let { it to value.objects() } }
            is JsonArray -> episodes.mapIndexed { index, value ->
                val list = value.objects()
                (list.firstOrNull()?.integer("season")?.toInt() ?: (index + 1)) to list
            }
            else -> emptyList()
        }
        val seasons = numbered.filter { it.second.isNotEmpty() }.sortedBy { it.first }.map { (season, records) ->
            Season(season, records.mapIndexedNotNull { index, record ->
                val more = record["info"] as? JsonObject
                val number = record.integer("episode_num")?.toInt() ?: (index + 1)
                Episode(
                    id = record.integer("id")?.toInt() ?: return@mapIndexedNotNull null, season = season, number = number,
                    title = record.text("title") ?: tr("{1}. bölüm", number), extension = record.text("container_extension") ?: "mp4",
                    duration = more?.text("duration"), plot = more?.text("plot") ?: more?.text("overview"),
                )
            })
        }
        return Details(
            plot = info.text("plot") ?: info.text("description"), genre = info.text("genre"),
            releaseDate = info.text("releasedate") ?: info.text("releaseDate"), duration = info.text("duration"),
            cast = info.text("cast"), director = info.text("director"), seasons = seasons,
        )
    }

    /** Şu anki ve sonraki programlar, başlangıç saatine göre sıralı. */
    suspend fun programmes(liveId: Int, limit: Int = 4): List<Programme> {
        val root = fetch(account.api("get_short_epg", "stream_id" to "$liveId", "limit" to "$limit")) as? JsonObject
        return root?.get("epg_listings").objects().mapNotNull { record ->
            val title = record.text("title") ?: return@mapNotNull null
            val start = record.integer("start_timestamp") ?: return@mapNotNull null
            val end = record.integer("stop_timestamp")?.takeIf { it > start } ?: return@mapNotNull null
            Programme(decodedTitle(title), start, end)
        }.sortedBy { it.start }
    }

    /** Başlıklar base64 ile gelir, bazı sunucular düz metin gönderir. */
    private fun decodedTitle(text: String): String = try {
        kotlin.io.encoding.Base64.decode(text).toString(Charsets.UTF_8).takeIf { '\uFFFD' !in it && it.isNotBlank() } ?: text
    } catch (_: IllegalArgumentException) {
        text
    }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun fetch(url: String): JsonElement = fetcher.fetch(url) { stream ->
        try {
            lenientJson.decodeFromStream<JsonElement>(stream)
        } catch (_: SerializationException) {
            JsonNull
        }
    }
}
