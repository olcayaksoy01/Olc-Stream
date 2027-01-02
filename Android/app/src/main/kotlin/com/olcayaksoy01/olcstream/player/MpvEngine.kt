package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import com.olcayaksoy01.olcstream.data.Decoder
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.TextEdge
import com.olcayaksoy01.olcstream.isSmall
import dev.jdtech.mpv.MPVLib
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** mpv: biçimlerin neredeyse hepsini açar, altyazıyı en iyi o çizer. Android 8 ister. */
class MpvEngine(private val context: Context, private val listener: Engine.Listener, override var options: PlayOptions = PlayOptions()) : Engine, MPVLib.EventObserver, SurfaceHolder.Callback {
    private val main = Handler(Looper.getMainLooper())
    private val mpv = MPVLib.create(context) ?: throw IllegalStateException("mpv")
    private var view: SurfaceView? = null
    private var fit = PictureFit.Fit
    private var isOpen = false
    private var hasFrame = false
    private var isReleased = false
    private var place = 0L
    private var length = 0L
    private var volume = 1f
    private var speed = 1f

    // Kapatma ağ bağlantısını bekler, ana iş parçacığında yapılırsa ekran donar.
    private val closing = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    init {
        fun set(name: String, value: String) { mpv.setOptionString(name, value) }
        set("config", "no")
        set("profile", "fast")
        set("vo", "gpu")
        set("gpu-context", "android")
        set("opengl-es", "yes")
        set("ao", "audiotrack,opensles")
        // Taramalı görüntüyü düzeltmek için kareler işlemciden geçmelidir.
        set("hwdec", if (options.decoder == Decoder.Software) "no" else if (options.deinterlaces) "mediacodec-copy" else "mediacodec,mediacodec-copy")
        set("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1")
        if (options.deinterlaces) set("deinterlace", "yes")
        set("force-window", "no")
        set("idle", "yes")
        set("input-default-bindings", "no")
        set("sub-ass-override", "force")
        val size = (if (context.isSmall) 24 else 64) shl 20
        set("demuxer-max-bytes", "$size")
        set("demuxer-max-back-bytes", "${size / 4}")
        set("network-timeout", "15")
        val style = options.subtitle
        fun color(alpha: Int, rgb: Long) = "#%02X%06X".format(alpha, rgb and 0xFFFFFF)
        set("sub-color", color(255, style.color.color.toLong()))
        set("sub-font-size", "${(44 * style.factor).toInt()}")
        set("sub-bold", if (style.weight.value >= 600) "yes" else "no")
        set("sub-border-size", if (style.edge == TextEdge.Outline) "3" else "0")
        set("sub-shadow-offset", if (style.edge == TextEdge.Shadow) "2" else "0")
        if (style.ground.alpha > 0) { set("sub-border-style", "background-box"); set("sub-back-color", color((style.ground.alpha * 255).toInt(), 0)) }
        mpv.init()
        mpv.addObserver(this)
        mpv.observeProperty("paused-for-cache", FLAG)
        mpv.observeProperty("pause", FLAG)
        mpv.observeProperty("time-pos", DOUBLE)
        mpv.observeProperty("duration", DOUBLE)
        mpv.observeProperty("track-list/count", INTEGER)
    }

    override val name = "mpv"
    override val position get() = place
    override val duration get() = length
    override val resolution: String get() {
        if (!isOpen) return ""
        val width = mpv.getPropertyInt("video-params/w") ?: return ""
        return "${width}x${mpv.getPropertyInt("video-params/h") ?: return ""}"
    }
    override val hasPicture get() = hasFrame

