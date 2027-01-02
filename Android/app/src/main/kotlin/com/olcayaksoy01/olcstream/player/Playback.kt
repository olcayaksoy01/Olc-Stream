package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.content.Context
import android.media.AudioManager
import android.widget.FrameLayout
import com.olcayaksoy01.olcstream.core.AccountRecord
import com.olcayaksoy01.olcstream.core.Details
import com.olcayaksoy01.olcstream.core.Episode
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.core.SkipSpan
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.data.Decoder
import com.olcayaksoy01.olcstream.data.Library
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.PlayerChoice
import com.olcayaksoy01.olcstream.data.Progress
import com.olcayaksoy01.olcstream.isSmall
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.videolan.libvlc.RendererItem

private const val FREE = "ucretsiz"

enum class Status { Idle, Loading, Playing, Paused, Failed }

data class PlayState(
    val item: MediaItem? = null,
    val subtitle: String? = null,
    val episode: Episode? = null,
    val status: Status = Status.Idle,
    /** Bir kez görüntü geldikten sonraki beklemeler: ekran kararmaz, yalnızca halka döner. */
    val hasStarted: Boolean = false,
    val sources: List<Source> = emptyList(),
    val source: Int = 0,
    val engine: String = "",
    val resolution: String = "",
    val fit: PictureFit = PictureFit.Fit,
    /** Ses ve altyazı listesi değişince artar. */
    val tracks: Int = 0,
    val message: String? = null,
    /** Uzun süren beklemenin nedeni, halkanın altında yazar. */
    val slow: String? = null,
    /** Yayın beklenirken internetin olmadığı anlaşıldı. */
    val isOffline: Boolean = false,
    /** Jenerik, özet ve bitiş yazıları. */
    val skips: List<SkipSpan> = emptyList(),
    /** Uzun aradan sonra açılan bölümden öncekinin özeti gösterilir. */
    val recap: Episode? = null,
    /** Açık yayının adresi, başka oynatıcıya göndermek için. */
    val address: String? = null,
) {
    val isLive get() = item?.kind == MediaKind.Live
    /** Hesaptan gelmeyen açık yayın: ücretsiz kanal veya kamera. Canlı da olsa doğrudan tam ekran açılır. */
    val isFree get() = item?.account == FREE
    val isOn get() = status != Status.Idle
}

