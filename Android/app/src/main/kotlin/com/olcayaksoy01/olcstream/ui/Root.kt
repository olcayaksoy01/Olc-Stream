package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.PageSpot
import com.olcayaksoy01.olcstream.data.LiveOpening
import com.olcayaksoy01.olcstream.player.Status
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun Root(app: OlcStreamApp, navigator: Navigator, isInWindow: Boolean, openWindow: (() -> Unit)?) {
    // Film oynarken sayfalar kapanır, dönünce aynı yerden açılsın diye durumları burada tutulur.
    val holder = rememberSaveableStateHolder()
    val depths = remember { mutableMapOf<String, Int>() }
    val play by app.playback.state.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isTv = LocalIsTv.current
    val isPhone = !isTv && configuration.smallestScreenWidthDp < 600
    val savedTabs by app.extras.tabs.collectAsStateWithLifecycle()
    val tabs = Tab.shown(savedTabs)
    val tabPlaces = remember { Tab.entries.associateWith { FocusRequester() } }
    val menu = remember { MenuFocus() }
    var focusedTab by remember { mutableStateOf<Tab?>(null) }
    // Menüde yukarı ya da aşağı basıldı. Açılan sayfa kurulurken sistem kumandayı kısa süre menüye atar, o sırada üstünde durulan sekme kendiliğinden açılmasın.
    var browses by remember { mutableStateOf(false) }
    LaunchedEffect(focusedTab, navigator.tab) {
        // Başka sekmeye geçilirken ön izleme sayfadan önce kapanır, video çipini kapatmak geçişi bekletmesin.
        menu.isInMenu = focusedTab == navigator.tab
        val tab = focusedTab ?: return@LaunchedEffect
        if (!isTv || tab == navigator.tab || !browses) return@LaunchedEffect
        // Üstünden hızla geçilen sekmeler açılmaz, zayıf televizyon her sayfayı yüklemesin.
        delay(400)
        menu.holds = true
        navigator.open(tab)
    }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun enterPage(wait: Long = 150) {
        menu.holds = false
        menu.entries++
        // Sayfa daha yükleniyorsa ya da kumandanın yeri belli değilse sağdakine geçilir.
        scope.launch { delay(wait); if (focusedTab != null) focus.moveFocus(FocusDirection.Right); menu.isLost = false }
    }
    var leftAt by remember { mutableLongStateOf(0L) }
    fun menuEntered() {
        // Üstünde durulan kart veya düğme kaybolunca sistem kumandayı menüye atar. Sol tuşa basılmadıysa sayfaya geri dönülür.
        // Açılan alt sayfada kumandanın başlayacağı yer belli değilse de menüde kalınmaz, sayfanın ilk düğmesine geçilir.
        val place = menu.place
        val isSame = place?.second == navigator.page
        val isAccident = place != null && place.first == navigator.tab && (isSame || navigator.page != null) && SystemClock.uptimeMillis() - leftAt > 1_000
        menu.place = null
        if (isAccident) { menu.isLost = isSame; enterPage(if (isSame) 150 else 700) }
    }
    OpenLink(app, navigator)
    OpenStart(app, navigator)
    val look by app.library.look.collectAsStateWithLifecycle()
    LaunchedEffect(navigator.tab, look.radioEverywhere) { if (!look.radioEverywhere && navigator.tab != Tab.Radio) app.radio.stop() }
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val child by app.library.child.collectAsStateWithLifecycle()
    val isWatchingLive = play.isOn && play.isLive && !play.isFree && !child.isOn && navigator.tab == Tab.Live && navigator.page == null
    // Çocuk modunda kanal da film gibi doğrudan tam ekran açılır.
    val isWatchingTitle = play.isOn && (!play.isLive || play.isFree || child.isOn)
    // Telefon yan çevrilince canlı yayın bütün ekranı kaplar.
    val isFull = isWatchingTitle || (isWatchingLive && (navigator.isFull || (isPhone && isLandscape)))

    KeepAwake(play.status == Status.Playing || play.status == Status.Loading)
    FullScreen(isFull && !isInWindow, turns = isPhone && (isWatchingTitle || navigator.isFull))
    if (isInWindow && play.isOn) {
        VideoSurface(app.playback, Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val isChoosing by app.library.isChoosingProfile.collectAsStateWithLifecycle()
    if (isChoosing && !child.isOn) { ProfileChooser(app); return }
    if (isWatchingTitle) {
        menu.place = null
        BackHandler { app.playback.stop() }
        FullPlayer(app, openWindow, onClose = app.playback::stop)
        return
    }
    navigator.video?.let { (video, list) ->
        BackHandler { navigator.video = null }
        WebPlayerScreen(navigator, video, list)
        return
    }
    BackHandler(navigator.isFull && isWatchingLive) { navigator.leaveFull() }
    BackHandler(navigator.page != null) { navigator.back() }
    BackHandler(!child.isOn && navigator.page == null && !navigator.isFull && navigator.tab != Tab.Home) {
        menu.holds = false
        if (!navigator.returnToOrigin()) if (look.isClassic && navigator.tab == Tab.Live && (navigator.inFolder || app.playback.state.value.isLive)) navigator.openFolders() else navigator.open(Tab.Home)
    }

    val radio by app.radio.state.collectAsStateWithLifecycle()
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(radio.station != null) {
        // Radyonun bildirimi kilit ekranında görünsün diye ilk radyoda sorulur.
        if (radio.station != null && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val isWide = configuration.screenWidthDp >= 700 && !(isPhone && !isLandscape)
        // Sade ana sayfada çubuk durmaz, bölümlere kutulardan girilir.
        val isSimple by app.extras.isSimple.collectAsStateWithLifecycle()
        // Televizyonların bir kısmı görüntünün kenarlarını keser. Boşluk sonradan kaldırılınca Android 11'de görüntü eski boşluk
        // kadar kayık çiziliyor, bu yüzden tam ekrana geçerken sayfa baştan kurulur. Oynatıcı ayrı durduğu için yayın kesilmez.
        key(isTv && isFull) { Row(if (isTv && !isFull) Modifier.padding(horizontal = 28.dp, vertical = 18.dp) else Modifier) {
            if (isWide && !isFull && !child.isOn && !isSimple) NavigationRail(
                // Kumandayla menüye geçince hizadaki değil, açık sekme seçilir.
                Modifier.focusProperties { onEnter = { runCatching { tabPlaces[navigator.tab]?.requestFocus() } } }.onFocusChanged { if (!it.hasFocus) { menu.holds = false; focusedTab = null; browses = false } else if (isTv && menu.place != null) menuEntered() }
                    .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && (it.key == Key.DirectionUp || it.key == Key.DirectionDown)) browses = true; (isTv && it.key == Key.DirectionRight).also { isRight -> if (isRight && it.type == KeyEventType.KeyDown) enterPage() } }.focusGroup(), containerColor = MaterialTheme.colorScheme.background) {
                for (tab in tabs + listOf(Tab.Radio).filter { it !in tabs && tabs.size < Tab.MOST }) NavigationRailItem(
                    navigator.tab == tab, { if (isTv && navigator.tab == tab && navigator.page == null && navigator.isAtTop()) { menu.isLost = true; enterPage() } else { menu.holds = false; navigator.open(tab) } }, { Icon(tab.icon, null) },
                    Modifier.focusRequester(tabPlaces.getValue(tab)).onFocusChanged { if (it.isFocused) focusedTab = tab }.tvFocus(CardShape), label = { Text(tab.title, maxLines = 1) })
            }
            Column(if (isSimple && !isFull && !child.isOn) Modifier.navigationBarsPadding() else Modifier) {
                Box(Modifier.weight(1f).fillMaxWidth().onPreviewKeyEvent { if (it.key == Key.DirectionLeft) leftAt = SystemClock.uptimeMillis(); false }.onFocusChanged { if (it.hasFocus) menu.place = navigator.tab to navigator.page }) { 
                    val spot = if (isFull || child.isOn) PageSpot.Hidden else look.pageSpot
                    val row: @Composable () -> Unit = { ClockRow(app, navigator) }
                    CompositionLocalProvider(LocalMenuFocus provides menu, LocalUnderBar provides row.takeIf { spot == PageSpot.Top }) {
                        Column {
                            if (spot == PageSpot.AboveBar) ClockRow(app, navigator, Modifier.statusBarsPadding())
                            Box(Modifier.weight(1f).fillMaxWidth().then(if (spot == PageSpot.AboveBar) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)) { Content(app, navigator, holder, depths, isFull, child.isOn, openWindow) }
                            if (spot == PageSpot.Bottom && navigator.page == null) row()
                        }
                    }
                    if (isSimple && !isTv && !isFull && !child.isOn && navigator.tab != Tab.Home && navigator.page == null) Box(
                        Modifier.align(Alignment.BottomStart).padding(16.dp).size(52.dp).background(MaterialTheme.colorScheme.primary, CircleShape).tap(CircleShape) { navigator.open(Tab.Home) }, Alignment.Center) {
                        Icon(Tab.Home.icon, tr("Ana sayfa"), tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
                if (!isFull && !child.isOn && radio.station != null) RadioBar(app, radio, endsAtBottom = isWide)
                if (!isWide && !isFull && !child.isOn && !isSimple) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    for (tab in tabs) NavigationBarItem(
                        navigator.tab == tab || (tab == Tab.Discover && navigator.tab !in tabs), { if (look.isClassic && tab == Tab.Live && navigator.tab == tab && navigator.page == null) navigator.openFolders() else navigator.open(tab) }, { Icon(tab.icon, null) }, label = { Text(tab.title, maxLines = 1, softWrap = false, fontSize = if (tabs.size > 5) 10.sp else 12.sp) })
                }
            }
        } }
    }
    if (child.isOn) ChildClock(app, navigator)
    val tour = app.cardWindow.active
    if (isInWindow && tour != null) { CardWindowScreen(app, tour); return }
    // Sayfanın üstüne çizilsin diye sonda durur.
    if (!child.isOn && !isFull) NewContentSheet(app, navigator)
}

@Composable
private fun Content(app: OlcStreamApp, navigator: Navigator, holder: SaveableStateHolder, depths: MutableMap<String, Int>, isFull: Boolean, isChild: Boolean, openWindow: (() -> Unit)?) {
    val page = navigator.page
    // Geri dönünce listeler kaldığı yerde durur.
    val key = "${if (isChild) "cocuk" else navigator.tab}/${navigator.pages.size}/${page?.let { it::class.simpleName + it.hashCode() }}"
    // Kapatılan sayfa unutulur, yoksa yeni hesap eklerken öncekinin bilgileri dolu gelir.
    LaunchedEffect(key) {
        val depth = navigator.pages.size
        for (closed in depths.filter { it.key != key && it.value > 0 && it.value >= depth }.keys) {
            depths.remove(closed)
            holder.removeState(closed)
        }
        depths[key] = depth
    }
    holder.SaveableStateProvider(key) {
        val focus = rememberSaveable(saver = PageFocus.Saver) { PageFocus() }
        CompositionLocalProvider(LocalPageFocus provides focus) { when (page) {
            null -> if (isChild) ChildHome(app, navigator) else when (navigator.tab) {
                Tab.Home -> HomeScreen(app, navigator)
                Tab.Live -> {
                    val isPlaying by remember { app.playback.state.map { it.isLive }.distinctUntilChanged() }.collectAsStateWithLifecycle(app.playback.state.value.isLive)
                    if (LocalLook.current.isClassic && !navigator.inFolder && !isPlaying) LiveFolders(app, navigator) else LiveScreen(app, navigator, isFull, openWindow)
                }
                Tab.Movie -> LibraryScreen(app, navigator, MediaKind.Movie)
                Tab.Series -> LibraryScreen(app, navigator, MediaKind.Series)
                Tab.Discover -> DiscoverScreen(app, navigator)
                Tab.Radio -> RadioScreen(app, navigator)
                Tab.Cameras -> DiscoverPageScreen(app, navigator, DiscoverPlace.Cameras)
                Tab.Sports -> SportsScreen(app, navigator)
            }
            is Page.Stations -> StationsScreen(app, navigator, page.source)
            is Page.Shelf -> ShelfScreen(app, navigator, page)
            is Page.Title -> TitleScreen(app, navigator, page.item)
            is Page.Discover -> DiscoverPageScreen(app, navigator, page.place)
            is Page.Videos -> VideoListScreen(app, navigator, page.list)
            is Page.Films -> FreeFilmsScreen(app, navigator, page.genre)
            is Page.Official -> OfficialChannelScreen(app, navigator, page.channel)
            is Page.Province -> ProvinceScreen(app, navigator, page.name)
            is Page.Region -> RegionScreen(app, navigator, page.region)
            is Page.Picture -> CameraPictureScreen(navigator, page.camera)
            is Page.Site -> SiteScreen(navigator, page.title, page.address)
            Page.Weather -> WeatherScreen(app, navigator)
            Page.WeatherPlaces -> WeatherPlacesScreen(app, navigator)
            Page.WeatherSettings -> WeatherSettingsScreen(app, navigator)
            is Page.WeatherChart -> WeatherChartScreen(app, navigator, page.measure)
            Page.Climate -> ClimateScreen(app, navigator)
            Page.Moon -> MoonScreen(app, navigator)
            Page.Radar -> RadarScreen(app, navigator)
            Page.Sports -> SportsScreen(app, navigator)
            is Page.Matches -> MatchesScreen(app, navigator, page)
            Page.SportsSettings -> SportsSettingsScreen(app, navigator)
            is Page.Match -> MatchScreen(app, navigator, page.match)
            is Page.AllSeries -> AllSeriesScreen(app, navigator, page.kind)
            is Page.Series -> SeriesScreen(app, navigator, page)
            is Page.Arrange -> ArrangeScreen(app, navigator, page.section)
            is Page.Actor -> ActorScreen(app, navigator, page.name)
            is Page.Info -> InfoScreen(app, navigator, page.title)
            is Page.InfoShelf -> InfoShelfScreen(app, navigator, page.shelf)
            is Page.PlatformPage -> PlatformScreen(app, navigator, page.platform)
            Page.Stats -> StatsScreen(app, navigator)
            Page.Trakt -> TraktScreen(app, navigator)
            Page.TitleSettings -> TitleSettingsScreen(app, navigator)
            Page.HomeRows -> HomeRowsScreen(app, navigator)
            Page.HomeDesigns -> HomeDesignScreen(app, navigator)
            Page.ScreenDesigns -> ScreenDesignScreen(app, navigator)
            Page.Backgrounds -> BackgroundScreen(app, navigator)
            Page.Platforms -> PlatformsScreen(app, navigator)
            Page.Guide -> GuideScreen(app, navigator)
            Page.ChildSettings -> ChildSettingsScreen(app, navigator)
            Page.Alerts -> AlertSettingsScreen(app, navigator)
            Page.Followed -> FollowedScreen(app, navigator)
            Page.Calendar -> CalendarScreen(app, navigator)
            Page.Categories -> CategoriesScreen(app, navigator)
            Page.Tabs -> TabsScreen(app, navigator)
            Page.PlayerSettings -> PlayerSettingsScreen(app, navigator)
            Page.Connection -> ConnectionScreen(app, navigator)
            Page.OwnGuide -> OwnGuideScreen(app, navigator)
            Page.GuideCountries -> GuideCountriesScreen(app, navigator)
            Page.Compare -> CompareScreen(app, navigator)
            Page.Screens -> ScreensScreen(app, navigator)
            Page.Saved -> SavedScreen(app, navigator)
            Page.Search -> SearchScreen(app, navigator)
            Page.Settings -> SettingsScreen(app, navigator)
            is Page.AddAccount -> AddAccountScreen(app, navigator, page.editing)
            is Page.AccountInfo -> AccountScreen(app, navigator, page.id)
            Page.Import -> ImportScreen(app, navigator)
            Page.Backup -> BackupScreen(app, navigator)
            Page.Cloud -> CloudScreen(app, navigator)
            Page.Accounts -> AccountsScreen(app, navigator)
            Page.Addons -> AddonsScreen(app, navigator)
            Page.Players -> PlayersScreen(app, navigator)
            Page.Subtitles -> SubtitlesScreen(app, navigator)
            Page.Television -> TelevisionScreen(app, navigator)
            Page.Accessibility -> AccessibilityScreen(app, navigator)
            Page.About -> AboutScreen(navigator)
            Page.InfoBars -> InfoBarScreen(app, navigator)
            Page.HiddenWords -> HiddenWordsScreen(navigator)
            Page.Lists -> ListsScreen(navigator)
            Page.FavoriteOrder -> FavoriteOrderScreen(app, navigator)
            Page.Leagues -> LeaguesScreen(app, navigator)
            is Page.MatchFix -> MatchFixScreen(app, navigator, page.item)
            Page.Popular -> PopularScreen(app, navigator)
            is Page.Smart -> SmartListScreen(app, navigator, page.id)
            is Page.SmartEdit -> SmartEditScreen(navigator, page.list)
            Page.Profiles -> ProfilesScreen(app, navigator)
            is Page.ProfileEdit -> ProfileEditScreen(app, navigator, page.profile)
            Page.Appearance -> AppearanceScreen(app, navigator)
            Page.Language -> LanguageScreen(app, navigator)
            Page.Icons -> IconsScreen(app, navigator)
            Page.IconMenuPage -> IconMenuScreen(app, navigator)
            Page.SceneryKeys -> SceneryKeysScreen(app, navigator)
            Page.Widgets -> WidgetsScreen(app, navigator)
            Page.OnAir -> OnAirScreen(app, navigator)
        } }
    }
}

@Composable
private fun KeepAwake(isOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(isOn) {
        view.keepScreenOn = isOn
        onDispose { view.keepScreenOn = false }
    }
}

/** Saat ve gezinme çubuklarını gizler. `turns` telefonu yan çevirir. */
@Composable
private fun FullScreen(isOn: Boolean, turns: Boolean) {
    val activity: Activity = LocalActivity.current ?: return
    LaunchedEffect(isOn) {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isOn) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(turns) {
        if (turns) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        } else if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE) {
            // Telefon hâlâ yan tutuluyorken küçültülünce hemen yeniden büyümesin.
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            delay(3_000)
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

/** Seçildiyse uygulama Canlı'da açılır. Bildirimden ya da widget'tan gelindiyse oraya dokunulmaz. */
@Composable
private fun OpenStart(app: OlcStreamApp, navigator: Navigator) {
    LaunchedEffect(Unit) {
        if (navigator.hasStarted) return@LaunchedEffect
        navigator.hasStarted = true
        val opening = app.library.options.value.opening
        if (opening == LiveOpening.Home || navigator.link != null) return@LaunchedEffect
        app.library.isReady.first { it }
        val live = app.library.catalog(MediaKind.Live).value
        if (live.isEmpty || app.library.child.value.isOn || navigator.page != null || navigator.tab != Tab.Home || navigator.link != null) return@LaunchedEffect
        navigator.open(Tab.Live)
        when (opening) {
            LiveOpening.LastCategory -> navigator.liveSection = app.library.options.value.lastSection
            LiveOpening.FirstCategory -> navigator.liveSection = live.liveSections.firstOrNull()?.id
            LiveOpening.Favorites -> navigator.liveSection = LIVE_FAVORITES
            LiveOpening.LastChannel -> app.library.recentChannels.value.firstOrNull { live.item(it.id) != null }?.let(app.playback::playChannel)
            LiveOpening.Home -> Unit
        }
    }
}

/** Bildirimin veya widget'ın gösterdiği yeri, listeler okununca açar. */
@Composable
private fun OpenLink(app: OlcStreamApp, navigator: Navigator) {
    val isReady by app.library.isReady.collectAsStateWithLifecycle()
    val link = navigator.link
    LaunchedEffect(link, isReady) {
        if (link == null || !isReady || app.library.child.value.isOn) return@LaunchedEffect
        navigator.link = null
        val (place, id) = link.substringBefore(':') to link.substringAfter(':', "")
        if (place != "icerik" && app.playback.state.value.isOn) app.playback.stop()
        navigator.video = null
        when (place) {
            "icerik" -> MediaKind.entries.firstNotNullOfOrNull { app.library.catalog(it).value.item(id) }?.let { if (app.playback.state.value.isOn && it.kind != MediaKind.Live) app.playback.stop(); navigator.pages.clear(); navigator.open(it) }
            "hava" -> { navigator.pages.clear(); navigator.open(Page.Weather) }
            "radar" -> { navigator.pages.clear(); navigator.open(Page.Radar) }
            "ay" -> { navigator.pages.clear(); navigator.open(Page.Moon) }
            "spor" -> { navigator.pages.clear(); navigator.open(Page.Sports) }
            "yeni" -> { navigator.pages.clear(); navigator.open(Page.Shelf(MediaKind.Movie, ShelfKind.Newest, "", tr("Yeni eklenenler"))) }
            "kitaplik" -> { navigator.pages.clear(); navigator.open(Page.Saved) }
            "takip" -> { navigator.pages.clear(); navigator.open(Page.Followed) }
            "oneri" -> { navigator.pages.clear(); navigator.open(Page.Discover(DiscoverPlace.Suggestions)) }
            "takvim" -> { navigator.pages.clear(); navigator.open(Page.Calendar) }
            "sekme" -> Tab.entries.firstOrNull { it.name == id }?.let(navigator::open)
            "ucretsiz" -> { navigator.pages.clear(); navigator.open(Page.Discover(DiscoverPlace.Films)) }
        }
    }
}
