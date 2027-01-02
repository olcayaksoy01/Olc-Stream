package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.MoreExecutors
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.RadioStation
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Radyo uygulama kapalıyken de çalar, bildirimden ve kilit ekranından denetlenir. */
class RadioService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(Http.client).setUserAgent(Http.USER_AGENT)))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(Callback((application as OlcStreamApp).radio)).setCustomLayout(listOf(
            CommandButton.Builder(CommandButton.ICON_PREVIOUS).setDisplayName(tr("Önceki radyo")).setSessionCommand(previous).build(),
            CommandButton.Builder(CommandButton.ICON_NEXT).setDisplayName(tr("Sonraki radyo")).setSessionCommand(next).build())).build()
    }

    /** Adres oynatıcıya ulaşana kadar yalnızca istek bilgisinde taşınır. */
    @OptIn(UnstableApi::class)
    private class Callback(private val radio: Radio) : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(previous).add(next).build()).build()

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle) =
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS)).also { radio.skip(if (command.customAction == previous.customAction) -1 else 1) }

        override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, items: MutableList<MediaItem>) =
            Futures.immediateFuture(items.map { item -> item.requestMetadata.mediaUri?.let { item.buildUpon().setUri(it).build() } ?: item }.toMutableList())
    }

    private companion object {
        val previous = SessionCommand("onceki", Bundle.EMPTY)
        val next = SessionCommand("sonraki", Bundle.EMPTY)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}

data class RadioState(val station: RadioStation? = null, val isPlaying: Boolean = false, val isLoading: Boolean = false, val song: String? = null, val hasFailed: Boolean = false)

/** Ekranların radyoyla konuştuğu yer. */
class Radio(private val context: Context, private val scope: () -> CoroutineScope, /** IPTV hesabındaki radyonun adresleri, denenecek sırayla. */ private val addresses: suspend (String) -> List<String>) : Player.Listener {
    private val mutableState = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = mutableState
    private var controller: MediaController? = null
    private var isConnecting = false
    var onStart: () -> Unit = {}

    private val preferences = context.getSharedPreferences("radyo", Context.MODE_PRIVATE)
    /** En son seçilen radyo. */
    private val mutableRecents = MutableStateFlow(try { preferences.getString("sonlar", null)?.let { Json.decodeFromString(ListSerializer(RadioStation.serializer()), it) }.orEmpty() } catch (_: SerializationException) { emptyList() })
    /** Kullanıcının seçtiği son radyolar. */
    val recents: StateFlow<List<RadioStation>> = mutableRecents
    private fun keep(list: List<RadioStation>) { mutableRecents.value = list; preferences.edit().putString("sonlar", Json.encodeToString(ListSerializer(RadioStation.serializer()), list)).apply() }
    /** iPhone yedeğindeki son dinlenen radyolar. */
    fun restore(settings: Map<String, Any>) {
        val data = (settings["sonRadyolar"] as? ByteArray)?.toString(Charsets.UTF_8) ?: return
        runCatching { Json { ignoreUnknownKeys = true; coerceInputValues = true }.decodeFromString(ListSerializer(RadioStation.serializer()), data) }.onSuccess(::restore)
    }
    fun restore(list: List<RadioStation>) = keep((recents.value + list.filter { it.accountItem == null }).distinctBy { it.id }.take(10))
    val last: RadioStation? get() = preferences.getString("son", null)?.let { try { Json.decodeFromString(RadioStation.serializer(), it) } catch (_: SerializationException) { null } }
    /** Sekmeye gelince kendiliğinden başladı, sekmeden çıkınca susar. */
    var isAutomatic = false
        private set

    /** Önceki ve sonraki düğmelerinin gezdiği liste. */
    private var queue: List<RadioStation> by mutableStateOf(emptyList())
    private var left: List<String> = emptyList()
    private var opening: Job? = null
    val canSkip: Boolean get() = queue.size > 1

