package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.content.Context
import com.olcayaksoy01.olcstream.isSmall
import android.graphics.Typeface
import android.os.Build
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.data.Enhance
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.Stability
import com.olcayaksoy01.olcstream.data.SubtitleStyle
import com.olcayaksoy01.olcstream.data.TextEdge
import com.olcayaksoy01.olcstream.data.TextFamily
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Android'in kendi çözücülerini kullanan oynatıcı. Hızlı açılır ve az pil harcar. */
@OptIn(UnstableApi::class)
class ExoEngine(private val context: Context, private val listener: Engine.Listener, override var options: PlayOptions = PlayOptions(), enhance: (() -> Enhance)? = null, holdsFocus: Boolean = true) : Engine, Player.Listener {
    private val source = OkHttpDataSource.Factory(Http.client.newBuilder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build())
    private val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(Renderers(context))
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(context, source),
                // Yayınların çoğunda anahtar kare seyrektir, ilk görüntü beklenmeden gelsin.
                DefaultExtractorsFactory().setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES).setConstantBitrateSeekingEnabled(true)))
        .setLoadControl(DefaultLoadControl.Builder().run {
            // Düşük gecikme yalnızca açılışı hızlandırır. Ön bellek yine dolar, yoksa zayıf Wi-Fi'da film sık sık bekler.
            val wait = options.waitSeconds * 1000
            val rest = if (context.isSmall) 5_000 else 2_500
            when {
                wait >= 10_000 -> setBufferDurationsMs(maxOf(30_000, wait), 90_000, wait, wait)
                options.startBuffer > 0 -> setBufferDurationsMs(30_000, 60_000, wait, maxOf(rest, wait))
                options.stability == Stability.Low -> setBufferDurationsMs(30_000, 60_000, 500, rest)
                else -> setBufferDurationsMs(30_000, 60_000, 1_000, rest)
            }
            // Varsayılan ön bellek 130 MB'a çıkar, küçük televizyonda uygulamanın bütün belleği o kadardır.
            if (context.isSmall) setTargetBufferBytes(28 shl 20).setPrioritizeTimeOverSizeThresholds(false)
            build()
        })
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), holdsFocus)
        // Ekran kapalıyken de ses sürsün.
        .setWakeMode(if (options.playsLocked) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(10_000)
        .build()
    private var view: PlayerView? = null
    private var fit = PictureFit.Fit

    init {
        player.addListener(this)
        // Görüntünün ekran kartından geçmesi yayın açılmadan belli olmalı, ayarın kendisi sonradan değişebilir.
        if (enhance != null) player.setVideoEffects(listOf(PictureEffect(enhance)))
    }

    override val name = "ExoPlayer"
    override val position get() = player.currentPosition
    override val duration get() = player.duration.takeIf { it != C.TIME_UNSET && !player.isCurrentMediaItemLive } ?: 0
    override val resolution get() = player.videoSize.let { if (it.width > 0) "${it.width}x${it.height}" else "" }

    override val isTooBig: Boolean get() = context.isSmall && player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.let { groups ->
        // Listede küçük bir karşılığı da varsa sorun boyuttan değildir.
        val sizes = groups.flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }.map { it.width * it.height }.filter { it > 0 }
        sizes.isNotEmpty() && sizes.all { it > Plan.LARGEST }
    }

    private var hasFrame = false
    /** Meşgul video çipi veya kısa süre yanıt vermeyen sunucu için bir kez yeniden denenir. */
    private var hasRetried = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val retry = Runnable { player.prepare() }
    override val hasPicture get() = hasFrame || !player.currentTracks.containsType(C.TRACK_TYPE_VIDEO)
    override fun onRenderedFirstFrame() { hasFrame = true }

    override fun open(url: String, startAt: Long, isLive: Boolean, agent: String) {
        source.setUserAgent(agent)
        hasFrame = false
        hasRetried = false
        handler.removeCallbacks(retry)
        val item = MediaItem.Builder().setUri(url)
        if (".m3u8" in url) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, isLive && options.liveText.isEmpty())
            .setPreferredAudioLanguages(*options.audioLanguage(isLive).let { if (it.isEmpty()) emptyArray() else arrayOf(it) })
            .setPreferredTextLanguages(*(if (isLive) options.liveText else options.subtitle.language).let { if (it.isEmpty()) emptyArray() else arrayOf(it) }).build()
        if (isLive || startAt <= 0) player.setMediaItem(item.build()) else player.setMediaItem(item.build(), startAt)
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seek(position: Long) = player.seekTo(position)

    override suspend fun close() {
        handler.removeCallbacks(retry)
        player.stop()
        player.clearMediaItems()
    }

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    override fun setVolume(volume: Float) { player.volume = volume }
    override val frames: Int? get() = player.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount }
    override fun release() { handler.removeCallbacks(retry); detach(); player.release() }

    override fun attach(container: FrameLayout) {
        detach()
        view = (LayoutInflater.from(context).inflate(R.layout.player_bare, container, false) as PlayerView).apply {
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            player = this@ExoEngine.player
            options.subtitle.let { style ->
                subtitleView?.setApplyEmbeddedStyles(false)
                subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * style.factor)
                subtitleView?.setStyle(CaptionStyleCompat(style.color.color.toInt(), ((style.ground.alpha * 255).toInt() shl 24), 0,
                    when (style.edge) { TextEdge.None -> CaptionStyleCompat.EDGE_TYPE_NONE; TextEdge.Shadow -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW; TextEdge.Outline -> CaptionStyleCompat.EDGE_TYPE_OUTLINE }, android.graphics.Color.BLACK, style.typeface()))
            }
        }.also { container.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        setFit(fit)
    }

    override fun detach() {
        val view = view ?: return
        view.player = null
        (view.parent as? ViewGroup)?.removeView(view)
        this.view = null
    }

    override fun setFit(fit: PictureFit) {
        this.fit = fit
        val view = view ?: return
        view.resizeMode = when (fit) {
            PictureFit.Crop -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            PictureFit.Stretch -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        val frame = view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
        when (fit) {
            PictureFit.Wide -> frame.setAspectRatio(16f / 9)
            PictureFit.Square -> frame.setAspectRatio(4f / 3)
            PictureFit.Cinema -> frame.setAspectRatio(21f / 9)
            else -> player.videoSize.let { if (it.height > 0) frame.setAspectRatio(it.width * it.pixelWidthHeightRatio / it.height) }
        }
    }

    override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
        // Görünüm oranı yayından alır, seçilen sabit oran yeniden uygulanır.
        view?.post { setFit(fit) }
        listener.onTracksChanged()
    }

    override fun onPlaybackStateChanged(state: Int) {
        when (state) {
            Player.STATE_READY -> listener.onReady()
            Player.STATE_BUFFERING -> listener.onBuffering()
            Player.STATE_ENDED -> listener.onEnded()
            else -> Unit
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onPlayingChanged(isPlaying)

    override fun onPlayerError(error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        // Adres yazılmaz, hesabın parolası içindedir.
        android.util.Log.w("OlcStream", "ExoPlayer: ${error.errorCodeName}")
        val isBusy = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED || error.errorCode == PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED
        if (!hasRetried && (isBusy || hasFrame && error.errorCode in 2000..2999 && !player.isCurrentMediaItemLive)) {
            hasRetried = true
            listener.onBuffering()
            handler.postDelayed(retry, 700)
            return
        }
        listener.onFailed(
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_TIMEOUT -> Failure.Unreachable
                in 2000..2999 -> Failure.Refused
                else -> Failure.Format
            })
    }

    override fun onTracksChanged(tracks: Tracks) {
        // Sınırını aşıyor denen biçim de denenir: televizyonun çipi 1080p filmi açar ama sorulunca açamam der. Gerçekten açamazsa hata gelir veya ilk kare hiç gelmez.
        // Telefonun çözemediği görüntü veya ses hata vermeden atlanır: ses gelir görüntü gelmez ya da tersi.
        val isUnplayable = listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { tracks.containsType(it) && !tracks.isTypeSupported(it, true) }
        if (isUnplayable) android.util.Log.w("OlcStream", "ExoPlayer açamadı: " + tracks.groups.filter { !it.isSupported(true) }.joinToString { it.getTrackFormat(0).let { format -> "${format.sampleMimeType} ${format.codecs} ${format.width}x${format.height}" } })
        if (isUnplayable) listener.onFailed(Failure.Format) else listener.onTracksChanged()
    }

    private fun tracks(type: Int) = player.currentTracks.groups.withIndex().filter { it.value.type == type }.flatMap { (index, group) ->
        (0 until group.length).filter { group.isTrackSupported(it, true) }.map { track ->
            val format = group.getTrackFormat(track)
            Track("$index:$track", languageName(format.language) ?: format.label ?: "", group.isTrackSelected(track))
        }
    }.mapIndexed { index, track -> if (track.label.isEmpty()) track.copy(label = tr("{1}. seçenek", index + 1)) else track }

    override val audioTracks get() = tracks(C.TRACK_TYPE_AUDIO)
    override val textTracks get() = tracks(C.TRACK_TYPE_TEXT)

    private fun select(id: String, type: Int) {
        val (group, track) = id.split(':').map(String::toInt)
        val target = player.currentTracks.groups.getOrNull(group) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(target.mediaTrackGroup, track)).build()
    }

    override fun selectAudio(id: String) = select(id, C.TRACK_TYPE_AUDIO)

    override fun selectText(id: String?) {
        if (id != null) return select(id, C.TRACK_TYPE_TEXT)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }
}

