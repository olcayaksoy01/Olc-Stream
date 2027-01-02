package com.olcayaksoy01.olcstream
import android.app.Application
import android.content.Context
import android.os.Process
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.olcayaksoy01.olcstream.core.FreeContent
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.core.Plex
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.data.BackupStore
import com.olcayaksoy01.olcstream.data.Downloads
import com.olcayaksoy01.olcstream.data.Extras
import com.olcayaksoy01.olcstream.data.LanguageStore
import com.olcayaksoy01.olcstream.data.Library
import com.olcayaksoy01.olcstream.data.Notifier
import com.olcayaksoy01.olcstream.data.OpeningFilm
import com.olcayaksoy01.olcstream.data.PlatformIcons
import com.olcayaksoy01.olcstream.data.SceneryStore
import com.olcayaksoy01.olcstream.data.SportsStore
import com.olcayaksoy01.olcstream.data.StationSongs
import com.olcayaksoy01.olcstream.data.WeatherStore
import com.olcayaksoy01.olcstream.player.Plan
import com.olcayaksoy01.olcstream.player.Playback
import com.olcayaksoy01.olcstream.player.Preview
import com.olcayaksoy01.olcstream.player.Radio
import com.olcayaksoy01.olcstream.ui.Screensaver
import com.olcayaksoy01.olcstream.ui.isTelevision
import com.olcayaksoy01.olcstream.widget.PlayingWidget
import com.olcayaksoy01.olcstream.widget.RadioWidget
import com.olcayaksoy01.olcstream.widget.Widget
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

class OlcStreamApp : Application(), SingletonImageLoader.Factory {
    val library by lazy { Library.get(this) }
    val radio by lazy {
        Radio(this, { library.scope }) { id ->
            val catalog = library.catalog(MediaKind.Live).value
            val item = catalog.item(id) ?: return@Radio emptyList()
            // Radyo bu hesapta açılmazsa öteki hesaptaki denenir.
            (listOf(item) + catalog.variants(item)).distinctBy { it.id }.flatMap { one ->
                val urls = Plan.urls(one, library.account(one.account), library.options.value.hlsFirst)
                if (urls.any { it.startsWith(MediaServer.PENDING) }) library.server(one.account)?.streams(one, null).orEmpty() else urls
            }
        }
    }
    val free by lazy {
        fun read(name: String) = assets.open("$name.json").use { it.reader().readText() }
        FreeContent(read("ucretsiz-filmler"), read("ucretsiz-canli"), read("resmi-kanallar"))
    }
    val calendar by lazy { com.olcayaksoy01.olcstream.data.PhoneCalendar(this) }
    val weather by lazy { WeatherStore(this, MainScope()) }
    val sports by lazy { SportsStore(this, library, MainScope()) }
    val extras by lazy { Extras(this, library) }
    val notifier by lazy { Notifier(this) }
    val stills by lazy { com.olcayaksoy01.olcstream.player.Stills(this) }
    val downloads by lazy { Downloads(this, library) }
    val backup by lazy { BackupStore(this) }
    val cloud by lazy { com.olcayaksoy01.olcstream.data.CloudBackup(this) }
    val tvHome by lazy { com.olcayaksoy01.olcstream.data.TvHome(this) }
    val receiver by lazy { com.olcayaksoy01.olcstream.data.TvReceiver(this) }
    val preview by lazy { Preview(this) }
    val cardWindow = com.olcayaksoy01.olcstream.ui.CardWindow()
    /** Uygulamanın içinden açılan ekran koruyucu görünüyor, ön izleme durur. */
    val isResting = kotlinx.coroutines.flow.MutableStateFlow(false)
    val songs by lazy { StationSongs() }
    val platformIcons by lazy { PlatformIcons(this) }
    val playback by lazy {
        Playback(this, library) { extras.titles.value.info(it) }.also { playback ->
            playback.onStart = { radio.stop() }
            playback.beforeOpening = { preview.close() }
            playback.onWatch = extras::watching
            playback.onStop = extras::stopped
            playback.onSleep = { radio.stop() }
            radio.onStart = { playback.stop() }
        }
    }

    /** Açılış sahnesindeki televizyonda görünen yeni film. */
    val opening by lazy { OpeningFilm.takeNext(this) }
    /** Yeni film hazır değilse her açılışta sıradaki yayın. */
    val openingTurn by lazy { getSharedPreferences("acilis", MODE_PRIVATE).let { saved -> saved.getInt("acilisYayini", -1).plus(1).also { saved.edit().putInt("acilisYayini", it).apply() } } }

