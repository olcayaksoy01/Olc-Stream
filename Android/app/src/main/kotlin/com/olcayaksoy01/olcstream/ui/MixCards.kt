package com.olcayaksoy01.olcstream.ui
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CardPace
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.Episode
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.player.Engine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

/** Sekmelerin üstünde kendiliğinden ilerleyen büyük kartlar. Ortadaki kartta filmden kısa bir bölüm oynar. */
@Composable
fun MixCards(app: OlcStreamApp, section: CardSection, title: String, items: List<MediaItem>, onMore: (() -> Unit)? = null, onOpen: (MediaItem) -> Unit) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val preview by app.preview.state.collectAsStateWithLifecycle()
    // Sıra sayfada kalındıkça değişmez, yoksa kart göz önünde yer değiştirir.
    val isShuffled = options.isShuffled(section, isTv = false)
    val cards = remember(items.map { it.id }, isShuffled) { app.preview.fresh(if (isShuffled) items.shuffled() else items).take(20) }
    if (cards.isEmpty()) return
    val pager = rememberPagerState { cards.size }
    var isHeld by rememberSaveable { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    val current = cards[pager.settledPage.coerceIn(cards.indices)]
    val lifecycle by owner.lifecycle.currentStateFlow.collectAsStateWithLifecycle(Lifecycle.State.RESUMED, minActiveState = Lifecycle.State.CREATED)
    val own = remember { Any() }
    val window = app.cardWindow
    // Sıra küçük pencereye geçince ön izlemeyi o yönetir, kartlar yalnızca onu izler.
    val tour = window.active
    // Uygulamadan çıkarken kart kapanmaz, küçük pencerede kesintisiz sürer.
    val isResumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED) || (lifecycle.isAtLeast(Lifecycle.State.STARTED) && window.armed?.owner === own)
    LaunchedEffect(current.id, options.previews, isResumed, tour == null) { if (tour != null) Unit else if (options.previews && isResumed) app.preview.show(current, options.hasSound(section)) else app.preview.stop() }
    LaunchedEffect(options.hasSound(section)) { app.preview.setSound(options.hasSound(section)) }
    DisposableEffect(Unit) { onDispose { if (window.active == null) app.preview.stop(); if (window.armed?.owner === own) window.armed = null } }
    val state = preview?.takeIf { it.id == current.id && tour == null }
    // Oynayan kart seçilen süre kadar, açılmayan kart kısa durur.
    val pace = options.pace(section)
    fun newTour() = CardWindow.Tour(section, cards, pager.settledPage.coerceIn(cards.indices), isHeld || pace == CardPace.OFF, own)
    LaunchedEffect(current.id, state?.isPlaying == true, isHeld, pace, options.window, tour == null) {
        if (tour == null) { if (state?.isPlaying == true && options.window && window.open != null) window.armed = newTour() else if (window.armed?.owner === own) window.armed = null }
    }
    LaunchedEffect(tour?.index) { if (tour?.owner === own) pager.scrollToPage(tour.index) }
    LaunchedEffect(current.id, state?.isPlaying, state?.hasFailed, isHeld, isResumed, pace, tour == null) {
        if (tour != null || isHeld || !isResumed || cards.size < 2 || pace == CardPace.OFF) return@LaunchedEffect
        // Sonu beklenen kart bitince `hasEnded` gelir.
        if (state?.hasEnded != true) delay(if (state?.isPlaying == true) (CardPace.wait(pace, current.kind == MediaKind.Live) ?: return@LaunchedEffect) * 1000L else if (state?.hasFailed == true) 3_000 else 9_000)
        pager.animateScrollToPage((pager.settledPage + 1) % cards.size)
    }
    Column {
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ShelfTitle(title, onMore) }
            if (options.previews) BarButton(if (options.hasSound(section)) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (options.hasSound(section)) tr("Ön izlemenin sesini kapat") else tr("Ön izlemenin sesini aç")) { app.library.updateOptions { it.withSound(section, !it.hasSound(section)) } }
            ShuffleButton(app, section)
            PaceButton(app, section)
            window.open?.let { open -> if (options.previews) BarButton(Icons.Rounded.PictureInPictureAlt, tr("Küçük pencerede gezsin")) { open(newTour()) } }
            BarButton(if (isHeld) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (isHeld) tr("Geçişi sürdür") else tr("Geçişi durdur")) { isHeld = !isHeld }
        }
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp, key = { cards[it].id }) { page ->
            val item = cards[page]
            MixCard(app, section, item, state?.takeIf { it.id == item.id }?.engine, state?.id == item.id && state.isPlaying) { onOpen(item) }
        }
    }
}

