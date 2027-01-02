package com.olcayaksoy01.olcstream.core

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Bir film veya dizinin tanıtım bilgisi. `id`: IMDb kimliği ("tt0405159"), TMDB listelerinde "tmdb:70". */
@Serializable
data class TitleInfo(
    val id: String, val kind: MediaKind, val name: String, val year: Int? = null, val poster: String? = null, val background: String? = null,
    /** IMDb puanı, 10 üzerinden. */
    val rating: Double? = null, val plot: String? = null, val genres: String? = null, val cast: List<String> = emptyList(), val runtime: String? = null,
    val tmdbId: Int? = null, /** YouTube kimliği. */ val trailer: String? = null, /** Türkçe adın yanında bilinen yabancı ad. */ val originalName: String? = null, val directors: List<String> = emptyList(),
) {
    val page get() = if (id.startsWith("tt")) "https://www.imdb.com/title/$id/" else null

    /** Türkçe ad, konu ve afiş korunur, kalanı bu bilgiden gelir. */
    fun localizedBy(title: TitleInfo) = copy(name = title.name, year = title.year ?: year, poster = title.poster ?: poster, background = title.background ?: background,
        plot = title.plot ?: plot, tmdbId = title.tmdbId ?: tmdbId, originalName = name)
}

data class EpisodeDate(val season: Int, val number: Int, val name: String?, /** "2026-12-28" biçiminde. */ val day: String)

private fun JsonObject.list(key: String): List<String> = when (val value = this[key]) {
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    is JsonPrimitive -> value.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    else -> emptyList()
}

/** Tanıtım bilgisi ve popüler içerik listesi. Stremio'nun anahtar istemeyen açık kataloğunu kullanır. */
class TitleGuide(private val fetcher: Fetcher = Http) {
    private fun type(kind: MediaKind) = if (kind == MediaKind.Series) "series" else "movie"
    private suspend fun list(kind: MediaKind, path: String) = fetcher.jsonObject("$BASE/catalog/${type(kind)}/$path.json")["metas"].objects().mapNotNull { read(it, kind) }

    suspend fun titles(content: TitleShelf.Content, kind: MediaKind, page: Int): List<TitleInfo> {
        val (catalog, genre) = when (content) {
            TitleShelf.Content.Popular, TitleShelf.Content.Today -> "top" to null
            TitleShelf.Content.TopRated -> "imdbRating" to null
            is TitleShelf.Content.New -> "year" to "${content.year}"
            is TitleShelf.Content.Of -> "top" to (names[content.genre] ?: return emptyList())
            else -> return emptyList()
        }
        val filters = listOfNotNull(genre?.let { "genre=${it.encoded}" }, if (page > 0) "skip=${page * 50}" else null).joinToString("&")
        return list(kind, listOf(catalog, filters).filter { it.isNotEmpty() }.joinToString("/"))
    }

    suspend fun search(text: String, kind: MediaKind) = list(kind, "top/search=${text.encoded}")

    /** Aynı yapım olduğundan emin olunamıyorsa `null`. Yanlış puan göstermektense hiç göstermemek yeğdir. */
    suspend fun find(name: String, year: Int?, kind: MediaKind): TitleInfo? {
        val match = search(name, kind).firstOrNull { found ->
            val isSame = found.name.titleKey == name.titleKey
            if (year == null || found.year == null) isSame else abs(found.year - year) <= if (isSame) 1 else 0
        } ?: return null
        return info(match.id, kind)
    }

    suspend fun info(id: String, kind: MediaKind): TitleInfo = fetcher.jsonObject("$BASE/meta/${type(kind)}/${id.encoded}.json").child("meta")?.let { read(it, kind) } ?: throw SourceException(tr("Tanıtım bilgisi bulunamadı."))