    override fun open(url: String, startAt: Long, isLive: Boolean, agent: String) {
        // Seçilen dosya mpv'ye açık hâlde verilir, kapatmak ona kalır.
        val address = if (url.startsWith("content:")) {
            val file = try { context.contentResolver.openFileDescriptor(Uri.parse(url), "r") } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null }
            if (file == null) { main.post { listener.onFailed(Failure.Unreachable) }; return }
            "fdclose://${file.detachFd()}"
        } else url
        if (options.deinterlaces && context.isSmall) {
            // Zayıf televizyon filmi işlemciyle çözemez, film zaten taramalı olmaz.
            mpv.setPropertyString("hwdec", if (options.decoder == Decoder.Software) "no" else if (isLive) "mediacodec-copy" else "mediacodec,mediacodec-copy")
            mpv.setPropertyString("deinterlace", if (isLive) "yes" else "no")
        }
        place = startAt
        length = 0
        hasFrame = false
        isOpen = true
        mpv.setPropertyString("user-agent", agent)
        mpv.setPropertyString("start", if (startAt > 0 && !isLive) "${startAt / 1000.0}" else "none")
        mpv.setPropertyString("alang", codes(options.audioLanguage(isLive)))
        val text = if (isLive) options.liveText else options.subtitle.language
        mpv.setPropertyString("slang", codes(text))
        mpv.setPropertyString("sid", if (isLive && text.isEmpty()) "no" else "auto")
        val wait = options.waitSeconds
        mpv.setPropertyString("cache-pause-initial", if (wait > 0) "yes" else "no")
        mpv.setPropertyString("cache-pause-wait", if (wait > 0) "$wait" else "1")
        mpv.setPropertyBoolean("pause", false)
        mpv.command(arrayOf("loadfile", address))
        listener.onBuffering()
    }

    /** Dosyalarda dil kimi zaman iki, kimi zaman üç harflidir. */
    private fun codes(language: String) = if (language.isEmpty()) "" else listOf(language, try { java.util.Locale.forLanguageTag(language).isO3Language } catch (_: java.util.MissingResourceException) { language }).distinct().joinToString(",")

    override fun play() = mpv.setPropertyBoolean("pause", false)
    override fun pause() = mpv.setPropertyBoolean("pause", true)
    override fun seek(position: Long) { place = position; if (isOpen) mpv.command(arrayOf("seek", "${position / 1000.0}", "absolute")) }
    override fun setSpeed(speed: Float) { this.speed = speed; mpv.setPropertyDouble("speed", speed.toDouble()) }
    override fun setVolume(volume: Float) { this.volume = volume; mpv.setPropertyInt("volume", (volume * 100).toInt()) }

    override suspend fun close() {
        if (!isOpen) return
        isOpen = false
        withContext(closing) {
            mpv.command(arrayOf("stop"))
            withTimeoutOrNull(2_000) { while (mpv.getPropertyBoolean("idle-active") == false) delay(30) }
        }
    }

    override fun release() {
        detach()
        isOpen = false
        isReleased = true
        mpv.removeObserver(this)
        closing.executor.execute { mpv.destroy() }
        closing.close()
    }

    override fun attach(container: FrameLayout) {
        detach()
        view = SurfaceView(container.context).also {
            it.holder.addCallback(this)
            container.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        setFit(fit)
    }

    override fun detach() {
        val view = view ?: return
        this.view = null
        (view.parent as? ViewGroup)?.removeView(view)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (isReleased) return
        mpv.attachSurface(holder.surface)
        mpv.setOptionString("force-window", "yes")
        mpv.setPropertyString("vo", "gpu")
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) { if (!isReleased) mpv.setPropertyString("android-surface-size", "${width}x$height") }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (isReleased) return
        // Çizim bitmeden yüzey geri verilirse mpv çöker.
        mpv.setPropertyString("vo", "null")
        mpv.setOptionString("force-window", "no")
        mpv.detachSurface()
    }

    override fun setFit(fit: PictureFit) {
        this.fit = fit
        mpv.setPropertyString("keepaspect", if (fit == PictureFit.Stretch) "no" else "yes")
        mpv.setPropertyString("panscan", if (fit == PictureFit.Crop) "1" else "0")
        mpv.setPropertyString("video-aspect-override", when (fit) { PictureFit.Wide -> "16:9"; PictureFit.Square -> "4:3"; PictureFit.Cinema -> "21:9"; else -> "no" })
    }

    private fun tracks(type: String): List<Track> {
        if (!isOpen) return emptyList()
        return (0 until (mpv.getPropertyInt("track-list/count") ?: 0)).filter { mpv.getPropertyString("track-list/$it/type") == type }.mapIndexed { index, track ->
            val label = languageName(mpv.getPropertyString("track-list/$track/lang")) ?: mpv.getPropertyString("track-list/$track/title")?.ifEmpty { null } ?: tr("{1}. seçenek", index + 1)
            Track("${mpv.getPropertyInt("track-list/$track/id") ?: 0}", label, mpv.getPropertyBoolean("track-list/$track/selected") == true)
        }
    }

    override val audioTracks get() = tracks("audio")
    override val textTracks get() = tracks("sub")
    override fun selectAudio(id: String) = mpv.setPropertyString("aid", id)
    override fun selectText(id: String?) = mpv.setPropertyString("sid", id ?: "no")

    // mpv kendi iş parçacığından haber verir.
    private fun tell(work: () -> Unit) { main.post { if (isOpen) work() } }

    override fun event(eventId: Int) {
        if (eventId == PLAYBACK_RESTART) tell { hasFrame = true; listener.onReady(); listener.onPlayingChanged(true); listener.onTracksChanged() }
        if (eventId == VIDEO_RECONFIG) tell { listener.onTracksChanged() }
    }

    override fun eventEndFile(reason: Int, error: Int) {
        when (reason) {
            0 -> tell { listener.onEnded() }
            // -13: yayın açılamadı. Sunucunun reddi de bağlantı hatası da böyle bildirilir.
            4 -> tell { listener.onFailed(if (error == -13) Failure.Unreachable else Failure.Format) }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "paused-for-cache" -> tell { if (value) listener.onBuffering() else if (hasFrame) listener.onReady() }
            "pause" -> tell { if (hasFrame) listener.onPlayingChanged(!value) }
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) { "time-pos" -> tell { place = (value * 1000).toLong().coerceAtLeast(0) }; "duration" -> tell { length = (value * 1000).toLong() } }
    }

    override fun eventProperty(property: String, value: Long) { if (property == "track-list/count") tell { listener.onTracksChanged() } }

    companion object {
        /** Kitaplığı Android 7 açamaz. */
        val isAvailable get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isBroken
        private var isBroken = false

        /** mpv bu cihazda açılmıyorsa uygulama kapanmasın, yerini Android'in oynatıcısı alır. */
        fun orSystem(context: Context, listener: Engine.Listener, options: PlayOptions): Engine {
            if (isAvailable) try { return MpvEngine(context, listener, options) } catch (error: LinkageError) { giveUp(error) } catch (error: IllegalStateException) { giveUp(error) }
            return SystemEngine(context, listener, options)
        }
        private fun giveUp(error: Throwable) { isBroken = true; android.util.Log.w("OlcStream", "mpv açılmadı", error) }
        private const val FLAG = 3
        private const val INTEGER = 4
        private const val DOUBLE = 5
        private const val VIDEO_RECONFIG = 17
        private const val PLAYBACK_RESTART = 21
    }
}
