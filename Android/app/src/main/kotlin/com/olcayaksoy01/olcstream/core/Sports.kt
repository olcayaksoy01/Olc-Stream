package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** `color`: "#A90432" biçiminde. `leagues`: oynadığı ligler, kendi ligi başta. */
@Serializable
data class SportsTeam(val id: String, val name: String, val badge: String? = null, val color: String? = null, val leagues: List<String> = emptyList())

enum class SportsKind(val title: String) { Football(tr("Futbol")), Basketball(tr("Basketbol")), Motor(tr("Motor sporları")), Tennis(tr("Tenis")) }

data class SportsLeague(val id: String, val name: String, val group: String, val kind: SportsKind = SportsKind.Football) {
    /** Yarış ve teniste favori olacak takım yoktur. */
    val hasTeams get() = kind == SportsKind.Football || kind == SportsKind.Basketball

    companion object {
        private fun group(title: String, kind: SportsKind, vararg leagues: Pair<String, String>) = leagues.map { SportsLeague(it.first, it.second, title, kind) }

        val all = group(tr("Türkiye"), SportsKind.Football, "4339" to tr("Süper Lig"), "4960" to tr("Türkiye Kupası"), "4676" to "1. Lig") +
            group(tr("Avrupa kupaları ve milli takımlar"), SportsKind.Football, "4480" to tr("Şampiyonlar Ligi"), "4481" to tr("Avrupa Ligi"), "5071" to tr("Konferans Ligi"), "4490" to tr("Uluslar Ligi"), "4429" to tr("Dünya Kupası")) +
            group(tr("Büyük ligler"), SportsKind.Football, "4328" to tr("Premier Lig"), "4335" to "La Liga", "4331" to "Bundesliga", "4332" to "Serie A", "4334" to "Ligue 1", "4482" to tr("İngiltere Federasyon Kupası"), "4483" to tr("İspanya Kral Kupası")) +
            group(tr("Diğer ligler"), SportsKind.Football, "4337" to "Eredivisie", "4344" to tr("Portekiz Ligi"), "4338" to tr("Belçika Ligi"), "4330" to tr("İskoçya Ligi"), "4336" to tr("Yunanistan Ligi"), "4668" to tr("Suudi Arabistan Ligi"),
                "4351" to tr("Brezilya Ligi"), "4406" to tr("Arjantin Ligi"), "4346" to "MLS", "4329" to "Championship") +
            group(tr("Basketbol"), SportsKind.Basketball, "4475" to tr("Basketbol Süper Ligi"), "4546" to "EuroLeague", "4387" to "NBA") +
            group(tr("Motor sporları"), SportsKind.Motor, "4370" to "Formula 1", "4407" to "MotoGP") +
            group(tr("Tenis"), SportsKind.Tennis, "4464" to tr("ATP (erkekler)"), "4517" to tr("WTA (kadınlar)"))

        val standard = listOf("4339", "4480", "4328", "4546")
        /** Tek dokunuşla seçilenler. */
        val presets = listOf(
            tr("Hepsi") to all.map { it.id },
            tr("Büyük ligler") to all.filter { it.group in setOf(tr("Türkiye"), tr("Avrupa kupaları ve milli takımlar"), tr("Büyük ligler"), tr("Basketbol")) }.map { it.id },
            tr("Yalnız Türkiye") to all.filter { it.group == tr("Türkiye") }.map { it.id } + "4475")
        fun known(id: String) = all.firstOrNull { it.id == id }
    }
}