    /** Dizinin yayın tarihi bilinen bölümleri. */
    suspend fun episodeDates(id: String): List<EpisodeDate> = fetcher.jsonObject("$BASE/meta/series/${id.encoded}.json").child("meta")?.get("videos").objects().mapNotNull { video ->
        val season = video.integer("season")?.toInt()?.takeIf { it > 0 } ?: return@mapNotNull null
        // Saat dilimi günü kaydırmasın diye yalnızca tarih okunur.
        val day = video.text("released")?.take(10)?.takeIf { it.length == 10 } ?: return@mapNotNull null
        EpisodeDate(season, (video.integer("episode") ?: video.integer("number") ?: return@mapNotNull null).toInt(), video.text("name") ?: video.text("title"), day)
    }

    private fun read(record: JsonObject, kind: MediaKind): TitleInfo? = TitleInfo(
        record.text("id") ?: return null, kind, record.text("name") ?: return null, (record.text("releaseInfo") ?: record.text("year"))?.take(4)?.toIntOrNull(), record.web("poster"), record.web("background"),
        record.text("imdbRating")?.toDoubleOrNull(), record.text("description"), Genre.all(record.list("genres").ifEmpty { record.list("genre") }.joinToString()).joinToString { it.title }.ifEmpty { null },
        record.list("cast"), record.text("runtime")?.replace("min", tr("dk")), record.integer("moviedb_id")?.toInt(), record["trailers"].objects().firstOrNull()?.text("source"), directors = record.list("director"))

    private companion object {
        const val BASE = "https://v3-cinemeta.strem.io"
        /** Kataloğun kullandığı İngilizce adlar. */
        val names = mapOf(
            Genre.Horror to "Horror", Genre.Thriller to "Thriller", Genre.Action to "Action", Genre.Comedy to "Comedy", Genre.Drama to "Drama", Genre.Romance to "Romance", Genre.Family to "Family", Genre.Animation to "Animation",
            Genre.Adventure to "Adventure", Genre.ScienceFiction to "Sci-Fi", Genre.Fantasy to "Fantasy", Genre.Crime to "Crime", Genre.Mystery to "Mystery", Genre.War to "War", Genre.Western to tr("Western"), Genre.History to "History", Genre.Documentary to "Documentary")
    }
}

/** The Movie Database. Anahtarı kullanıcı kendi üyeliğinden alıp ayarlara ekler. */
class Tmdb(private val key: String, private val fetcher: Fetcher = Http) {
    private fun type(kind: MediaKind) = if (kind == MediaKind.Series) "tv" else "movie"
    private suspend fun get(path: String, vararg query: Pair<String, Any>): JsonObject {
        // Kısa anahtar adrese, uzun "okuma belirteci" başlığa yazılır.
        val isToken = key.length > 40
        return fetcher.jsonObject(address("https://api.themoviedb.org/3/$path", *query, *(if (isToken) emptyArray() else arrayOf("api_key" to key))), if (isToken) mapOf("Authorization" to "Bearer $key") else emptyMap())
    }

    private fun read(record: JsonObject, kind: MediaKind): TitleInfo? {
        val name = record.text("title") ?: record.text("name") ?: return null
        val id = record.integer("id")?.toInt() ?: return null
        fun image(key: String, size: String) = record.text(key)?.let { "https://image.tmdb.org/t/p/$size$it" }
        // TMDB'nin kendi puanı IMDb puanı diye gösterilmez.
        return TitleInfo("tmdb:$id", kind, name, (record.text("release_date") ?: record.text("first_air_date"))?.take(4)?.toIntOrNull(), image("poster_path", "w342"), image("backdrop_path", "w1280"), plot = record.text("overview"), tmdbId = id,
            originalName = (record.text("original_title") ?: record.text("original_name"))?.takeIf { it.titleKey != name.titleKey })
    }