/** Ekrandaki tek görüntülü yayın. Açılmayan yayında öteki adresi, oynatıcıyı ve hesabı sırayla dener. */
class Playback(private val context: Context, private val library: Library, find: suspend (MediaItem) -> TitleInfo? = { null }) {
    private val scope = library.scope
    /** Seçilen görüntü oranı uygulama kapanınca da kalır. */
    private val picture = context.getSharedPreferences("goruntu", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(PlayState(fit = PictureFit.entries.firstOrNull { it.name == picture.getString("oran", null) } ?: PictureFit.Fit))
    val state: StateFlow<PlayState> = mutableState
    private val mutableTime = MutableStateFlow(0L to 0L)
    /** Konum ve süre, milisaniye. */
    val time: StateFlow<Pair<Long, Long>> = mutableTime

    /** Görüntülü yayın başlarken radyo susar. */
    var onStart: () -> Unit = {}
    /** Yeni bağlantıdan hemen önce. */
    var beforeOpening: suspend () -> Unit = {}
    /** Oynarken on saniyede bir. */
    var onWatch: (PlayState, Long, Long) -> Unit = { _, _, _ -> }
    var onStop: () -> Unit = {}

    private val options get() = library.options.value
    val captions = Captions(context, scope, find) { library.options.value.subtitle }

    private val mutableSpeed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = mutableSpeed
    fun setSpeed(speed: Float) { mutableSpeed.value = speed; engine?.setSpeed(speed) }

    /** Uyku zamanlayıcısının biteceği an. `END_OF_ITEM`: açık film veya bölüm bitince. */
    private val mutableSleep = MutableStateFlow<Long?>(null)
    val sleep: StateFlow<Long?> = mutableSleep
    private var sleeping: Job? = null
    var onSleep: () -> Unit = {}
    fun sleepIn(minutes: Int?) {
        sleeping?.cancel()
        mutableSleep.value = when (minutes) { null -> null; 0 -> END_OF_ITEM; else -> System.currentTimeMillis() + minutes * 60_000L }
        if (minutes != null && minutes > 0) sleeping = scope.launch { delay(minutes * 60_000L); mutableSleep.value = null; stop(); onSleep() }
    }

    /** Oynatıcıların kurulurken aldığı ayarlar. Değişince yeni yayında yeniden kurulurlar. */
    private var built: PlayOptions? = null
    private fun setup() = options.let { PlayOptions(stability = it.stability, startBuffer = it.startBuffer, decoder = it.decoder, deinterlaces = it.deinterlaces, playsLocked = it.playsLocked, enhance = com.olcayaksoy01.olcstream.data.Enhance(isOn = it.enhance.isOn), subtitle = it.subtitle) }
    private var openedAt = 0L
    val cast = Cast(context)
    /** Yayının gönderildiği televizyon. */
    private val mutableTarget = MutableStateFlow<RendererItem?>(null)
    val target: StateFlow<RendererItem?> = mutableTarget
    private var builtTarget: RendererItem? = null
    fun sendTo(target: RendererItem?) {
        if (mutableTarget.value === target) return
        mutableTarget.value = target
        if (!state.value.isLive) startAt = mutableTime.value.first
        if (state.value.isOn) retry()
    }
    private val engines = java.util.EnumMap<Tool, Engine>(Tool::class.java)
    private var engine: Engine? = null
    private var container: FrameLayout? = null
    private var plan: Plan? = null
    private var opening: Job? = null
    private var ticking: Job? = null
    private var startAt = 0L
    private var details: Details? = null
    private var waitingSince = 0L
    private var playingSince = 0L
    private var restarts = 0
    private var hasWaited = false
    /** Burada açılmayan film yüklü başka oynatıcıya verilir. */
    private var passesOn = false
    private val needsVlc = HashSet<String>()
    /** Bu cihazın çözemediği 4K yayınlar. */
    private val tooBig = HashSet<String>()
    private var resumesLive = false
    /** Sunucunun yayını neden vermediği. */
    private var problem: String? = null

    // region Açma

    fun playChannel(channel: MediaItem) {
        if (state.value.item?.id == channel.id && state.value.status != Status.Failed && state.value.isOn) return
        val sources = library.catalog(MediaKind.Live).value.variants(channel).let { list ->
            // Listede görünen en iyi karşılıktır, kalanlar hesap sırasıyla denenir.
            (if (options.picksBest && list.size > 1) library.ranked(list) else list).map { source(it) }.filter { it.urls.isNotEmpty() }.sortedBy { OffAirSources.isKnown(it.id) }
        }

        library.watched(channel)
        start(PlayState(item = channel, sources = sources), 0)
    }

    fun playFree(title: String, address: String, isLive: Boolean = true) {
        val item = MediaItem("$FREE/$address", FREE, if (isLive) MediaKind.Live else MediaKind.Movie, title, direct = address)
        start(PlayState(item = item, sources = listOf(Source(item.id, "", listOf(address)))), 0)
    }

    val outside = Outside(context, library)

    /** Film veya bölümü seçilen başka oynatıcıya verir. O yüklü değilse ya da açılmazsa burada oynar. */
    private fun startAnywhere(new: PlayState, startAt: Long, player: String, details: Details? = null) {
        fun here() { start(new, startAt); this.details = details; passesOn = player == Outside.AUTOMATIC }
        val other = if (player.isEmpty()) null else outside.players().firstOrNull { it.app == player }
        val source = new.sources.firstOrNull()
        if (other == null || source == null) { here(); return }
        if (state.value.isOn) stop()
        onStart()
        scope.launch {
            beforeOpening()
            val address = try { address(source.urls.first(), new) } catch (_: SourceException) { null }
            val item = new.item!!
            val known = library.progress.value.firstOrNull { it.item.id == item.id && it.season == new.episode?.season && it.episode == new.episode?.number }?.duration ?: 0
            val title = listOfNotNull(item.name, new.subtitle).joinToString(" · ")
            if (address == null || !outside.open(other, address, title, Progress(item, startAt, known, System.currentTimeMillis(), new.episode?.season, new.episode?.number, new.episode?.id))) here()
        }
    }

    /** `player`: başka oynatıcının paket adı, boşsa bu uygulama. */
    fun playMovie(movie: MediaItem, startAt: Long = 0, player: String = options.outside) {
        val sources = library.catalog(MediaKind.Movie).value.variants(movie).map { source(it) }.filter { it.urls.isNotEmpty() }
        startAnywhere(PlayState(item = movie, sources = sources), startAt, player)
    }

    fun playEpisode(series: MediaItem, details: Details, episode: Episode, startAt: Long = 0, player: String = options.outside) {
        val account = library.account(series.account) ?: return
        val last = library.progress.value.firstOrNull { it.item.id == series.id }
        val all = details.seasons.sortedBy { it.number }.filter { it.number > 0 }.flatMap { it.episodes }
        val recap = all.getOrNull(all.indexOfFirst { it.id == episode.id } - 1)
            ?.takeIf { options.showsRecap && startAt == 0L && last != null && System.currentTimeMillis() - last.watchedAt > RECAP_AFTER && !it.plot.isNullOrBlank() }
        startAnywhere(
            PlayState(
                item = series, recap = recap, subtitle = tr("{1}. sezon {2}. bölüm", episode.season, episode.number), episode = episode,
                sources = listOf(Source("${series.id}/${episode.id}", account.name, if (account.type != null) Plan.pending(account) else listOf(account.episode(episode.id, episode.extension))))),
            startAt, player, details)
    }

    private fun source(item: MediaItem): Source {
        val account = library.account(item.account)
        return Source(item.id, listOfNotNull(account?.name, item.quality?.label).joinToString(" · "), Plan.urls(item, account, options.hlsFirst))
    }

    private fun start(new: PlayState, startAt: Long) {
        saveProgress()
        onStart()
        details = null
        this.startAt = startAt
        restarts = 0
        hasWaited = false
        passesOn = false
        problem = null
        plan = plan(new.sources)
        mutableTime.value = startAt to 0L
        mutableState.value = new.copy(status = Status.Loading, fit = state.value.fit)
        if (new.item?.kind == MediaKind.Live) mutableSpeed.value = 1f
        if (new.item != null && !new.isFree) captions.open(new.item, new.episode?.season, new.episode?.number) else captions.select(null)
        open()
        tick()
        val item = new.item?.takeIf { it.kind != MediaKind.Live } ?: return
        scope.launch {
            val skips = library.server(item.account)?.skips(item, new.episode).orEmpty()
            mutableState.update { if (it.item?.id == item.id && it.episode == new.episode) it.copy(skips = skips) else it }
        }
    }

    private fun plan(sources: List<Source>) = Plan(sources, if (options.decoder == Decoder.Software || mutableTarget.value != null) PlayerChoice.Vlc else library.settings.value.player, guardsHls = MpvEngine.isAvailable && mutableTarget.value == null, isTooBig = { mutableTarget.value == null && it in tooBig }) { it in needsVlc || options.deinterlaces && (state.value.isLive || !context.isSmall) }

    /** Yayın adresinin gittiği hesaba bildirilecek oynatıcı adı. */
    private fun agent(): String {
        val account = state.value.sources.getOrNull(plan?.source ?: 0)?.id?.substringBefore('/').orEmpty()
        return options.agents[account]?.ifEmpty { null } ?: Http.agent
    }

    /** Ayar değişince açık yayın kaldığı yerden yeniden açılır. */
    fun applyOptions() {
        if (!state.value.isOn || setup() == built) return
        if (!state.value.isLive) startAt = mutableTime.value.first
        retry()
    }

    private fun open() {
        val attempt = plan?.current
        if (attempt == null) {
            fail()
            return
        }
        waitingSince = now()
        playingSince = 0
        mutableState.update { it.copy(status = Status.Loading, source = plan?.source ?: 0, resolution = "", message = null, slow = null) }
        opening?.cancel()
        opening = scope.launch {
            // Önceki bağlantı kapanmadan yenisi açılırsa tek bağlantılık hesap yayını vermez.
            engine?.close()
            beforeOpening()
            val setup = setup()
            if (built != setup || builtTarget !== mutableTarget.value) {
                engine?.detach()
                engine = null
                engines.values.forEach { it.release() }
                engines.clear()
                built = setup
                builtTarget = mutableTarget.value
            }
            val next = engines.getOrPut(attempt.tool) {
                val listener = listener(attempt.tool)
                when (attempt.tool) {
                    Tool.Exo -> ExoEngine(context, listener, setup, if (setup.enhance.isOn) ({ library.options.value.enhance }) else null)
                    Tool.Vlc -> VlcEngine(context, listener, setup, if (builtTarget != null) cast.vlc else null, builtTarget)
                    Tool.Mpv -> MpvEngine.orSystem(context, listener, setup)
                    Tool.System -> SystemEngine(context, listener, setup)
                }
            }
            if (next !== engine) {
                engine?.detach()
                engine = next
                container?.let(next::attach)
            }
            next.setFit(shownFit)
            if (attempt.tool != Tool.Exo) requestFocus()
            mutableState.update { it.copy(engine = next.name) }
            waitingSince = now()
            val url = try { address(attempt.url) } catch (error: SourceException) { problem = error.message; null }
            if (url == null) { scope.launch { tryNext(Failure.Unreachable) }; return@launch }
            waitingSince = now()
            val own = state.value.item?.takeIf { it.kind == MediaKind.Series }?.let { options.seriesAudio[it.id] }
            val chosen = if (own == null) options else options.copy(audio = own)
            next.options = chosen
            mutableState.update { it.copy(address = url) }
            turnedOnText = false
            openedAt = now()
            next.open(url, startAt, state.value.isLive, agent())
            next.setSpeed(mutableSpeed.value)
        }
    }

    /** Stalker, Jellyfin, Plex ve eklentiler adresi ancak açılırken verir. */
    private suspend fun address(url: String, now: PlayState = state.value): String? {
        if (!url.startsWith(MediaServer.PENDING)) return url
        val source = now.sources.getOrNull(if (now === state.value) plan?.source ?: 0 else 0) ?: return null
        val item = (if (now.episode != null) now.item else library.catalog(now.item?.kind ?: return null).value.item(source.id) ?: now.item) ?: return null
        return library.server(item.account)?.streams(item, now.episode)?.getOrNull(url.removePrefix(MediaServer.PENDING).toInt())
    }

    private fun fail() {
        scope.launch { engine?.close() }
        ticking?.cancel()
        mutableState.update {
            it.copy(
                status = Status.Failed,
                message = if (it.sources.isEmpty()) tr("Bu içeriğin hesabı artık ekli değil.") else if (isCutOff() && it.address?.startsWith("http") == true) tr("İnternet bağlantını kontrol edip yeniden dene.") else if (problem != null) problem else if (mutableTarget.value == null && it.sources.all { source -> source.id in tooBig }) tr("Bu yayın 4K, bu cihaz onu açamıyor.") else if (it.isLive) tr("Bu kanal şu an açılmıyor.") else tr("Bu video açılmadı."))
        }
    }

    /** Sunucuya ulaşılamıyorsa öteki oynatıcı da açamaz, boşuna denenmez. */
    private fun passOn(failure: Failure): Boolean {
        val now = state.value
        val item = now.item?.takeIf { passesOn && !now.isLive && !now.isFree && failure != Failure.Unreachable } ?: return false
        val address = now.address ?: return false
        passesOn = false
        val other = outside.players(address).firstOrNull() ?: return false
        val watching = Progress(item, startAt, mutableTime.value.second, System.currentTimeMillis(), now.episode?.season, now.episode?.number, now.episode?.id)
        stop()
        return outside.open(other, address, listOfNotNull(item.name, now.subtitle).joinToString(" · "), watching)
    }

    private fun tryNext(reason: Failure) {
        val attempt = plan?.current ?: return
        if (reason != Failure.Format && reason != Failure.TooBig && isCutOff() && state.value.address?.startsWith("http") == true) { waitForInternet(); return }
        val failure = if (reason == Failure.Format && attempt.tool == Tool.Exo && engine?.isTooBig == true) Failure.TooBig else reason
        if (failure == Failure.TooBig) state.value.sources.getOrNull(plan?.source ?: 0)?.let { tooBig += it.id }
        android.util.Log.w("OlcStream", "${attempt.tool} bırakıldı: $failure")
        if (state.value.isLive && !state.value.isFree && !state.value.hasStarted && failure != Failure.Format && failure != Failure.TooBig) record { it.failure() }
        if (failure == Failure.Format && attempt.tool == Tool.Exo) state.value.sources.getOrNull(state.value.source)?.let { needsVlc += it.id }
        // Film ortasında kesilirse kaldığı yerden sürer.
        if (!state.value.isLive) startAt = maxOf(startAt, mutableTime.value.first)
        if (plan?.advance(failure) == true) open() else if (!hasWaited) waitAndOpen() else if (!passOn(failure)) fail()
    }

    /** Sunucu bir önceki kanalın bağlantısını hemen kapatmayabilir ve yenisini reddeder. Hepsi bir kez daha denenir. */
    private fun waitAndOpen() {
        hasWaited = true
        waitingSince = 0
        mutableState.update { it.copy(status = Status.Loading) }
        opening?.cancel()
        opening = scope.launch {
            engine?.close()
            delay(2_000)
            plan = plan(state.value.sources)
            open()
        }
    }

    /** İnternet kesikken kaynak bozuk sayılmaz, ötekilere geçilmez. Gelince aynı yayın açılır, film kaldığı yerden sürer. */
    private fun waitForInternet() {
        if (!state.value.isLive) startAt = maxOf(startAt, mutableTime.value.first)
        waitingSince = 0
        mutableState.update { it.copy(status = Status.Loading, isOffline = true) }
        opening?.cancel()
        opening = scope.launch {
            engine?.close()
            while (isCutOff()) delay(1_000)
            open()
        }
    }

    fun retry() {
        val now = state.value
        hasWaited = false
        plan = plan(now.sources)
        open()
        tick()
    }

    /** Kullanıcının seçtiği hesap başa alınır, açılmazsa ötekiler yine denenir. */
    fun chooseSource(index: Int) {
        val now = state.value
        val chosen = now.sources.getOrNull(index) ?: return
        if (!now.isLive) startAt = mutableTime.value.first
        mutableState.update { it.copy(sources = listOf(chosen) + now.sources.filter { source -> source.id != chosen.id }, hasStarted = false) }
        retry()
    }

    /** Duran duyuru veren hesapların yayınları ve ne zaman görüldükleri. On dakika boyunca en son denenirler. */
    /** Aynı kanalın başka hesapta denenmemiş yayını var. */
    val hasOtherSource: Boolean get() = state.value.let { now -> now.sources.withIndex().any { (index, source) -> index != now.source && !OffAirSources.isKnown(source.id) } }

    /** Duran görüntü veren hesaptan aynı kanalın başka hesaptaki yayınına geçer. Hepsi denendiyse geçmez. */
    fun skipSource(): Boolean {
        if (isCutOff()) return true
        val now = state.value
        OffAirSources.mark(now.sources.getOrNull(now.source)?.id ?: return false)
        val next = now.sources.indexOfFirst { !OffAirSources.isKnown(it.id) }
        // Kanala sonradan dönülünce yeniden denensinler.
        if (next < 0) { OffAirSources.forget(now.sources.map { it.id }); return false }
        chooseSource(next)
        return true
    }

    fun picture() = container?.picture()
    val frames: Int? get() = engine?.frames

    private fun record(change: (AccountRecord) -> AccountRecord) {
        state.value.sources.getOrNull(plan?.source ?: 0)?.id?.substringBefore('/')?.let { library.record(it, change) }
    }

    private fun listener(tool: Tool) = object : Engine.Listener {
        private val isCurrent get() = opening?.isActive != true && engine === engines[tool] && state.value.isOn && state.value.status != Status.Failed

        override fun onReady() {
            if (!isCurrent) return
            waitingSince = 0
            if (playingSince == 0L) {
                playingSince = now()
                if (state.value.isLive && !state.value.isFree) record { it.opening((now() - openedAt) / 1000.0) }
            }
            mutableState.update { if (it.status == Status.Loading) it.copy(slow = null, isOffline = false, status = Status.Playing, hasStarted = true, resolution = engine?.resolution.orEmpty()) else it }
        }

        override fun onBuffering() {
            if (!isCurrent || state.value.status == Status.Paused) return
            if (waitingSince == 0L) waitingSince = now()
            if (playingSince > 0 && now() - playingSince > 5_000 && state.value.isLive && !state.value.isFree && state.value.status == Status.Playing) record { it.stall() }
            mutableState.update { it.copy(status = Status.Loading) }
        }

        override fun onEnded() {
            if (!isCurrent) return
            if (state.value.isLive) restart() else finished()
        }

        override fun onFailed(failure: Failure) {
            if (!isCurrent) return
            // Uzun süre oynadıktan sonra kesilen yayın önce aynı yerden yeniden açılır.
            if (playingSince > 0 && now() - playingSince > 20_000 && failure != Failure.Format) restart() else tryNext(failure)
        }

        override fun onTracksChanged() {
            if (isCurrent) mutableState.update { it.copy(tracks = it.tracks + 1, resolution = engine?.resolution.orEmpty()) }
        }

        override fun onPlayingChanged(isPlaying: Boolean) {
            if (!isCurrent) return
            mutableState.update {
                when {
                    isPlaying && it.status == Status.Paused -> it.copy(status = Status.Playing)
                    !isPlaying && it.status == Status.Playing && waitingSince == 0L -> it.copy(status = Status.Paused)
                    else -> it
                }
            }
        }
    }

    /** Kesilen yayını aynı yerden açar. Üst üste kesiliyorsa sıradaki denenir. */
    private fun restart() {
        if (playingSince > 0 && now() - playingSince > 60_000) restarts = 0
        if (++restarts > 2) { restarts = 0; tryNext(Failure.Unreachable) } else {
            if (!state.value.isLive) startAt = mutableTime.value.first
            open()
        }
    }

    private fun finished() {
        val now = state.value
        val item = now.item ?: return
        saveProgress(ended = true)
        if (mutableSleep.value == END_OF_ITEM) { mutableSleep.value = null; stop(); onSleep(); return }
        val next = now.episode?.let(::episodeAfter)
        val details = details
        if (next != null && details != null && library.settings.value.playsNext) playEpisode(item, details, next, player = "") else stop()
    }

    private fun episodeAfter(episode: Episode): Episode? {
        val all = details?.seasons.orEmpty().flatMap { it.episodes }
        return all.getOrNull(all.indexOfFirst { it.id == episode.id } + 1)?.takeIf { all.any { it.id == episode.id } }
    }

    val nextEpisode: Episode? get() = state.value.episode?.let(::episodeAfter)

    fun playNextEpisode() {
        val (item, details, next) = Triple(state.value.item ?: return, details ?: return, nextEpisode ?: return)
        playEpisode(item, details, next, player = "")
    }

    // endregion
    // region Denetim

    fun togglePause() {
        when (state.value.status) {
            Status.Paused -> {
                mutableState.update { it.copy(status = Status.Playing) }
                // Duraklatılan canlı yayın sunucuda akıp gider, yeniden açılır.
                if (state.value.isLive) open() else engine?.play()
            }
            Status.Failed -> retry()
            Status.Idle -> Unit
            else -> {
                engine?.pause()
                waitingSince = 0
                mutableState.update { it.copy(status = Status.Paused) }
            }
        }
    }

    fun seek(position: Long) {
        val target = position.coerceIn(0, mutableTime.value.second.takeIf { it > 0 } ?: Long.MAX_VALUE)
        engine?.seek(target)
        mutableTime.value = target to mutableTime.value.second
    }

    fun skip(milliseconds: Long) = seek(mutableTime.value.first + milliseconds)

    fun stop() {
        saveProgress()
        onStop()
        captions.silence()
        KeepAlive.stop(context)
        mutableTarget.value = null
        ticking?.cancel()
        opening?.cancel()
        val closing = engine
        mutableState.update { PlayState(fit = it.fit) }
        scope.launch { closing?.close() }
    }

    /** Sahne tasarımında görüntü bütün sayfaya yayılır, başka oran seçilmediyse boşluk kalmaz. */
    var fillsPage = false
        set(value) { if (field != value) { field = value; engine?.setFit(shownFit) } }
    private val shownFit get() = state.value.fit.let { if (fillsPage && it == PictureFit.Fit) PictureFit.Crop else it }

    fun setFit(fit: PictureFit) {
        mutableState.update { it.copy(fit = fit) }
        picture.edit().putString("oran", fit.name).apply()
        engine?.setFit(shownFit)
    }

    val audioTracks get() = engine?.audioTracks.orEmpty()
    val textTracks get() = engine?.textTracks.orEmpty()
    fun selectAudio(id: String) {
        // Elle seçilen dil sonraki kanallarda da aranır.
        engine?.audioTracks?.firstOrNull { it.id == id }?.label?.let(::languageCode)?.let { code ->
            val series = state.value.item?.takeIf { it.kind == MediaKind.Series }?.id
            library.updateOptions { old -> old.copy(lastAudio = code, seriesAudio = if (series == null) old.seriesAudio else (old.seriesAudio - series + (series to code)).entries.toList().takeLast(200).associate { it.key to it.value }) }
        }
        engine?.selectAudio(id); mutableState.update { it.copy(tracks = it.tracks + 1) } }
    fun selectText(id: String?) { engine?.selectText(id); mutableState.update { it.copy(tracks = it.tracks + 1) } }

    fun attach(container: FrameLayout) {
        if (this.container === container) return
        engine?.detach()
        this.container = container
        engine?.attach(container)
    }

    /** Yeni görünüm eskisi kapanmadan gelebilir, yalnızca hâlâ kendisiyse bırakılır. */
    fun detach(container: FrameLayout) {
        if (this.container !== container) return
        engine?.detach()
        this.container = null
    }

    /** Uygulamadan çıkılınca canlı yayın kapanır, film duraklar. */
    fun enterBackground() {
        val now = state.value
        saveProgress()
        if ((options.playsLocked || mutableTarget.value != null) && now.status == Status.Playing && KeepAlive.start(context)) return
        if (now.isLive && now.status != Status.Failed && now.status != Status.Paused) {
            resumesLive = true
            opening?.cancel()
            ticking?.cancel()
            waitingSince = 0
            scope.launch { engine?.close() }
        } else if (now.status == Status.Playing || now.status == Status.Loading) {
            engine?.pause()
            waitingSince = 0
            mutableState.update { it.copy(status = Status.Paused) }
        }
    }

    fun enterForeground() {
        KeepAlive.stop(context)
        if (!resumesLive) return
        resumesLive = false
        if (state.value.isOn) retry()
    }

    // endregion

    /** Zayıf televizyonda video çipinin ilk karesi geç gelir. Erken vazgeçilirse film VLC'ye düşer ve işlemciyle çözülüp donar. */
    private val patience = if (context.isSmall) 9_000L..14_000L else 2_500L..6_000L

    private var countedFrom = 0L
    private var countedBytes = 0L
    private var patienceLeft = 4
    /** Uygulamanın indirdiği toplam, hangi oynatıcı olursa olsun. */
    private fun received() = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()).coerceAtLeast(0)

