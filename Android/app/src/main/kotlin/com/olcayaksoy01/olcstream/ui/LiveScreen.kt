package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ScreenDesign
import com.olcayaksoy01.olcstream.core.has
import com.olcayaksoy01.olcstream.core.placeOf
import com.olcayaksoy01.olcstream.data.Names
import com.olcayaksoy01.olcstream.data.OrderMode
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.data.shownTitle
import com.olcayaksoy01.olcstream.player.Status
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

internal const val LIVE_FAVORITES = "favoriler"
private const val FAVORITES = LIVE_FAVORITES
internal const val LIVE_RECENTS = "sonIzlenenler"
private const val RECENTS = LIVE_RECENTS

/** Kategoriler üstte yana kayar, kanala dokununca görüntü listenin üstünde açılır. */
@Composable
fun LiveScreen(app: OlcStreamApp, navigator: Navigator, isFull: Boolean, openWindow: (() -> Unit)?) {
    val library = app.library
    val catalog by library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val favorites by library.favorites.collectAsStateWithLifecycle()
    val recents by library.recentChannels.collectAsStateWithLifecycle()
    val play by app.playback.state.collectAsStateWithLifecycle()
    val settings by library.settings.collectAsStateWithLifecycle()
    val isRefreshing by library.isRefreshing.collectAsStateWithLifecycle()

    val own = remember(favorites) { favorites.filter { it.kind == MediaKind.Live } }
    val chips = remember(catalog, own, recents) {
        buildList {
            if (own.isNotEmpty()) add(Catalog.Section(FAVORITES, tr("Favoriler"), own))
            if (recents.isNotEmpty()) add(Catalog.Section(RECENTS, tr("Son izlenenler"), recents))
            addAll(catalog.liveSections)
        }
    }
    // Başka sayfadan açılan kanalın kategorisi seçili gelir.
    val playingId = play.item?.id?.takeIf { play.isLive }
    // On binlerce kanal içinde arama, oynatıcının her haberinde yinelenmesin.
    val section = remember(chips, navigator.liveSection, playingId) {
        chips.firstOrNull { it.id == navigator.liveSection }
            ?: playingId?.let { id -> catalog.liveSections.firstOrNull { section -> section.items.has(id) } }
            ?: catalog.liveSections.firstOrNull() ?: chips.firstOrNull()
    }
    val order by library.order.collectAsStateWithLifecycle()
    val isOwnSection = section != null && section.id != FAVORITES && section.id != RECENTS
    val arranged = remember(section, order) { if (section != null && isOwnSection) order.arranged(section) else section?.items.orEmpty() }
    val channels by rememberUpdatedState(arranged)

    // Duran görüntüden gidilen yöne doğru çıkılır.
    val direction = remember { intArrayOf(1) }
    fun step(by: Int) {
        direction[0] = if (by < 0) -1 else 1
        val list = channels
        if (list.isEmpty()) return
        val index = list.placeOf(app.playback.state.value.item?.id)
        app.playback.playChannel(list[if (index < 0) 0 else Math.floorMod(index + by, list.size)])
    }

    var programmes by remember { mutableStateOf<List<Programme>>(emptyList()) }
    LaunchedEffect(playingId) {
        programmes = emptyList()
        val item = app.playback.state.value.item ?: return@LaunchedEffect
        // Kanallar arasında hızlı gezerken her birinin akışı sorulmaz.
        delay(700)
        while (true) { programmes = library.programmes(item); delay(5 * 60_000) }
    }
    // Duran duyuru gösteren kanalda beklenmez: önce aynı kanalın başka yayını, yoksa sıradaki kanal.
    LaunchedEffect(playingId, play.source, play.status) {
        val channel = play.item ?: return@LaunchedEffect
        if (playingId == null || play.isFree || play.status != Status.Playing || app.stills.isKnown(channel.id) || catalog.liveSections.firstOrNull { it.id == LiveGroup.Radio.name }?.items?.has(channel.id) == true) return@LaunchedEffect
        if (!app.stills.watch(app.playback, app.playback.hasOtherSource)) return@LaunchedEffect
        if (app.playback.skipSource()) return@LaunchedEffect
        if (!app.stills.found(channel.id)) return@LaunchedEffect
        Toast.makeText(app, tr("{1} duran bir görüntü gösteriyor, sıradakine geçildi. Kalmak için ona yeniden gir.", channel.shownName), Toast.LENGTH_LONG).show()
        step(direction[0])
    }
    val now = rememberSeconds()
    val current = programmes.firstOrNull { now in it.start until it.end }
    val programmeText by rememberUpdatedState(current?.let { "${hour(it.start)}  ${it.title}" })
    val resize = { if (isFull) navigator.leaveFull() else navigator.isFull = true }
    val currentResize by rememberUpdatedState(resize)

    val isOn = playingId != null
    // Radyolar her tasarımda kendi listesiyle görünür.
    val design = LocalLook.current.shownScreen.takeIf { section != null && section.id != LiveGroup.Radio.name } ?: ScreenDesign.Standard
    /** Geniş ekranda Sahne'nin görüntüsü bütün sayfayı kaplar, liste sağda üstünde durur. */
    val isWide = LocalConfiguration.current.screenWidthDp >= 700
    val isStage = design == ScreenDesign.Stage && isOn && !isFull && isWide
    SideEffect { app.playback.fillsPage = isStage }
    DisposableEffect(Unit) { onDispose { app.playback.fillsPage = false } }
    val stageInset = if (isStage) PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 48.dp, bottom = 116.dp, end = stagePanel() + 10.dp) else PaddingValues(0.dp)
    val inset by rememberUpdatedState(stageInset)

    // Küçük hâlden tam ekrana geçerken görüntü yeniden açılmasın diye aynı oynatıcı taşınır.
    val foot: @Composable BoxScope.() -> Unit = { if (!isStage) DesignedFoot(design, play.item, programmes, now) { currentResize() } }
    val currentFoot by rememberUpdatedState(foot)
    val frame: @Composable (Modifier, Boolean) -> Unit = { modifier, full ->
        PlayerFrame(app.playback, modifier, full, openWindow, onClose = app.playback::stop, onResize = { currentResize() }, onStep = ::step, programme = programmeText, programmes = programmes, inset = inset) { currentFoot() }
    }
    val moving = remember { movableContentOf(frame) }
    // Televizyonda tam ekrana geçince bütün sayfa yeniden kurulur (Root), taşınacak görünüm kalmaz.
    val player = if (LocalIsTv.current) frame else moving
    val isTv = LocalIsTv.current
    val focus = LocalPageFocus.current
    if (isFull && isOn) {
        player(Modifier.fillMaxSize(), true)
        // Tam ekrandan dönünce kumanda açık kanalın satırında durur.
        DisposableEffect(Unit) { onDispose { focus?.reset() } }
        return
    }

    fun choose(chip: Catalog.Section) {
        navigator.liveSection = chip.id
        library.updateOptions { it.copy(lastSection = chip.id) }
        if (settings.startsChannel && chip.id != LiveGroup.Radio.name && !chip.items.has(playingId)) {
            val list = if (chip.id == FAVORITES || chip.id == RECENTS) chip.items else order.arranged(chip)
            // Az önce duran duyuru gösteren kanalla başlanmaz.
            app.playback.playChannel(list.asSequence().take(20).firstOrNull { !app.stills.isKnown(it.id) } ?: list.first())
        }
    }
    val isClassic = LocalLook.current.isClassic
    LaunchedEffect(Unit) {
        val isFolder = navigator.startsFolder
        navigator.startsFolder = false
        // Çalan radyo, sekmeye uğrayınca kesilmez.
        if (!settings.startsChannel || app.playback.state.value.isOn || app.radio.state.value.station != null) return@LaunchedEffect
        if (isFolder) chips.firstOrNull { it.id == navigator.liveSection }?.let(::choose)
        // En son izlenen kanal, yoksa listenin ilki. Televizyonda menüde gezerken uğranan sayfa yayın başlatmaz.
        else if (!isTv && !isClassic) (recents.firstOrNull { catalog.item(it.id) != null }
            ?: catalog.liveSections.firstOrNull { it.id != LiveGroup.Radio.name }?.let(order::arranged)?.let { list -> list.asSequence().take(20).firstOrNull { !app.stills.isKnown(it.id) } ?: list.firstOrNull() })
            ?.let(app.playback::playChannel)
    }
    val chipCount = growing(chips.size, 3, isReturning = false)
    val list: @Composable (Modifier, Boolean) -> Unit = { modifier, showsPlayer ->
        Column(modifier) {
            if (!showsPlayer) TopBar(tr("Canlı"), if (LocalLook.current.isClassic) ({ navigator.openFolders() }) else null) {
                if (isRefreshing) Busy()
                else BarButton(Icons.Rounded.Refresh, tr("Listeleri yenile")) { library.refresh() }
                BarButton(Icons.Rounded.GridView, tr("Çoklu ekran")) { navigator.open(Page.Screens) }
                BarButton(Icons.Rounded.CalendarViewDay, tr("TV rehberi")) { navigator.open(Page.Guide) }
                BarButton(Icons.Rounded.Search, tr("Ara")) { navigator.open(Page.Search) }
            }
            if (showsPlayer && isWide && !isStage) LiveTitle(design, now)
            // Televizyonda açık kanala bir daha basınca tam ekran olur.
            val openChannel = { channel: MediaItem -> direction[0] = 1; if (isTv && channel.id == playingId && play.status != Status.Failed) navigator.isFull = true else app.playback.playChannel(channel) }
            val header: (@Composable () -> Unit)? = if (section == null) null else if (isOwnSection) ({ OrderChips(app, navigator, section) }) else if (section.id == RECENTS) ({ HistoryButton(app, listOf(MediaKind.Live)) }) else null
            val buttons = remember(chips) { chips.map { ScreenChip(it.id, it.shownTitle, if (it.id == RECENTS) null else it.items.size) } }
            val all: (@Composable () -> Unit)? = if (!showsPlayer || isTv) null else ({ AllCategoriesButton(navigator, buttons, section?.id, { library.refresh() }) { id -> chips.firstOrNull { it.id == id }?.let(::choose) } })
            if (section != null && design != ScreenDesign.Standard) {
                val stars = remember(own) { own.mapTo(HashSet()) { it.id } }
                ScreenDesigned(app, design, buttons, ScreenPage(section.id, section.shownTitle, arranged, playingId, stars, header, library::toggleFavorite, openChannel), Modifier.weight(1f), isStage, { navigator.open(Page.Search) }.takeIf { showsPlayer }, all) { id -> chips.firstOrNull { it.id == id }?.let(::choose) }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) { LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(chips.take(chipCount), key = { it.id }) { chip ->
                    FilterChip(chip.id == section?.id, { if (chip.id != section?.id) choose(chip) }, { Text(chip.title + if (chip.id == RECENTS) "" else "  ${chip.items.size}", maxLines = 1) }, Modifier.tvFocus(ChipShape))
                }
            }; all?.invoke() }
            if (section == null) EmptyLibrary(app, navigator, "kanal") else key(section.id) { ChannelList(app, section.id, arranged, playingId, own, header, openChannel) }
        }
    }

    /** Açık kanalın bilgisi, tasarımın kendi biçiminde. */
    val about: @Composable () -> Unit = {
        val item = play.item
        if (design == ScreenDesign.Standard || isStage) ProgrammeCard(app, item, programmes, now, own)
        else if (item != null) DesignedNow(design, item, programmes, now, own.any { it.id == item.id }, { library.toggleFavorite(item) }) { navigator.isFull = true }
    }
    FixedTheme(design.isDark, settings, LocalLook.current) {
    val page = if (design == ScreenDesign.Standard) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(screenGround(design))
    if (isStage) Box(page) {
        player(Modifier.fillMaxSize(), false)
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            list(Modifier.weight(1f), true)
            Box(Modifier.widthIn(max = 620.dp).padding(top = 4.dp)) { about() }
        }
    } else if (isWide) Row(page) {
        list(Modifier.weight(0.42f).fillMaxHeight().then(if (isOn) Modifier.statusBarsPadding() else Modifier), isOn)
        if (isOn) Column(Modifier.weight(0.58f).statusBarsPadding().padding(end = 12.dp, top = 8.dp)) {
            player(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(CardShape), false)
            about()
        }
    } else Column(page) {
        if (isOn) Column(Modifier.statusBarsPadding()) {
            LiveTitle(design, now)
            // Standart ve Mozaik'te görüntü çerçevelidir, ötekilerde kenardan kenara uzanır.
            val isFramed = design == ScreenDesign.Standard || design == ScreenDesign.Mosaic
            player((if (isFramed) Modifier.padding(horizontal = 12.dp, vertical = 6.dp) else Modifier).fillMaxWidth().aspectRatio(16 / 9f).then(if (isFramed) Modifier.clip(CardShape) else Modifier), false)
            about()
        }
        list(Modifier.weight(1f), isOn)
    }
    }
}