    suspend fun titles(content: TitleShelf.Content, kind: MediaKind, page: Int): List<TitleInfo> {
        val type = type(kind)
        val shared = arrayOf<Pair<String, Any>>("language" to "tr-TR", "page" to page + 1, "include_adult" to "false")
        val popular = "sort_by" to "popularity.desc"
        val answer = when (content) {
            TitleShelf.Content.Popular -> get("$type/popular", *shared)
            TitleShelf.Content.Today -> get("trending/$type/day", *shared)
            TitleShelf.Content.TopRated -> get("$type/top_rated", *shared)
            is TitleShelf.Content.New -> get("discover/$type", *shared, popular, (if (kind == MediaKind.Series) "first_air_date_year" else "primary_release_year") to content.year)
            TitleShelf.Content.Turkish -> get("discover/$type", *shared, popular, "with_original_language" to "tr")
            is TitleShelf.Content.Of -> get("discover/$type", *shared, "with_genres" to (content.genre.tmdbId(kind) ?: return emptyList()))
            is TitleShelf.Content.Topic -> get("discover/$type", *shared, "with_keywords" to (get("search/keyword", "query" to content.word)["results"].objects().firstOrNull { it.text("name")?.lowercase(Locale.ROOT) == content.word }?.integer("id") ?: return emptyList()))
        }
        return answer["results"].objects().mapNotNull { read(it, kind) }
    }

    /** Türkçe veya özgün adı birebir aynı olan yapım. */
    suspend fun find(name: String, year: Int?, kind: MediaKind): TitleInfo? = get("search/${type(kind)}", "language" to "tr-TR", "query" to name, "include_adult" to "false", *(if (year == null) emptyArray() else arrayOf((if (kind == MediaKind.Series) "first_air_date_year" else "year") to year)))["results"].objects()
        .mapNotNull { read(it, kind) }.firstOrNull { it.name.titleKey == name.titleKey || it.originalName?.titleKey == name.titleKey }

    /** Adı birebir aynı olan oyuncunun film ve dizileri, en bilinen başta. */
    suspend fun works(actor: String): List<TitleInfo> {
        val person = get("search/person", "query" to actor, "include_adult" to "false")["results"].objects().firstOrNull { it.text("name")?.titleKey == actor.titleKey } ?: return emptyList()
        return get("person/${person.integer("id")}/combined_credits", "language" to "tr-TR")["cast"].objects()
            // Haber ve sohbet programlarına konuk olması oyunculuk değildir.
            .filter { credit -> (credit["genre_ids"] as? JsonArray).orEmpty().none { (it as? JsonPrimitive)?.contentOrNull in setOf("10763", "10767") } }
            .sortedByDescending { it.integer("vote_count") ?: 0 }.mapNotNull { read(it, if (it.text("media_type") == "tv") MediaKind.Series else MediaKind.Movie) }.distinctBy { it.kind to it.id }
    }

    suspend fun scenes(id: Int, kind: MediaKind): List<String> = get("${type(kind)}/$id/images", "include_image_language" to "null")["backdrops"].objects().mapNotNull { it.text("file_path") }.map { "https://image.tmdb.org/t/p/w780$it" }

    suspend fun imdbId(id: Int, kind: MediaKind) = get("${type(kind)}/$id/external_ids").text("imdb_id")?.takeIf { it.startsWith("tt") }
    suspend fun plot(id: Int, kind: MediaKind) = get("${type(kind)}/$id", "language" to "tr-TR").text("overview")
}

/** Dizilerin tür listesi filmlerinkinden kısadır, bazıları birleşiktir. */
private fun Genre.tmdbId(kind: MediaKind): Int? {
    val (film, show) = when (this) {
        Genre.Horror -> 27 to null; Genre.Thriller -> 53 to null; Genre.Action -> 28 to 10759; Genre.Comedy -> 35 to 35; Genre.Drama -> 18 to 18; Genre.Romance -> 10749 to null; Genre.Family -> 10751 to 10751
        Genre.Animation -> 16 to 16; Genre.Adventure -> 12 to 10759; Genre.ScienceFiction -> 878 to 10765; Genre.Fantasy -> 14 to 10765; Genre.Crime -> 80 to 80; Genre.Mystery -> 9648 to 9648; Genre.War -> 10752 to 10768
        Genre.Western -> 37 to 37; Genre.History -> 36 to null; Genre.Documentary -> 99 to 99; Genre.Music -> 10402 to null
    }
    return if (kind == MediaKind.Series) show else film
}