/** Televizyondaki büyük kartlar. Üstünde durulan kart, kumanda menüdeyken sıradaki kart oynar. Aynı anda yalnızca biri açılır. */
@Composable
fun WideCards(app: OlcStreamApp, section: CardSection, title: String, all: List<MediaItem>, onMore: (() -> Unit)?, first: Boolean, onOpen: (MediaItem) -> Unit) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val isShuffled = options.isShuffled(section, isTv = true)
    val items = remember(all, isShuffled) { if (isShuffled) all.shuffled() else all }
    val preview by app.preview.state.collectAsStateWithLifecycle()
    val menu = LocalMenuFocus.current
    val row = rememberLazyListState()
    var focused by remember { mutableStateOf<String?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    val places = remember(items) { items.associate { it.id to FocusRequester() } }
    val isResumed by LocalLifecycleOwner.current.lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.RESUMED) }.collectAsStateWithLifecycle(true)
    val current = items.firstOrNull { it.id == focused } ?: if (menu.isInMenu) items[turn % items.size] else null
    val isResting by app.isResting.collectAsStateWithLifecycle()
    LaunchedEffect(current?.id, options.previews, options.hasSound(section), isResumed, isResting) {
        if (current != null && options.previews && isResumed && !isResting) { app.preview.show(current, options.hasSound(section)); app.preview.setSound(options.hasSound(section)) } else app.preview.stop()
    }
    DisposableEffect(Unit) { onDispose { app.preview.stop() } }
    val state = preview?.takeIf { it.id == current?.id }
    val pace = options.pace(section)
    LaunchedEffect(current?.id, state?.isPlaying, state?.hasFailed, pace) {
        if (current == null || items.size < 2 || pace == CardPace.OFF || state == null) return@LaunchedEffect
        // Açılmayan kartta kumandanın yeri değişmez.
        if (state.hasEnded) Unit else if (state.isPlaying) delay((CardPace.wait(pace, current.kind == MediaKind.Live) ?: return@LaunchedEffect) * 1000L) else if (state.hasFailed && focused == null) delay(3_000) else return@LaunchedEffect
        val next = (items.indexOf(current) + 1) % items.size
        val holds = focused != null
        row.animateScrollToItem(next)
        // Yana gitmek son kartta satırın dışındaki düğmeye atlardı, sıradaki kart kendisi seçilir.
        if (holds) runCatching { places.getValue(items[next].id).requestFocus() } else turn = next
    }
    Column {
        ShelfHeader(title, onMore) { ShuffleButton(app, section); PaceButton(app, section) }
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val own = state?.takeIf { it.id == item.id }
                MixCard(app, section, item, own?.engine, own?.isPlaying == true, Modifier.width(400.dp).focusRequester(places.getValue(item.id)).onFocusChanged { if (it.hasFocus) { focused = item.id; turn = index } else if (focused == item.id) focused = null }, first && index == 0) { onOpen(item) }
            }
        }
    }
}

private val LowerShape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)

