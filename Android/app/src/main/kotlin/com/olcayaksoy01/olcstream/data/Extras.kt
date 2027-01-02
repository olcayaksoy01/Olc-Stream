package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr
import android.content.Context
import com.olcayaksoy01.olcstream.core.ActorPhotos
import com.olcayaksoy01.olcstream.core.HomeRow
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.TitleCatalog
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.Trakt
import com.olcayaksoy01.olcstream.core.TraktCode
import com.olcayaksoy01.olcstream.core.TraktMark
import com.olcayaksoy01.olcstream.core.TraktTitle
import com.olcayaksoy01.olcstream.core.TraktTokens
import com.olcayaksoy01.olcstream.core.WatchStats
import com.olcayaksoy01.olcstream.core.now
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.player.PlayState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Film tanıtımları, oyuncu portreleri, izleme istatistikleri ve Trakt. */
class Extras(context: Context, private val library: Library) {
    private val preferences = context.getSharedPreferences("ekler", Context.MODE_PRIVATE)
    private val folder = context.filesDir
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = library.scope

    private val mutableTitles = MutableStateFlow(TitleCatalog(preferences.getString("tmdb", null).orEmpty(), match = { Names.match(it)?.id }))
    val titles: StateFlow<TitleCatalog> = mutableTitles
    val tmdbKey get() = preferences.getString("tmdb", null).orEmpty()
    fun setTmdbKey(key: String) {
        preferences.edit().putString("tmdb", key.trim()).apply()
        mutableTitles.value = TitleCatalog(key, match = { Names.match(it)?.id })
    }

    private val mutablePhotos = MutableStateFlow<Map<String, String?>>(emptyMap())
    val photos: StateFlow<Map<String, String?>> = mutablePhotos
    suspend fun loadPhotos(names: List<String>) {
        val missing = names.filter { it !in mutablePhotos.value }.ifEmpty { return }
        val found = quietly { ActorPhotos().photos(missing) } ?: return
        mutablePhotos.update { old -> old + missing.associateWith { found[it] } }
    }

    // region Ana sayfa satırları

    private val mutableRows = MutableStateFlow(preferences.getString("satirlar", null)?.split('\n').orEmpty())
    val rows: StateFlow<List<String>> = mutableRows
    private fun stored(key: String) = preferences.getStringSet(key, null).orEmpty().toSet()
    private val mutableHidden = MutableStateFlow(HomeRow.closed(stored("gizliSatirlar"), stored("acilanSatirlar")))
    val hiddenRows: StateFlow<Set<String>> = mutableHidden
    fun setRows(rows: List<String>) { mutableRows.value = rows; preferences.edit().putString("satirlar", rows.joinToString("\n")).apply() }
    fun toggleRow(row: String) {
        mutableHidden.update { if (row in it) it - row else it + row }
        preferences.edit().putStringSet("gizliSatirlar", mutableHidden.value - HomeRow.optional).putStringSet("acilanSatirlar", HomeRow.optional - mutableHidden.value).apply()
    }
    private val mutableSimple = MutableStateFlow(preferences.getBoolean("sadeAnaSayfa", false))
    /** Ana sayfada yalnızca bölüm düğmeleri, son izlenenler ve favoriler durur. */
    val isSimple: StateFlow<Boolean> = mutableSimple
    fun setSimple(isOn: Boolean) { mutableSimple.value = isOn; preferences.edit().putBoolean("sadeAnaSayfa", isOn).apply() }
    private val mutableSimpleFavorites = MutableStateFlow(preferences.getBoolean("sadeFavoriler", true))
    val simpleFavorites: StateFlow<Boolean> = mutableSimpleFavorites
    /** Ana sayfanın üstünde hesapların adları durur, dokununca o hesap listelerden gizlenir veya geri gelir. */
    private val mutableCapsules = MutableStateFlow(preferences.getBoolean("hesapKapsulleri", false))
    val showsCapsules: StateFlow<Boolean> = mutableCapsules
    fun setCapsules(isOn: Boolean) { mutableCapsules.value = isOn; preferences.edit().putBoolean("hesapKapsulleri", isOn).apply() }
    fun setSimpleFavorites(isOn: Boolean) { mutableSimpleFavorites.value = isOn; preferences.edit().putBoolean("sadeFavoriler", isOn).apply() }
    private val mutableAccountLimit = MutableStateFlow(preferences.getInt("hesapSayisi", 0))
    /** "Hesap durumu" satırındaki hesap sayısı, 0 hepsi. */
    val accountLimit: StateFlow<Int> = mutableAccountLimit
    private val mutableDetailLimit = MutableStateFlow(preferences.getInt("hesapBilgiSayisi", 0))
    val detailLimit: StateFlow<Int> = mutableDetailLimit
    fun setDetailLimit(count: Int) { mutableDetailLimit.value = count; preferences.edit().putInt("hesapBilgiSayisi", count).apply() }
    fun setAccountLimit(count: Int) { mutableAccountLimit.value = count; preferences.edit().putInt("hesapSayisi", count).apply() }
    fun resetRows() { setCapsules(false); mutableHidden.value = HomeRow.optional; mutableRows.value = emptyList(); mutableSimple.value = false; preferences.edit().remove("satirlar").remove("gizliSatirlar").remove("acilanSatirlar").remove("sadeAnaSayfa").apply() }

