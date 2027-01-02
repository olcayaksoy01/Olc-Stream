package com.olcayaksoy01.olcstream.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AccountType
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.HomeDesign
import com.olcayaksoy01.olcstream.core.HomeRow
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.PageSpot
import com.olcayaksoy01.olcstream.core.Platform
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.TitleShelf
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Names
import com.olcayaksoy01.olcstream.data.Progress
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.data.shownTitle

@Composable
fun HomeScreen(app: OlcStreamApp, navigator: Navigator) {
    val library = app.library
    val accounts by library.accounts.collectAsStateWithLifecycle()
    val isRefreshing by library.isRefreshing.collectAsStateWithLifecycle()
    val problems by library.problems.collectAsStateWithLifecycle()
    val live by library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val movies by library.catalog(MediaKind.Movie).collectAsStateWithLifecycle()
    val series by library.catalog(MediaKind.Series).collectAsStateWithLifecycle()
    val favorites by library.favorites.collectAsStateWithLifecycle()
    val recents by library.recentChannels.collectAsStateWithLifecycle()
    val progress by library.progress.collectAsStateWithLifecycle()
    val unfinished = remember(progress) { progress.filter { !it.isFinished || it.episode != null }.take(20) }
    val rows by app.extras.rows.collectAsStateWithLifecycle()
    val closed by app.extras.hiddenRows.collectAsStateWithLifecycle()
    val titles by app.extras.titles.collectAsStateWithLifecycle()
    val tabs by app.extras.tabs.collectAsStateWithLifecycle()
    val simple by app.extras.isSimple.collectAsStateWithLifecycle()
    val keepsFavorites by app.extras.simpleFavorites.collectAsStateWithLifecycle()
    val showsCapsules by app.extras.showsCapsules.collectAsStateWithLifecycle()
    val order = remember(rows, simple, keepsFavorites) { if (simple) HomeRow.simple(keepsFavorites) else HomeRow.all(rows) }
    val hidden = if (simple) emptySet() else closed
    val platforms = remember(movies, series) { (movies.platforms.keys + series.platforms.keys).sortedBy { it.ordinal } }
    // Her gün listenin başka bir yerinden başlar.
    // Liste yenilenince kartlar değişmez, yoksa üstünde durulan kart kaybolur ve kumanda başka yere atlar.
    val rules by library.rules.collectAsStateWithLifecycle()
    val child by library.child.collectAsStateWithLifecycle()
    val picks = remember(movies.newest.isEmpty(), series.newest.isEmpty(), accounts.filter { !it.isHidden }.map { it.id }, rules, child) {
        val day = java.time.LocalDate.now().toEpochDay().toInt()
        fun turned(list: List<MediaItem>) = list.filter { it.artwork != null }.let { found -> if (found.isEmpty()) found else (day * 4 % found.size).let { found.drop(it) + found.take(it) } }.take(12)
        val (films, shows) = turned(movies.newest) to turned(series.newest)
        (0 until 12).flatMap { listOfNotNull(films.getOrNull(it), shows.getOrNull(it)) }
    }
    /** Kumandanın başladığı satır. */
    val start = order.firstOrNull { row ->
        row !in hidden && when (row) {
            HomeRow.Featured.name -> picks.isNotEmpty()
            HomeRow.Continue.name -> unfinished.isNotEmpty()
            HomeRow.Recents.name -> recents.isNotEmpty()
            HomeRow.FavoriteChannels.name -> favorites.any { it.kind == MediaKind.Live }
            HomeRow.FavoriteMovies.name -> favorites.any { it.kind == MediaKind.Movie }
            HomeRow.FavoriteSeries.name -> favorites.any { it.kind == MediaKind.Series }
            HomeRow.NewestMovies.name -> movies.newest.isNotEmpty()
            HomeRow.NewestSeries.name -> series.newest.isNotEmpty()
            else -> false
        }
    }

    // Televizyonda kumandayla gezilen sade afişler durur, zayıf işlemciyi ön izleme yormaz.
    val showsCards = !LocalIsTv.current
    val settings by library.settings.collectAsStateWithLifecycle()
    val look = LocalLook.current
    // Sade ana sayfa kendi düzeniyle çizilir.
    val design = if (simple) HomeDesign.Standard else look.home
    // Kapak'ta satırlar kendi içeriğini kendisi ister.
    fun boxed(row: HomeRow) = design != HomeDesign.Standard && design != HomeDesign.Cover && row.name in order && row.name !in hidden
    @Composable fun today(row: HomeRow, shelf: TitleShelf) =
        if (boxed(row)) produceState(emptyList<TitleInfo>(), titles) { value = quietly { titles.titles(shelf) }.orEmpty().take(10) }.value else emptyList()
    val popular = if (boxed(HomeRow.Popular)) popularHere(app).orEmpty() else emptyList()
    val moviesOfToday = today(HomeRow.MoviesOfToday, TitleShelf.moviesOfToday)
    val seriesOfToday = today(HomeRow.SeriesOfToday, TitleShelf.seriesOfToday)
    val accountLimit by app.extras.accountLimit.collectAsStateWithLifecycle()
    val blocks = if (design == HomeDesign.Standard) emptyList() else remember(order, hidden, picks, platforms, unfinished, recents, favorites, live, movies, series, popular, moviesOfToday, seriesOfToday, accounts, accountLimit) {
        fun shelf(kind: MediaKind, shelf: ShelfKind, id: String, title: String, items: List<MediaItem>) = HomeBlock("$shelf$kind$id", title, items.take(20), page = Page.Shelf(kind, shelf, id, title))
        fun liked(kind: MediaKind) = favorites.filter { it.kind == kind }
        order.filter { it !in hidden }.flatMap { row ->
            when (row) {
                HomeRow.Featured.name -> listOf(HomeBlock(row, HomeRow.Featured.title, picks.take(12), page = Page.Discover(DiscoverPlace.Suggestions)))
                HomeRow.Platforms.name -> listOf(HomeBlock(row, HomeRow.Platforms.title, platforms = platforms, page = Page.Platforms))
                HomeRow.Continue.name -> listOf(HomeBlock(row, tr("İzlemeye devam et"), unfinished.map { it.item }.distinctBy { it.id }.take(12), page = Page.Saved))
                HomeRow.Recents.name -> listOf(HomeBlock(row, tr("Son izlenen kanallar"), recents.take(12), page = Page.Saved))
                HomeRow.FavoriteChannels.name -> listOf(HomeBlock(row, tr("Favori kanallar"), liked(MediaKind.Live).take(12), page = Page.Saved))
                HomeRow.FavoriteMovies.name -> listOf(shelf(MediaKind.Movie, ShelfKind.Favorites, "", HomeRow.FavoriteMovies.title, liked(MediaKind.Movie)))
                HomeRow.FavoriteSeries.name -> listOf(shelf(MediaKind.Series, ShelfKind.Favorites, "", HomeRow.FavoriteSeries.title, liked(MediaKind.Series)))
                HomeRow.NewestMovies.name -> listOf(shelf(MediaKind.Movie, ShelfKind.Newest, "", tr("Yeni eklenen filmler"), movies.newest))
                HomeRow.NewestSeries.name -> listOf(shelf(MediaKind.Series, ShelfKind.Newest, "", tr("Yeni eklenen diziler"), series.newest))
                HomeRow.Popular.name -> listOf(HomeBlock(row, HomeRow.Popular.title, popular.take(20), page = Page.Popular))
                HomeRow.MoviesOfToday.name -> listOf(HomeBlock(row, HomeRow.MoviesOfToday.title, titles = moviesOfToday, page = Page.InfoShelf(TitleShelf.moviesOfToday)))
                HomeRow.SeriesOfToday.name -> listOf(HomeBlock(row, HomeRow.SeriesOfToday.title, titles = seriesOfToday, page = Page.InfoShelf(TitleShelf.seriesOfToday)))
                HomeRow.AccountState.name -> listOf(HomeBlock(row, HomeRow.AccountState.title, accounts = accounts.reporting(accountLimit), page = Page.Accounts))
                HomeRow.NewestEpisodes.name, in HomeRow.loose -> emptyList()
                HomeRow.Genres.name -> movies.genres.take(8).map { HomeBlock("tur-${it.id}", it.title, it.items.take(12), isGenre = true, page = Page.Shelf(MediaKind.Movie, ShelfKind.Genre, it.id, it.title)) }
                else -> {
                    val kind = MediaKind.entries.firstOrNull { it.name == row.substringBefore(':') }
                    val section = kind?.let { mapOf(MediaKind.Live to live, MediaKind.Movie to movies, MediaKind.Series to series).getValue(it) }?.sections?.firstOrNull { it.id == row.substringAfter(':') }
                    listOfNotNull(if (kind == null || section == null) null else shelf(kind, ShelfKind.Category, section.id, section.shownTitle, section.items))
                }
            }
        }.filter { it.count > 0 }
    }
    DesignTheme(design, settings, look) {
    val ground = rememberGround(design)
    val list = rememberLazyListState()
    ReturnsToTop(navigator, list)
    val bar: @Composable () -> Unit = {
        // Telefonda düğmelere yer kalsın diye ad yazmaz, alttaki çubukta da yazıyor.
        if (look.isClassic) ClassicHomeBar(app, navigator, isRefreshing, Tab.Discover !in Tab.shown(tabs)) else TopBar(if (LocalIsTv.current) tr("Ana sayfa") else "") {
            if (isRefreshing) Busy()
            else if (accounts.isNotEmpty()) BarButton(Icons.Rounded.Refresh, tr("Listeleri yenile")) { library.refresh() }
            BarButton(Icons.Rounded.AutoFixHigh, tr("Ne izlesem?")) { navigator.open(Page.Discover(DiscoverPlace.Suggestions)) }
            if (Tab.Discover !in Tab.shown(tabs)) BarButton(Tab.Discover.icon, Tab.Discover.title) { navigator.open(Tab.Discover) }
            BarButton(Icons.Rounded.CalendarMonth, tr("Takvim")) { navigator.open(Page.Calendar) }
            BarButton(Icons.Rounded.Bookmarks, tr("Kitaplık")) { navigator.open(Page.Saved) }
            AccountsButton(app, navigator)
            BarButton(Icons.Rounded.Search, tr("Ara")) { navigator.open(Page.Search) }
            BarButton(Icons.Rounded.Settings, tr("Ayarlar")) { navigator.open(Page.Settings) }
        }
    }
    // Kapak'ta afiş ekranın tepesinden başlar, düğmeler üstünde kalır. Aşağı inilince arkaları dolar.
    val isUnder = design == HomeDesign.Cover && !LocalIsTv.current && coversOf(blocks).isNotEmpty()
    val isScrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 200 } }
    Box(Modifier.fillMaxSize().then(if (design == HomeDesign.Standard) Modifier else Modifier.background(ground.value))) {
    Column(Modifier.fillMaxSize()) {
        if (!isUnder) bar()
        // Listeler okunurken son açılıştaki yeniler, yarım kalanlar ve favoriler görünür.
        if (live.isEmpty && movies.newest.isEmpty() && series.newest.isEmpty() && movies.isEmpty && series.isEmpty) {
            Box(Modifier.weight(1f)) { EmptyLibrary(app, navigator, tr("içerik")) }
            return@Column
        }
        // Aynı bilgi sayfanın kendi hava satırında varsa iki kez yazmaz.
        val hasStrip = LocalLook.current.pageSpot == PageSpot.Hidden
        val top: LazyListScope.() -> Unit = {
            // En üstteki satır boyu sıfır olmadan hep durur: liste ona tutunur, raflar sonradan gelince sayfa aşağı kaymaz.
            item("hava") { Box(Modifier.heightIn(min = 1.dp)) { if (hasStrip) WeatherStrip(app, navigator) } }
            if (showsCapsules && accounts.count { !it.isAddon } > 1) item("kapsuller") { AccountCapsules(app) }
            for ((id, message) in problems) item("sorun$id") {
                FramedCard(Modifier.padding(horizontal = 16.dp), onClick = { navigator.open(Page.AccountInfo(id)) }) {
                    Column {
                        Text(tr("{1} yenilenemedi", library.account(id)?.name ?: tr("Hesap")), fontSize = 15.sp)
                        Text(message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        fun rows(order: List<String>, start: String?): LazyListScope.() -> Unit = {
            for (row in order) if (row !in hidden) when (row) {
                HomeRow.Featured.name -> if (picks.isNotEmpty()) item(row) { if (showsCards) MixCards(app, CardSection.Home, HomeRow.Featured.title, picks, { navigator.open(Page.Discover(DiscoverPlace.Suggestions)) }, navigator::open) else WideCards(app, CardSection.Home, HomeRow.Featured.title, picks, { navigator.open(Page.Discover(DiscoverPlace.Suggestions)) }, row == start, navigator::open) }
                HomeRow.Platforms.name -> if (platforms.isNotEmpty()) item(row) {
                    val icons by app.platformIcons.urls.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { app.platformIcons.refresh() }
                    Column {
                        ShelfTitle(HomeRow.Platforms.title)
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(platforms, key = { _, it -> it.name }) { _, platform ->
                                Column(Modifier.width(108.dp).tap { navigator.open(Page.PlatformPage(platform)) }.padding(8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                                    Box(Modifier.size(92.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                                        // Simge gelene kadar ve hiç gelmezse adı görünür.
                                        Text(platform.title, Modifier.padding(6.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                                        icons[platform]?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                    }
                                    Text(platform.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                HomeRow.Continue.name -> if (unfinished.isNotEmpty()) item("devam") {
                    var removed by remember { mutableStateOf<Progress?>(null) }
                    removed?.let { entry ->
                        AlertDialog(
                            { removed = null }, title = { Text(tr("Listeden çıkarılsın mı?")) }, text = { Text(tr("{1} için kaldığın yer silinir.", entry.item.shownName)) },
                            confirmButton = { TextButton({ removed = null; library.forget(entry) }) { Text(tr("Çıkar")) } }, dismissButton = { TextButton({ removed = null }) { Text(tr("Vazgeç")) } })
                    }
                    Column {
                        ShelfHeader(tr("İzlemeye devam et")) { HistoryButton(app, listOf(MediaKind.Movie, MediaKind.Series)) }
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(unfinished, key = { _, entry -> entry.item.id }) { index, entry ->
                                Poster(
                                    entry.item, Modifier.width(LocalLook.current.posters.width.dp), entry.fraction, entry.episode?.let { tr("{1}. sezon {2}. bölüm", entry.season, it) } ?: tr("{1} kaldı", clock(entry.duration - entry.position)),
                                    onLongClick = { removed = entry }, first = row == start && index == 0) { navigator.open(entry.item) }
                            }
                        }
                    }
                }
                HomeRow.Recents.name -> if (recents.isNotEmpty()) item("son") { ChannelShelf(tr("Son izlenen kanallar"), recents.take(10), row == start, action = { HistoryButton(app, listOf(MediaKind.Live)) }, onRemove = library::forgetRecent, onOpen = navigator::open) }
                HomeRow.FavoriteChannels.name -> favorites.filter { it.kind == MediaKind.Live }.let { channels -> if (channels.isNotEmpty()) item("favoriKanal") { ChannelShelf(tr("Favori kanallar"), channels, row == start, onOpen = navigator::open) } }
                HomeRow.FavoriteMovies.name, HomeRow.FavoriteSeries.name -> {
                    val (kind, title) = if (row == HomeRow.FavoriteMovies.name) MediaKind.Movie to HomeRow.FavoriteMovies.title else MediaKind.Series to HomeRow.FavoriteSeries.title
                    val titles = favorites.filter { it.kind == kind }
                    if (titles.isNotEmpty()) item(row) { PosterShelf(title, titles, { navigator.open(Page.Shelf(kind, ShelfKind.Favorites, "", title)) }, row == start, navigator::open) }
                }
                HomeRow.NewestMovies.name -> item("yeniFilm") { PosterShelf(tr("Yeni eklenen filmler"), movies.newest, { navigator.open(Page.Shelf(MediaKind.Movie, ShelfKind.Newest, "", tr("Yeni eklenen filmler"))) }, row == start, navigator::open) }
                HomeRow.NewestSeries.name -> item("yeniDizi") { PosterShelf(tr("Yeni eklenen diziler"), series.newest, { navigator.open(Page.Shelf(MediaKind.Series, ShelfKind.Newest, "", tr("Yeni eklenen diziler"))) }, row == start, navigator::open) }
                HomeRow.NewestEpisodes.name -> if (series.newest.isNotEmpty()) item("yeniBolum") { NewEpisodesShelf(app, navigator, series.newest) }
                HomeRow.Genres.name -> for (genre in movies.genres.take(8)) item("tur${genre.id}") {
                    PosterShelf(genre.title, genre.items, { navigator.open(Page.Shelf(MediaKind.Movie, ShelfKind.Genre, genre.id, genre.title)) }, onOpen = navigator::open)
                }
                HomeRow.SmartLists.name -> items(Names.lists, key = { "akilli" + it.id }) { SmartShelf(app, navigator, it) }
                in HomeRow.loose -> item(row) { HomeExtra(app, navigator, HomeRow.valueOf(row)) }
                else -> {
                    val kind = MediaKind.entries.firstOrNull { it.name == row.substringBefore(':') }
                    val section = kind?.let { mapOf(MediaKind.Live to live, MediaKind.Movie to movies, MediaKind.Series to series).getValue(it) }?.sections?.firstOrNull { it.id == row.substringAfter(':') }
                    if (kind == MediaKind.Live && section != null) item(row) { ChannelShelf(section.shownTitle, section.items.take(15), row == start, onOpen = navigator::open) }
                    else if (kind != null && section != null) item(row) { PosterShelf(section.shownTitle, section.items, { navigator.open(Page.Shelf(kind, ShelfKind.Category, section.id, section.shownTitle)) }, row == start, navigator::open) }
                }
            }
        }
        // Öteki tasarımlarda kutuya sığmayan satırlar en altta durur.
        val added = if (design == HomeDesign.Standard || design == HomeDesign.Cover) emptyList() else order.filter { it in HomeRow.loose && it !in HomeRow.boxed && it !in hidden }
        val hasShelves = titles.hasKey || accounts.any { it.type == AccountType.Addon && !it.isHidden }
        val hasExtra = hasShelves || added.isNotEmpty()
        val addedRows = rows(added, null)
        val extra: LazyListScope.() -> Unit = {
            addedRows()
            // Tanıtım sıraları yalnızca açık bir eklenti veya TMDB anahtarı varken eklenir, içerik yoksa karşılıksız kalırlar.
            if (hasShelves && !simple) for (shelf in TitleShelf.all(titles.hasKey, java.time.LocalDate.now().year)) item("tanitim" + shelf.id) { InfoRow(app, navigator, shelf) }
        }
        if (design == HomeDesign.Standard) {
            val all = rows(order, start)
            LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp)) { spaced(14.dp) { top(); if (simple) item("bolumler") { SectionButtons(navigator) }; all(); extra() } }
        } else {
            // Kapak'taki büyük afişler önerilerdendir, aşağıda yinelenmez.
            val rest = rows(order - HomeRow.Featured.name, null)
            HomeDesigned(app, navigator, design, blocks, ground, hasExtra, top, { top(); rest() }, extra, list, Modifier.weight(1f))
        }
    }
    if (isUnder) Column(Modifier.fillMaxWidth().background(ground.value.copy(alpha = if (isScrolled) 0.95f else 0f))) { bar() }
    }
    }
}

@Composable
fun ChannelShelf(title: String, channels: List<MediaItem>, first: Boolean, onMore: (() -> Unit)? = null, action: @Composable () -> Unit = {}, onRemove: ((MediaItem) -> Unit)? = null, onOpen: (MediaItem) -> Unit) {
    val isTv = LocalIsTv.current
    Column {
        ShelfHeader(title, onMore, action)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(channels, key = { _, channel -> channel.id }) { index, channel ->
                ChannelCard(channel, first && index == 0, onOpen) {
                    // Kumandada küçük düğmeye gidilmez, orada silme süresi menüsü kullanılır.
                    if (onRemove != null && !isTv) Icon(
                            Icons.Rounded.Close, tr("{1} listeden sil", channel.shownName), Modifier.align(Alignment.TopEnd).clip(CircleShape).clickable { onRemove(channel) }.padding(5.dp).size(18.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(2.dp), Color.White)
                }
            }
        }
    }
}

@Composable
fun ChannelCard(channel: MediaItem, first: Boolean = false, onOpen: (MediaItem) -> Unit, corner: @Composable BoxScope.() -> Unit = {}) {
    Column(Modifier.width(104.dp).tap(first = first) { onOpen(channel) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Artwork(channel.artwork, channel.shownName, Modifier.width(104.dp).height(70.dp), ContentScale.Fit, shape = CardShape)
            corner()
        }
        Text(channel.shownName, Modifier.padding(4.dp), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
