package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.olcayaksoy01.olcstream.data.PlayOptions
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/** Android'in kendi oynatıcısı. Televizyonlarda üreticinin çözücüsüyle çalışır, en az belleği o kullanır. */
@OptIn(UnstableApi::class)
class SystemEngine(private val context: Context, private val listener: Engine.Listener, override var options: PlayOptions = PlayOptions()) : Engine, SurfaceHolder.Callback {
    private var player: MediaPlayer? = null
    private var isPrepared = false
    private var hasFrame = false
    private var holdsPause = false
    private var surface: SurfaceHolder? = null
    private var view: AspectRatioFrameLayout? = null
    private var fit = PictureFit.Fit
    private var size = 0 to 0
    private var startAt = 0L
    private var volume = 1f
    private var speed = 1f

    // Kapatma sunucunun yanıtını bekleyebilir.
    private val closing = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    override val name = "Android"
    override val position get() = if (isPrepared) player!!.currentPosition.toLong() else startAt
    override val duration get() = if (isPrepared) player!!.duration.toLong().coerceAtLeast(0) else 0
    override val resolution get() = size.let { (width, height) -> if (width > 0) "${width}x$height" else "" }
    override val hasPicture get() = hasFrame || (isPrepared && size.first == 0 && tracks(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO).isEmpty())

    override fun open(url: String, startAt: Long, isLive: Boolean, agent: String) {
        this.startAt = if (isLive) 0 else startAt
        isPrepared = false; hasFrame = false; holdsPause = false; size = 0 to 0
        val new = MediaPlayer()
        player = new
        new.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        surface?.let(new::setDisplay)
        new.setVolume(volume, volume)
        new.setOnPreparedListener {
            if (player !== new) return@setOnPreparedListener
            isPrepared = true
            if (this.startAt > 0) new.seekTo(this.startAt.toInt())
            choose(options.audioLanguage(isLive))
            if (!holdsPause) { new.start(); if (speed != 1f) setSpeed(speed) }
            // Canlı yayında hazır olmakla ilk görüntü arasında saniyeler geçer, o sırada yayın hâlâ açılıyordur.
            if (hasPicture) { listener.onReady(); listener.onPlayingChanged(!holdsPause) }
            listener.onTracksChanged()
        }
        new.setOnInfoListener { _, what, _ ->
            if (player === new) when (what) {
                MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> { hasFrame = true; listener.onReady(); listener.onPlayingChanged(true); listener.onTracksChanged() }
                MediaPlayer.MEDIA_INFO_BUFFERING_START -> listener.onBuffering()
                MediaPlayer.MEDIA_INFO_BUFFERING_END -> if (hasPicture) listener.onReady()
            }
            true
        }
        new.setOnVideoSizeChangedListener { _, width, height -> if (player === new) { size = width to height; setFit(fit); listener.onTracksChanged() } }
        new.setOnCompletionListener { if (player === new && isPrepared) listener.onEnded() }
        new.setOnErrorListener { _, _, extra ->
            if (player === new) { isPrepared = false; listener.onFailed(if (extra == MediaPlayer.MEDIA_ERROR_IO || extra == MediaPlayer.MEDIA_ERROR_TIMED_OUT) Failure.Unreachable else Failure.Format) }
            true
        }
        try {
            if (url.startsWith("content:")) new.setDataSource(context, Uri.parse(url)) else new.setDataSource(context, Uri.parse(url), mapOf("User-Agent" to agent))
            new.prepareAsync()
        } catch (_: IOException) { listener.onFailed(Failure.Unreachable) } catch (_: SecurityException) { listener.onFailed(Failure.Unreachable) }
    }

    private fun choose(language: String) {
        if (language.isEmpty()) return
        val wanted = languageName(language)
        audioTracks.firstOrNull { it.label == wanted }?.let { selectAudio(it.id) }
    }

    override fun play() { holdsPause = false; if (isPrepared) { player!!.start(); listener.onPlayingChanged(true) } }
    override fun pause() { holdsPause = true; if (isPrepared) { player!!.pause(); listener.onPlayingChanged(false) } }
    override fun seek(position: Long) { startAt = position; if (isPrepared) player!!.seekTo(position.toInt()) }
    override fun setVolume(volume: Float) { this.volume = volume; player?.setVolume(volume, volume) }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        // Duran oynatıcıya hız vermek onu başlatır.
        if (isPrepared && player!!.isPlaying) try { player!!.playbackParams = player!!.playbackParams.setSpeed(speed) } catch (_: IllegalArgumentException) { } catch (_: IllegalStateException) { }
    }

    override suspend fun close() {
        val old = player ?: return
        player = null
        isPrepared = false
        withContext(closing) { old.release() }
    }

    override fun release() {
        detach()
        val old = player
        player = null
        isPrepared = false
        closing.executor.execute { old?.release() }
        closing.close()
    }

    override fun attach(container: FrameLayout) {
        detach()
        val outer = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, android.view.Gravity.CENTER)
        view = AspectRatioFrameLayout(container.context).also { frame ->
            frame.addView(SurfaceView(container.context).also { it.holder.addCallback(this) }, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            container.addView(frame, outer)
        }
        setFit(fit)
    }

    override fun detach() {
        val view = view ?: return
        this.view = null
        (view.parent as? ViewGroup)?.removeView(view)
    }

    override fun surfaceCreated(holder: SurfaceHolder) { surface = holder; player?.setDisplay(holder) }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
    override fun surfaceDestroyed(holder: SurfaceHolder) { if (surface === holder) { surface = null; player?.setDisplay(null) } }

    override fun setFit(fit: PictureFit) {
        this.fit = fit
        val view = view ?: return
        view.resizeMode = when (fit) {
            PictureFit.Crop -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PictureFit.Stretch -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        view.setAspectRatio(when (fit) { PictureFit.Wide -> 16f / 9; PictureFit.Square -> 4f / 3; PictureFit.Cinema -> 21f / 9; else -> if (size.second > 0) size.first.toFloat() / size.second else 16f / 9 })
    }

    private fun tracks(vararg types: Int): List<Track> {
        if (!isPrepared) return emptyList()
        val info = try { player!!.trackInfo } catch (_: RuntimeException) { return emptyList() }
        val selected = types.map { try { player!!.getSelectedTrack(it) } catch (_: RuntimeException) { -1 } }
        return info.withIndex().filter { it.value.trackType in types }.mapIndexed { number, (index, track) -> Track("$index", languageName(track.language) ?: tr("{1}. seçenek", number + 1), index in selected) }
    }

    override val audioTracks get() = tracks(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO)
    /** Yazı olarak gelen altyazıyı çizmez, yalnızca çözücünün kendi çizdiklerini gösterir. */
    override val textTracks get() = tracks(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE)
    private fun select(index: Int) { try { player?.selectTrack(index) } catch (_: RuntimeException) { } }
    override fun selectAudio(id: String) = select(id.toInt())
    override fun selectText(id: String?) {
        if (id != null) return select(id.toInt())
        textTracks.firstOrNull { it.isSelected }?.let { try { player?.deselectTrack(it.id.toInt()) } catch (_: RuntimeException) { } }
    }
}