    // endregion
    init {
        // Menü 1.0.21.7'de iPhone'daki sıraya geçti. Önceki seçim bir kez bırakılır, sonra yapılan kalır.
        if (!preferences.getBoolean("sekmeSirasi", false)) preferences.edit().remove("sekmeler").putBoolean("sekmeSirasi", true).apply()
    }
    private val mutableTabs = MutableStateFlow(preferences.getString("sekmeler", null)?.split(','))
    /** Alttaki sekmeler. Seçim yapılmadıysa `null`. */
    val tabs: StateFlow<List<String>?> = mutableTabs
    fun setTabs(tabs: List<String>) { mutableTabs.value = tabs; preferences.edit().putString("sekmeler", tabs.joinToString(",")).apply() }

    /** Son bakıştan sonra eklenenler. */
    data class News(val films: Int, val series: Int, val items: List<MediaItem>)
    private val mutableNews = MutableStateFlow<News?>(null)
    val news: StateFlow<News?> = mutableNews
    var showsNews: Boolean get() = preferences.getBoolean("yeniIcerik", true); set(value) = preferences.edit().putBoolean("yeniIcerik", value).apply()
    fun closeNews() { mutableNews.value = null; isNewsClosed = true; for (kind in newsKinds) markSeen(kind) }

    private val newsKinds = listOf(MediaKind.Movie, MediaKind.Series)
    private var newsWork: Job? = null
    private var isNewsClosed = false
    private var leftAt = 0L
    private fun markSeen(kind: MediaKind) = library.catalog(kind).value.newest.firstOrNull()?.let { if (it.addedAt > lastSeen(kind)) preferences.edit().putLong("yeniIcerik-${kind.name}", it.addedAt).apply() }
    private fun lastSeen(kind: MediaKind) = preferences.getLong("yeniIcerik-${kind.name}", 0)

    /** Uygulama ekrana geldi: arkada inmiş yeniler hemen, şimdi inenler indikçe pencerede görünür. Kapatılan pencere aynı açılışta yeniden çıkmaz. */
    fun entered() {
        if (leftAt > 0 && System.currentTimeMillis() - leftAt > 10 * 60_000) isNewsClosed = false
        if (newsWork == null) newsWork = scope.launch { combine(newsKinds.map { library.catalog(it) }) { }.collect { settle(); lookForNews() } } else scope.launch { settle(); lookForNews() }
    }
    fun left() { leftAt = System.currentTimeMillis() }

    /** Pencere, kumandaya basılırken araya girip tuşu yutmasın. */
    private suspend fun settle() { while (Pace.isBusy(3_000_000_000L)) delay(300) }

    private fun lookForNews() {
        val found = newsKinds.map { kind ->
            val last = lastSeen(kind)
            // İlk açılışta eldeki içerik yeni sayılmaz.
            if (last == 0L) { markSeen(kind); emptyList() } else library.catalog(kind).value.newest.filter { it.addedAt > last }
        }
        if (!showsNews) newsKinds.forEach(::markSeen)
        else if (!isNewsClosed && !library.isWatching() && found.any { it.isNotEmpty() }) mutableNews.value = News(found[0].size, found[1].size, found.flatMap { it.take(12) })
    }

    // endregion
    // region İstekler

    /** Hesaplara gelince haber verilecek yapımlar. */
    private val mutableWishes = MutableStateFlow(try { preferences.getString("istekler", null)?.let { json.decodeFromString(ListSerializer(TitleInfo.serializer()), it) } } catch (_: SerializationException) { null }.orEmpty())
    val wishes: StateFlow<List<TitleInfo>> = mutableWishes
    fun toggleWish(title: TitleInfo) {
        mutableWishes.update { list -> list.filter { it.name != title.name || it.kind != title.kind }.let { if (it.size == list.size) it + title else it } }
        preferences.edit().putString("istekler", json.encodeToString(ListSerializer(TitleInfo.serializer()), mutableWishes.value)).apply()
    }

    // endregion
    // region İstatistik

    private val statsFile = File(folder, "istatistik.json")
    private val mutableStats = MutableStateFlow(WatchStats())
    val stats: StateFlow<WatchStats> = mutableStats
    fun resetStats() { mutableStats.value = WatchStats(); scope.launch(Dispatchers.IO) { statsFile.delete() } }