@Composable
private fun MixCard(app: OlcStreamApp, section: CardSection, item: MediaItem, engine: Engine?, isPlaying: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), first: Boolean = false, onClick: () -> Unit) {
    val titles by app.extras.titles.collectAsStateWithLifecycle()
    val info by produceState<TitleInfo?>(null, item.id, titles) { value = if (item.kind == MediaKind.Live) null else quietly { titles.info(item) } }
    val name = remember(item.shownName) { ProviderTitle.of(item.shownName) }
    val isTv = LocalIsTv.current
    // Televizyonda yalnızca oynayan kart kırpılır, kırpma ayrı bir katmandır.
    Box(modifier.widthIn(max = 720.dp).aspectRatio(16 / 9f).then(if (isTv && engine == null) Modifier else Modifier.clip(CardShape)).background(Color.Black, CardShape).tap(CardShape, first = first, onClick = onClick)) {
        // Kanalın resmi logodur, çoğunda yazı vardır. Kartı doldurursa kocaman görünür ve kırpılır, bu yüzden küçük ve ortada durur.
        if (item.kind == MediaKind.Live) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0xFF2B3244), Color(0xFF12151D))), CardShape))
            Box(Modifier.align(Alignment.TopCenter).padding(top = 28.dp).fillMaxWidth(0.4f).fillMaxHeight(0.42f), Alignment.Center) {
                Icon(if (section == CardSection.Camera) Icons.Rounded.Videocam else Icons.Rounded.LiveTv, null, Modifier.size(44.dp), tint = Color.White.copy(alpha = if (item.artwork == null) 0.6f else 0f))
                if (item.artwork != null) AsyncImage(item.artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        } else Artwork(info?.background ?: item.artwork, name.name, Modifier.fillMaxSize(), showsName = true, shape = CardShape)
        if (engine != null) AndroidView({ FrameLayout(it) }, Modifier.fillMaxSize().alpha(if (isPlaying) 1f else 0f), update = { frame -> if (frame.childCount == 0) engine.attach(frame) })
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))), LowerShape).padding(start = 16.dp, end = 16.dp, top = 36.dp, bottom = 12.dp)) {
            Text(info?.name ?: name.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val facts = if (item.kind == MediaKind.Live) listOfNotNull(item.genre) else listOfNotNull(kindOf(item), (info?.year ?: name.year)?.toString(), info?.rating?.let { "IMDb %.1f".format(it) }, info?.genres ?: item.genre)
            Text(facts.joinToString("  ·  "), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** En son güncellenen dizilerin son bölümleri. */
@Composable
fun NewEpisodesShelf(app: OlcStreamApp, navigator: Navigator, series: List<MediaItem>) {
    val shown = remember(series.map { it.id }) { series.take(12) }
    val entries by produceState<List<Pair<MediaItem, Episode>>>(emptyList(), shown) {
        val found = ArrayList<Pair<MediaItem, Episode>>()
        // Sunucuyu yormamak için üçer üçer sorulur.
        for (batch in shown.chunked(3)) {
            found += coroutineScope { batch.map { item -> async { lastEpisode(app, item)?.let { item to it } } }.awaitAll() }.filterNotNull()
        }
        value = found
    }
    if (entries.isEmpty()) return
    Column {
        ShelfTitle(tr("Yeni eklenen bölümler"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = { it.first.id }) { (item, episode) -> Poster(item, Modifier.width(LocalLook.current.posters.width.dp), subtitle = tr("{1}. sezon {2}. bölüm", episode.season, episode.number)) { navigator.open(item) } }
        }
    }
}

/** Ana sayfaya her dönüşte yeniden sorulmaz. */
private val lastEpisodes = HashMap<String, Episode?>()
private suspend fun lastEpisode(app: OlcStreamApp, item: MediaItem): Episode? {
    val key = "${item.id}@${item.addedAt}"
    if (key in lastEpisodes) return lastEpisodes[key]
    return quietly { app.library.details(item).seasons.maxByOrNull { it.number }?.episodes?.lastOrNull() }.also { lastEpisodes[key] = it }
}

/** Film kanallarında şu an ne oynuyor. */
@Composable
fun OnAirScreen(app: OlcStreamApp, navigator: Navigator) {
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val channels = remember(live) { live.liveSections.firstOrNull { it.id == LiveGroup.Movies.name }?.items.orEmpty() }
    var films by remember { mutableStateOf<List<Pair<MediaItem, Programme>>>(emptyList()) }
    var isDone by remember { mutableStateOf(false) }
    LaunchedEffect(channels) {
        while (true) {
            val found = ArrayList<Pair<MediaItem, Programme>>()
            for (batch in channels.take(60).chunked(4)) {
                val now = System.currentTimeMillis() / 1000
                found += coroutineScope { batch.map { channel -> async { quietly { app.library.programmes(channel) }.orEmpty().firstOrNull { now in it.start until it.end }?.let { channel to it } } }.awaitAll() }.filterNotNull()
                if (!isDone) films = found.toList()
            }
            films = found
            isDone = true
            delay(5 * 60_000)
        }
    }
    val playing = films.mapTo(HashSet()) { it.first.id }
    val others = channels.filter { it.id !in playing }
    val stars = favorites.mapTo(HashSet()) { it.id }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Oynayan filmler"), navigator::back) { if (!isDone && channels.isNotEmpty()) Busy() }
        if (channels.isEmpty()) { Notice(Icons.Rounded.Movie, tr("Film kanalı bulunamadı"), tr("Hesaplarında film ve dizi kanalı olunca burada çıkar."), Modifier.fillMaxSize()); return@Column }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (films.isNotEmpty()) item("akis") { ListTitle(tr("Yayın akışına göre")) }
            items(films, key = { "film" + it.first.id }) { (channel, programme) ->
                FramedCard(onClick = { navigator.open(channel) }, first = channel.id == films.first().first.id) {
                    ChannelLogo(channel.artwork, channel.shownName)
                    Column(Modifier.weight(1f)) {
                        Text(programme.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${channel.shownName}  ·  ${hour(programme.start)} – ${hour(programme.end)}", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (others.isNotEmpty()) item("hep") { ListTitle(tr("Bütün gün film ve dizi")) }
            items(others, key = { it.id }) { channel -> ChannelRow(app, channel, false, channel.id in stars, first = films.isEmpty() && channel.id == others.first().id) { navigator.open(channel) } }
        }
    }
}