@Serializable
data class SportsMatch(
    val id: String, val leagueId: String, val leagueName: String, val season: String, val round: Int, val start: Long, val home: Side, val away: Side,
    val status: String, val isPostponed: Boolean, val isBasketball: Boolean,
    /** Yarış gibi iki tarafı olmayan karşılaşmanın adı. */
    val event: String? = null,
) {
    @Serializable
    data class Side(val id: String, val name: String, val badge: String?, val score: Int?)
    enum class State { Waiting, Playing, Finished, Postponed }

    val league get() = SportsLeague.known(leagueId)?.name ?: leagueName
    val kind get() = SportsLeague.known(leagueId)?.kind ?: if (isBasketball) SportsKind.Basketball else SportsKind.Football
    val hasSides get() = event == null
    val title get() = event ?: "${home.name} – ${away.name}"
    /** Kaynak, saati belli olmayan yarışlara gece yarısını yazar. */
    val hasClock get() = hasSides || start % 86_400 != 0L
    val score get() = if (home.score == null || away.score == null) null else "${home.score} - ${away.score}"
    fun hasTeam(id: String) = home.id == id || away.id == id

    fun state(at: Long = now()): State = when {
        isPostponed -> State.Postponed
        status.uppercase(java.util.Locale.ROOT) in setOf("FT", "AET", "PEN", "AP", "AOT", "MATCH FINISHED") -> State.Finished
        at < start -> State.Waiting
        // Saati bilinmeyen yarış, günü bitene kadar beklenir.
        !hasClock -> if (at < start + 86_400) State.Waiting else State.Finished
        // Kaynak sonucu geç yazabilir, üç saatten sonra maç sürmüyordur.
        else -> if (at < start + 3 * 3600) State.Playing else State.Finished
    }

    /** Yayın akışındaki program bu maç olabilir mi: iki takımdan biri adında geçer ve saatler örtüşür. */
    fun isShownBy(programme: Programme): Boolean {
        if (programme.start >= start + 30 * 60 || programme.end <= start + 15 * 60) return false
        val title = programme.title.searchKey
        if (!hasSides) {
            // Yarış ve tenis yayın akışında takım adıyla değil dalın adıyla geçer.
            val words = when (leagueId) { "4370" -> listOf("formula 1", "f1"); "4407" -> listOf("motogp", "moto gp"); else -> listOf("tenis", "atp", "wta") }
            return hasClock && words.any { it in title }
        }
        return shortName(home.name) in title || shortName(away.name) in title
    }

    val broadcasters get() = Broadcaster.byLeague[leagueId].orEmpty()
    val foreignBroadcasters get() = Broadcaster.abroad[leagueId].orEmpty()

    companion object {
        private val common = setOf("basketbol", "basketball", "istanbul", "united", "city", "athletic", "sporting", "real")
        /** "Fenerbahçe Basketbol" ve "KK Partizan" için "fenerbahce" ve "partizan". */
        fun shortName(name: String): String = name.words.filter { it !in common }.maxByOrNull { it.length } ?: name.searchKey

        private val matchWords = listOf("mac", "spor", "fikstur", "fixture", "futbol", "football", "soccer", "basket", "lig", "league")

        /** Telefonun takvimindeki kayıt bir maç mı. Toplantılar karışmasın diye yalnızca çizgiye bakılmaz. */
        fun isMatch(title: String, calendar: String, teams: List<SportsTeam>): Boolean {
            val name = title.searchKey
            if (teams.any { shortName(it.name) in name } || " vs " in name || " vs. " in name) return true
            val hasSides = listOf(" - ", " – ", " v ").any { it in name }
            return hasSides && calendar.words.any { word -> matchWords.any(word::startsWith) } || name.words.any { it == "mac" || it == "maci" || it == "derbi" }
        }

        /** Aynı maç birden fazla listeden gelebilir. Tarih sırasıyla. */
        fun unique(list: List<SportsMatch>) = list.distinctBy { it.id }.sortedWith(compareBy({ it.start }, { it.id }))
    }
}

// Kalıp bir kez derlenir: yüzlerce kanalda yeniden derlemek televizyonu saniyelerce dondurur.
private val gaps = Regex("[^\\p{L}\\p{N}]+")
private val String.words get() = searchKey.split(gaps).filter { it.isNotEmpty() }

/** Bir ligin Türkiye'deki yayıncısı ve kanallarının hesaplarda yazıldığı biçimler. */
class Broadcaster(val name: String, vararg spellings: String, /** beIN Sports 1, 2, 3 gibi: maçın hangisinde olduğu bilinmez. */ val hasManyChannels: Boolean = false) {
    private val spellings = spellings.map { it.split(' ') }

    /** "TR: beIN Sports 1 HD" gibi adlarda yayıncının sözcükleri yan yana geçer. */
    private fun matches(words: List<String>) = "haber" !in words && spellings.any { spelling -> words.windowed(spelling.size).any { it == spelling } }