    private suspend fun saveStats() = withContext(Dispatchers.IO) { try { statsFile.writeAtomically(json.encodeToString(WatchStats.serializer(), mutableStats.value).toByteArray()) } catch (_: IOException) { } }

    /** Oynatıcı on saniyede bir çağırır. */
    fun watching(state: PlayState, position: Long, duration: Long) {
        val item = state.item ?: return
        mutableStats.update { it.adding(10.0, item.kind, if (item.kind == MediaKind.Live) item.name else ProviderTitle.of(item.name).name) }
        if (++ticks % 6 == 0) scope.launch { saveStats() }
        if (!state.isLive && !state.isFree && duration > 0) scope.launch { trakt.watching(traktTitle(item, state.episode?.season, state.episode?.number) ?: return@launch, position * 100.0 / duration) }
    }
    private var ticks = 0

    // endregion

    val trakt = TraktStore()

    private suspend fun traktTitle(item: MediaItem, season: Int?, episode: Int?): TraktTitle? =
        if (!trakt.reports && !trakt.reads) null else titles.value.info(item)?.id?.takeIf { it.startsWith("tt") }?.let { TraktTitle(it, season, episode) }

    /** Elle konan veya kaldırılan izlendi işareti. */
    fun mark(item: MediaItem, season: Int?, episode: Int?, isWatched: Boolean) {
        library.mark(item, season, episode, isWatched)
        scope.launch { traktTitle(item, season, episode)?.let { trakt.mark(it, isWatched) } }
    }

    /** Film veya dizinin sayfası açılınca Trakt'ta izlenenler burada da işaretlenir. */
    suspend fun readTrakt(item: MediaItem) {
        if (!trakt.reads) return
        val title = traktTitle(item, null, null) ?: return
        if (item.kind == MediaKind.Movie) trakt.ask { client, tokens -> client.lastWatch(title.imdb, tokens) }?.let { library.mark(item, null, null, true, it * 1000) }
        else for ((episode, at) in trakt.ask { client, tokens -> client.watchedEpisodes(title.imdb, tokens) }.orEmpty()) library.mark(item, episode.first, episode.second, true, at * 1000)
    }

    /** Trakt bağlantısı: izlenen film ve bölümleri bildirir, Trakt'ta izlenmiş olanları okur. */
    inner class TraktStore {
        private val vault = Vault(File(folder, "trakt"))
        private val mutableTokens = MutableStateFlow<TraktTokens?>(null)
        val tokens: StateFlow<TraktTokens?> = mutableTokens
        val code = MutableStateFlow<TraktCode?>(null)
        val problem = MutableStateFlow<String?>(null)
        /** Bağlantı yokken biriken işaretler. */
        val waiting = MutableStateFlow(decode(preferences.getString("traktBekleyen", null)))
        var clientId: String get() = preferences.getString("traktKimlik", null).orEmpty(); set(value) = preferences.edit().putString("traktKimlik", value.trim()).apply()
        var sends: Boolean get() = preferences.getBoolean("traktGonder", true); set(value) = preferences.edit().putBoolean("traktGonder", value).apply()
        var takes: Boolean get() = preferences.getBoolean("traktOku", true); set(value) = preferences.edit().putBoolean("traktOku", value).apply()
        val reports get() = mutableTokens.value != null && sends && library.profile.value.isMain
        val reads get() = mutableTokens.value != null && takes && library.profile.value.isMain
        private val client get() = Trakt(clientId)
        private var signIn: Job? = null
        private val queue = Mutex()
        private var session: Pair<TraktTitle, Double>? = null
        private val recent = HashMap<TraktTitle, Long>()

        init { scope.launch { mutableTokens.value = withContext(Dispatchers.IO) { vault.read() }?.let { try { json.decodeFromString(TraktTokens.serializer(), it) } catch (_: SerializationException) { null } } } }

        private fun decode(text: String?) = try { text?.let { json.decodeFromString(ListSerializer(TraktMark.serializer()), it) } } catch (_: SerializationException) { null }.orEmpty()
        private fun keep(marks: List<TraktMark>) { waiting.value = marks; preferences.edit().putString("traktBekleyen", json.encodeToString(ListSerializer(TraktMark.serializer()), marks)).apply() }
        private suspend fun keep(tokens: TraktTokens?) {
            mutableTokens.value = tokens
            withContext(Dispatchers.IO) { if (tokens == null) File(folder, "trakt").delete() else vault.write(json.encodeToString(TraktTokens.serializer(), tokens)) }
        }

        fun connect(id: String) {
            clientId = id
            signIn?.cancel()
            problem.value = null
            signIn = scope.launch {
                try {
                    val found = client.code()
                    code.value = found
                    while (now() < found.expires) {
                        delay(found.interval * 1000)
                        keep(client.tokens(found) ?: continue)
                        code.value = null
                        return@launch
                    }
                    problem.value = tr("Kodun süresi doldu. Yeniden bağlan.")
                } catch (error: SourceException) { problem.value = error.message }
                code.value = null
            }
        }

        fun cancel() { signIn?.cancel(); code.value = null }
        fun disconnect() {
            cancel()
            val old = mutableTokens.value
            val client = client
            scope.launch { keep(null as TraktTokens?); keep(emptyList()); if (old != null) client.revoke(old) }
        }

        /** Sırayla çalışır: başladı bilgisi bitti bilgisinin arkasına düşmez. Bağlantı yoksa `null`. */
        suspend fun <T> ask(work: suspend (Trakt, TraktTokens) -> T?): T? = queue.withLock {
            quietly {
                var tokens = mutableTokens.value ?: return@quietly null
                if (tokens.expires - now() < 3_600) tokens = client.refreshed(tokens).also { keep(it) }
                if (waiting.value.isNotEmpty()) { client.send(waiting.value, tokens); keep(emptyList<TraktMark>()) }
                work(client, tokens)
            }
        }

        suspend fun watching(title: TraktTitle, percent: Double) {
            if (!reports || (recent[title] ?: 0) > now() - 3_600) return
            if (session?.first != title) {
                stopped()
                session = title to percent
                ask { client, tokens -> client.report(true, title, percent, tokens) }
            } else session = title to percent
            // Bu orandan sonra izlenmiş sayılır ve hemen bildirilir, uygulama kapatılsa da kaybolmaz.
            if (percent >= 90) stopped()
        }

        /** Oynatıcı kapanınca veya başka bölüme geçilince. */
        suspend fun stopped() {
            val (title, percent) = session ?: return
            session = null
            if (percent < 1) return
            val isWatched = percent >= 80
            if (isWatched) recent[title] = now()
            val isSent = ask { client, tokens -> client.report(false, title, percent, tokens); true }
            if (isSent == null && isWatched) keep(waiting.value + TraktMark(title, true, now()))
        }

        suspend fun mark(title: TraktTitle, isWatched: Boolean) {
            if (!reports) return
            val mark = TraktMark(title, isWatched, now())
            if (ask { client, tokens -> client.send(listOf(mark), tokens); true } == null) keep(waiting.value + mark)
        }
    }

