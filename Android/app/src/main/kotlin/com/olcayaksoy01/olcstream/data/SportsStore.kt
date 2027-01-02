package com.olcayaksoy01.olcstream.data
import android.content.Context
import com.olcayaksoy01.olcstream.core.Broadcaster
import com.olcayaksoy01.olcstream.core.ListedChannel
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.SportsDirectory
import com.olcayaksoy01.olcstream.core.SportsLeague
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.SportsMatch.State
import com.olcayaksoy01.olcstream.core.SportsTeam
import com.olcayaksoy01.olcstream.core.lenientJson
import com.olcayaksoy01.olcstream.core.now
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.searchKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

data class SportsState(
    val teams: List<SportsTeam> = emptyList(), /** Maçı görünen ligler. */ val leagues: List<String> = SportsLeague.standard, val key: String = "",
    val matches: List<SportsMatch> = emptyList(), val isLoading: Boolean = false, val problem: String? = null,
    /** Yayın akışında maçı gösteren kanallar, maç numarasına göre. */
    val channels: Map<String, List<Pair<MediaItem, Programme>>> = emptyMap(), /** Yayıncısına göre olası kanallar, lig numarasına göre. */ val likely: Map<String, List<MediaItem>> = emptyMap(),
    /** Yayıncının hesaptaki ilk kanalı, yayıncının adına göre. */ val first: Map<String, MediaItem> = emptyMap(),
    /** Maç kaynağının yazdığı kanallar ve hesaptaki karşılıkları, maç numarasına göre. */ val listed: Map<String, Pair<List<ListedChannel>, List<MediaItem>>> = emptyMap(),
    /** Kullanıcının maça eklediği kanallar, maç numarasına göre. */ val added: Map<String, List<MediaItem>> = emptyMap(),
) {
    fun isFavorite(team: String) = teams.any { it.id == team }
    private fun isOwn(match: SportsMatch) = teams.any { match.hasTeam(it.id) }
    private fun isAhead(match: SportsMatch) = match.state().let { it == State.Waiting || it == State.Playing }
    /** Favori takımların süren ve sıradaki maçları. */
    val own get() = matches.filter { isOwn(it) && isAhead(it) }
    val others get() = matches.filter { it.leagueId in leagues && !isOwn(it) && isAhead(it) }
    /** Maçı verdiği bilinen kanallar, kullanıcının ekledikleri başta. */
    fun certain(match: SportsMatch): List<MediaItem> = (added[match.id].orEmpty() + channels[match.id].orEmpty().map { it.first } + listed[match.id]?.second.orEmpty()).distinctBy { it.id }
    /** Süren ve 24 saat içinde başlayacak maçlar, sürenler başta. Takımlarınki de buradadır. */
    val today get() = matches.filter { (it.leagueId in leagues || isOwn(it)) && isAhead(it) && (it.state() == State.Playing || it.start < now() + 86_400) }.sortedBy { if (it.state() == State.Playing) 0 else 1 }
    /** 24 saatten sonrakiler. */
    val later get() = others.filter { it.state() == State.Waiting && it.start >= now() + 86_400 }
    /** Favori takım yoksa seçili liglerin son sonuçları. */
    val results get() = matches.filter { it.state() == State.Finished && it.score != null }.reversed().let { done -> done.filter(::isOwn).ifEmpty { done.filter { it.leagueId in leagues } } }.take(12)
}

/** Spor radarının takımları ve maçları. Son bilinen liste cihazda tutulur, sayfa beklemeden açılır. */
class SportsStore(context: Context, private val library: Library, private val scope: CoroutineScope) {
    @Serializable
    private data class Saved(val date: Long, val isWide: Boolean, val matches: List<SportsMatch>)

    private val preferences = context.getSharedPreferences("spor", Context.MODE_PRIVATE)
    private val file = File(context.cacheDir, "maclar.json")
    private val format = MapSerializer(String.serializer(), Saved.serializer())
    private val addedFormat get() = MapSerializer(String.serializer(), ListSerializer(MediaItem.serializer()))
    /** Lig numarası ya da "takim-" ile başlayan takım numarası. */
    private var pages: Map<String, Saved> = emptyMap()
    private val directory = SportsDirectory()
    private var work: Job? = null
    @Volatile private var searched = 0L
    @Volatile private var known: com.olcayaksoy01.olcstream.core.Catalog? = null