/** Ana sayfadaki bir tanıtım sırası. */
data class TitleShelf(val emoji: String, val title: String, val kind: MediaKind, val content: Content) {
    sealed interface Content {
        data object Popular : Content
        /** Günün en çok bakılanları. */
        data object Today : Content
        data object TopRated : Content
        data class New(val year: Int) : Content
        data object Turkish : Content
        data class Of(val genre: Genre) : Content
        /** TMDB'deki İngilizce anahtar kelime. */
        data class Topic(val word: String) : Content
    }
    val id get() = "${kind.name}-$title"

    companion object {
        val moviesOfToday = TitleShelf("🔥", HomeRow.MoviesOfToday.title, MediaKind.Movie, Content.Today)
        val seriesOfToday = TitleShelf("🔥", HomeRow.SeriesOfToday.title, MediaKind.Series, Content.Today)

        /** Anahtarsız katalog konuları ve yerli yapımları ayırmaz. */
        fun all(hasKey: Boolean, year: Int): List<TitleShelf> = buildList {
            for (kind in listOf(MediaKind.Movie, MediaKind.Series)) {
                val word = if (kind == MediaKind.Movie) "filmler" else "diziler"
                add(TitleShelf("🔥", tr("Popüler {1}", word), kind, Content.Popular))
                // Anahtarsız katalogdaki liste puana göre sıralı değildir.
                add(TitleShelf("⭐️", if (hasKey) tr("En yüksek puanlı {1}", word) else tr("Öne çıkan {1}", word), kind, Content.TopRated))
                add(TitleShelf("🎬", tr("Yeni çıkan {1}", word), kind, Content.New(year)))
                if (hasKey) add(TitleShelf("🇹🇷", tr("Yerli {1}", word), kind, Content.Turkish))
            }
            for ((emoji, genre) in genres) if (hasKey || genre != Genre.Music) add(TitleShelf(emoji, genre.title, MediaKind.Movie, Content.Of(genre)))
            if (hasKey) for ((emoji, title, word) in topics) add(TitleShelf(emoji, title, MediaKind.Movie, Content.Topic(word)))
        }

        private val genres = listOf("💥" to Genre.Action, "😂" to Genre.Comedy, "🎭" to Genre.Drama, "👻" to Genre.Horror, "🕵️" to Genre.Mystery, "❤️" to Genre.Romance, "🚀" to Genre.ScienceFiction, "🧙" to Genre.Fantasy, "😱" to Genre.Thriller,
            "🎨" to Genre.Animation, "👨‍👩‍👧" to Genre.Family, "🗺️" to Genre.Adventure, "🚔" to Genre.Crime, "⚔️" to Genre.War, "🤠" to Genre.Western, "🎥" to Genre.Documentary, "🎵" to Genre.Music, "📜" to Genre.History)
        private val topics = listOf(
            Triple("🧟", tr("Zombi"), "zombie"), Triple("🎯", tr("Gerçek hikâyeler"), "based on true story"), Triple("👽", tr("Uzaylılar"), "alien"), Triple("⏳", tr("Zaman yolculuğu"), "time travel"), Triple("🌌", tr("Paralel evrenler"), "parallel universe"),
            Triple("🤖", tr("Yapay zekâ"), "artificial intelligence (a.i.)"), Triple("💻", tr("Sanal gerçeklik"), "virtual reality"), Triple("🌑", tr("Kıyamet sonrası"), "post-apocalyptic future"), Triple("🦠", tr("Salgın"), "pandemic"), Triple("🧛", tr("Vampir"), "vampire"),
            Triple("😈", tr("Şeytan"), "demon"), Triple("🔮", tr("Lanet"), "curse"), Triple("🧙‍♀️", tr("Cadılar"), "witch"), Triple("👹", tr("Canavarlar"), "monster"), Triple("🦸", tr("Süper kahramanlar"), "superhero"), Triple("🏕️", tr("Hayatta kalma"), "survival"),
            Triple("🧠", tr("Hafıza kaybı"), "amnesia"), Triple("🌋", tr("Doğal afetler"), "natural disaster"), Triple("✈️", tr("Uçak kazaları"), "airplane crash"), Triple("💰", tr("Soygun"), "heist"), Triple("🕴️", tr("Mafya"), "mafia"), Triple("🔪", tr("Seri katiller"), "serial killer"),
            Triple("🔒", tr("Hapishane"), "prison"), Triple("🥷", tr("Suikastçılar"), "assassin"), Triple("🕶️", tr("Casuslar"), "spy"))
    }
}