    /** Android 9 ve öncesinde ekran koruyucu ayrı işlemde çalışır, orada listeler okunmaz. */
    val isScreensaver by lazy { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).runningAppProcesses.orEmpty().any { it.pid == android.os.Process.myPid() && it.processName.endsWith(Screensaver.PROCESS) } }
    val scenery by lazy { SceneryStore(this) }

    /** YouTube'un uygulamasına geçerken kalınan yer, üç saat saklanır. */
    var leftPlace: String?
        get() = getSharedPreferences("acilis", MODE_PRIVATE).let { saved -> saved.getString("kalinanYer", null)?.takeIf { System.currentTimeMillis() - saved.getLong("kalinanSaat", 0) in 0..3 * 3_600_000L } }
        set(value) = getSharedPreferences("acilis", MODE_PRIVATE).edit().putString("kalinanYer", value).putLong("kalinanSaat", System.currentTimeMillis()).apply()

    /** Dil, adları sabit duran hiçbir tür okunmadan önce belli olmalıdır. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        com.olcayaksoy01.olcstream.data.Preload.start()
        com.olcayaksoy01.olcstream.data.LanguageStore.start(this)
    }

    override fun onCreate() {
        super.onCreate()
        if (isScreensaver) return
        library.scope.launch { OpeningFilm.prepareNext(this@OlcStreamApp) }
        // Otomatik yedeğin yeri ilk çıkıştan önce okunmuş olsun.
        backup
        library.onRefreshed = { if (!isTelevision()) Widget.refreshSoon(this); library.scope.launch { notifier.check() } }
        library.playingChannel = { playback.state.value.takeIf { it.isOn && it.isLive }?.item?.id }
        library.isWatching = { playback.state.value.isOn }
        // Televizyonda ana ekrana widget eklenemez.
        if (!isTelevision() && LanguageStore.isWidgetStale(this)) Widget.refreshSoon(this)
        // Keşfet ve Kamera listeleri ilk girişte sayfayı bekletmesin.
        library.scope.launch(Dispatchers.IO) { library.isReady.first { it }; free }
        if (!isTelevision()) library.scope.launch { radio.state.map { Triple(it.station?.id, it.isPlaying, it.song) }.distinctUntilChanged().drop(1).collect { Widget.refresh(this@OlcStreamApp, RadioWidget(), PlayingWidget()) } }
        if (!isTelevision()) library.scope.launch { merge(library.favorites.drop(1), library.recentChannels.drop(1), library.progress.drop(1), library.favoriteStations.drop(1)).collect { Widget.refreshSoon(this@OlcStreamApp) } }
    }

    /** Plex afişleri anahtar ister, anahtar yalnızca o sunucuya gider. */
    private val images by lazy {
        Http.client.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            val token = Plex.artworkTokens["${request.url.host}:${request.url.port}"]
            chain.proceed(request.newBuilder().apply {
                if (token != null) header("X-Plex-Token", token)
                // Harita ve Wikimedia, uygulamanın kendini tanıtmasını şart koşar. Yoksa harita yerine engel resmi gelir.
                if (NAMED_HOSTS.any { request.url.host == it || request.url.host.endsWith(".$it") }) header("User-Agent", "${Http.USER_AGENT}/${BuildConfig.VERSION_NAME} (Android)")
            }.build())
        }.build()
    }

    // İlk sürümün önbelleğinde harita yerine engel resimleri kalmıştır, klasörün adı bu yüzden değişti.
    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (isSmall) 0.08 else 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve(if (isScreensaver) "koruyucu" else "resimler").toOkioPath()).build() }
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { images })) }.crossfade(!isTelevision())
        // Televizyonda afiş yarı bellekle çizilir, saydamlığı olmayan resimde fark görülmez.
        .allowRgb565(isTelevision())
        // Zayıf televizyonda afişler bütün çekirdekleri tutmaz, gezinme akıcı kalır.
        .apply { if (isSmall) decoderCoroutineContext(Executors.newFixedThreadPool(2) { work -> Thread { Process.setThreadPriority(Process.THREAD_PRIORITY_LESS_FAVORABLE * 5); work.run() } }.asCoroutineDispatcher()) }
        .build()

    private companion object { val NAMED_HOSTS = listOf("openstreetmap.org", "wikimedia.org", "rainviewer.com") }
}

/** Belleği az cihaz, çoğu ucuz televizyon. Listeler, afişler ve oynatıcının ön belleği burada küçük tutulur, yoksa sistem uygulamayı kapatır. */
val Context.isSmall: Boolean get() = (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).let { it.isLowRamDevice || it.largeMemoryClass <= 256 }

val Context.app get() = applicationContext as OlcStreamApp
