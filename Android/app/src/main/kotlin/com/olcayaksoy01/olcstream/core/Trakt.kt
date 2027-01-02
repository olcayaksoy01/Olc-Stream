package com.olcayaksoy01.olcstream.core

import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Trakt oturumu. Yenileme anahtarı bir kez kullanılır, her yenilemede ikisi de değişir. */
@Serializable
data class TraktTokens(val access: String, val refresh: String, val expires: Long)
data class TraktCode(val device: String, val user: String, val page: String, val interval: Long, val expires: Long)

/** Trakt'a bildirilen film veya bölüm. Kimlik, filmin ya da dizinin IMDb kimliğidir. */
@Serializable
data class TraktTitle(val imdb: String, val season: Int? = null, val episode: Int? = null)
@Serializable
data class TraktMark(val title: TraktTitle, val isWatched: Boolean, val at: Long)

class Trakt(private val client: String, private val fetcher: Fetcher = Http) {
    private fun headers(tokens: TraktTokens?) = mapOf("Content-Type" to "application/json", "User-Agent" to "OlcStream/1.0", "trakt-api-version" to "2", "trakt-api-key" to client) +
        if (tokens != null) mapOf("Authorization" to "Bearer ${tokens.access}") else emptyMap()
    private suspend fun login(path: String, vararg body: Pair<String, String>) = fetcher.jsonObject("$LOGIN/$path", headers(null), JsonObject((body.toMap() + ("client_id" to client)).mapValues { JsonPrimitive(it.value) }).toString())
    private suspend fun get(path: String, tokens: TraktTokens) = fetcher.json(API + path, headers(tokens))
    private suspend fun post(path: String, body: JsonObject, tokens: TraktTokens) { fetcher.send(API + path, headers(tokens), body.toString()) { it.readBytes() } }
    private fun tokens(answer: JsonObject) = TraktTokens(answer.text("access_token") ?: throw SourceException(tr("Trakt izin vermedi.")), answer.text("refresh_token").orEmpty(), now() + (answer.integer("expires_in") ?: 0))

    suspend fun code(): TraktCode {
        val answer = try { login("device/code") } catch (error: SourceException) { throw SourceException(tr("Trakt bu Client ID'yi tanımadı ya da ulaşılamadı. Eksiksiz kopyaladığından emin ol.")) }
        return TraktCode(answer.text("device_code").orEmpty(), answer.text("user_code").orEmpty(), answer.web("verification_url")?.takeIf { it.startsWith("https://") } ?: throw SourceException(tr("Trakt'ın yanıtı okunamadı.")),
            (answer.integer("interval") ?: 5).coerceAtLeast(1), now() + (answer.integer("expires_in") ?: 600))
    }

    /** Kod henüz onaylanmadıysa `null`. */
    suspend fun tokens(code: TraktCode): TraktTokens? = quietly { tokens(login("device/token", "code" to code.device)) }
    suspend fun refreshed(old: TraktTokens) = tokens(login("token", "refresh_token" to old.refresh, "redirect_uri" to REDIRECT, "grant_type" to "refresh_token"))
    suspend fun revoke(old: TraktTokens) { quietly { login("revoke", "token" to old.access) } }

    /** İzlemenin başladığını ya da bittiğini bildirir. Yüzde 80'den sonra bitince Trakt izlendi sayar. */
    suspend fun report(isStart: Boolean, title: TraktTitle, percent: Double, tokens: TraktTokens) {
        val body = buildJsonObject {
            if (title.episode == null) put("movie", ids(title.imdb)) else {
                val found = (get("/shows/${title.imdb}/seasons/${title.season}/episodes/${title.episode}", tokens) as? JsonObject)?.child("ids")?.integer("trakt") ?: throw SourceException(tr("Bölüm Trakt'ta yok."))
                put("episode", buildJsonObject { put("ids", buildJsonObject { put("trakt", found) }) })
            }
            put("progress", percent)
        }
        post(if (isStart) "/scrobble/start" else "/scrobble/stop", body, tokens)
    }

    suspend fun send(marks: List<TraktMark>, tokens: TraktTokens) {
        for (isWatched in listOf(true, false)) {
            val chosen = marks.filter { it.isWatched == isWatched }.ifEmpty { continue }
            fun kotlinx.serialization.json.JsonObjectBuilder.time(mark: TraktMark) { if (isWatched) put("watched_at", Instant.ofEpochSecond(mark.at).toString()) }
            post(if (isWatched) "/sync/history" else "/sync/history/remove", buildJsonObject {
                put("movies", buildJsonArray { for (mark in chosen) if (mark.title.episode == null) add(JsonObject(ids(mark.title.imdb) + buildJsonObject { time(mark) })) })
                put("shows", buildJsonArray {
                    for (mark in chosen) if (mark.title.episode != null) add(JsonObject(ids(mark.title.imdb) + ("seasons" to JsonArray(listOf(buildJsonObject {
                        put("number", mark.title.season); put("episodes", JsonArray(listOf(buildJsonObject { put("number", mark.title.episode); time(mark) })))
                    })))))
                })
            }, tokens)
        }
    }

    private fun ids(imdb: String) = buildJsonObject { put("ids", buildJsonObject { put("imdb", imdb) }) }

    /** Dizinin Trakt'ta izlenmiş bölümleri (sezon, bölüm) ve zamanları. */
    suspend fun watchedEpisodes(imdb: String, tokens: TraktTokens): Map<Pair<Int, Int>, Long> = (get("/shows/$imdb/progress/watched", tokens) as? JsonObject)?.get("seasons").objects().flatMap { season ->
        season["episodes"].objects().filter { it.text("completed") == "true" }.mapNotNull { ((season.integer("number") ?: return@mapNotNull null).toInt() to (it.integer("number") ?: return@mapNotNull null).toInt()) to (it.text("last_watched_at")?.seconds() ?: 0) }
    }.toMap()

    /** Filmin Trakt'ta en son izlendiği zaman. İzlenmediyse `null`. */
    suspend fun lastWatch(imdb: String, tokens: TraktTokens): Long? {
        val id = (get("/movies/$imdb", tokens) as? JsonObject)?.child("ids")?.integer("trakt") ?: return null
        return get("/sync/history/movies/$id?page=1&limit=1", tokens).objects().firstOrNull()?.let { it.text("watched_at")?.seconds() ?: 0 }
    }

    companion object {
        /** Trakt'taki uygulama kaydında da bu adres yazmalıdır. */
        const val REDIRECT = "olcstream://trakt"
        private const val LOGIN = "https://auth.trakt.tv/oauth"
        private const val API = "https://api.trakt.tv"
    }
}