/** Tanıtım sıraları ve bilgileri. TMDB anahtarı varsa Türkçe ad ve afişler oradan gelir. */
class TitleCatalog(key: String, fetcher: Fetcher = Http, /** Kullanıcının elle seçtiği eşleşmenin kimliği. */ private val match: (MediaItem) -> String? = { null }) {
    val guide = TitleGuide(fetcher)
    private val tmdb = key.trim().ifEmpty { null }?.let { Tmdb(it, fetcher) }
    val hasKey get() = tmdb != null
    private val found = ConcurrentHashMap<String, TitleInfo>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    suspend fun titles(shelf: TitleShelf, page: Int = 0) = tmdb?.titles(shelf.content, shelf.kind, page) ?: guide.titles(shelf.content, shelf.kind, page)
    suspend fun works(actor: String) = tmdb?.works(actor).orEmpty()

    /** Hesaptaki film veya dizinin tanıtım bilgisi. Bulunamazsa ya da bağlantı yoksa `null`. */
    suspend fun info(item: MediaItem): TitleInfo? {
        match(item)?.let { id -> return found[id] ?: quietly { guide.info(id, item.kind) }?.also { found[id] = it } }
        found[item.name]?.let { return it }
        if (item.kind == MediaKind.Live || item.name in missing) return null
        val title = ProviderTitle.of(item.name)
        return try {
            (tmdb?.find(title.name, title.year, item.kind)?.let { complete(it) } ?: guide.find(title.name, title.year, item.kind)).also { if (it == null) missing += item.name else found[item.name] = it }
        } catch (_: SourceException) { null }
    }

    /** Filmden sahneler. TMDB anahtarı yoksa yalnızca bilinen arka plan resmi döner. */
    suspend fun scenes(info: TitleInfo): List<String> = info.tmdbId?.let { id -> tmdb?.let { quietly { it.scenes(id, info.kind) } } }.orEmpty().ifEmpty { listOfNotNull(info.background) }

    /** Listedeki özet bilgiyi oyuncular, IMDb puanı ve fragmanla tamamlar. */
    suspend fun complete(title: TitleInfo): TitleInfo {
        if (title.id.startsWith("tt")) return guide.info(title.id, title.kind).let { if (title.originalName == null) it else it.localizedBy(title) }
        val id = title.tmdbId?.let { tmdb?.imdbId(it, title.kind) } ?: return title
        return quietly { guide.info(id, title.kind) }?.localizedBy(title) ?: title
    }

    suspend fun turkishPlot(info: TitleInfo): String? = info.tmdbId?.let { id -> quietly { tmdb?.plot(id, info.kind) } }
}

/** Bir oyuncunun oynadığı film ve diziler. Anahtar istemeyen açık kaynakları kullanır. */
class ActorWorks(private val fetcher: Fetcher = Http) {
    private val guide = TitleGuide(fetcher)