    private val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    private fun hasInternet() = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    /** Sistem bazı ağlarda internet varken de yok der. Yalnızca bir kez varken sonra kesildiyse inanılır. */
    private var sawInternet = false
    private fun isCutOff() = network.activeNetwork == null || sawInternet && !hasInternet()

    /** Veri geliyorsa sistem internet yok dese de inanılmaz. */
    private var lastBytes = 0L
    private fun followInternet() {
        val bytes = received()
        if (!sawInternet) sawInternet = hasInternet()
        val isOffline = state.value.status == Status.Loading && bytes - lastBytes < 5_000 && isCutOff()
        lastBytes = bytes
        if (isOffline != state.value.isOffline) mutableState.update { it.copy(isOffline = isOffline) }
    }

    private fun tick() {
        ticking?.cancel()
        ticking = scope.launch {
            var ticks = 0
            var turns = 0
            while (true) {
                delay(500)
                if (++turns % 6 == 0) followInternet()
                val engine = engine ?: continue
                if (opening?.isActive == true) continue
                if (!state.value.isLive && state.value.hasStarted && engine.duration > 0) mutableTime.value = engine.position to engine.duration
                if (state.value.status == Status.Playing && state.value.resolution.isEmpty()) engine.resolution.let { size ->
                    if (size.isNotEmpty()) {
                        mutableState.update { it.copy(resolution = size) }
                        if (state.value.isLive && !state.value.isFree) record { it.height(size.substringAfter('x').toIntOrNull() ?: 0) }
                    }
                }
                // Ses ilerleyip görüntü gelmiyorsa beklenmez, öteki oynatıcı denenir.
                if (state.value.status == Status.Playing && playingSince > 0 && now() - playingSince in patience && !engine.hasPicture && container != null) { tryNext(Failure.Format); continue }
                if (options.mutedText) followVolume()
                if (++ticks % 20 == 0) saveProgress()
                if (ticks % 20 == 0 && state.value.status == Status.Playing) onWatch(state.value, mutableTime.value.first, mutableTime.value.second)
                val limit = if (state.value.isLive) 12_000 else 30_000
                if (waitingSince == 0L || waitingSince != countedFrom) { countedFrom = waitingSince; countedBytes = received(); patienceLeft = if (waitingSince == 0L) 4 else patienceLeft }
                val waited = now() - waitingSince
                if (waitingSince > 0 && !state.value.isLive && waited > 8_000 && ticks % 4 == 0) {
                    val speed = (received() - countedBytes) * 8 / 1000.0 / waited
                    mutableState.update { it.copy(slow = if (speed > 0.1) tr("İnternet bu video için yavaş: %.1f Mbit/sn").format(AppLanguage.locale, speed) else tr("Sunucudan veri gelmiyor")) }
                }
                // Veri geldiği sürece oynatıcı değişmez, yoksa inen kısım atılır ve film hiç açılmaz.
                if (waitingSince > 0 && waited > limit && !state.value.isLive && received() - countedBytes > 500_000 && patienceLeft > 0) {
                    patienceLeft--
                    waitingSince = now()
                    countedFrom = waitingSince
                    countedBytes = received()
                    continue
                }
                if (waitingSince > 0 && waited > limit) {
                    waitingSince = now()
                    if (state.value.hasStarted && restarts == 0) restart() else tryNext(Failure.Refused)
                }
            }
        }
    }