    fun stopped() { scope.launch { trakt.stopped(); saveStats() } }

    /** iPhone yedeğindeki ayarlar. */
    fun restore(settings: Map<String, Any?>) {
        (settings["sekmeler"] as? String)?.split(',')?.mapNotNull { mapOf("ana" to "Home", "canli" to "Live", "film" to "Movie", "dizi" to "Series", "radyo" to "Radio", "kamera" to "Cameras", "kesfet" to "Discover", "spor" to "Sports")[it] }?.ifEmpty { null }?.let(::setTabs)
        fun rows(key: String) = (settings[key] as? String)?.split('\n')?.mapNotNull(HomeRow::fromPhone).orEmpty()
        rows("anaSayfaSatirlari").ifEmpty { null }?.let(::setRows)
        rows("anaSayfaGizli").forEach { if (it !in hiddenRows.value) toggleRow(it) }
        rows("anaSayfaAcilan").forEach { if (it in HomeRow.optional && it in hiddenRows.value) toggleRow(it) }
        (settings["anaSayfaSade"] as? Boolean)?.let(::setSimple)
        (settings["anaSayfaSadeFavori"] as? Boolean)?.let(::setSimpleFavorites)
        (settings["anaSayfaHesapKapsulleri"] as? Boolean)?.let(::setCapsules)
        (settings["anaSayfaHesapBuyukSayisi"] as? Number)?.let { setDetailLimit(it.toInt().coerceIn(0, 6)) }
        (settings["anaSayfaHesapSayisi"] as? Number)?.let { setAccountLimit(it.toInt().coerceIn(0, 6)) }
        (settings["yeniIcerikPenceresi"] as? Boolean)?.let { showsNews = it }
        (settings["tmdbAnahtari"] as? String)?.ifEmpty { null }?.let { if (tmdbKey.isEmpty()) setTmdbKey(it) }
        (settings["traktUygulamasi"] as? String)?.ifEmpty { null }?.let { if (trakt.clientId.isEmpty()) trakt.clientId = it }
        (settings["traktaBildir"] as? Boolean)?.let { trakt.sends = it }
        (settings["trakttanOku"] as? Boolean)?.let { trakt.takes = it }
    }

    init {
        scope.launch {
            val stored = withContext(Dispatchers.IO) { try { json.decodeFromString(WatchStats.serializer(), statsFile.readText()) } catch (_: IOException) { null } catch (_: SerializationException) { null } }
            if (stored != null) mutableStats.value = stored
        }
    }
}