    /** En bilinenler. Hızlı gelir ama eksiktir ve adları yabancıdır. */
    suspend fun popular(actor: String): List<TitleInfo> = coroutineScope {
        val titles = listOf(MediaKind.Movie, MediaKind.Series).map { async { guide.search(actor, it) } }.awaitAll().flatten().filter { actor.searchKey !in it.name.searchKey }
        // Arama, adı bulamayınca benzer yazılan filmleri döndürür. Yalnızca oyuncu listesinde adı geçenler kalır.
        titles.map { title -> async { title.takeIf { quietly { guide.info(it.id, it.kind) }?.cast.orEmpty().any { name -> name.titleKey == actor.titleKey } } } }.awaitAll().filterNotNull()
    }

    /** Vikiveri'deki bütün yapımlar, en bilinen başta. Türkçe adları da verir, yanıtı birkaç saniye sürebilir. */
    suspend fun all(actor: String): List<TitleInfo> {
        val name = actor.filter { it != '"' && it != '\\' && it != '\n' }
        val query = "SELECT ?person ?imdb (SAMPLE(?t) AS ?tr) (SAMPLE(?e) AS ?en) (SAMPLE(?o) AS ?original) (MIN(YEAR(?d)) AS ?year) (MAX(?s) AS ?series) (MAX(?l) AS ?links) WHERE { VALUES ?name {\"$name\"@tr \"$name\"@en \"$name\"@mul} " +
            "?person rdfs:label ?name . ?f wdt:P161 ?person ; wdt:P345 ?imdb ; wikibase:sitelinks ?l . BIND(IF(EXISTS{VALUES ?c {wd:Q5398426 wd:Q1259759 wd:Q581714 wd:Q63952888} ?f wdt:P31 ?c},1,0) AS ?s) OPTIONAL{?f wdt:P577 ?d} OPTIONAL{?f wdt:P1476 ?o} " +
            "OPTIONAL{?f rdfs:label ?t FILTER(LANG(?t)=\"tr\")} OPTIONAL{?f rdfs:label ?e FILTER(LANG(?e)=\"en\")} } GROUP BY ?person ?imdb ORDER BY DESC(?links) LIMIT 150"
        val rows = fetcher.jsonObject(address("https://query.wikidata.org/sparql", "query" to query), mapOf("Accept" to "application/sparql-results+json", "User-Agent" to "OlcStream (Android)")).child("results")?.get("bindings").objects()
        fun JsonObject.value(key: String) = child(key)?.text("value")
        // Aynı adlı kişilerden en çok yapımı olan alınır.
        return rows.groupBy { it.value("person") }.values.maxByOrNull { it.size }.orEmpty().mapNotNull { row ->
            val id = row.value("imdb")?.takeIf { it.startsWith("tt") } ?: return@mapNotNull null
            // "Maria (film, 2024)" başlığındaki açıklama adın parçası değildir.
            fun plain(key: String) = row.value(key)?.let { if (it.endsWith(")")) it.substringBeforeLast(" (") else it }
            val shown = plain("tr") ?: plain("original") ?: plain("en") ?: return@mapNotNull null
            TitleInfo(id, if (row.value("series") == "1") MediaKind.Series else MediaKind.Movie, shown, row.value("year")?.toIntOrNull(), "https://images.metahub.space/poster/small/$id/img", originalName = listOfNotNull(plain("original"), plain("en")).firstOrNull { it.titleKey != shown.titleKey })
        }
    }
}

/** Hesaplardaki film veya dizilerde ada göre arar. Uzun sürebilir, ana iş parçacığında çağrılmaz. */
class TitleIndex(private val catalog: Catalog) {
    /** Yapımın hesaplardaki karşılığı. */
    fun item(title: TitleInfo): MediaItem? = listOfNotNull(title.name.titleKey, title.originalName?.titleKey).filter { it.isNotEmpty() }.firstNotNullOfOrNull { catalog.titled(it, title.year) }
}