    /** Ses kapalıyken yayının kendi altyazısı açılır, ses gelince kapanır. */
    private var turnedOnText = false
    private fun followVolume() {
        val isMuted = (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        if (isMuted && !turnedOnText && state.value.status == Status.Playing && !captions.state.value.isOn && textTracks.none { it.isSelected }) {
            val track = textTracks.let { all -> all.firstOrNull { languageCode(it.label) == "tr" } ?: all.firstOrNull() } ?: return
            turnedOnText = true
            selectText(track.id)
        } else if (!isMuted && turnedOnText) { turnedOnText = false; selectText(null) }
    }

    fun closeRecap() = mutableState.update { it.copy(recap = null) }

    private fun saveProgress(ended: Boolean = false) {
        val now = state.value
        val item = now.item ?: return
        val (position, duration) = mutableTime.value
        if (now.isLive || now.isFree || duration <= 0 || (position < 10_000 && !ended)) return
        library.watched(
            Progress(
                item = item, position = if (ended) duration else position, duration = duration, watchedAt = System.currentTimeMillis(),
                season = now.episode?.season, episode = now.episode?.number, episodeId = now.episode?.id))
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // Telefon çalınca ya da başka uygulama ses açınca durur. ExoPlayer bunu kendisi yapar.
        if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && engine !== engines[Tool.Exo] && state.value.status == Status.Playing) togglePause()
    }

    @Suppress("DEPRECATION")
    private fun requestFocus() {
        (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
    }

    private fun now() = android.os.SystemClock.elapsedRealtime()

    companion object { const val END_OF_ITEM = -1L; private const val RECAP_AFTER = 7 * 86_400_000L }
}
