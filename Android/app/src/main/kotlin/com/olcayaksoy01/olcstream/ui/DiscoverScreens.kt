package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CameraRegion
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.FilmFeed
import com.olcayaksoy01.olcstream.core.FreeContent
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.OfficialChannel
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.TrafficCamera
import com.olcayaksoy01.olcstream.core.WebVideo
import com.olcayaksoy01.olcstream.core.WebVideoList
import com.olcayaksoy01.olcstream.core.allItems
import com.olcayaksoy01.olcstream.core.isAdultCategory
import com.olcayaksoy01.olcstream.core.isOnAir
import com.olcayaksoy01.olcstream.core.mixed
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.core.without
import com.olcayaksoy01.olcstream.data.shownTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val pictureShape = RoundedCornerShape(12.dp)

@Composable
private fun RowPage(title: String, onBack: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private fun LazyListScope.title(text: String) = item("baslik$text") { ListTitle(text) }
private fun LazyListScope.row(title: String, count: Int? = null, first: Boolean = false, onClick: () -> Unit) = item("satir$title") { CountRow(title, count, first = first, onClick = onClick) }
private fun LazyListScope.note(text: String) = item("not$text") {
    Text(text, Modifier.padding(4.dp), fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** "Keşfet": hesap istemeyen resmî ve ücretsiz yayınlar, öneriler ve platformlar. */
@Composable
fun DiscoverScreen(app: OlcStreamApp, navigator: Navigator) {
    val newFilms by app.library.newFilms.collectAsStateWithLifecycle()
    val chosen by app.library.apps.collectAsStateWithLifecycle()
    val featured = remember { WebVideoList(tr("Bugünün ücretsiz filmleri"), app.free.featured().map { it.video }) }
    LaunchedEffect(Unit) { app.library.refreshFilms(app.free.films.mapTo(HashSet()) { it.id }) }
    fun open(place: DiscoverPlace) = navigator.open(Page.Discover(place))
    val channels = remember { (FreeContent.turkey + FreeContent.world).map { freeCard(it.address, it.name, it.address) } }
    RowPage(tr("Keşfet"), null) {
        item("kartlar") { FreeCards(app, CardSection.Discover, tr("Canlı kanallarda ne var?"), channels) }
        item("film") { Box(Modifier.bleed(16.dp)) { VideoShelf(featured, navigator, first = true) } }
        if (newFilms.isNotEmpty()) item("yeni") { Box(Modifier.bleed(16.dp)) { VideoShelf(WebVideoList(tr("Yeni eklenenler"), newFilms.map { WebVideo(it.id, it.title) }), navigator) } }
        title(tr("Sana özel"))
        row(DiscoverPlace.Suggestions.title) { open(DiscoverPlace.Suggestions) }
        row(tr("İzleme istatistiklerim")) { navigator.open(Page.Stats) }
        row(tr("Takip ettiklerim")) { navigator.open(Page.Followed) }
        row(tr("Takvim")) { navigator.open(Page.Calendar) }
        row(tr("Spor radarı")) { navigator.open(Page.Sports) }
        row(tr("Hava durumu")) { navigator.open(Page.Weather) }
        row(tr("TV rehberi")) { navigator.open(Page.Guide) }
        title(tr("İzle"))
        row(DiscoverPlace.Films.title, app.free.films.size) { open(DiscoverPlace.Films) }
        row(DiscoverPlace.Channels.title, FreeContent.turkey.size + FreeContent.world.size) { open(DiscoverPlace.Channels) }
        row(DiscoverPlace.Broadcasts.title) { open(DiscoverPlace.Broadcasts) }
        row(DiscoverPlace.Official.title, app.free.official.size) { open(DiscoverPlace.Official) }
        title(tr("Dinle ve gez"))
        row(tr("Radyo")) { navigator.open(Tab.Radio) }
        row(DiscoverPlace.Cameras.title) { open(DiscoverPlace.Cameras) }
        title(tr("Uygulamalarım"))
        for (service in FreeContent.services) if (service.name in chosen) row(service.name) { navigator.open(Page.Site(service.name, service.address)) }
        row(if (chosen.isEmpty()) tr("Netflix, Disney+, tabii gibi uygulamalarını seç") else tr("Düzenle")) { open(DiscoverPlace.Apps) }
    }
}

@Composable
fun DiscoverPageScreen(app: OlcStreamApp, navigator: Navigator, place: DiscoverPlace) {
    val free = app.free
    if (place == DiscoverPlace.Suggestions) { SuggestionsScreen(app, navigator); return }
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val chosen by app.library.apps.collectAsStateWithLifecycle()
    // Yüzlerce kategori adı sayfa çizilirken değil arkada ayıklanır.
    val own by produceState(emptyList<Catalog.Section>(), live) { if (place == DiscoverPlace.Cameras) value = withContext(Dispatchers.Default) { live.sections.filter { it.title.isCameraCategory } } }
    RowPage(place.title, if (navigator.page == null) null else navigator::back) {
        when (place) {
            DiscoverPlace.Films -> free.genres.forEachIndexed { index, (genre, films) -> row(genre, films.size, index == 0) { navigator.open(Page.Films(genre)) } }
            DiscoverPlace.Channels -> {
                title(tr("Türkiye"))
                FreeContent.turkey.forEachIndexed { index, it -> row(it.name, first = index == 0) { app.playback.playFree(it.name, it.address) } }
                title(tr("Dünya"))
                for (channel in FreeContent.world) row(channel.name) { app.playback.playFree(channel.name, channel.address) }
                title(tr("Yalnızca kendi sitesinde"))
                for (site in FreeContent.onlyOnSite) item("site" + site.name) { CountRow(site.name, null) { navigator.open(Page.Site(site.name, site.address)) } }
                note(tr("Kanallar yayıncının kendi adresinden açılır. Hesap eklemen gerekmez. TRT'nin bazı kanalları yalnızca Türkiye'den açılır."))
            }
            DiscoverPlace.Broadcasts -> {
                free.broadcasts.forEachIndexed { index, it -> row(it.title, it.videos.size, index == 0) { navigator.open(Page.Videos(it)) } }
                note(tr("Yayınlar sahiplerinin kendi YouTube kanalından açılır."))
            }
            DiscoverPlace.Official -> free.official.forEachIndexed { index, it -> row(it.name, first = index == 0) { navigator.open(Page.Official(it)) } }
            DiscoverPlace.Cameras -> {
                item("kartlar") {
                    val cards = remember(own) { own.asSequence().flatMap { it.items }.take(12).toList() + free.provinces.flatMap { it.direct }.mapNotNull { camera -> camera.stream?.let { freeCard(camera.id, camera.name, it, camera.place, camera.picture) } } }
                    FreeCards(app, CardSection.Camera, tr("Kameralarda ne var?"), cards, navigator::open)
                }
                if (own.isNotEmpty()) title(tr("IPTV kameraları"))
                for (section in own) item("iptv" + section.id) { CountRow(section.shownTitle, section.items.size) { navigator.open(Page.Shelf(MediaKind.Live, ShelfKind.Category, section.id, section.shownTitle)) } }
                title(tr("Türkiye, illere göre"))
                free.provinces.forEachIndexed { index, it -> row(it.name, it.count, index == 0) { navigator.open(Page.Province(it.name)) } }
                title(tr("Yurt dışı"))
                for (region in CameraRegion.entries) row(region.title) { navigator.open(Page.Region(region)) }
                title(tr("Yurt dışı, YouTube'dan"))
                for (list in free.abroad) item("yt" + list.title) { CountRow(list.title, list.videos.size) { navigator.open(Page.Videos(list)) } }
                note(tr("Ülke kameraları yol idarelerinin kendi adresindendir: Caltrans, DelDOT, Iowa DOT, data.gov.hk, Vegagerðin, NZ Transport Agency. Powered by TfL Open Data."))
            }
            DiscoverPlace.Apps -> {
                items(FreeContent.services, key = { it.name }) { service ->
                    FramedCard(onClick = { app.library.toggleApp(service.name) }, first = service === FreeContent.services.first()) {
                        Text(service.name, Modifier.weight(1f))
                        Switch(service.name in chosen, null)
                    }
                }
                note(tr("Seçtiklerin Keşfet'te görünür. Platformun resmî sitesi açılır, hesabına orada giriş yaparsın. Korumalı videolar sitede oynamayabilir, o zaman platformun kendi uygulamasını kullan."))
            }
            DiscoverPlace.Suggestions -> Unit
        }
    }
}

/** Hesap istemeyen yayının kartı. */
private fun freeCard(id: String, name: String, address: String, place: String? = null, picture: String? = null) =
    MediaItem("$FREE_CARD/$id", FREE_CARD, MediaKind.Live, name, artwork = picture, genre = place?.ifEmpty { null }, direct = address)
private const val FREE_CARD = "acik"

/** Keşfet'in ve Kamera'nın kendiliğinden ilerleyen kartları. `onOwn`: hesaptaki kanal seçilince. */
@Composable
private fun FreeCards(app: OlcStreamApp, section: CardSection, title: String, cards: List<MediaItem>, onOwn: (MediaItem) -> Unit = {}) {
    val shown = remember(cards) { app.preview.fresh(cards).take(12) }
    if (shown.isEmpty()) return
    fun open(item: MediaItem) = if (item.account == FREE_CARD) app.playback.playFree(item.name, item.direct!!) else onOwn(item)
    Box(Modifier.bleed(16.dp)) { if (LocalIsTv.current) WideCards(app, section, title, shown, null, first = false, ::open) else MixCards(app, section, title, shown, onOpen = ::open) }
}

private val wordGaps = Regex("[^a-z0-9+]+")

/** Şehir ve manzara kameraları. Gizli kamera şakaları, kamera arkası yayınları ve polis kameraları sayılmaz. */
private val String.isCameraCategory: Boolean
    get() {
        val words = searchKey.split(wordGaps)
        if (isAdultCategory || words.any { it in setOf("gizli", "arkasi", "hidden", "polis", "police", "mobese") }) return false
        return words.any { it.startsWith("kamera") || it.startsWith("camera") || it.startsWith("webcam") } ||
            (words.any { it == "cam" || it == "cams" } && words.any { it in setOf("city", "sehir", "traffic", "trafik", "beach", "earth") })
    }

@Composable
private fun WebPicture(url: String?, modifier: Modifier) = Artwork(url, " ", modifier.aspectRatio(16 / 9f), shape = pictureShape)

@Composable
private fun VideoCell(video: WebVideo, modifier: Modifier = Modifier, note: String? = null, first: Boolean = false, onClick: () -> Unit) {
    Column(modifier.tap(pictureShape, first = first, onClick = onClick)) {
        WebPicture(video.picture, Modifier.fillMaxWidth())
        Text(video.name, Modifier.padding(start = 2.dp, top = 6.dp), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        if (note != null) Text(note, Modifier.padding(start = 2.dp, bottom = 4.dp), fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun VideoShelf(list: WebVideoList, navigator: Navigator, first: Boolean = false) {
    Column {
        ShelfTitle(list.title, if (list.videos.size > 20) ({ navigator.open(Page.Videos(list)) }) else null)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list.videos.take(20), key = { it.id }) { VideoCell(it, Modifier.width(200.dp), first = first && it === list.videos.first()) { navigator.video = it to list } }
        }
    }
}

@Composable
private fun VideoGrid(videos: List<WebVideo>, note: (WebVideo) -> String? = { null }, onOpen: (WebVideo) -> Unit) = LazyVerticalGrid(
    GridCells.Adaptive(160.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    gridItems(videos) { VideoCell(it, note = note(it), first = it === videos.first()) { onOpen(it) } }
}

@Composable
fun FreeFilmsScreen(app: OlcStreamApp, navigator: Navigator, genre: String) {
    val films = remember(genre) { app.free.genres.first { it.first == genre }.second }
    val notes = remember(films) { films.associate { it.id to tr("{1} dk · {2}", it.minutes, it.owner) } }
    val list = remember(films) { WebVideoList(genre, films.map { it.video }) }
    Column(Modifier.fillMaxSize()) {
        TopBar(genre, navigator::back)
        VideoGrid(list.videos, { notes[it.id] }) { navigator.video = it to list }
    }
}

@Composable
fun VideoListScreen(app: OlcStreamApp, navigator: Navigator, list: WebVideoList) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(query, list) { val key = query.searchKey; list.videos.filter { key in it.name.searchKey } }
    Column(Modifier.fillMaxSize()) {
        TopBar(list.title, navigator::back)
        if (list.videos.size > 12) OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp).leavesWithArrows(), label = { Text(tr("Ara")) }, singleLine = true, shape = CardShape)
        VideoGrid(shown) { navigator.video = it to list }
    }
}

/** Kanalın uygulama içindeki sayfası: yeni videolar, tam filmler ve oynatma listeleri. */
@Composable
fun OfficialChannelScreen(app: OlcStreamApp, navigator: Navigator, channel: OfficialChannel) {
    var recent by remember { mutableStateOf<WebVideoList?>(null) }
    LaunchedEffect(channel) {
        try { recent = WebVideoList(tr("Yeni videolar"), FilmFeed().videos(channel.channel).map { WebVideo(it.id, it.title) }).takeIf { it.videos.isNotEmpty() } } catch (_: SourceException) {}
    }
    val lists = listOfNotNull(app.free.films(channel), recent) + channel.lists
    RowPage(channel.name, navigator::back) {
        if (lists.isEmpty()) item("bos") { Notice(Icons.Rounded.WifiOff, tr("Videolar alınamadı"), tr("İnternet bağlantını kontrol edip yeniden dene.")) }
        lists.forEachIndexed { index, list -> item("$index" + list.title) { CountRow(list.title, list.videos.size, first = index == 0) { navigator.open(Page.Videos(list)) } } }
    }
}

@Composable
private fun CameraRow(camera: TrafficCamera, first: Boolean, app: OlcStreamApp, navigator: Navigator) {
    FramedCard(onClick = { if (camera.stream != null) app.playback.playFree(camera.name, camera.stream) else navigator.open(Page.Picture(camera)) }, first = first) {
        if (camera.picture != null) AsyncImage(camera.picture, null, Modifier.width(96.dp).height(54.dp).clip(pictureShape), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.Videocam, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(camera.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (camera.place.isNotEmpty()) Text(camera.place, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Görünen satır yayını sınar, görüntü vermeyen kamera listeden çıkar. */
@Composable
private fun TestedRow(camera: TrafficCamera, checked: MutableMap<String, Boolean>, content: @Composable () -> Unit) {
    LaunchedEffect(camera.id) { if (camera.id !in checked) checked[camera.id] = camera.isOnAir() }
    content()
}

@Composable
fun ProvinceScreen(app: OlcStreamApp, navigator: Navigator, name: String) {
    val province = app.free.provinces.first { it.name == name }
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    val direct = province.direct.filter { checked[it.id] != false }
    val list = remember { WebVideoList(name, province.videos, true) }
    RowPage(name, navigator::back) {
        if (direct.isEmpty() && list.videos.isEmpty()) item("bos") { Notice(Icons.Rounded.VideocamOff, tr("Şu an açık kamera yok"), null) }
        items(direct, key = { it.id }) { camera -> TestedRow(camera, checked) { CameraRow(camera.copy(place = ""), camera === direct.first(), app, navigator) } }
        items(list.videos, key = { it.id }) { video ->
            FramedCard(onClick = { navigator.video = video to list }, first = direct.isEmpty() && video === list.videos.first()) {
                WebPicture(video.picture, Modifier.width(112.dp))
                Text(video.name, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun RegionScreen(app: OlcStreamApp, navigator: Navigator, region: CameraRegion) {
    var cameras by remember { mutableStateOf<List<TrafficCamera>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(attempt) { failure = null; try { cameras = region.cameras() } catch (error: SourceException) { failure = error.message } }
    val key = query.searchKey
    val shown = cameras.orEmpty().filter { checked[it.id] != false && (key in it.name.searchKey || key in it.place.searchKey) }
    Column(Modifier.fillMaxSize()) {
        TopBar(region.title, navigator::back)
        when {
            failure != null -> Notice(Icons.Rounded.WifiOff, tr("Kameralar alınamadı"), failure, Modifier.fillMaxSize(), tr("Yeniden dene")) { attempt++ }
            cameras == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item("ara") { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Semt veya yol ara")) }, singleLine = true, shape = CardShape) }
                items(shown, key = { it.id }) { camera -> TestedRow(camera, checked) { CameraRow(camera, camera === shown.first(), app, navigator) } }
            }
        }
    }
}

/** Yalnızca sık yenilenen fotoğraf veren kamera. */
@Composable
fun CameraPictureScreen(navigator: Navigator, camera: TrafficCamera) {
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); round++ } }
    Column(Modifier.fillMaxSize()) {
        TopBar(camera.name, navigator::back) { BarButton(Icons.Rounded.Refresh, tr("Yenile")) { round++ } }
        val address = camera.picture.orEmpty().let { it + (if ('?' in it) "&" else "?") + "t=$round" }
        // Yenisi gelene kadar önceki fotoğraf altta durur.
        Box(Modifier.fillMaxWidth().weight(1f).padding(16.dp)) {
            AsyncImage(camera.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            AsyncImage(address, camera.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

/** "Ne izlesem?": hesaplardan izlenmemiş öneriler. */
@Composable
private fun SuggestionsScreen(app: OlcStreamApp, navigator: Navigator) {
    var kind by rememberSaveable { mutableStateOf(MediaKind.Movie) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    val catalog by app.library.catalog(kind).collectAsStateWithLifecycle()
    val picks: List<MediaItem> = remember(kind, genre, round, catalog) {
        val watched = app.library.progress.value.mapTo(HashSet()) { it.item.id }
        val all = catalog.genres.firstOrNull { it.id == genre }?.items ?: catalog.sections.filter { !it.title.isAdultCategory }.allItems()
        all.without(watched).mixed().let { list -> list.asSequence().filter { it.artwork != null }.take(12).toList().ifEmpty { list.take(12) } }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Ne izlesem?"), navigator::back)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(kind == MediaKind.Movie, { kind = MediaKind.Movie; genre = null }, { Text(tr("Film")) }, Modifier.tvFocus(ChipShape))
            FilterChip(kind == MediaKind.Series, { kind = MediaKind.Series; genre = null }, { Text(tr("Dizi")) }, Modifier.tvFocus(ChipShape))
            Button({ round++ }, Modifier.tvFocus(CardShape)) { Text(tr("Başka öner")) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item("hepsi") { FilterChip(genre == null, { genre = null }, { Text(tr("Hepsi")) }, Modifier.tvFocus(ChipShape)) }
            items(catalog.genres, key = { it.id }) { FilterChip(genre == it.id, { genre = it.id }, { Text(it.title) }, Modifier.tvFocus(ChipShape)) }
        }
        if (picks.isEmpty()) Notice(Icons.Rounded.Movie, tr("Öneri bulunamadı"), tr("Bir IPTV hesabı ekle veya başka bir tür seç."), Modifier.fillMaxSize())
        else LazyVerticalGrid(
            GridCells.Adaptive(104.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            gridItems(picks, key = { it.id }) { item ->
                val rating by androidx.compose.runtime.produceState<Double?>(null, item.id) { value = quietly { app.extras.titles.value.info(item)?.rating } }
                Poster(item, subtitle = rating?.let { "IMDb %.1f".format(it) }, first = item.id == picks.first().id) { navigator.open(item) }
            }
        }
    }
}