    private val mutableState = MutableStateFlow(SportsState(
        preferences.getString("takimlar", null)?.let { lenientJson.decodeFromString(ListSerializer(SportsTeam.serializer()), it) }.orEmpty(),
        preferences.getString("ligler", null)?.split(',')?.filter { it.isNotEmpty() } ?: SportsLeague.standard, preferences.getString("anahtar", "").orEmpty(),
        added = preferences.getString("macKanallari", null)?.let { quietlyRead(it) }.orEmpty()))
    val state: StateFlow<SportsState> = mutableState

    init {
        scope.launch {
            pages = withContext(Dispatchers.IO) { try { lenientJson.decodeFromString(format, file.readText()) } catch (_: IOException) { null } catch (_: SerializationException) { null } }.orEmpty() + pages
            publish()
        }
    }

    private fun publish() = mutableState.update { it.copy(matches = SportsMatch.unique(pages.values.sortedByDescending { page -> page.date }.flatMap { page -> page.matches })) }

    fun toggle(team: SportsTeam) = change { it.copy(teams = if (it.isFavorite(team.id)) it.teams.filter { known -> known.id != team.id } else it.teams + team) }
    fun setLeagues(ids: List<String>) = change { it.copy(leagues = SportsLeague.all.map { league -> league.id }.filter(ids::contains)) }
    fun setKey(key: String) = change { it.copy(key = key.trim()) }

    private fun change(change: (SportsState) -> SportsState) {
        val old = mutableState.value
        mutableState.update(change)
        val new = mutableState.value
        preferences.edit().putString("takimlar", lenientJson.encodeToString(ListSerializer(SportsTeam.serializer()), new.teams)).putString("ligler", new.leagues.joinToString(",")).putString("anahtar", new.key).apply()
        if (old.teams != new.teams || old.leagues != new.leagues) { work?.cancel(); refresh() }
    }

    /** Eskiyenleri yeniler. Maç sürerken daha sık bakılır, `isForced` hepsini yeniden ister. */
    fun refresh(isForced: Boolean = false) {
        if (work?.isActive == true && !isForced) return
        work?.cancel()
        work = scope.launch {
            mutableState.update { it.copy(isLoading = true, problem = null) }
            val asked = state.value
            for (team in asked.teams) loadTeam(team, isForced)
            val own = asked.teams.flatMap { it.leagues }
            for (league in (own + asked.leagues).distinct()) load(league, league in own, isForced)
            mutableState.update { it.copy(isLoading = false) }
            // Bir aydır bakılmayan ligler tutulmaz.
            pages = pages.filterValues { it.date > now() - 30 * 86_400 }
            val kept = pages
            withContext(Dispatchers.IO) { file.writeText(lenientJson.encodeToString(format, kept)) }
        }
    }

    /** Süren yenilemeyi bekler. */
    suspend fun settle() { work?.join() }

    private fun isStale(page: Saved) = now() - page.date > (if (page.matches.any { it.state() == State.Playing }) 5 else 45) * 60

    suspend fun load(league: String, isWide: Boolean = false, isForced: Boolean = false) {
        pages[league]?.let { if (!isForced && (it.isWide || !isWide) && !isStale(it)) return }
        try { pages = pages + (league to Saved(now(), isWide, directory.matches(league, isWide))); publish() }
        catch (error: SourceException) { mutableState.update { it.copy(problem = error.message) } }
    }

    private suspend fun loadTeam(team: SportsTeam, isForced: Boolean) {
        // Listeden seçilen takımın öteki kupaları ve rengi burada öğrenilir.
        if (team.color == null) quietly { directory.teams(team.name).firstOrNull { it.id == team.id } }?.let { full ->
            mutableState.update { old -> old.copy(teams = old.teams.map { if (it.id == team.id) full.copy(badge = full.badge ?: team.badge, color = full.color ?: "") else it }) }
            preferences.edit().putString("takimlar", lenientJson.encodeToString(ListSerializer(SportsTeam.serializer()), state.value.teams)).apply()
        }
        val key = "takim-${team.id}"
        if (!isForced && pages[key]?.let { !isStale(it) } == true) return
        quietly { directory.nextAndLast(team.id) }?.let { pages = pages + (key to Saved(now(), false, it)); publish() }
    }

    suspend fun search(name: String) = directory.teams(name)

    /** Maça elle kanal ekler ya da eklenmişi çıkarır. Biten maçların kanalları silinir. */
    fun toggle(channel: MediaItem, match: SportsMatch) {
        mutableState.update { old ->
            val list = old.added[match.id].orEmpty()
            val over = old.matches.filter { it.state() == State.Finished }.map { it.id }.toSet()
            old.copy(added = (old.added + (match.id to if (list.any { it.id == channel.id }) list.filter { it.id != channel.id } else list + channel)).filter { it.value.isNotEmpty() && it.key !in over })
        }
        preferences.edit().putString("macKanallari", lenientJson.encodeToString(addedFormat, state.value.added)).apply()
    }