/** Oyuncuların Vikipedi'deki portreleri. Anahtar istemez. */
class ActorPhotos(private val fetcher: Fetcher = Http) {
    /** Önce Türkçe, bulunamayanlar için İngilizce Vikipedi'ye bakar. */
    suspend fun photos(names: List<String>): Map<String, String> {
        val found = HashMap<String, String>()
        for (language in listOf("tr", "en")) for (batch in names.filter { it !in found }.chunked(50)) {
            val query = fetcher.jsonObject(address("https://$language.wikipedia.org/w/api.php", "action" to "query", "prop" to "pageimages|description", "piprop" to "thumbnail", "pithumbsize" to 250, "pilimit" to 50, "redirects" to 1,
                "format" to "json", "formatversion" to 2, "titles" to batch.joinToString("|", transform = ::title)), mapOf("User-Agent" to "OlcStream (Android)")).child("query") ?: continue
            val moves = (query["normalized"].objects() + query["redirects"].objects()).associate { it.text("from") to it.text("to") }
            val pages = query["pages"].objects().associateBy { it.text("title") }
            for (name in batch) {
                var title: String? = title(name)
                repeat(3) { title = moves[title] ?: title }
                // Aynı adlı şehir, film veya kanal gösterilmez.
                val page = pages[title]?.takeIf { page -> page.text("description")?.lowercase()?.let { text -> performers.any { it in text } } == true }
                page?.child("thumbnail")?.web("source")?.let { found[name] = it }
            }
        }
        return found
    }

    companion object {
        private val performers = listOf("oyuncu", "aktör", "aktris", "sanatçı", "komedyen", "yönetmen", "actor", "actress", "comedian", "filmmaker")

        /** "HALUK BİLGİNER HD" gibi adları Vikipedi başlığına çevirir. */
        internal fun title(name: String): String {
            // "JACKIE CHAN" Türkçe kurala göre küçültülürse "Jackıe" olur.
            val locale = if (name.any { it in "ÇĞİÖŞÜ" }) Locale.forLanguageTag("tr") else Locale.ENGLISH
            val words = name.replace('|', ' ').split(' ').filter { it.isNotEmpty() && it.uppercase(Locale.ROOT) !in setOf("HD", "FHD", "UHD", "4K", "SD", "HEVC", "TR") }
            return if (words.any { word -> word.any(Char::isLowerCase) }) words.joinToString(" ") else words.joinToString(" ") { it.take(1) + it.drop(1).lowercase(locale) }
        }
    }
}