/**
 * Görüntüyü cihazın video çipi, çipin açamadığı sesi (AC-3, DTS…) FFmpeg çözer.
 * Yalnızca sesi yüzünden VLC'ye geçen film zayıf televizyonda donar, VLC görüntüyü de işlemciyle çözer.
 */
@OptIn(UnstableApi::class)
private class Renderers(context: Context) : DefaultRenderersFactory(context) {
    init { setEnableDecoderFallback(true); setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON) }
    override fun buildVideoRenderers(context: Context, mode: Int, selector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector, fallback: Boolean, handler: android.os.Handler,
        listener: androidx.media3.exoplayer.video.VideoRendererEventListener, joining: Long, out: ArrayList<androidx.media3.exoplayer.Renderer>) =
        super.buildVideoRenderers(context, EXTENSION_RENDERER_MODE_OFF, selector, fallback, handler, listener, joining, out)
}

internal fun SubtitleStyle.typeface(): Typeface {
    val base = when (family) { TextFamily.Standard -> Typeface.SANS_SERIF; TextFamily.Rounded -> Typeface.create("sans-serif-rounded", Typeface.NORMAL) ?: Typeface.SANS_SERIF; TextFamily.Serif -> Typeface.SERIF; TextFamily.Monospaced -> Typeface.MONOSPACE }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(base, weight.value, false) else Typeface.create(base, if (weight.value >= 600) Typeface.BOLD else Typeface.NORMAL)
}

/** "tur" → "Türkçe". */
internal fun languageName(code: String?): String? {
    if (code.isNullOrBlank() || code == "und") return null
    return Locale.forLanguageTag(code).getDisplayLanguage(AppLanguage.locale).takeIf { it.isNotEmpty() && it != code }?.replaceFirstChar { it.titlecase(AppLanguage.locale) } ?: code
}

/** "Türkçe" → "tr". Adı dil olmayan seçenekte boştur. */
internal fun languageCode(name: String): String? = listOf("tr", "en", "de", "fr", "es", "it", "ru", "ar").firstOrNull { code -> listOf(AppLanguage.locale, Locale.forLanguageTag("tr"), Locale.ENGLISH).any { name.contains(Locale.forLanguageTag(code).getDisplayLanguage(it), ignoreCase = true) } }
