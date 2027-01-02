package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Process
import android.service.dreams.DreamService
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.ImageRequest
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.Scene
import com.olcayaksoy01.olcstream.data.SceneryStore
import com.olcayaksoy01.olcstream.isSmall
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ekran koruyucunun görüntüsü: internetten her gün yenilenen resimler, saat ve hava. */
@SuppressLint("ViewConstructor")
class SceneryView(private val app: OlcStreamApp, context: Context) : FrameLayout(context) {
    private val scope = MainScope()
    private val unit = resources.displayMetrics.density
    private fun label(size: Float, face: Typeface = Typeface.DEFAULT) = TextView(context).apply { setTextColor(Color.WHITE); textSize = size; typeface = face; setShadowLayer(8 * unit, 0f, unit, Color.BLACK) }
    private val pictures = List(2) { ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f } }
    private val clock = label(64f, Typeface.create("sans-serif-light", Typeface.NORMAL))
    private val date = label(20f)
    private val credit = label(12f).apply { alpha = 0.8f }
    private val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(clock); addView(date) }
    private var front = 0

    init {
        setBackgroundColor(Color.BLACK)
        pictures.forEach { addView(it, LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        val edge = (40 * unit).toInt()
        addView(box, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply { setMargins(edge, edge, edge, edge) })
        addView(credit, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(edge, edge, edge, edge) })
    }

    fun start() {
        scope.launch { while (true) { app.weather.refresh(); tell(); delay(15_000) } }
        scope.launch { show() }
    }

    private fun tell() {
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm", Locale.ROOT).format(now)
        val state = app.weather.state.value
        val weather = state.weather?.takeIf { state.isOn }?.let { "${it.symbol} ${state.temperatureText}  ${it.summary}" }
        date.text = listOfNotNull(SimpleDateFormat("d MMMM EEEE", AppLanguage.locale).format(now), weather).joinToString("   ")
    }

    private suspend fun show() {
        val store = SceneryStore(context)
        withContext(Dispatchers.IO) { store.takeKeys(context.getExternalFilesDir(null)) }
        var shown = 0
        while (true) {
            val scenes = store.scenes()
            for (scene in scenes) if (open(scene)) {
                shown++
                if (shown == 1) Log.i("OlcStream", "Ekran koruyucu: ${scenes.size} resim")
                delay(20_000)
            }
            // Resim yoksa yalnızca saat durur, bağlantı gelince resimler başlar.
            if (shown == 0) delay(60_000)
        }
    }

    private suspend fun open(scene: Scene): Boolean {
        // 1 GB bellekli televizyonda resim ekranın yarı boyuyla açılır.
        val (width, height) = if (context.isSmall) 1280 to 720 else 1920 to 1080
        val image = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(scene.address).size(width, height).build()).image ?: return false
        val (old, new) = pictures[front] to pictures[1 - front]
        front = 1 - front
        new.setImageDrawable(image.asDrawable(resources))
        new.bringToFront(); box.bringToFront(); credit.bringToFront()
        // Yazı hep aynı yerde durup ekranda iz bırakmasın.
        box.animate().translationY(if (front == 0) 0f else -24 * resources.displayMetrics.density).setDuration(FADE).start()
        credit.text = listOf(scene.title, scene.credit).filter { it.isNotEmpty() }.joinToString("\n"); credit.gravity = Gravity.END
        new.animate().alpha(1f).setDuration(FADE).withEndAction { old.alpha = 0f; old.setImageDrawable(null) }.start()
        return true
    }

    fun close() = scope.cancel()

    private companion object { const val FADE = 1_500L }
}

/** Televizyonun ekran koruyucusu. */
open class Screensaver : DreamService() {
    private var view: SceneryView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        view = SceneryView(app, this).also(::setContentView)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        view?.start()
    }

    override fun onDestroy() {
        view?.close()
        super.onDestroy()
        if (app.isScreensaver) Process.killProcess(Process.myPid())
    }

    companion object { const val PROCESS = ":koruyucu" }
}

/**
 * Uygulama açıkken boşta kalınınca çıkan ekran koruyucu. Bazı televizyonlar kendininkini hiç başlatmaz. Ses tuşlarından başka her tuş kapatır ve
 * başka iş yapmaz. `isDark`: resim ve saat yerine simsiyah ekran, radyo dinlerken.
 */
class IdleScreen(activity: Activity, app: OlcStreamApp, isDark: Boolean = false, onClose: () -> Unit) : Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {
    private val scenery = if (isDark) null else SceneryView(app, activity)
    private val scope = MainScope()

    init {
        setContentView(scenery ?: darkView(activity))
        setOnDismissListener { scenery?.close(); scope.cancel(); onClose() }
        scenery?.start()
        if (isDark) window?.let { window ->
            // Telefonun ekranı da kısılır. Televizyonun parlaklığına dokunulmaz.
            if (!activity.isTelevision()) window.attributes = window.attributes.apply { screenBrightness = 0f }
            // Radyo çalarken sistemin ekran koruyucusu araya girmez, susunca ekran kendiliğinden kapanabilir.
            scope.launch {
                app.radio.state.collect { if (it.station != null && !it.hasFailed) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
        }
    }

    /** Simsiyah ekran. Nasıl açılacağı baştaki birkaç saniye yazar. */
    private fun darkView(activity: Activity) = android.widget.FrameLayout(activity).apply {
        setBackgroundColor(Color.BLACK)
        contentDescription = tr("Karartılmış ekran")
        val note = android.widget.TextView(activity).apply {
            text = if (activity.isTelevision()) tr("Açmak için Exit tuşuna bas") else tr("Açmak için ekrana dokun")
            setTextColor(Color.GRAY)
            textSize = 20f
            gravity = android.view.Gravity.CENTER
        }
        addView(note)
        note.animate().alpha(0f).setStartDelay(4_000).setDuration(1_000).withEndAction { removeView(note) }.start()
    }

    /** Exit bazı kumandalarda Geri sayılır ve buraya tuş olarak düşmez. */
    @Deprecated("Deprecated in Java") override fun onBackPressed() = dismiss()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)) return super.dispatchKeyEvent(event)
        // Tuş bırakılınca kapanır, yoksa bırakılması alttaki sayfaya düşer.
        if (event.action == KeyEvent.ACTION_UP) dismiss()
        return true
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean { if (event.action == MotionEvent.ACTION_UP) dismiss(); return true }
}

/**
 * Android 9 ve öncesi için aynı ekran koruyucu. Kendi işleminde çalışır, kapanınca biter: kanal ve film listeleri bunun için belleğe alınmaz.
 * Android 10'dan beri sistem ekran koruyucunun penceresini uygulamanın ana işleminde açar, ayrı işlemdeki orada kapanır.
 */
class LightScreensaver : Screensaver()
