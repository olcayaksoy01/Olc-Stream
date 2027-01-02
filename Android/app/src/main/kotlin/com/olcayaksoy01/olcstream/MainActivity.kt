package com.olcayaksoy01.olcstream
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.AppIcon
import com.olcayaksoy01.olcstream.data.CodePages
import com.olcayaksoy01.olcstream.data.IconMenu
import com.olcayaksoy01.olcstream.data.Notifier
import com.olcayaksoy01.olcstream.player.Status
import com.olcayaksoy01.olcstream.ui.CardWindow
import com.olcayaksoy01.olcstream.ui.IdleScreen
import com.olcayaksoy01.olcstream.ui.LocalIsTv
import com.olcayaksoy01.olcstream.ui.Navigator
import com.olcayaksoy01.olcstream.ui.OlcTheme
import com.olcayaksoy01.olcstream.ui.OpeningScene
import com.olcayaksoy01.olcstream.ui.Root
import com.olcayaksoy01.olcstream.ui.isDark
import com.olcayaksoy01.olcstream.ui.isTelevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val navigator by lazy { Navigator(app.playback) }
    private var isInWindow by mutableStateOf(false)
    private var showsOpening by mutableStateOf(false)
    private val isTelevision by lazy { isTelevision() }
    // Televizyonda küçük pencere açılmaz, ana ekrana dönünce yayın kapanır.
    private val hasPictureInPicture by lazy {
        !isTelevision && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifier.LINK)?.let { navigator.link = it }
        intent.dataString?.let(app.cloud::answer)
    }

    private val outside = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { app.playback.outside.returned(it.resultCode, it.data) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app.playback.outside.launcher = { outside.launch(it) }
        intent.dataString?.let(app.cloud::answer)
        if (isTelevision()) lifecycleScope.launch(Dispatchers.IO) { (application as OlcStreamApp).scenery.takeKeys(getExternalFilesDir(null)) }
        // Ekran dönünce yerinde duran bellekteki sayfa bozulmaz.
        if (savedInstanceState != null && !wasOpened) navigator.restore(savedInstanceState.getString(TAB))
        if (savedInstanceState == null) intent.getStringExtra(Notifier.LINK)?.let { navigator.link = it }
        // YouTube'dayken kapanmışsa kamera sayfasına dönülür, animasyon beklenmez.
        val left = (application as OlcStreamApp).leftPlace?.takeIf { navigator.link == null && !wasOpened }
        left?.let(navigator::openSaved)
        if (com.olcayaksoy01.olcstream.data.Reset.wasDone(this)) android.widget.Toast.makeText(this, tr("Ayarlar ilk haline döndü."), android.widget.Toast.LENGTH_LONG).show()
        // Bildirimden gelen beklemez, cihazda animasyonlar kapalıysa da gösterilmez.
        showsOpening = left == null && savedInstanceState == null && !wasOpened && navigator.link == null && app.library.look.value.opensWithFilm &&
            android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0
        wasOpened = true
        if (app.library.settings.value.isTv ?: isTelevision) lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { watchIdle() } }
        app.notifier.arm()
        app.notifier.schedule()
        setContent {
            val settings by app.library.settings.collectAsStateWithLifecycle()
            val look by app.library.look.collectAsStateWithLifecycle()
            val isDark = settings.isDark(look)
            SideEffect {
                val bars = if (isDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            OlcTheme(settings, look, isDark) {
                // Kaydırılan her liste bunu sorar, yanıtı her seferinde sistemden sorulup bulunuyordu.
                // Arapça sağdan sola dizilir. Televizyonda kumandanın sağ ve sol tuşları şaşmasın diye yerleşim değişmez.
                val isTv = settings.isTv ?: isTelevision
                val direction = if (AppLanguage.current.isRightToLeft && !isTv) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides direction, LocalIsTv provides isTv, LocalBringIntoViewSpec provides LocalBringIntoViewSpec.current) {
                    Root(app, navigator, isInWindow, if (hasPictureInPicture) ::enterWindow else null)
                    if (showsOpening) OpeningScene(app) { showsOpening = false }
                }
            }
        }
        if (hasPictureInPicture) {
            app.cardWindow.open = ::enterWindow
            ContextCompat.registerReceiver(this, windowButtons, IntentFilter(WINDOW_BUTTON), ContextCompat.RECEIVER_NOT_EXPORTED)
            // Android 12 ve sonrasında ana ekrana dönünce küçük pencere kendiliğinden açılır.
            lifecycleScope.launch {
                combine(app.playback.state, app.library.options, snapshotFlow { app.cardWindow.run { Triple(armed != null, active, active?.isHeld) } }) { play, options, cards ->
                    Triple(options.window && (play.status == Status.Playing || (!play.isOn && cards.first)), play.resolution, cards)
                }.distinctUntilChanged().collect { setPictureInPictureParams(windowParams(opensItself = it.first)) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(TAB, navigator.tab.name)
    }

    private companion object { const val TAB = "sekme"; const val WINDOW_BUTTON = "com.olcayaksoy01.olcstream.PENCERE"; /** Animasyon uygulama bellekte durdukça bir kez oynar. */ var wasOpened = false }

    private fun windowParams(opensItself: Boolean = false): PictureInPictureParams {
        val size = app.playback.state.value.resolution.split('x').mapNotNull { it.toIntOrNull() }
        // Android yalnızca 1:2.39 ile 2.39:1 arasındaki oranları kabul eder.
        val ratio = if (size.size == 2 && size[1] > 0 && size[0].toFloat() / size[1] in 0.45f..2.35f) Rational(size[0], size[1]) else Rational(16, 9)
        return PictureInPictureParams.Builder().setAspectRatio(ratio)
            .setActions(app.cardWindow.active?.takeIf { !app.playback.state.value.isOn }?.let(::windowActions).orEmpty())
            .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(opensItself) }.build()
    }

    /** Kartların penceresindeki düğmeler. Kalınan kartta pencereden dönülünce o yayının sayfası açılır. */
    private fun windowActions(tour: CardWindow.Tour) = listOf(
        Triple(-1, tr("Önceki"), R.drawable.pencere_onceki),
        if (tour.isHeld) Triple(0, tr("Geçişi sürdür"), R.drawable.pencere_surdur) else Triple(0, tr("Geçişi durdur"), R.drawable.pencere_dur),
        Triple(1, tr("Sıradaki"), R.drawable.pencere_sonraki)).map { (step, title, icon) ->
        val intent = Intent(WINDOW_BUTTON).setPackage(packageName).putExtra(WINDOW_BUTTON, step)
        RemoteAction(Icon.createWithResource(this, icon), title, title, PendingIntent.getBroadcast(this, step, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    private val windowButtons = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val tour = app.cardWindow.active ?: return
            val step = intent.getIntExtra(WINDOW_BUTTON, 0)
            if (step == 0) tour.isHeld = !tour.isHeld else tour.move(step)
        }
    }

    private fun enterWindow() { if (hasPictureInPicture) enterPictureInPictureMode(windowParams()) }

    private fun enterWindow(tour: CardWindow.Tour) {
        app.cardWindow.active = tour
        lifecycleScope.launch {
            // Yavaş telefon ilk isteği geri çevirebilir.
            repeat(3) { turn ->
                if (turn > 0) kotlinx.coroutines.delay(500)
                if (isInPictureInPictureMode || runCatching { enterPictureInPictureMode(windowParams()) }.getOrDefault(false)) return@launch
            }
            app.cardWindow.active = null
            android.widget.Toast.makeText(this@MainActivity, tr("Küçük pencere açılamadı"), android.widget.Toast.LENGTH_LONG).show()
        }
    }


    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || !app.library.options.value.window) return
        val play = app.playback.state.value
        if (play.status == Status.Playing) enterWindow() else if (!play.isOn) app.cardWindow.armed?.let(::enterWindow)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val cards = app.cardWindow
        if (isInPictureInPictureMode) { if (cards.active == null && !app.playback.state.value.isOn) cards.active = cards.armed }
        else {
            // Pencere kapatıldıysa uygulama arkadadır, büyütüldüyse öndedir.
            cards.active?.let { tour -> if (tour.isHeld && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) navigator.open(tour.item) }
            cards.active = null
        }
        isInWindow = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        AppIcon.isOpen = true
        app.playback.enterForeground()
        if (isSmall) { Pace.touchedAt = System.nanoTime(); CodePages.read(applicationContext) }
        app.library.expireRecents()
        app.library.refreshIfStale()
        app.extras.entered()
        if ((app.library.settings.value.isTv ?: isTelevision) && app.library.look.value.receives) app.receiver.start()
    }

    override fun onStop() {
        super.onStop()
        // Küçük pencere kapatılınca da buraya gelinir, ses arkada kalmaz.
        if (!isChangingConfigurations) {
            app.playback.enterBackground()
            app.preview.stop()
            app.extras.left()
            // Kendiliğinden başlayan radyo televizyonun ana ekranında sürmez.
            if (isTelevision() && app.radio.isAutomatic) app.radio.stop()
            if (app.library.settings.value.isTv ?: isTelevision) app.receiver.close()
            app.tvHome.send()
            AppIcon.isOpen = false
            AppIcon.settle(app)
            IconMenu.publish(app)
            app.backup.refreshIfOn()
            app.cloud.refreshIfOn()
        }
    }

    private var touchedAt = 0L
    private var idle: IdleScreen? = null

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        touchedAt = SystemClock.elapsedRealtime()
        if (isSmall) Pace.touchedAt = System.nanoTime()
        return super.dispatchKeyEvent(event)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        touchedAt = SystemClock.elapsedRealtime()
    }

    /** Ekran koruyucuyu hemen açar. `isDark`: simsiyah ekran. */
    fun rest(isDark: Boolean = false) {
        if (idle != null) return
        app.isResting.value = true
        idle = IdleScreen(this, app, isDark) { idle = null; app.isResting.value = false; touchedAt = SystemClock.elapsedRealtime() }.also { it.show() }
    }

    /** Ekranda yayın yokken boşta kalınırsa ekran koruyucuyu açar, telefondan yayın gönderilirse kapatır. */
    private suspend fun watchIdle() {
        touchedAt = SystemClock.elapsedRealtime()
        // Denemede beş dakika beklenmesin diye adb ile kısaltılabilir.
        val limit = try { Settings.Global.getInt(contentResolver, "olcstream_bosta", 300) } catch (_: SecurityException) { 300 } * 1000L
        try {
            while (true) {
                delay(2_000)
                val isOn = app.playback.state.value.isOn
                if (isOn) { touchedAt = SystemClock.elapsedRealtime(); idle?.dismiss() }
                else if (idle == null && app.library.look.value.rests && SystemClock.elapsedRealtime() - touchedAt > limit) {
                    rest()
                    Log.i("OlcStream", "Boşta ekran koruyucusu açıldı")
                }
            }
        } finally { idle?.dismiss() }
    }

    override fun onDestroy() {
        if (hasPictureInPicture) unregisterReceiver(windowButtons)
        super.onDestroy()
        if (isFinishing) app.playback.stop()
    }
}