    companion object {
        private val bein = listOf(Broadcaster("beIN Sports", "bein sports", "bein sport", "beinsports", "beinsport", hasManyChannels = true))
        private val sSport = listOf(Broadcaster("S Sport", "s sport", "s sports", "ssport", hasManyChannels = true))
        private val trt = listOf(Broadcaster("TRT 1", "trt 1", "trt1"), Broadcaster("TRT Spor", "trt spor", "trtspor"), Broadcaster("tabii spor", "tabii spor", "tabii", hasManyChannels = true))
        private val ht = listOf(Broadcaster("HT Spor", "ht spor", "htspor"))
        private val smart = listOf(Broadcaster("Spor Smart", "spor smart", "sport smart", "sports smart", "smart spor", hasManyChannels = true))
        private val atv = listOf(Broadcaster("ATV", "atv"), Broadcaster("A Spor", "a spor", "aspor"))

        /** 2026-2027 sezonunun yayıncıları. */
        val byLeague: Map<String, List<Broadcaster>> = listOf("4339", "4676", "4328", "4334", "4475", "4344", "4370", "4517").associateWith { bein } +
            listOf("4335", "4331", "4332", "4546", "4387", "4330", "4407", "4464").associateWith { sSport } + listOf("4480", "4481", "5071").associateWith { trt } + listOf("4960", "4490").associateWith { atv } +
            listOf("4337", "4668").associateWith { sSport + ht } + listOf("4351", "4406").associateWith { smart } + ("4482" to trt.drop(1)) + ("4483" to ht)

        private fun own(name: String, vararg spellings: String) = Broadcaster(name, *(if (spellings.isEmpty()) arrayOf(name.searchKey) else spellings), hasManyChannels = true)
        private val tnt = own("TNT Sports"); private val canal = own("Canal+ Foot", "canal foot"); private val champions = own("Movistar Liga de Campeones", "liga de campeones")
        private val tennis = listOf(own("Sky Sports Tennis", "sky sports tennis", "sky sport tennis"), own("Tennis Channel"), own("Eurosport"))

        /** Maçı yurt dışında verebilecek kanallar. Türkiye'dekilerden sonra gelirler. */
        val abroad: Map<String, List<Broadcaster>> = mapOf(
            "4328" to listOf(
                own("Sky Sports Premier League", "sky sports premier league", "sky sport premier league"), own("Sky Sports Main Event"), tnt, own("Diema Sport"), own("GO3 Extra Sport", "go3 extra"), own("İdman TV", "idman"),
                own("Setanta Sports"), own("Arena Sport", "arena sport", "arena premium"), own("Nova Sports Premier League", "nova sports premier league", "novasports premier league"), own("V Sport Premier League"),
                own("Viaplay"), own("SuperSport"), own("Match 4"), own("TV3 MAX"), canal),
            "4335" to listOf(own("LaLiga TV", "laliga tv", "m laliga", "movistar laliga", "dazn laliga", "la liga")), "4331" to listOf(own("Sky Sport Bundesliga", "sky sport bundesliga", "sky bundesliga", "sky de bundesliga")),
            "4332" to listOf(own("DAZN", "dazn serie a", "dazn 1 italia", "dazn 1 it", "zona dazn"), own("Sky Sport Calcio")), "4334" to listOf(own("Ligue 1+", "ligue 1")),
            "4480" to listOf(tnt, champions, canal, own("Sky Sport Uno")), "4481" to listOf(tnt, champions, canal), "4387" to listOf(own("NBA TV"), own("ESPN")),
            "4370" to listOf(own("Sky Sports F1", "sky sports f1", "sky sport f1"), own("DAZN F1")), "4407" to listOf(own("Sky Sport MotoGP"), own("DAZN MotoGP"), tnt), "4464" to tennis, "4517" to tennis)

        /** Her ligin yayıncısına ait kanallar. Hesaptaki yazılış sırası korunur. */
        fun likelyChannels(channels: List<MediaItem>): Map<String, List<MediaItem>> {
            val named = channels.map { it to it.name.words }
            val leagues = (byLeague.keys + abroad.keys).associateWith { byLeague[it].orEmpty() + abroad[it].orEmpty() }
            val found = leagues.values.flatten().distinct().associateWith { broadcaster -> named.filter { broadcaster.matches(it.second) }.map { it.first } }
            return leagues.mapValues { (_, list) -> list.flatMap { found[it].orEmpty() }.distinctBy { it.id } }
        }

        /** Her yayıncının hesaptaki ilk kanalı, kartta logosu ve tek kanallı yayıncıda doğrudan açmak için. */
        fun firstChannels(channels: List<MediaItem>): Map<String, MediaItem> {
            val named = channels.map { it to it.name.words }
            return byLeague.values.flatten().distinct().mapNotNull { broadcaster -> named.firstOrNull { broadcaster.matches(it.second) }?.let { broadcaster.name to it.first } }.toMap()
        }
    }
}

