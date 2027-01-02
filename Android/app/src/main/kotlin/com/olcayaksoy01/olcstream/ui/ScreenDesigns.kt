package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AddedDay
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ScreenDesign
import com.olcayaksoy01.olcstream.core.TimeBlock
import com.olcayaksoy01.olcstream.core.placeOf
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.data.shownTitle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Paper = Color(0xFFF7F2E8)
private val Night = Color(0xFF08211C)
private val Mint = Color(0xFF66F2B3)
internal val MagazineRed = Color(0xFFC71F1F)
private val MosaicColors = listOf(0xFF6B33B8, 0xFF1A804D, 0xFFC72E33, 0xFF5C57D6, 0xFF731424, 0xFF087380).map(::Color)
private val TileShape = RoundedCornerShape(20.dp)
private val RowShape = RoundedCornerShape(8.dp)

@Composable
fun screenGround(design: ScreenDesign): Color = when (design) {
    ScreenDesign.Stage -> Color.Black
    ScreenDesign.Magazine -> Paper
    ScreenDesign.Time -> Night
    else -> MaterialTheme.colorScheme.background
}

/** Tasarımların kategori düğmesi. */
class ScreenChip(val id: String, val title: String, val count: Int? = null)

/** Seçilen kategori ve içindekiler. `open`: açık kanalın kimliği. `header`: listenin başındaki sıralama düğmeleri. */
class ScreenPage(val id: String, val title: String, val items: List<MediaItem>, val open: String?, val stars: Set<String>, val header: (@Composable () -> Unit)?, val star: (MediaItem) -> Unit, val onOpen: (MediaItem) -> Unit) {
    val isLive get() = items.firstOrNull()?.kind == MediaKind.Live
    val start get() = maxOf(items.placeOf(open), 0)
}

/** Seçilen tasarımla bir bölüm: kategoriler ve seçilenin içindekiler. */
@Composable
fun ScreenDesigned(app: OlcStreamApp, design: ScreenDesign, chips: List<ScreenChip>, page: ScreenPage, modifier: Modifier, isOverVideo: Boolean = false, /** Doluysa kategorilerin yanında arama düğmesi durur. */ onSearch: (() -> Unit)? = null, all: (@Composable () -> Unit)? = null, choose: (String) -> Unit) {
    // Dikey telefonda kanallar bütün eni kullanır.
    if (design == ScreenDesign.Desk && (!page.isLive || LocalConfiguration.current.screenWidthDp >= 700)) { Row(modifier) {
        DeskCategories(chips, page.id, choose)
        Spacer(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        key(page.id) { if (page.isLive) DeskChannels(app, page) else Desk(page) }
    }; return }
    Column(modifier) {
        if (onSearch == null) ScreenChips(chips, page.id, choose = choose) else Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenChips(chips, page.id, Modifier.weight(1f), choose)
            BarButton(Icons.Rounded.Search, tr("Ara"), onClick = onSearch)
            all?.invoke()
        }
        // Başka kategoriye geçince liste baştan başlar.
        key(page.id) {
            when (design) {
                ScreenDesign.Stage -> if (isOverVideo) Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Boş kalan yerde dokunuş görüntüye gider.
                    Box(Modifier.align(Alignment.TopEnd).padding(top = STAGE_CONTROLS, end = 10.dp).width(stagePanel()).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.45f))) { StageChannels(app, page) }
                } else if (page.isLive) StageChannels(app, page) else StageFilms(page)
                ScreenDesign.Magazine -> if (page.isLive) MagazineChannels(app, page) else Magazine(page)
                ScreenDesign.Time -> if (page.isLive) TimeChannels(app, page) else TimeFilms(page)
                ScreenDesign.Mosaic -> Mosaic(app, page)
                else -> if (page.isLive) DeskChannels(app, page) else Desk(page)
            }
        }
    }
}

@Composable
private fun ScreenChips(chips: List<ScreenChip>, chosen: String, modifier: Modifier = Modifier, choose: (String) -> Unit) {
    val count = growing(chips.size, 3, isReturning = false)
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(chips.take(count), key = { it.id }) { chip ->
            FilterChip(chip.id == chosen, { if (chip.id != chosen) choose(chip.id) }, { Text(chip.title + (chip.count?.let { "  $it" } ?: ""), maxLines = 1) }, Modifier.tvFocus(ChipShape))
        }
    }
}