@Composable
private fun OrderChips(app: OlcStreamApp, navigator: Navigator, section: Catalog.Section) {
    val order by app.library.order.collectAsStateWithLifecycle()
    val mode = order.mode(section)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (choice in OrderMode.entries) FilterChip(mode == choice, {
            // Seçiliyken yeniden basınca dizme sayfası açılır.
            if (choice == OrderMode.Own && (mode == choice || order.chosen(section.items).isEmpty())) navigator.open(Page.Arrange(section.id))
            app.library.arrange { it.using(choice, section) }
        }, { Text(choice.title, maxLines = 1) }, Modifier.tvFocus(ChipShape))
    }
}

@Composable
private fun ChannelList(
    app: OlcStreamApp, id: String, channels: List<MediaItem>, playingId: String?, favorites: List<MediaItem>, header: (@Composable () -> Unit)?, onOpen: (MediaItem) -> Unit,
) {
    val start = channels.getOrNull(maxOf(channels.placeOf(playingId), 0))
    val stars = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    // Başka kategoriye geçince liste baştan başlar, açık kanal o kategorideyse ondan.
    val state = remember(id) { androidx.compose.foundation.lazy.LazyListState(channels.placeOf(playingId).let { if (it <= 0) 0 else it + if (header != null) 1 else 0 }) }
    val shown = growing(channels.size, 2, isReturning = state.firstVisibleItemIndex > 0, key = id)
    LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (header != null) item("sira") { header() }
        items(channels.subList(0, minOf(shown, channels.size)), key = { it.id }) { channel ->
            ChannelRow(app, channel, channel.id == playingId, channel.id in stars, first = channel.id == start?.id) { onOpen(channel) }
        }
    }
}

