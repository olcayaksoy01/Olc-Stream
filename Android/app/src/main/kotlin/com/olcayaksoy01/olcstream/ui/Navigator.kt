package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.Theaters
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.olcayaksoy01.olcstream.core.CameraRegion
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.OfficialChannel
import com.olcayaksoy01.olcstream.core.Platform
import com.olcayaksoy01.olcstream.core.Profile
import com.olcayaksoy01.olcstream.core.SmartList
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.TitleShelf
import com.olcayaksoy01.olcstream.core.TrafficCamera
import com.olcayaksoy01.olcstream.core.WebVideo
import com.olcayaksoy01.olcstream.core.WebVideoList
import com.olcayaksoy01.olcstream.player.Playback

enum class Tab(val title: String, val icon: ImageVector) {
    Home(tr("Ana sayfa"), Icons.Outlined.Home), Live(tr("Canlı"), Icons.Outlined.Tv), Movie(tr("Film"), Icons.Outlined.Theaters),
    Series(tr("Dizi"), Icons.Outlined.VideoLibrary), Discover(tr("Keşfet"), Icons.Outlined.Explore), Radio(tr("Radyo"), Icons.Outlined.Radio),
    Cameras(tr("Kamera"), Icons.Outlined.Videocam), Sports(tr("Spor"), Icons.Outlined.SportsSoccer);

    companion object {
        const val MOST = 8
        /** iPhone'daki sıra. Keşfet orada olduğu gibi ana sayfanın üstünden açılır. */
        private val standard = listOf(Home, Live, Movie, Series, Radio, Cameras, Sports)
        fun shown(saved: List<String>?): List<Tab> = saved?.mapNotNull { name -> entries.firstOrNull { it.name == name } }?.distinct()?.take(MOST)?.ifEmpty { null }?.let { if (Home in it) it else listOf(Home) + it } ?: standard
    }
}

sealed interface Page {
    data class Shelf(val kind: MediaKind, val shelf: ShelfKind, val id: String, val title: String) : Page
    data class Title(val item: MediaItem) : Page
    data class Discover(val place: DiscoverPlace) : Page
    data class Videos(val list: WebVideoList) : Page
    data class Films(val genre: String) : Page
    data class Official(val channel: OfficialChannel) : Page
    data class Province(val name: String) : Page
    data class Region(val region: CameraRegion) : Page
    data class Picture(val camera: TrafficCamera) : Page
    data class Site(val title: String, val address: String) : Page
    /** Bir ülkenin, türün ya da IPTV kategorisinin radyoları. */
    data class Stations(val source: RadioSource) : Page
    data object Weather : Page
    data object WeatherPlaces : Page
    data object WeatherSettings : Page
    /** `measure`: ilk açılan ölçü. */
    data class WeatherChart(val measure: String = "") : Page
    data object Climate : Page
    data object Moon : Page
    data object Radar : Page
    data object Sports : Page
    data object SportsSettings : Page
    /** Bir ligin ya da takımın maçları. İkisi de boşsa seçili liglerin bütün maçları. */
    data class Matches(val league: com.olcayaksoy01.olcstream.core.SportsLeague? = null, val team: com.olcayaksoy01.olcstream.core.SportsTeam? = null) : Page
    data class Match(val match: SportsMatch) : Page
    data class AllSeries(val kind: MediaKind) : Page
    data class Series(val kind: MediaKind, val id: String, val title: String) : Page
    data class Arrange(val section: String) : Page
    data object Guide : Page
    data class Actor(val name: String) : Page
    data class Info(val title: TitleInfo) : Page
    data class InfoShelf(val shelf: TitleShelf) : Page
    data class PlatformPage(val platform: Platform) : Page
    data object Stats : Page
    data object Trakt : Page
    data object TitleSettings : Page
    data object HomeRows : Page
    data object HomeDesigns : Page
    data object ScreenDesigns : Page
    data object Backgrounds : Page
    data object Platforms : Page
    data object ChildSettings : Page
    data object Alerts : Page
    data object Followed : Page
    data object Calendar : Page
    data object Categories : Page
    data object Tabs : Page
    data object PlayerSettings : Page
    data object Connection : Page
    data object OwnGuide : Page
    data object GuideCountries : Page
    data object Compare : Page
    data object Screens : Page
    data object Saved : Page
    data object Search : Page
    data object Settings : Page
    data class AddAccount(val editing: String? = null) : Page
    data class AccountInfo(val id: String) : Page
    data object Import : Page
    data object Accounts : Page
    data object Addons : Page
    data object Players : Page
    data object Subtitles : Page
    data object Television : Page
    data object Accessibility : Page
    data object About : Page
    data object Profiles : Page
    data object HiddenWords : Page
    data object Lists : Page
    data object Popular : Page
    data object FavoriteOrder : Page
    data object Leagues : Page
    data object InfoBars : Page
    data class MatchFix(val item: MediaItem) : Page
    data class Smart(val id: String) : Page
    data class SmartEdit(val list: SmartList) : Page
    data class ProfileEdit(val profile: Profile) : Page
    data object Backup : Page
    data object Cloud : Page
    data object Appearance : Page
    data object Language : Page
    data object Icons : Page
    data object IconMenuPage : Page
    data object SceneryKeys : Page
    data object Widgets : Page
    data object OnAir : Page
}