/** Film ve dizide yeni eklenenler, favoriler, kategoriler ve türler tek sırada. */
@Composable
fun FilmDesigned(app: OlcStreamApp, design: ScreenDesign, kind: MediaKind, catalog: Catalog, showsGenres: Boolean, modifier: Modifier, onOpen: (MediaItem) -> Unit) {
    val all by app.library.favorites.collectAsStateWithLifecycle()
    val favorites = remember(all, kind) { all.filter { it.kind == kind } }
    val stars = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    var chosen by rememberSaveable(kind) { mutableStateOf("") }
    val chips = remember(catalog, favorites.isEmpty(), showsGenres) {
        buildList {
            if (catalog.newest.isNotEmpty()) add(ScreenChip("yeni", tr("Yeni eklenenler")))
            if (favorites.isNotEmpty()) add(ScreenChip("favoriler", tr("Favoriler")))
            for (section in catalog.sections) if (section.items.isNotEmpty()) add(ScreenChip("k-" + section.id, section.shownTitle, section.items.size))
            if (showsGenres) for (genre in catalog.genres) add(ScreenChip("t-" + genre.id, genre.title, genre.items.size))
        }
    }
    val chip = chips.firstOrNull { it.id == chosen } ?: chips.firstOrNull() ?: return
    val items = remember(catalog, favorites, chip.id) {
        when (chip.id) {
            "yeni" -> catalog.newest
            "favoriler" -> favorites
            else -> (if (chip.id.startsWith("k-")) catalog.sections else catalog.genres).firstOrNull { it.id == chip.id.drop(2) }?.items.orEmpty()
        }
    }
    ScreenDesigned(app, design, chips, ScreenPage(chip.id, chip.title, items, null, stars, null, app.library::toggleFavorite, onOpen), modifier) { chosen = it }
}

/** Filmde afiş kutuyu doldurur, kanalda logo kırpılmadan sığar. */
@Composable
private fun TilePicture(item: MediaItem, modifier: Modifier, shape: RoundedCornerShape = RowShape) =
    Artwork(item.artwork, shownName(item), modifier, if (item.kind == MediaKind.Live) ContentScale.Fit else ContentScale.Crop, shape = shape)

private fun shownName(item: MediaItem) = if (item.kind == MediaKind.Live) item.name else cleanName(item.name)

/** Liste açık kanaldan başlar, televizyonda satırlar birkaç karede kurulur. */
@Composable
internal fun PageList(page: ScreenPage, modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(12.dp), gap: Int = 0, skips: Int = 0, top: LazyListScope.() -> Unit = {}, row: @Composable (Int, MediaItem) -> Unit) {
    val extra = (if (page.header != null) 1 else 0) + skips
    val state = remember { LazyListState(if (page.start == 0) 0 else page.start + extra) }
    val shown = growing(page.items.size, 3, isReturning = state.firstVisibleItemIndex > 0)
    LazyColumn(modifier.fillMaxSize(), state, padding, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        page.header?.let { item("sira") { it() } }
        top()
        itemsIndexed(page.items.subList(0, minOf(shown, page.items.size)), key = { _, item -> item.id }) { index, item -> row(index, item) }
    }
}

@Composable
internal fun Starred(page: ScreenPage, item: MediaItem) { if (item.id in page.stars) Icon(Icons.Rounded.Star, tr("Favori"), Modifier.size(18.dp), LocalContentColor.current) }

// Sahne: her afiş bütün ekranı kaplar. Kanallar LiveDesigns.kt'tedir.

/** Sahnede listenin üstünde görüntünün düğmelerine kalan yer. */
internal val STAGE_CONTROLS = 56.dp

/** Görüntünün sağında duran listenin eni. */
@Composable
internal fun stagePanel() = minOf(300.dp, LocalConfiguration.current.screenWidthDp.dp * 0.56f)

@Composable
private fun StageFilms(page: ScreenPage) {
    val isTv = LocalIsTv.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tall = maxHeight
        val state = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize(), state, flingBehavior = rememberSnapFlingBehavior(state)) {
            itemsIndexed(page.items, key = { _, item -> item.id }) { index, item ->
                val open = Modifier.tap(RoundedCornerShape(if (isTv) 22.dp else 0.dp), { page.star(item) }, first = index == 0) { page.onOpen(item) }
                // Televizyonda afiş yana sığmaz, sağda bütün durur.
                if (isTv) Row(Modifier.fillMaxWidth().height(tall).padding(16.dp).then(open).padding(28.dp), Arrangement.spacedBy(32.dp), Alignment.CenterVertically) {
                    StageTitle(item, Modifier.weight(1f), 38)
                    Artwork(item.artwork, cleanName(item.name), Modifier.fillMaxHeight().aspectRatio(2 / 3f), shape = PosterShape)
                } else Box(Modifier.fillMaxWidth().height(tall).then(open), Alignment.BottomStart) {
                    Artwork(item.artwork, cleanName(item.name), Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.9f))))
                    StageTitle(item, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp), 32)
                }
            }
        }
    }
}