/** Ana sayfadaki satırlar. Kullanıcının eklediği kategoriler "Movie:kimlik" biçiminde saklanır. */
enum class HomeRow(val title: String, /** Ayarlarda adının altında yazar. */ val note: String? = null, /** Başlangıçta kapalıdır. */ val isOptional: Boolean = note != null) {
    Featured(tr("Ne izlemeli?")), Platforms(tr("Platformlar")), Continue(tr("İzlemeye devam et")), Recents(tr("Son izlenen kanallar")),
    NewestMovies(tr("Yeni eklenen filmler")), NewestSeries(tr("Yeni eklenen diziler")), NewestEpisodes(tr("Yeni eklenen bölümler")),
    FavoriteChannels(tr("Favori kanallar")), FavoriteMovies(tr("Favori filmler")), FavoriteSeries(tr("Favori diziler")),
    Popular(tr("Popüler"), tr("Şu an çok izlenenlerden hesabında bulunanlar"), false), MoviesOfToday(tr("Bugünün popüler filmleri")), SeriesOfToday(tr("Bugünün popüler dizileri")), Genres(tr("Film türleri")),
    // Sonradan eklenenler, seçilene kadar kapalıdır.
    SmartLists(tr("Akıllı listeler"), tr("Film ve Dizi'de kurduğun listeler")),
    Wishes(tr("Beklediklerin"), tr("Gelince haber verilmesini istediğin film ve diziler")), Reminders(tr("Hatırlatıcılar"), tr("Kurduğun program hatırlatmaları")),
    RecentRadio(tr("Son dinlenen radyolar"), tr("Dokununca çalmaya başlar. Hesabındaki radyolar burada görünmez.")), FavoriteRadio(tr("Favori radyolar"), tr("Dokununca çalmaya başlar. Hesabındaki radyolar burada görünmez.")),
    AccountState(tr("Hesap durumu"), tr("Bitiş tarihi, kalan gün ve izleyen cihaz sayısı")), AccountDetails(tr("Hesap bilgileri (büyük)"), tr("Bitiş tarihi, kalan gün ve cihaz sayısıyla büyük kutular")),
    NextEpisodes(tr("Sıradaki bölüm"), tr("İzlediğin dizilerin yarım kalan ya da sıradaki bölümü")),
    RecentMovies(tr("Son izlenen filmler"), tr("Son izlediğin filmler, bitenlerle birlikte")), RecentSeries(tr("Son izlenen diziler"), tr("Son izlediğin diziler, bitenlerle birlikte"));
    companion object {
        private val phone = mapOf(
            "gorsel" to Featured, "platformSirasi" to Platforms, "devam" to Continue, "yeniFilm" to NewestMovies, "yeniDizi" to NewestSeries, "yeniBolum" to NewestEpisodes,
            "favoriKanal" to FavoriteChannels, "favoriFilm" to FavoriteMovies, "favoriDizi" to FavoriteSeries, "turler" to Genres,
            "sonKanal" to Recents, "populer" to Popular, "gununFilmleri" to MoviesOfToday, "gununDizileri" to SeriesOfToday, "akilliListe" to SmartLists, "beklenen" to Wishes, "hatirlatici" to Reminders, "sonRadyo" to RecentRadio,
            "favoriRadyo" to FavoriteRadio, "hesapDurumu" to AccountState, "hesapBuyuk" to AccountDetails, "siradakiBolum" to NextEpisodes, "sonFilm" to RecentMovies, "sonDizi" to RecentSeries)
        val optional = entries.filter { it.isOptional }.map { it.name }.toSet()
        /** Kendi çizimi olan satırlar. `boxed` dışındakiler seçilen tasarımda en altta durur. */
        val loose = optional + listOf(Popular, MoviesOfToday, SeriesOfToday).map { it.name }
        /** Kendi çizimi olanlardan tasarımların kutusuna sığanlar. */
        val boxed = setOf(Popular, MoviesOfToday, SeriesOfToday, AccountState).map { it.name }.toSet()
        /** Sade ana sayfada kalanlar. */
        fun simple(favorites: Boolean) = (listOf(Recents, Continue) + if (favorites) listOf(FavoriteChannels, FavoriteMovies, FavoriteSeries) else emptyList()).map { it.name }
        /** Görünmeyen satırlar. Kapalı başlayanlar ancak açılmışsa görünür. */
        fun closed(hidden: Set<String>, opened: Set<String>) = hidden - optional + (optional - opened)
        /** iPhone'daki satır adının buradaki karşılığı: "gorsel" veya "kategori|movie|KATEGORİ". */
        fun fromPhone(id: String): String? = phone[id]?.name ?: id.split('|', limit = 3).takeIf { it.size == 3 && it[0] == "kategori" }
            ?.let { (_, kind, section) -> MediaKind.entries.firstOrNull { it.name.equals(kind, ignoreCase = true) }?.let { "${it.name}:${PhoneBackup.localId(section)}" } }
        /** Saklanan sıra, sonradan eklenen satırlar sonda. */
        fun all(saved: List<String>) = (saved.filter { ':' in it || entries.any { row -> row.name == it } } + entries.map { it.name }).distinct()
    }
}
