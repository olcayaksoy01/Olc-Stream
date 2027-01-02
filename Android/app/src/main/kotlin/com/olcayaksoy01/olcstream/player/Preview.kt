package com.olcayaksoy01.olcstream.player
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.isSmall
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Büyük kartlarda oynayan kısa ön izleme. Uygulamada tektir, asıl yayın açılırken bağlantıyı bırakır. */
class Preview(private val app: OlcStreamApp) {
    data class State(val id: String, val engine: Engine? = null, val isPlaying: Boolean = false, val hasFailed: Boolean = false, /** Yayın sonuna kadar oynadı. */ val hasEnded: Boolean = false)

    private val mutableState = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = mutableState
    private var work: Job? = null
    private var engine: Engine? = null
    /** Aynı içerik her girişte baştan başlamasın diye gösterilenler sona kalır. */
    private val preferences = app.getSharedPreferences("kartlar", android.content.Context.MODE_PRIVATE)
    private val seen = preferences.getString("gosterilen", null).orEmpty().split('\n').filterTo(LinkedHashSet()) { it.isNotEmpty() }

    fun fresh(items: List<MediaItem>) = seen.toList().let { old -> items.sortedBy { old.indexOf(it.id) } }

    private var wanted: String? = null

    fun show(item: MediaItem, hasSound: Boolean) {
        if (wanted == item.id) return
        stop()
        wanted = item.id
        work = app.library.scope.launch {
            // Hızla geçilen kart açılmaz.
            delay(900)
            // Zayıf televizyonda çözücünün açılması gezinmeye denk gelmesin.
            while (Pace.isBusy(2_000_000_000L)) delay(100)
            // Önceki kartın çözücüsü bütünüyle kapanmadan yenisi açılmaz. İkisinin birden açılması televizyonun video çipini zorlar.
            releasing?.join()
            mutableState.value = State(item.id)
            if (app.playback.state.value.isOn) return@launch
            val address = try { address(item) } catch (_: SourceException) { null }
            if (address == null) { fail(item.id); return@launch }
            val isLive = item.kind == MediaKind.Live
            fun open(at: Long) = engine?.open(address, at, isLive, app.library.options.value.agents[item.account]?.ifEmpty { null } ?: Http.agent)
            var startsLate = !isLive
            var readyAt = System.nanoTime()
            val new = ExoEngine(app, object : Engine.Listener {
                override fun onReady() {
                    if (mutableState.value?.id != item.id) return
                    readyAt = System.nanoTime()
                    mutableState.value = State(item.id, engine, isPlaying = true)
                    seen.remove(item.id); seen.add(item.id)
                    preferences.edit().putString("gosterilen", seen.toList().takeLast(200).joinToString("\n")).apply()
                }
                override fun onBuffering() = Unit
                // Sekiz dakikadan kısa içerik başından gösterilir. Açılır açılmaz biter, gerçekten sonuna kadar oynamış sayılmaz.
                override fun onEnded() { if (startsLate && System.nanoTime() - readyAt < 5_000_000_000L && mutableState.value?.id == item.id) { startsLate = false; open(0) } else fail(item.id, hasEnded = mutableState.value?.isPlaying == true) }
                override fun onFailed(failure: Failure) { app.library.scope.launch { fail(item.id) } }
                override fun onTracksChanged() = Unit
                override fun onPlayingChanged(isPlaying: Boolean) = Unit
            }, app.library.options.value, holdsFocus = false)
            engine = new
            new.setFit(if (item.kind == MediaKind.Live) PictureFit.Fit else PictureFit.Crop)
            setSound(hasSound)
            mutableState.value = State(item.id, new)
            // Filmin başındaki yazılar yerine ortasından bir yer gösterilir.
            open(if (isLive) 0 else 8 * 60_000L)
        }
    }

    fun setSound(isOn: Boolean) { engine?.setVolume(if (isOn && !app.radio.state.value.isPlaying) 1f else 0f) }

    private suspend fun address(item: MediaItem): String? {
        val library = app.library
        val server = library.server(item.account)
        if (item.kind == MediaKind.Series) {
            val episode = library.details(item).seasons.firstOrNull { it.number > 0 }?.episodes?.firstOrNull() ?: return null
            return if (server != null) server.streams(item, episode).firstOrNull() else library.account(item.account)?.episode(episode.id, episode.extension)
        }
        val url = Plan.urls(item, library.account(item.account), library.options.value.hlsFirst).firstOrNull() ?: return null
        return if (url.startsWith(MediaServer.PENDING)) server?.streams(item, null)?.firstOrNull() else url
    }

    private fun fail(id: String, hasEnded: Boolean = false) {
        if (mutableState.value?.id != id) return
        stop()
        wanted = id
        closing = null
        mutableState.value = State(id, hasFailed = true, hasEnded = hasEnded)
    }

    /** Kapanan oynatıcı. Görüntüsü, çözücü arkada durana kadar ekranda saydam kalır: hemen kaldırılırsa ekran çözücüyü bekler ve donar. */
    private var closing: Engine? = null
    private var releasing: Job? = null

    fun stop() {
        work?.cancel()
        wanted = null
        val old = engine
        engine = null
        if (old == null) { if (closing == null) mutableState.value = null; return }
        closing = old
        mutableState.value = mutableState.value?.copy(isPlaying = false)
        val before = releasing
        releasing = app.library.scope.launch {
            before?.join()
            old.close()
            delay(350)
            if (closing === old) { closing = null; if (mutableState.value?.engine === old) mutableState.value = null }
            old.release()
            if (app.isSmall) delay(SETTLE)
        }
    }

    /** Asıl yayın açılmadan önce: tek bağlantılık hesapta ikisi birden açık kalamaz. */
    suspend fun close() {
        work?.cancel()
        wanted = null
        closing = null
        mutableState.value = null
        val old = engine
        engine = null
        // Karttan filme geçerken sayfa kapanmış, oynatıcı arkada kapanıyor olabilir. Bitmeden yenisi açılmaz.
        if (old == null) { releasing?.join(); return }
        old.close()
        old.release()
        if (app.isSmall) delay(SETTLE)
    }

    private companion object { /** Zayıf televizyonda çipin çözücüyü bırakması için. */ const val SETTLE = 250L }
}