@Composable
fun ChannelRow(app: OlcStreamApp, channel: MediaItem, isPlaying: Boolean, isFavorite: Boolean, first: Boolean = false, onClick: () -> Unit) {
    FramedCard(isSelected = isPlaying, onLongClick = { app.library.toggleFavorite(channel) }, onClick = onClick, first = first) {
        ChannelLogo(channel.artwork, channel.shownName)
        Column(Modifier.weight(1f)) {
            Text(channel.shownName, fontSize = 16.sp, fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val count = remember(channel.id) { app.library.catalog(MediaKind.Live).value.variants(channel).size }
            val account = app.library.account(channel.account)?.name.orEmpty()
            Text(
                if (count > 1) tr("{1} +{2} yayın", account, count - 1) else account, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // Kumandayla satırın içindeki düğmeye gidilemez, orada basılı tutmak favoriye ekler.
        if (LocalIsTv.current) { if (isFavorite) Icon(Icons.Rounded.Star, tr("Favori"), tint = MaterialTheme.colorScheme.primary) }
        else BarButton(
            if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"),
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { app.library.toggleFavorite(channel) }
    }
}

/** Açık kanal ve yayın akışı. Akış sonradan gelince liste kaymasın diye boyu sabittir. */
@Composable
private fun ProgrammeCard(app: OlcStreamApp, channel: MediaItem?, programmes: List<Programme>, now: Long, favorites: List<MediaItem>) {
    if (channel == null) return
    val guideColor = Tint.entries.firstOrNull { it.id == app.library.options.collectAsStateWithLifecycle().value.guideColor }?.let { Color(if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) it.dark else it.light) }
    val current = programmes.firstOrNull { now in it.start until it.end }
    val next = programmes.firstOrNull { it.start >= (current?.end ?: now) }
    val isFavorite = favorites.any { it.id == channel.id }
    FramedCard(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).heightIn(min = 104.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(channel.shownName, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                current?.let { "${hour(it.start)} – ${hour(it.end)}  ${it.title}" } ?: tr("Yayın akışı yok"), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (current != null) guideColor ?: MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (current != null) LinearProgressIndicator(
                { ((now - current.start).toFloat() / (current.end - current.start)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(3.dp), color = guideColor ?: MaterialTheme.colorScheme.primary, drawStopIndicator = {})
            if (current != null || next != null) Text(
                if (next == null) "" else tr("Sonra {1}  {2}", hour(next.start), next.title), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        var renames by remember { mutableStateOf(false) }
        if (renames) RenameDialog(channel.shownName, { renames = false }) { Names.rename(app.library.catalog(MediaKind.Live).value.variants(channel), it) }
        BarButton(Icons.Rounded.Edit, tr("Yeniden adlandır")) { renames = true }
        BarButton(
            if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"),
            tint = MaterialTheme.colorScheme.primary) { app.library.toggleFavorite(channel) }
    }
}

@Composable
fun rememberSeconds(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = System.currentTimeMillis() / 1000 } }
    return now
}

fun hour(seconds: Long): String = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(seconds * 1000))

/** Hesap yokken ya da hesapta bu türden içerik yokken. */
@Composable
fun EmptyLibrary(app: OlcStreamApp, navigator: Navigator, thing: String) {
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val isReady by app.library.isReady.collectAsStateWithLifecycle()
    val isRefreshing by app.library.isRefreshing.collectAsStateWithLifecycle()
    when {
        !isReady || (isRefreshing && accounts.isNotEmpty()) -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        accounts.isEmpty() -> Notice(
            Icons.Rounded.LiveTv, tr("Hesabını ekle"), tr("Uygulama boş gelir. Kendi Xtream hesabını veya M3U bağlantını ekleyince kanallar, filmler ve diziler burada görünür."),
            Modifier.fillMaxSize(), tr("Hesap ekle")) { navigator.open(Page.AddAccount()) }
        else -> Notice(Icons.Rounded.LiveTv, tr("Burada {1} yok", thing), tr("Hesaplarında {1} bulunamadı ya da liste alınamadı.", thing), Modifier.fillMaxSize(), tr("Listeleri yenile")) { app.library.refresh() }
    }
}