    /** Kendiliğinden başlayan radyo, sayfanın listesi gelmeden çalmış olabilir. */
    fun offer(stations: List<RadioStation>) { if (isAutomatic && !canSkip) queue = stations }

    fun skip(step: Int) {
        val station = state.value.station ?: return
        if (canSkip) play(queue[queue.indexOfFirst { it.id == station.id }.let { if (it < 0) 0 else (it + step).mod(queue.size) }], isAutomatic)
    }

    fun play(station: RadioStation, isAutomatic: Boolean = false, queue: List<RadioStation>? = null) {
        this.isAutomatic = isAutomatic
        if (queue != null) this.queue = queue else if (this.queue.none { it.id == station.id }) this.queue = emptyList()
        if (!isAutomatic) {
            preferences.edit().putString("son", Json.encodeToString(RadioStation.serializer(), station)).apply()
            // Hesaptaki radyonun adresinde parola vardır, saklanmaz.
            if (station.accountItem == null) keep((listOf(station) + recents.value.filter { it.id != station.id }).take(10))
        }
        onStart()
        mutableState.value = RadioState(station, isLoading = true)
        left = emptyList()
        opening?.cancel()
        val account = station.accountItem ?: return open(station, station.url)
        // Önceki radyo yenisinin adresi sorulurken çalmayı sürdürmez.
        controller?.run { stop(); clearMediaItems() }
        opening = scope().launch {
            left = addresses(account)
            openNext(station)
        }
    }

    private fun openNext(station: RadioStation) {
        val url = left.firstOrNull()
        left = left.drop(1)
        if (url != null) open(station, url) else mutableState.value = RadioState(station, hasFailed = true)
    }

    private fun open(station: RadioStation, url: String) {
        withController { controller ->
            val metadata = MediaMetadata.Builder().setTitle(station.name).setArtist("Olc Stream").setStation(station.name)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION).setArtworkUri(station.logo?.toUri()).build()
            val item = MediaItem.Builder().setMediaId(station.id).setMediaMetadata(metadata)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(url.toUri()).build())
            controller.setMediaItem(item.build())
            controller.prepare()
            controller.play()
        }
    }

    fun toggle() = withController { controller ->
        if (controller.isPlaying) controller.pause() else {
            onStart()
            // Canlı yayın durduğu yerden değil, şimdiki andan sürer.
            controller.seekToDefaultPosition()
            controller.prepare()
            controller.play()
        }
    }

    fun pause() { controller?.pause() }

    fun stop() {
        opening?.cancel()
        left = emptyList()
        controller?.run { stop(); clearMediaItems() }
        mutableState.value = RadioState()
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.takeIf { it.isConnected }?.let { action(it); return }
        if (isConnecting) return
        isConnecting = true
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, RadioService::class.java))).buildAsync()
        future.addListener({
            isConnecting = false
            try {
                controller = future.get().also { it.addListener(this) }
                action(controller!!)
            } catch (_: ExecutionException) {
                mutableState.update { it.copy(isLoading = false, hasFailed = true) }
            }
        }, MoreExecutors.directExecutor())
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = mutableState.update { it.copy(isPlaying = isPlaying) }

    override fun onPlaybackStateChanged(state: Int) = mutableState.update {
        it.copy(isLoading = state == Player.STATE_BUFFERING, hasFailed = if (state == Player.STATE_READY) false else it.hasFailed)
    }

    override fun onPlayerError(error: PlaybackException) {
        // Radyo bu adreste açılmadıysa aynı radyonun sıradaki adresi denenir.
        val station = state.value.station
        if (station != null && left.isNotEmpty()) openNext(station) else mutableState.update { it.copy(isLoading = false, isPlaying = false, hasFailed = true) }
    }

    override fun onMediaMetadataChanged(metadata: MediaMetadata) = mutableState.update { state ->
        state.copy(song = metadata.title?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != state.station?.name })
    }
}