enum class DiscoverPlace(val title: String) {
    Films(tr("Ücretsiz filmler")), Channels(tr("Ücretsiz canlı TV")), Broadcasts(tr("YouTube canlı yayınları")), Official(tr("Resmî YouTube kanalları")), Cameras(tr("Kameralar")),
    Suggestions(tr("Ne izlesem?")), Apps(tr("Uygulamalarım")),
}

enum class ShelfKind { Genre, Category, Newest, Favorites, History }

/** Açık sekme ve üstündeki sayfalar. */
class Navigator(private val playback: Playback) {
    var tab by mutableStateOf(Tab.Home)
    val pages = mutableStateListOf<Page>()
    /** Canlı yayın bütün ekranı kaplıyor. */
    var isFull by mutableStateOf(false)
    /** Televizyon, başka uygulama açıkken Olc Stream'i bellekten atabilir. Dönünce kalınan sekme açılır, yayın başlatılmaz. */
    fun restore(name: String?) {
        tab = Tab.entries.firstOrNull { it.name == name && it != Tab.Live } ?: return
        hasStarted = true
    }

    /** YouTube'un uygulaması açılırken kalınan yer. Televizyonun belleği yetmeyince sistem Olc Stream'i kapatır, yeniden açılınca buraya dönülür. */
    fun savedPlace(): String {
        val format = com.olcayaksoy01.olcstream.core.lenientJson
        return (listOf(tab.name) + pages.mapNotNull { page ->
            when (page) {
                is Page.Discover -> "kesfet:${page.place.name}"
                is Page.Province -> "il:${page.name}"
                is Page.Videos -> "liste:" + format.encodeToString(WebVideoList.serializer(), page.list)
                else -> null
            }
        }).joinToString("\n")
    }

    fun openSaved(place: String) {
        val lines = place.split('\n')
        restore(lines.first())
        for (line in lines.drop(1)) {
            val value = line.substringAfter(':')
            when (line.substringBefore(':')) {
                "kesfet" -> DiscoverPlace.entries.firstOrNull { it.name == value }?.let { pages += Page.Discover(it) }
                "il" -> pages += Page.Province(value)
                "liste" -> try { pages += Page.Videos(com.olcayaksoy01.olcstream.core.lenientJson.decodeFromString(WebVideoList.serializer(), value)) } catch (_: kotlinx.serialization.SerializationException) { }
            }
        }
    }

    /** Açılış seçimi bir kez uygulanır. */
    var hasStarted = false
    /** Canlı'da seçilen kategori. */
    var liveSection by mutableStateOf<String?>(null)
    /** Klasik arayüzde Canlı'da bir klasöre girildi. */
    var inFolder by mutableStateOf(false)
    /** Klasörün ilk kanalı sayfa açılınca başlar. */
    var startsFolder = false
    fun openFolder(section: String) { liveSection = section; inFolder = true; startsFolder = true }
    fun openFolders() { inFolder = false; if (playback.state.value.isLive) playback.stop() }
    /** Açık YouTube videosu ve geldiği liste. */
    var video by mutableStateOf<Pair<WebVideo, WebVideoList>?>(null)
    val page get() = pages.lastOrNull()

    fun open(page: Page) { if (this.page != page) pages += page }
    fun back() { pages.removeLastOrNull() }
    private fun <T> MutableList<T>.removeLastOrNull() { if (isNotEmpty()) removeAt(lastIndex) }

    /** Kanalın seçildiği yer. Geri tuşu oraya döner. */
    private var origin by mutableStateOf<Pair<Tab, List<Page>>?>(null)

    /** Tam ekrandan geri basınca Canlı'da durulmaz, kanalın açıldığı sayfaya dönülür. */
    private var isVisiting = false

    /** Kanalı tam ekran açar. Görüntü yalnızca Canlı'da çizilir, bu yüzden önce oraya geçilir. */
    fun watch(channel: MediaItem) {
        open(channel)
        isVisiting = true
        isFull = true
    }

    fun leaveFull() {
        isFull = false
        if (isVisiting) { isVisiting = false; returnToOrigin() }
    }

    /** Kanal başka bir sayfadan açıldıysa o sayfaya döner. */
    fun returnToOrigin(): Boolean {
        val (from, old) = origin ?: return false
        origin = null
        if (tab != Tab.Live) return false
        if (from != Tab.Live) open(from)
        pages += old
        return true
    }

    /** Açık sekmeye yeniden basılınca artar, sayfa başa döner. */
    var topTaps by mutableIntStateOf(0); private set
    /** Görünen sayfa başında mı. */
    var isAtTop = { true }

    fun open(tab: Tab) {
        if (this.tab == tab && page == null) topTaps++
        origin = null
        isVisiting = false
        pages.clear()
        if (tab != Tab.Live && playback.state.value.isLive) playback.stop()
        this.tab = tab
    }

    /** Bildirimden veya widget'tan gelinen yer. Liste hazır olunca `Root` açar. */
    var link by mutableStateOf<String?>(null)

    fun open(item: MediaItem) {
        if (item.kind == MediaKind.Live) {
            origin = if (tab != Tab.Live || pages.isNotEmpty()) tab to pages.toList() else null
            pages.clear()
            tab = Tab.Live
            playback.playChannel(item)
        } else {
            open(Page.Title(item))
        }
    }
}