/** Kaynağın maçı verdiğini yazdığı kanal, "BeIn Sports 1 Turkey" gibi. */
data class ListedChannel(val name: String, val country: String) {
    val isTurkish get() = country == "Turkey"

    /** Numara birebir tutmalıdır, 1 ile 10 karışmaz. Yabancı kanalda hesaptaki adda ülkenin kodu da aranır ("UK: Sky Sports 1"). */
    fun matches(channel: MediaItem): Boolean {
        val own = channel.name.words
        val code = name.words.last().takeIf { it in places }
        val wanted = (if (code == null) name.words else name.words.dropLast(1)).filter { it !in looks }
        if (wanted.size < 2 || own.filter { it !in looks }.windowed(wanted.size).none { it == wanted }) return false
        if (isTurkish) return own.none { it in places && it !in turkey }
        return own.any { it == code || it in codes[country].orEmpty() }
    }

    private companion object {
        val looks = setOf("hd", "fhd", "uhd", "4k", "sd", "hevc", "raw")
        val turkey = setOf("turkey", "turkiye", "tr")
        val codes = mapOf("United Kingdom" to setOf("uk", "gb"), "England" to setOf("uk", "gb"), "Germany" to setOf("de", "ger"), "France" to setOf("fr"), "Italy" to setOf("it"), "Spain" to setOf("es"), "Netherlands" to setOf("nl"), "United States" to setOf("us", "usa"), "Bulgaria" to setOf("bg"), "New Zealand" to setOf("nz"), "Australia" to setOf("au"), "Azerbaijan" to setOf("az"), "Greece" to setOf("gr"), "Poland" to setOf("pl"), "Portugal" to setOf("pt"), "Romania" to setOf("ro"))
        val places = turkey + codes.values.flatten() + setOf("ca", "se", "dk", "no", "be", "ch", "hr", "rs", "ba", "hu", "cz", "mena")
    }
}

/** TheSportsDB'nin herkese açık, ücretsiz maç listesi. Ücretsiz kullanımda dakikada 30 istek hakkı vardır. */
class SportsDirectory(private val fetcher: Fetcher = Http) {
    /** Yalnızca futbol ve basketbol takımları. */
    suspend fun teams(name: String): List<SportsTeam> = fetch("searchteams.php?t=${name.encoded}")["teams"].objects().filter { it.text("strSport") in setOf("Soccer", "Basketball") }.mapNotNull {
        SportsTeam(it.text("idTeam") ?: return@mapNotNull null, it.text("strTeam") ?: return@mapNotNull null, it.web("strBadge"), it.text("strColour1"),
            listOf("idLeague", "idLeague2", "idLeague3", "idLeague4", "idLeague5").mapNotNull(it::text))
    }

    /** Maçı veren kanallar. Ücretsiz hakla maç başına birkaçı gelir, Türkiye'dekiler başta. */
    suspend fun channels(match: String): List<ListedChannel> = fetch("lookuptv.php?id=$match")["tvevent"].objects().mapNotNull { ListedChannel(it.text("strChannel") ?: return@mapNotNull null, it.text("strCountry").orEmpty()) }.distinct().sortedBy { !it.isTurkish }

    /** Takımın sıradaki ve son maçı, hangi kupada olursa olsun. */
    suspend fun nextAndLast(team: String): List<SportsMatch> = SportsMatch.unique(events("eventsnext.php?id=${team.encoded}") + quietly { events("eventslast.php?id=${team.encoded}") }.orEmpty())

    /** Ligin son ve sıradaki haftaları. `isWide` bir önceki ve bir sonraki haftayı da alır. */
    suspend fun matches(league: String, isWide: Boolean = false): List<SportsMatch> {
        val next = events("eventsnextleague.php?id=$league").firstOrNull()
        val last = events("eventspastleague.php?id=$league").firstOrNull()
        val rounds = LinkedHashSet<Pair<String, Int>>()
        fun add(match: SportsMatch?, step: Int) {
            if (match == null || match.round <= 0) return
            val round = match.round + step
            // Eleme turlarının numarası 100'den büyüktür, birer birer ilerlemez.
            if (round > 0 && (step == 0 || round < 60)) rounds += match.season to round
        }
        add(next, 0)
        add(last, 0)
        if (isWide) { add(next, 1); add(last, -1) }
        val found = listOfNotNull(next, last).toMutableList()
        // Bir hafta gelmezse ötekiler yine gösterilir.
        for ((season, round) in rounds) found += quietly { events("eventsround.php?id=$league&r=$round&s=${season.encoded}") }.orEmpty()
        // Haftası olmayan liglerde (NBA) günün maçları.
        if (rounds.isEmpty() && next != null) found += quietly { events("eventsday.php?d=${day(next.start)}&l=$league") }.orEmpty()
        return SportsMatch.unique(found)
    }

