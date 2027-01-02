package com.olcayaksoy01.olcstream.player

import android.content.Context
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.data.Library
import com.olcayaksoy01.olcstream.data.PlayerChoice
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScreenState(val channel: MediaItem? = null, val status: Status = Status.Idle, val source: String = "", val engine: Engine? = null)

/** Aynı anda açılan 2 veya 4 kanal. Yalnızca seçili ekranın sesi açıktır. */
class Screens(private val context: Context, private val library: Library) {
    val cells = List(4) { Cell() }
    private val mutableActive = MutableStateFlow(0)
    val active: StateFlow<Int> = mutableActive

    fun select(index: Int) {
        mutableActive.value = index
        cells.forEachIndexed { place, cell -> cell.state.value.engine?.setVolume(if (place == index) 1f else 0f) }
    }

    fun open(channel: MediaItem, index: Int) { select(index); cells[index].open(channel) }
    fun close() = cells.forEach { it.close() }

    inner class Cell {
        private val mutableState = MutableStateFlow(ScreenState())
        val state: StateFlow<ScreenState> = mutableState
        private var plan: Plan? = null
        private var sources = emptyList<Pair<MediaItem, Source>>()
        private var work: Job? = null

        fun open(channel: MediaItem) {
            // Çoğu hesap tek bağlantıya izin verir, önce öteki ekranlarda kullanılmayan hesap denenir.
            val busy = cells.filter { it !== this && it.state.value.channel != null }.mapNotNull { cell -> cell.account }.toSet()
            sources = library.ranked(library.catalog(MediaKind.Live).value.variants(channel)).sortedWith(compareBy({ OffAirSources.isKnown(it.id) }, { it.account in busy })).map { item ->
                item to Source(item.id, library.account(item.account)?.name.orEmpty(), Plan.urls(item, library.account(item.account), library.options.value.hlsFirst))
            }.filter { it.second.urls.isNotEmpty() }
            plan = Plan(sources.map { it.second }, library.settings.value.player, guardsHls = MpvEngine.isAvailable)
            mutableState.update { it.copy(channel = channel) }
            start()
        }

        private val account get() = sources.getOrNull(plan?.source ?: 0)?.first?.account

        private fun start() {
            work?.cancel()
            val attempt = plan?.current
            work = library.scope.launch {
                val old = mutableState.value.engine
                if (old != null) { mutableState.update { it.copy(engine = null) }; old.close(); old.release() }
                if (attempt == null) { mutableState.update { it.copy(status = Status.Failed) }; return@launch }
                val (item, source) = sources[plan?.source ?: 0]
                mutableState.update { it.copy(status = Status.Loading, source = source.label) }
                val url = try { if (attempt.url.startsWith(MediaServer.PENDING)) library.server(item.account)?.streams(item, null)?.firstOrNull() else attempt.url } catch (_: SourceException) { null }
                if (url == null) { library.scope.launch { next(Failure.Unreachable) }; return@launch }
                lateinit var engine: Engine
                val listener = object : Engine.Listener {
                    private val isCurrent get() = mutableState.value.engine === engine
                    override fun onReady() { if (isCurrent) mutableState.update { it.copy(status = Status.Playing) } }
                    override fun onBuffering() { if (isCurrent) mutableState.update { it.copy(status = Status.Loading) } }
                    override fun onEnded() { if (isCurrent) start() }
                    override fun onFailed(failure: Failure) { if (isCurrent) next(failure) }
                    override fun onTracksChanged() = Unit
                    override fun onPlayingChanged(isPlaying: Boolean) = Unit
                }
                val options = library.options.value
                engine = when (attempt.tool) {
                    Tool.Exo -> ExoEngine(context, listener, options, holdsFocus = false)
                    Tool.Vlc -> VlcEngine(context, listener, options)
                    Tool.Mpv -> MpvEngine.orSystem(context, listener, options)
                    Tool.System -> SystemEngine(context, listener, options)
                }
                mutableState.update { it.copy(engine = engine) }
                engine.setVolume(if (cells[mutableActive.value] === this@Cell) 1f else 0f)
                engine.open(url, 0, true, options.agents[item.account]?.ifEmpty { null } ?: Http.agent)
            }
        }

        private fun next(failure: Failure) { plan?.advance(failure); start() }

        /** Hesap "yayın kapalı" ekranı gösteriyorsa aynı kanalı öteki hesaptan açar. Başka hesap yoksa olduğu yerde kalır. */
        suspend fun leaveNotice(stills: Stills, picture: () -> android.view.View?) {
            val now = plan ?: return
            if (!now.hasLaterSource { OffAirSources.isKnown(sources[it].first.id) }) return
            if (!stills.watch(true, picture) { mutableState.value.engine?.frames } || plan !== now) return
            OffAirSources.mark(sources[now.source].first.id)
            next(Failure.TooBig)
        }

        /** Uygulama arkadayken yalnızca hangi kanalın açık olduğu durur. */
        fun keep(channel: MediaItem?) { mutableState.update { it.copy(channel = channel) } }

        fun close() {
            work?.cancel()
            val engine = mutableState.value.engine
            mutableState.value = ScreenState()
            if (engine != null) library.scope.launch { engine.close(); engine.release() }
        }
    }
}
