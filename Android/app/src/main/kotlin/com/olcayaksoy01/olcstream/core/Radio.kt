package com.olcayaksoy01.olcstream.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromStream

@Serializable
data class RadioStation(val id: String, val name: String, val url: String, val logo: String? = null, val country: String = "", val tags: String? = null) {
    /** IPTV hesabındaki radyo. Adresinde parola olabilir, bu yüzden ancak açılırken sorulur ve saklanmaz. */
    val accountItem: String? get() = id.takeIf { it.startsWith(ACCOUNT) }?.removePrefix(ACCOUNT)

    companion object {
        private const val ACCOUNT = "hesap:"
        fun of(item: MediaItem) = RadioStation(ACCOUNT + item.id, item.name, "", item.artwork)
    }
}

data class RadioCountry(val code: String, val stations: Int) {
    val name: String get() = name(code)

    companion object {
        private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
        fun name(code: String) = names.getOrPut(code) { java.util.Locale.Builder().apply { try { setRegion(code) } catch (_: java.util.IllformedLocaleException) { } }.build().getDisplayCountry(AppLanguage.locale) }
    }
}

/** Radio Browser'ın herkese açık, anahtar istemeyen radyo listesi. */
class RadioDirectory(private val fetcher: Fetcher = Http) {
    private class Answer(val station: RadioStation, val clicks: Int)

    suspend fun country(code: String) = distinct(search("countrycode=${code.encoded}", 2000))
    suspend fun named(name: String) = distinct(search("name=${name.encoded}", 100))

    /** Dünyada en çok dinlenenler. Büyük ülkeler listeyi doldurmasın diye her ülkeden en çok beş radyo alınır. */
    suspend fun worldwide(): List<RadioStation> {
        val counts = HashMap<String, Int>()
        return distinct(search("is_https=true", 1000)).filter { counts.merge(it.country, 1, Int::plus)!! <= 5 }
    }

    /** Bütün ülkelerden bir türün radyoları: önce Türkiye'dekiler, her bölümde en çok dinlenen başta. */
    suspend fun genre(genre: RadioGenre): List<RadioStation> {
        // Dünya sıralamasında geride kalan Türk radyoları da listeye girsin.
        val answers = search("countrycode=TR", 2000) + genre.searchTags.flatMap { search("tag=${it.encoded}", 400) } + genre.searchNames.flatMap { search("name=${it.encoded}", 100) }
        return genre.unmixed(distinct(answers.sortedWith(compareBy<Answer> { it.station.country != "TR" }.thenByDescending { it.clicks })).filter { genre in it.genres })
    }

    /** Türkiye en üstte, kalanı radyo sayısına göre. */
    suspend fun countries(): List<RadioCountry> = records("countries?hidebroken=true").mapNotNull { record ->
        RadioCountry(record.text("iso_3166_1")?.takeIf { it.length == 2 } ?: return@mapNotNull null, record.text("stationcount")?.toIntOrNull() ?: 0)
    }.distinctBy { it.code }.sortedWith(compareBy<RadioCountry> { it.code != "TR" }.thenByDescending { it.stations })

    /** Aynı adlı radyolardan yalnızca en çok dinleneni kalır. */
    private fun distinct(answers: List<Answer>): List<RadioStation> {
        val known = HashSet<String>()
        return answers.map { it.station }.filter { known.add(it.name.searchKey) }
    }

    private suspend fun search(filter: String, limit: Int) = records("stations/search?$filter&hidebroken=true&order=clickcount&reverse=true&limit=$limit").mapNotNull { record ->
        Answer(RadioStation(
            id = record.text("stationuuid") ?: return@mapNotNull null, name = record.text("name") ?: return@mapNotNull null,
            url = record.web("url_resolved") ?: record.web("url") ?: return@mapNotNull null,
            logo = record.web("favicon"), country = record.text("countrycode").orEmpty(), tags = record.text("tags"),
        ), record.text("clickcount")?.toIntOrNull() ?: 0)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun records(path: String): List<JsonObject> {
        var failure = SourceException(tr("Radyo listesine ulaşılamadı."))
        // Gönüllülerin yürüttüğü sunucular. Yanıt vermeyen olursa sıradaki denenir.
        for (server in listOf("de1", "de2", "all")) {
            try {
                return fetcher.fetch("https://$server.api.radio-browser.info/json/$path") { lenientJson.decodeFromStream<JsonElement>(it).objects() }
            } catch (error: SourceException) {
                failure = error
            } catch (_: SerializationException) {
            }
        }
        throw failure
    }
}