    private suspend fun events(path: String): List<SportsMatch> = fetch(path).let { (it["events"] as? JsonArray) ?: it["results"] }.objects().mapNotNull(::match)

    private suspend fun fetch(path: String): JsonObject { wait(); return fetcher.jsonObject("https://www.thesportsdb.com/api/v1/json/123/$path") }

    companion object {
        private val lock = Mutex()
        private val sent = ArrayDeque<Long>()

        /** Ücretsiz hakkı aşmamak için dakikada en çok 25 istek geçirir, fazlası sırasını bekler. */
        private suspend fun wait() = lock.withLock {
            while (sent.isNotEmpty() && sent.first() < System.currentTimeMillis() - 60_000) sent.removeFirst()
            if (sent.size >= 25) delay(max(200L, 60_000 + sent.removeFirst() - System.currentTimeMillis()))
            sent.addLast(System.currentTimeMillis())
        }

        internal fun day(time: Long) = Instant.ofEpochSecond(time).atZone(ZoneOffset.UTC).toLocalDate().toString()

        internal fun match(it: JsonObject): SportsMatch? {
            val sides = listOfNotNull(it.text("strHomeTeam"), it.text("strAwayTeam"))
            val event = if (sides.size == 2) null else it.text("strEvent") ?: return null
            // Saat evrensel saattir, sonunda bölge yazmaz.
            val start = it.text("strTimestamp")?.take(19)?.let { time -> "${time}Z".seconds() } ?: return null
            fun side(place: String, name: String) = SportsMatch.Side(it.text("id${place}Team").orEmpty(), name, it.web("str${place}TeamBadge"), it.integer("int${place}Score")?.toInt())
            return SportsMatch(
                it.text("idEvent") ?: return null, it.text("idLeague").orEmpty(), it.text("strLeague").orEmpty(), it.text("strSeason").orEmpty(), it.integer("intRound")?.toInt() ?: 0, start,
                side("Home", event ?: sides[0]), side("Away", if (event == null) sides[1] else ""), it.text("strStatus").orEmpty(), it.text("strPostponed") == "yes", it.text("strSport") == "Basketball", event)
        }
    }
}

