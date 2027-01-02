package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.Details
import com.olcayaksoy01.olcstream.core.Episode
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.ScreenDesign
import com.olcayaksoy01.olcstream.core.SmartList
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.WebVideo
import com.olcayaksoy01.olcstream.core.WebVideoList
import com.olcayaksoy01.olcstream.data.Names
import com.olcayaksoy01.olcstream.data.markKey
import com.olcayaksoy01.olcstream.data.shownArtwork
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.data.shownTitle
import com.olcayaksoy01.olcstream.player.Outside
import java.util.UUID

/** Film ve dizi sekmeleri: türler, ardından hesapların kategorileri, sağda sayılarıyla sade satırlar. */
@Composable
fun LibraryScreen(app: OlcStreamApp, navigator: Navigator, kind: MediaKind) {
    val catalog by app.library.catalog(kind).collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val look = LocalLook.current
    val settings by app.library.settings.collectAsStateWithLifecycle()
    val design = look.shownScreen
    if (look.isClassic && !catalog.isEmpty) { LibraryFolders(app, navigator, kind, catalog); return }
    if (design != ScreenDesign.Standard && !catalog.isEmpty) {
        FixedTheme(design.isDark, settings, look) {
            Column(Modifier.fillMaxSize().background(screenGround(design))) {
                TopBar(if (kind == MediaKind.Movie) tr("Filmler") else tr("Diziler")) { BarButton(Icons.Rounded.Search, tr("Ara")) { navigator.open(Page.Search) } }
                FilmDesigned(app, design, kind, catalog, look.showsGenres, Modifier.weight(1f), navigator::open)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(if (kind == MediaKind.Movie) tr("Filmler") else tr("Diziler")) { BarButton(Icons.Rounded.Search, tr("Ara")) { navigator.open(Page.Search) } }
        // Listeler okunurken son eklenenler hemen görünür.
        val isOpening = catalog.isEmpty && catalog.newest.isNotEmpty()
        if (catalog.isEmpty && !isOpening) { EmptyLibrary(app, navigator, if (kind == MediaKind.Movie) tr("film") else tr("dizi")); return@Column }
        val column = rememberLazyListState()
        ReturnsToTop(navigator, column)
        val isReturning = column.firstVisibleItemIndex > 0
        val shown = growing(catalog.genres.size + catalog.sections.size, 1, isReturning)
        // Kartlar ve seri afişleri aynı karede kurulmaz.
        val part = growing(3, 1, isReturning)
        val genres = if (look.showsGenres && part == 3) catalog.genres.take(shown) else emptyList()
        LazyColumn(state = column, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (section, title) = if (kind == MediaKind.Movie) CardSection.Movie to tr("Filmlerde ne var?") else CardSection.Series to tr("Dizilerde ne var?")
            if (catalog.newest.isNotEmpty()) item("kartlar") { Box(Modifier.bleed(16.dp)) {
                if (isTv) WideCards(app, section, title, remember(catalog.newest) { catalog.newest.take(12) }, null, first = false, navigator::open) else MixCards(app, section, title, catalog.newest, onOpen = navigator::open)
            } }
            if (kind == MediaKind.Movie) item("oynayan") { CountRow(tr("Kanallarda oynayan filmler"), null) { navigator.open(Page.OnAir) } }
            if (catalog.series.isNotEmpty() && part >= 2) item("seriler") { Box(Modifier.bleed(16.dp)) { SeriesShelf(catalog.series, kind, navigator, first = (catalog.genres.isEmpty() || !look.showsGenres)) } }
            if (!isOpening && part >= 2) {
                item("akilli") { ListTitle(tr("Akıllı listeler")) }
                items(Names.lists.filter { it.kind == kind }, key = { "akilli" + it.id }) { CountRow(it.name, null) { navigator.open(Page.Smart(it.id)) } }
                item("akilliEkle") {
                    FramedCard(onClick = { navigator.open(Page.SmartEdit(SmartList(UUID.randomUUID().toString(), "", kind))) }) {
                        Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) { Text(tr("Akıllı liste ekle"), fontSize = 16.sp); if (Names.lists.none { it.kind == kind }) Hint(tr("Kuralı sen koy, liste kendini güncellesin.")) }
                    }
                }
            }
            if (genres.isNotEmpty()) {
                item("turler") { ListTitle(tr("Türler")) }
                items(genres, key = { "tur" + it.id }) { CountRow(it.title, it.items.size, first = it === catalog.genres.first()) { navigator.open(Page.Shelf(kind, ShelfKind.Genre, it.id, it.title)) } }
            }
            if (isOpening) {
                item("yeniler") { Box(Modifier.bleed(16.dp)) { PosterShelf(tr("Yeni eklenenler"), catalog.newest, first = true, onOpen = navigator::open) } }
                item("okunuyor") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
                return@LazyColumn
            }
            item("kategoriler") { ListTitle(tr("Kategoriler")) }
            items(catalog.sections.take(maxOf(shown - genres.size, 0)), key = { "kategori" + it.id }) { CountRow(it.shownTitle, it.items.size, first = (catalog.genres.isEmpty() || !look.showsGenres) && catalog.series.isEmpty() && it === catalog.sections.first()) { navigator.open(Page.Shelf(kind, ShelfKind.Category, it.id, it.shownTitle)) } }
        }
    }
}

/** Listenin yan boşluğunu aşar, yana kayan satırlar ekranın kenarına kadar uzanır. */
fun Modifier.bleed(by: androidx.compose.ui.unit.Dp) = layout { measurable, constraints ->
    val extra = (by * 2).roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
fun ListTitle(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold)

@Composable
fun ShelfScreen(app: OlcStreamApp, navigator: Navigator, page: Page.Shelf) {
    val catalog by app.library.catalog(page.kind).collectAsStateWithLifecycle()
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val progress by app.library.progress.collectAsStateWithLifecycle()
    val list = remember(catalog, favorites, page, progress) {
        when (page.shelf) {
            ShelfKind.Genre -> catalog.genres.firstOrNull { it.id == page.id }?.items
            ShelfKind.Category -> catalog.sections.firstOrNull { it.id == page.id }?.items
            ShelfKind.Newest -> catalog.newest
            ShelfKind.Favorites -> favorites.filter { it.kind == page.kind }
            ShelfKind.History -> progress.filter { it.item.kind == page.kind }.map { it.item }.distinctBy { it.id }
        }.orEmpty()
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(page.title, navigator::back) { if (page.shelf == ShelfKind.History) HistoryButton(app, listOf(page.kind)) }
        if (list.isEmpty()) Box(Modifier.padding(16.dp)) { Hint(tr("Burada henüz bir şey yok.")) }
        PosterGrid(list, navigator::open)
    }
}

@Composable
fun PosterGrid(list: List<MediaItem>, onOpen: (MediaItem) -> Unit) {
    val grid = rememberLazyGridState()
    val shown = growing(list.size, 1, grid.firstVisibleItemIndex > 0, enough = 32, step = 2)
    LazyVerticalGrid(
        GridCells.Adaptive(104.dp), state = grid, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list.subList(0, shown), key = { it.id }) { Poster(it, first = it.id == list.first().id) { onOpen(it) } }
    }
}

/** Film veya dizinin sayfası. */
@Composable
fun TitleScreen(app: OlcStreamApp, navigator: Navigator, item: MediaItem) {
    val library = app.library
    val favorites by library.favorites.collectAsStateWithLifecycle()
    val progress by library.progress.collectAsStateWithLifecycle()
    val isSeries = item.kind == MediaKind.Series
    val variants = remember(item.id) { library.catalog(item.kind).value.variants(item) }
    // Dizide bölümler hesaba göre değişir, hangi hesaptan izleneceği seçilir.
    var chosen by rememberSaveable { mutableIntStateOf(variants.indexOfFirst { variant -> progress.any { it.item.id == variant.id } }.coerceAtLeast(0)) }
    val shown = variants.getOrElse(chosen) { item }
    val title = remember(item.shownName) { ProviderTitle.of(item.shownName) }
    val match = Names.match(item)
    var details by remember(shown.id) { mutableStateOf<Details?>(null) }
    var problem by remember(shown.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(shown.id) {
        try { details = library.details(shown) } catch (error: SourceException) { problem = error.message; details = Details() }
    }
    val look = LocalLook.current
    val marks by library.marks.collectAsStateWithLifecycle()
    val titles by app.extras.titles.collectAsStateWithLifecycle()
    var info by remember(item.name) { mutableStateOf<TitleInfo?>(null) }
    var turkishPlot by remember(item.name) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.name, titles, match) { info = titles.info(item); info?.let { turkishPlot = titles.turkishPlot(it) } }
    LaunchedEffect(shown.id) { app.extras.readTrakt(shown) }
    fun isWatched(episode: Episode?) = variants.any { markKey(it, episode?.season, episode?.number) in marks }
    fun toggle(episode: Episode?) {
        val watched = isWatched(episode)
        if (watched) for (variant in variants) app.library.mark(variant, episode?.season, episode?.number, false)
        app.extras.mark(shown, episode?.season, episode?.number, !watched)
    }
    val entry = progress.firstOrNull { entry -> variants.any { it.id == entry.item.id } }
    val isFavorite = favorites.any { favorite -> variants.any { it.id == favorite.id } }
    val seasons = details?.seasons.orEmpty()
    var season by rememberSaveable(shown.id) { mutableStateOf<Int?>(null) }
    val shownSeason = seasons.firstOrNull { it.number == (season ?: entry?.season) } ?: seasons.firstOrNull { it.number > 0 } ?: seasons.firstOrNull()

    /** Yarım kalan bölüm, bittiyse sonraki, hiç izlenmediyse ilk bölüm. */
    fun nextToWatch(): Episode? {
        val all = seasons.sortedBy { if (it.number == 0) Int.MAX_VALUE else it.number }.flatMap { it.episodes }
        val index = all.indexOfFirst { it.season == entry?.season && it.number == entry?.episode }
        return when {
            index < 0 -> all.firstOrNull()
            entry?.isFinished == true -> all.getOrNull(index + 1) ?: all[index]
            else -> all[index]
        }
    }

    fun startOf(episode: Episode) = entry?.takeIf { it.season == episode.season && it.episode == episode.number && !it.isFinished }?.position ?: 0

    Column(Modifier.fillMaxSize()) {
        TopBar(title.name, navigator::back) {
            BarButton(
                if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"), tint = MaterialTheme.colorScheme.primary) {
                library.toggleFavorite(variants.firstOrNull { variant -> favorites.any { it.id == variant.id } } ?: item)
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("ozet") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Artwork(item.shownArtwork, title.name, Modifier.width(128.dp).aspectRatio(2 / 3f), showsName = true, shape = CardShape)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title.name, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                        val facts = listOfNotNull(
                            title.year?.toString() ?: details?.releaseDate?.take(4), details?.duration?.takeIf { it != "00:00:00" && !isSeries },
                            seasons.size.takeIf { it > 0 }?.let { "$it sezon" }, shown.quality?.label)
                        if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), fontSize = 14.sp)
                        info?.rating?.let { Rating(it) }
                        (details?.genre ?: item.genre ?: info?.genres)?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text(variants.mapNotNull { library.account(it.account)?.name }.distinct().joinToString(", "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item("oynat") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isSeries) {
                        val next = nextToWatch()
                        val found = details
                        if (next != null && found != null) PlayButton(
                            (if (startOf(next) > 0) tr("Devam et: ") else tr("Oynat: ")) + tr("{1}. sezon {2}. bölüm", next.season, next.number)) { app.playback.playEpisode(shown, found, next, startOf(next)) }
                        if (next != null && found != null) OutsideButton(app) { app.playback.playEpisode(shown, found, next, startOf(next), it) }
                    } else {
                        val start = entry?.takeIf { !it.isFinished }?.position ?: 0
                        PlayButton(if (start > 0) tr("Devam et ({1})", clock(start)) else tr("Oynat")) { app.playback.playMovie(item, start) }
                        if (start > 0) OutlinedButton({ app.playback.playMovie(item) }, Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(50))) { Text(tr("Baştan başlat")) }
                        OutsideButton(app) { app.playback.playMovie(item, start, it) }
                        val isSeen = isWatched(null)
                        OutlinedButton({ toggle(null) }, Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(50))) { Text(if (isSeen) tr("İzlendi işaretini kaldır") else tr("İzlendi olarak işaretle")) }
                    }
                    if (app.downloads.canDownload(shown)) DownloadButton(app, navigator, shown, shownSeason)
                    info?.trailer?.let { trailer ->
                        OutlinedButton({ val video = WebVideo(trailer, tr("Fragman: {1}", title.name)); navigator.video = video to WebVideoList(tr("Fragman"), listOf(video)) }, Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(50))) { Text(tr("Fragman")) }
                    }
                }
            }
            (details?.plot ?: turkishPlot ?: info?.plot)?.let { item("konu") { Text(it, fontSize = 15.sp, lineHeight = 21.sp) } }
            (info?.directors?.joinToString()?.ifEmpty { null } ?: details?.director)?.let { item("yonetmen") { Text(tr("Yönetmen: {1}", it), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            // Hesabın listesi genellikle daha uzundur.
            val own = details?.cast.orEmpty().split(',', '/', '|').map { it.trim() }.filter { it.isNotEmpty() }
            val cast = (if (own.size >= info?.cast.orEmpty().size) own else info!!.cast).distinct().take(15)
            if (cast.isNotEmpty() && !isSeries) item("oyuncular") { Box(Modifier.bleed(16.dp)) { CastRow(app, navigator, cast) } }
            item("eslesme") { CountRow(tr("Eşleşmeyi düzelt"), null) { navigator.open(Page.MatchFix(item)) } }
            problem?.let { item("sorun") { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (details == null) item("bekle") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
            if (isSeries) {
                if (variants.size > 1) item("hesaplar") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(variants.size) { index -> FilterChip(index == chosen, { chosen = index }, { Text(library.account(variants[index].account)?.name ?: tr("Hesap {1}", index + 1)) }, Modifier.tvFocus(ChipShape)) }
                    }
                }
                if (seasons.size > 1) item("sezonlar") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasons, key = { it.number }) { FilterChip(it.number == shownSeason?.number, { season = it.number }, { Text(if (it.number == 0) tr("Özel") else tr("{1}. sezon", it.number)) }, Modifier.tvFocus(ChipShape)) }
                    }
                }
                if (look.episodesAcross) item("yanyana") {
                    LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(shownSeason?.episodes.orEmpty(), key = { it.id }) { episode ->
                            val own = entry?.takeIf { it.season == episode.season && it.episode == episode.number }
                            val isSeen = own?.isFinished == true || isWatched(episode)
                            FramedCard(Modifier.width(230.dp).height(132.dp), isSelected = own != null, onLongClick = { toggle(episode) }, onClick = { details?.let { app.playback.playEpisode(shown, it, episode, startOf(episode)) } }) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(tr("{1}. bölüm", episode.number) + if (isSeen) "  ✓" else "", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(episode.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    (episode.plot ?: episode.duration)?.let { Text(it, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    if (own != null && !own.isFinished) LinearProgressIndicator({ own.fraction }, Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {})
                                }
                            }
                        }
                    }
                } else items(shownSeason?.episodes.orEmpty(), key = { "bolum" + it.id }) { episode ->
                    val own = entry?.takeIf { it.season == episode.season && it.episode == episode.number }
                    val isSeen = own?.isFinished == true || isWatched(episode)
                    FramedCard(isSelected = own != null, onLongClick = { toggle(episode) }, onClick = { details?.let { app.playback.playEpisode(shown, it, episode, startOf(episode)) } }) {
                        Text("${episode.number}", Modifier.width(28.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(episode.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            (episode.plot ?: episode.duration)?.let { Text(it, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            if (own != null && !own.isFinished) LinearProgressIndicator({ own.fraction }, Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {})
                        }
                        Icon(if (isSeen) Icons.Rounded.CheckCircle else Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (shownSeason != null) item("isaret") { Hint(tr("Bölüme basılı tutunca izlendi işareti konur ya da kalkar.")) }
                if (cast.isNotEmpty()) item("oyuncular") { Box(Modifier.bleed(16.dp)) { CastRow(app, navigator, cast) } }
            }
        }
    }
}

@Composable
private fun PlayButton(title: String, onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth().height(50.dp).tvFocus(RoundedCornerShape(50), first = true)) {
    Icon(Icons.Rounded.PlayArrow, null)
    Text(title, Modifier.padding(start = 6.dp), fontSize = 16.sp, maxLines = 1)
}

/** Cihazda başka oynatıcı yüklüyse filmi bir kereliğine onunla açar. */
@Composable
private fun OutsideButton(app: OlcStreamApp, play: (String) -> Unit) {
    val others = remember { app.playback.outside.players() }
    var isOpen by remember { mutableStateOf(false) }
    if (others.isEmpty()) return
    OutlinedButton({ isOpen = true }, Modifier.fillMaxWidth().tvFocus(RoundedCornerShape(50))) { Text(tr("Başka oynatıcıda aç")) }
    if (isOpen) AlertDialog({ isOpen = false }, title = { Text(tr("Başka oynatıcıda aç")) }, text = {
        CompositionLocalProvider(LocalPageFocus provides remember { PageFocus() }, LocalMenuFocus provides remember { MenuFocus() }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val own = if (app.library.options.value.outside.let { it.isEmpty() || it == Outside.AUTOMATIC }) emptyList() else listOf("" to "Olc Stream")
                (own + others.map { it.app to it.name }).forEachIndexed { index, (id, name) -> CountRow(name, null, first = index == 0) { isOpen = false; play(id) } }
            }
        }
    }, confirmButton = { TextButton({ isOpen = false }) { Text(tr("Kapat")) } })
}