@Composable
private fun StageTitle(item: MediaItem, modifier: Modifier, size: Int) = Column(modifier, Arrangement.spacedBy(14.dp)) {
    Text(cleanName(item.name), color = Color.White, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
    item.genre?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Row(Modifier.background(Color.White, CircleShape).padding(horizontal = 28.dp, vertical = 11.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp), Color.Black)
        Text(tr("Aç"), color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

// Dergi: büyük başlık, kapak ve numaralı satırlar.

@Composable
private fun Magazine(page: ScreenPage) {
    // Canlı'da üstte zaten görüntü var.
    val cover = page.items.firstOrNull()?.takeIf { it.kind != MediaKind.Live }
    PageList(page, padding = PaddingValues(16.dp), skips = 1, top = {
        item("baslik") {
            Column(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                Text(page.title, fontFamily = FontFamily.Serif, fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.fillMaxWidth().height(3.dp).background(Color.Black))
            }
        }
    }) { index, item -> if (item.id == cover?.id) MagazineCover(page, item) else MagazineRow(page, index, item) }
}

@Composable
internal fun MagazineLabel(text: String) = Text(text, Modifier.background(MagazineRed).padding(horizontal = 8.dp, vertical = 3.dp), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)

@Composable
private fun MagazineCover(page: ScreenPage, item: MediaItem) {
    val open = Modifier.padding(bottom = 14.dp).tap(RowShape, { page.star(item) }, first = true) { page.onOpen(item) }
    val title: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, Arrangement.spacedBy(10.dp)) {
            MagazineLabel(tr("Öne çıkan"))
            Text(cleanName(item.name), fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
    if (LocalIsTv.current) Row(open.fillMaxWidth().padding(10.dp), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) {
        TilePicture(item, Modifier.width(170.dp).aspectRatio(2 / 3f))
        title(Modifier.weight(1f))
    } else Column(open, Arrangement.spacedBy(10.dp)) {
        TilePicture(item, Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(0.dp))
        title(Modifier)
    }
}

@Composable
private fun MagazineRow(page: ScreenPage, index: Int, item: MediaItem) {
    val isOpen = item.id == page.open
    Row(
        Modifier.fillMaxWidth().drawBehind { drawLine(Color.Black.copy(alpha = 0.2f), Offset.Zero, Offset(size.width, 0f)) }
            .tap(RowShape, { page.star(item) }, first = index == page.start) { page.onOpen(item) }.semantics { selected = isOpen }.padding(vertical = 10.dp, horizontal = 4.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text("${index + 1}", Modifier.widthIn(min = 34.dp), color = if (isOpen) MagazineRed else Color(0xFF6B655A), fontFamily = FontFamily.Serif, fontSize = 20.sp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (isOpen) MagazineLabel(tr("Şimdi açık"))
            Text(shownName(item), color = Color.Black, fontFamily = FontFamily.Serif, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Starred(page, item)
        TilePicture(item, Modifier.size(52.dp, if (item.kind == MediaKind.Live) 44.dp else 72.dp), RoundedCornerShape(4.dp))
    }
}

// Zaman: kanallar saat çizgisinde, filmler eklendikleri günde.

@Composable
private fun TimeFilms(page: ScreenPage) {
    val days by produceState(emptyList<AddedDay>(), page.items) { value = withContext(Dispatchers.Default) { AddedDay.of(page.items) } }
    val state = rememberLazyListState()
    val shown = growing(days.size, 1, isReturning = state.firstVisibleItemIndex > 0, key = days.isEmpty())
    val today = LocalDate.now()
    LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(bottom = 24.dp)) {
        itemsIndexed(days.take(shown), key = { _, day -> day.date?.toString() ?: "bilinmiyor" }) { index, day ->
            Box(Modifier.drawBehind {
                val x = 22.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.25f), Offset(x, 24.dp.toPx()), Offset(x, size.height), 2.dp.toPx())
                drawCircle(Color.Red, 6.dp.toPx(), Offset(x, 22.dp.toPx()))
            }.padding(start = 24.dp, bottom = 14.dp)) {
                PosterShelf(
                    when (day.date) {
                        null -> tr("Eklenme tarihi bilinmiyor")
                        today -> tr("Bugün eklendi")
                        today.minusDays(1) -> tr("Dün eklendi")
                        else -> day.date.format(dayFormat)
                    }, day.items, first = index == 0, onOpen = page.onOpen)
            }
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", AppLanguage.locale)

// Masa: solda kategoriler, sağda sık liste.

@Composable
private fun DeskCategories(chips: List<ScreenChip>, chosen: String, choose: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val state = remember { LazyListState(maxOf(chips.indexOfFirst { it.id == chosen } - 2, 0)) }
    val count = growing(chips.size, 3, isReturning = state.firstVisibleItemIndex > 0)
    LazyColumn(Modifier.width(if (LocalIsTv.current) 190.dp else 124.dp).fillMaxHeight(), state, PaddingValues(4.dp)) {
        items(chips.take(count), key = { it.id }) { chip ->
            val isChosen = chip.id == chosen
            Column(
                Modifier.fillMaxWidth().background(if (isChosen) colors.primary.copy(alpha = 0.16f) else Color.Transparent, RowShape).tap(RowShape) { if (!isChosen) choose(chip.id) }
                    .semantics { selected = isChosen }.heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 5.dp), Arrangement.Center) {
                Text(chip.title, color = if (isChosen) colors.primary else colors.onSurface, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (chip.count != null) Text("${chip.count}", color = colors.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun Desk(page: ScreenPage) {
    val colors = MaterialTheme.colorScheme
    PageList(page, padding = PaddingValues(4.dp)) { index, item ->
        val isOpen = item.id == page.open
        Row(
            Modifier.fillMaxWidth().background(if (isOpen) colors.primary else Color.Transparent, RowShape).tap(RowShape, { page.star(item) }, first = index == page.start) { page.onOpen(item) }
                .semantics { selected = isOpen }.heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            TilePicture(item, Modifier.size(30.dp, if (item.kind == MediaKind.Live) 30.dp else 40.dp), RoundedCornerShape(4.dp))
            Text(shownName(item), Modifier.weight(1f), color = if (isOpen) colors.onPrimary else colors.onSurface, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = if (isOpen) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.id in page.stars) Icon(Icons.Rounded.Star, tr("Favori"), Modifier.size(16.dp), if (isOpen) colors.onPrimary else colors.primary)
        }
    }
}

// Mozaik: renkli büyük karolar.

@Composable
private fun Mosaic(app: OlcStreamApp, page: ScreenPage) {
    val now = rememberSeconds()
    val big = page.items.firstOrNull()?.takeIf { it.kind != MediaKind.Live && !LocalIsTv.current }
    val state = remember { LazyGridState(if (page.start == 0) 0 else page.start + if (page.header != null) 1 else 0) }
    val shown = growing(page.items.size, 4, isReturning = state.firstVisibleItemIndex > 0, enough = 16, step = 2)
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state, PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        page.header?.let { item("sira", span = { GridItemSpan(maxLineSpan) }) { it() } }
        itemsIndexed(page.items.subList(0, minOf(shown, page.items.size)), key = { _, item -> item.id }, span = { index, _ -> GridItemSpan(if (index == 0 && big != null) maxLineSpan else 1) }) { index, item ->
            if (item.id == big?.id) Box(Modifier.aspectRatio(1.2f).tap(TileShape, { page.star(item) }, first = true) { page.onOpen(item) }, Alignment.BottomStart) {
                TilePicture(item, Modifier.fillMaxSize(), TileShape)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f)), TileShape))
                Text(cleanName(item.name), Modifier.padding(16.dp), color = Color.White, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else if (page.isLive) MosaicChannel(app, page, index, item, MosaicColors[index % MosaicColors.size], now) else MosaicTile(page, index, item)
        }
    }
}

@Composable
private fun MosaicTile(page: ScreenPage, index: Int, item: MediaItem) {
    val isLive = item.kind == MediaKind.Live
    val isOpen = item.id == page.open
    Box(
        Modifier.height(128.dp).background(MosaicColors[index % MosaicColors.size], TileShape).then(if (isOpen) Modifier.border(4.dp, Color.White, TileShape) else Modifier)
            .tap(TileShape, { page.star(item) }, first = index == page.start) { page.onOpen(item) }.semantics { selected = isOpen }) {
        TilePicture(item, Modifier.align(Alignment.BottomEnd).padding(10.dp).size(if (isLive) 62.dp else 54.dp, if (isLive) 62.dp else 80.dp), RoundedCornerShape(10.dp))
        Text(
            shownName(item), Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, end = if (isLive) 12.dp else 70.dp), color = Color.White, fontSize = 16.sp, lineHeight = 19.sp,
            fontWeight = FontWeight.SemiBold, maxLines = if (isLive) 2 else 5, overflow = TextOverflow.Ellipsis)
        if (item.id in page.stars) Icon(Icons.Rounded.Star, tr("Favori"), Modifier.align(Alignment.BottomStart).padding(12.dp).size(18.dp), Color.White)
    }
}

@Composable
fun ScreenDesignScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    DesignPicker(
        tr("Ekran tasarımı"), tr("Canlı TV, Film ve Dizi ekranlarının görünümü. Seçtiğin hemen uygulanır, istediğin zaman Standart'a dönebilirsin."),
        ScreenDesign.entries, look.screen, { it.title }, { it.note }, navigator, { design -> app.library.updateLook { it.copy(screen = design) } }) { ScreenSketch(it) }
}

@Composable
private fun Bars(count: Int, color: Color, modifier: Modifier = Modifier, tall: Int = 6) =
    Column(modifier, Arrangement.spacedBy(7.dp)) { repeat(count) { Spacer(Modifier.fillMaxWidth().height(tall.dp).background(color, CircleShape)) } }

@Composable
private fun ScreenSketch(design: ScreenDesign) {
    val soft = Color.White.copy(alpha = 0.25f)
    when (design) {
        ScreenDesign.Standard -> Column(Modifier.fillMaxSize().background(Color.Black).padding(10.dp), Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.fillMaxWidth().weight(1f).background(Blue, RowShape)); Bars(4, soft, tall = 9)
        }
        ScreenDesign.Stage -> Box(Modifier.fillMaxSize().background(Orange)) {
            Box(Modifier.align(Alignment.CenterEnd).width(58.dp).fillMaxHeight().background(Color.Black.copy(alpha = 0.45f)).padding(8.dp), Alignment.Center) { Bars(7, Color.White.copy(alpha = 0.45f)) }
            Spacer(Modifier.align(Alignment.BottomStart).padding(10.dp).size(52.dp, 12.dp).background(Color.White, CircleShape))
        }
        ScreenDesign.Magazine -> Column(Modifier.fillMaxSize().background(Paper).padding(10.dp), Arrangement.spacedBy(7.dp)) {
            Text(tr("Dergi"), color = Color.Black, fontFamily = FontFamily.Serif, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Spacer(Modifier.fillMaxWidth().weight(1f).background(Blue)); Spacer(Modifier.size(30.dp, 7.dp).background(MagazineRed)) }
                Bars(6, Color.Black.copy(alpha = 0.3f), Modifier.width(48.dp), 4)
            }
        }
        ScreenDesign.Time -> Column(Modifier.fillMaxSize().background(Night).drawWithContent {
            drawContent(); drawLine(Color.Red, Offset(size.width * 0.42f, size.height * 0.45f), Offset(size.width * 0.42f, size.height), 2.dp.toPx())
        }.padding(10.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
            Spacer(Modifier.size(74.dp, 36.dp).background(Blue, RowShape))
            for (row in 0..3) Row(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Spacer(Modifier.width((40 + row % 3 * 18).dp).fillMaxHeight().background(Mint.copy(alpha = 0.35f), RoundedCornerShape(4.dp)))
                Spacer(Modifier.weight(1f).fillMaxHeight().background(Mint.copy(alpha = 0.15f), RoundedCornerShape(4.dp)))
            }
        }
        ScreenDesign.Desk -> Row(Modifier.fillMaxSize().background(Color(0xFF1A1A1A)).padding(10.dp), Arrangement.spacedBy(7.dp)) {
            Bars(8, soft, Modifier.width(34.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) { Bars(2, soft); Spacer(Modifier.fillMaxWidth().height(11.dp).background(Color(0xFF2F7BF6), RoundedCornerShape(3.dp))); Bars(5, soft) }
        }
        ScreenDesign.Mosaic -> Column(Modifier.fillMaxSize().background(Color.Black).padding(8.dp), Arrangement.spacedBy(5.dp)) {
            for (line in 0..2) Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                if (line == 0) Spacer(Modifier.weight(2f).fillMaxHeight().background(Blue, RowShape))
                for (color in listOf(0..0, 1..3, 4..5)[line]) Spacer(Modifier.weight(if (color == 5) 2f else 1f).fillMaxHeight().background(MosaicColors[color], RowShape))
            }
        }
    }
}