/** Maçın canlı durumu: skor, dakika, olaylar ve istatistikler. */
data class MatchCenter(
    val id: Int, val league: Int, val season: Int, val homeId: Int, val awayId: Int, val state: String, val minute: Int?, val score: String?, val penalties: String?,
    val events: List<Event>, val statistics: List<Statistic>,
) {
    /** `other`: golde asist, değişiklikte çıkan oyuncu. */
    data class Event(val isHome: Boolean, val minute: String, val kind: String, val player: String?, val other: String?)
    data class Statistic(val name: String, val home: Double, val away: Double) {
        /** Oran olarak gelen değerler yüzdeyle yazılır. */
        val isShare get() = name.lowercase().let { "possession" in it || "accuracy" in it } && max(home, away) <= 1
    }
    data class Row(val team: Int, val position: Int, val name: String, val played: Int, val difference: Int, val points: Int)
    data class Lineup(val team: String, val formation: String, val starters: List<String>, val substitutes: List<String>, /** Kaleciden forvete sıra sıra, oyuncunun numarası ve adı. */ val rows: List<List<Pair<String, String>>> = emptyList())

    val isOver get() = state in setOf("Finished", "Finished after penalties", "Finished after extra time", "Cancelled", "Abandoned", "Awarded", "Postponed")

    /** Highlightly'nin futbol verisi. Kullanıcının kendi ücretsiz anahtarıyla çalışır, günde 100 istek hakkı vardır. */
    class Client(private val key: String, private val fetcher: Fetcher = Http) {
        private suspend fun get(path: String, vararg items: Pair<String, Any>): JsonElement =
            fetcher.json("https://soccer.highlightly.net/$path".let { if (items.isEmpty()) it else address(it, *items) }, mapOf("x-rapidapi-key" to key, "Accept" to "application/json"))

        // Belge tek öğe için hem nesne hem dizi gösteriyor, ikisi de okunur.
        private fun JsonElement.one() = (this as? JsonArray)?.firstOrNull() as? JsonObject ?: this as? JsonObject

        /** Takım adları kaynaklar arasında biraz değişebildiği için saate de bakılır. */
        suspend fun find(match: SportsMatch): Int? {
            if (match.kind != SportsKind.Football || !match.hasSides) return null
            for ((field, name) in listOf("homeTeamName" to match.home.name, "awayTeamName" to match.away.name)) {
                val found = (get("matches", "date" to SportsDirectory.day(match.start), field to name) as? JsonObject)?.get("data").objects().firstOrNull { isSame(it, match) }
                if (found != null) return found.integer("id")?.toInt()
            }
            return null
        }

        suspend fun center(id: Int): MatchCenter = read(get("matches/$id").one() ?: throw SourceException(tr("Maç bilgisi okunamadı."))) ?: throw SourceException(tr("Maç bilgisi okunamadı."))

        suspend fun standings(league: Int, season: Int): List<Pair<String, List<Row>>> = (get("standings", "leagueId" to league, "season" to season) as? JsonObject)?.get("groups").objects().map { group ->
            group.text("name").orEmpty() to group["standings"].objects().mapNotNull { row ->
                val team = row.child("team") ?: return@mapNotNull null
                val total = row.child("total")
                Row(team.integer("id")?.toInt() ?: 0, row.integer("position")?.toInt() ?: 0, team.text("name").orEmpty(), total?.integer("games")?.toInt() ?: 0,
                    ((total?.integer("scoredGoals") ?: 0) - (total?.integer("receivedGoals") ?: 0)).toInt(), row.integer("points")?.toInt() ?: 0)
            }
        }

        /** Maça yaklaşık bir saat kala açıklanır, öncesinde boştur. */
        suspend fun lineups(id: Int): List<Lineup> = get("lineups/$id").one().let { root ->
            listOfNotNull(root?.child("homeTeam"), root?.child("awayTeam")).mapNotNull { team ->
                fun name(it: JsonObject) = listOfNotNull(it.text("number"), it.text("name")).joinToString(" ")
                val starters = (team["initialLineup"] as? JsonArray)?.flatMap { it.objects() }.orEmpty().map(::name)
                if (starters.isEmpty()) null else Lineup(team.text("name").orEmpty(), team.text("formation").orEmpty(), starters, team["substitutes"].objects().map(::name),
                    (team["initialLineup"] as? JsonArray)?.map { row -> row.objects().map { it.text("number").orEmpty() to it.text("name").orEmpty() } }.orEmpty().filter { it.isNotEmpty() })
            }
        }
    }

    companion object {
        private fun isSame(found: JsonObject, match: SportsMatch): Boolean {
            fun alike(a: String, b: String) = SportsMatch.shortName(b) in a.searchKey || SportsMatch.shortName(a) in b.searchKey
            val start = found.text("date")?.take(19)?.let { "${it}Z".seconds() } ?: return false
            return abs(start - match.start) < 3 * 3600 && (alike(found.child("homeTeam")?.text("name").orEmpty(), match.home.name) || alike(found.child("awayTeam")?.text("name").orEmpty(), match.away.name))
        }

        internal fun read(it: JsonObject): MatchCenter? {
            val home = it.child("homeTeam")?.integer("id")?.toInt() ?: return null
            val away = it.child("awayTeam")?.integer("id")?.toInt() ?: return null
            val state = it.child("state")
            fun statistics(team: Int) = it["statistics"].objects().firstOrNull { side -> side.child("team")?.integer("id")?.toInt() == team }?.get("statistics").objects()
                .mapNotNull { value -> (value.text("displayName") ?: return@mapNotNull null) to (value.number("value") ?: return@mapNotNull null) }.toMap()
            val second = statistics(away)
            return MatchCenter(
                it.integer("id")?.toInt() ?: return null, it.child("league")?.integer("id")?.toInt() ?: 0, it.child("league")?.integer("season")?.toInt() ?: 0, home, away,
                state?.text("description").orEmpty(), state?.integer("clock")?.toInt(), state?.child("score")?.text("current"), state?.child("score")?.text("penalties"),
                it["events"].objects().map { event ->
                    val kind = event.text("type").orEmpty()
                    Event(event.child("team")?.integer("id")?.toInt() == home, event.text("time").orEmpty(), kind, event.text("player"), event.text(if (kind == "Substitution") "substituted" else "assist"))
                },
                statistics(home).mapNotNull { (name, value) -> second[name]?.let { Statistic(name, value, it) } })
        }
    }
}