    private fun quietlyRead(text: String) = try { lenientJson.decodeFromString(addedFormat, text) } catch (_: SerializationException) { null }

    /** Ligde o hafta oynayan takımlar. */
    fun teams(league: String): List<SportsTeam> = state.value.matches.filter { it.leagueId == league }.flatMap { listOf(it.home, it.away) }.filter { it.id.isNotEmpty() }.distinctBy { it.id }
        .map { SportsTeam(it.id, it.name, it.badge, leagues = listOf(league)) }.sortedBy { it.name.searchKey }

    /** Yaklaşan maçları yayın akışında gösteren kanallar. Yarım saatte bir yeniden aranır, akış maça az kala dolar. */
    suspend fun findChannels(also: SportsMatch? = null) = withContext(Dispatchers.Default) {
        val live = library.catalog(MediaKind.Live).value
        fun group(group: LiveGroup) = live.liveSections.firstOrNull { it.id == group.name }?.items.orEmpty()
        val (sport, national) = group(LiveGroup.Sport) to group(LiveGroup.National)
        // Kanallar değişmedikçe yayıncılar sayfaya her girişte yeniden aranmaz.
        if (known !== live) {
            val channels = (sport + national).distinctBy { channel -> channel.name.searchKey }
            val (likely, first) = Broadcaster.likelyChannels(channels) to Broadcaster.firstChannels(channels)
            known = live
            mutableState.update { it.copy(likely = likely, first = first) }
        }
        val near = (listOfNotNull(also) + state.value.own + state.value.others).distinctBy { it.id }
            .filter { it.state() == State.Playing || it.state() == State.Waiting && it.start < now() + 2 * 86_400 }.take(40)
        val isKnown = also == null || also.id in state.value.channels
        if (near.isEmpty() || live.isEmpty || (isKnown && now() - searched < 30 * 60)) return@withContext
        searched = now()
        val candidates = (sport.take(60) + library.favorites.value.filter { it.kind == MediaKind.Live } + national).distinctBy { it.name.searchKey }.take(110)
        val found = HashMap<String, List<Pair<MediaItem, Programme>>>()
        // Sunucuyu yormamak için aynı anda dört kanala sorulur.
        for (batch in candidates.chunked(4)) coroutineScope {
            for ((channel, programmes) in batch.map { channel -> async { channel to (quietly { library.programmes(channel) }.orEmpty()) } }.awaitAll())
                for (match in near) programmes.firstOrNull(match::isShownBy)?.let { found[match.id] = found[match.id].orEmpty() + (channel to it) }
        }
        mutableState.update { it.copy(channels = it.channels - near.map { match -> match.id }.toSet() + near.associate { match -> match.id to found[match.id].orEmpty() }) }
    }

    /** Yakın maçların kanallarını maç kaynağına sorar. Maç başına tek istek gider, cevap uygulama açık kaldıkça saklanır. */
    suspend fun askChannels(also: SportsMatch? = null) = withContext(Dispatchers.Default) {
        val asked = if (also != null) listOf(also) else state.value.let { it.own.take(3) + it.today.take(10) }
        for (match in asked.distinctBy { it.id }) {
            if (match.id in state.value.listed) continue
            val names = quietly { directory.channels(match.id) } ?: continue
            val live = library.catalog(MediaKind.Live).value
            if (live.isEmpty) return@withContext
            val sport = live.liveSections.filter { it.id == LiveGroup.Sport.name || it.id == LiveGroup.National.name }.flatMap { it.items }
            val found = names.flatMap { name -> sport.filter(name::matches) }.distinctBy { it.id }.take(12)
            mutableState.update { it.copy(listed = it.listed + (match.id to (names to found))) }
        }
    }

    /** iPhone yedeğindeki takımlar, ligler ve anahtar. */
    fun restore(settings: Map<String, Any?>) {
        val teams = (settings["favoriTakimlar"] as? ByteArray)?.let { try { lenientJson.decodeFromString(ListSerializer(SportsTeam.serializer()), it.toString(Charsets.UTF_8)) } catch (_: SerializationException) { null } }.orEmpty()
        val leagues = (settings["sporLigleri"] as? List<*>)?.filterIsInstance<String>()
        change { old -> old.copy(teams = (old.teams + teams).distinctBy { it.id }, leagues = leagues ?: old.leagues, key = old.key.ifEmpty { settings["macMerkeziAnahtari"] as? String ?: "" }) }
    }
}
