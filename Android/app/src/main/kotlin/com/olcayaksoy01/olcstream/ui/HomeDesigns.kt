package com.olcayaksoy01.olcstream.ui
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Account
import com.olcayaksoy01.olcstream.core.BoardLayout
import com.olcayaksoy01.olcstream.core.HomeDesign
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Platform
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Look
import com.olcayaksoy01.olcstream.data.Settings
import com.olcayaksoy01.olcstream.data.shownArtwork
import com.olcayaksoy01.olcstream.data.shownName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ana sayfanın bir rafı, hangi tasarımla çizileceğinden bağımsız. `page`: rafın tamamı. */
class HomeBlock(
    val id: String, val title: String, val items: List<MediaItem> = emptyList(), val platforms: List<Platform> = emptyList(),
    /** Hesaplarda olmayabilir, sıra numarasıyla görünür. */ val titles: List<TitleInfo> = emptyList(),
    val accounts: List<Account> = emptyList(), val isGenre: Boolean = false, val page: Page,
) {
    val count get() = items.size + platforms.size + titles.size + accounts.size
    val isPosters get() = titles.isNotEmpty() || items.any { it.kind != MediaKind.Live }
    /** Pano'da boydan boya duran afişli raf. */
    val isWide get() = !isGenre && items.any { it.kind != MediaKind.Live }
}

private val BoxShape = RoundedCornerShape(22.dp)
private val IconShape = RoundedCornerShape(14.dp)
private val SmallShape = RoundedCornerShape(10.dp)
private val ThinShape = RoundedCornerShape(8.dp)
private val Maroon = Color(0xFF4D142B)
private val CoverStart = Color(0xFF29121A)
private val StripGround = Color(0xFF0A0A0A)
private val PageColors = listOf(Color(0xFF242938), Color(0xFF083380), Color(0xFF0D522E), Color(0xFF401F73), Color(0xFF1A3D21), Color(0xFF6B1217))
/** Pano'da türlerin sırayla aldığı zemin ve yazı renkleri. */
private val GenreColors = listOf(Color(0xFF293DAD) to Color.White, Color(0xFF215C40) to Color.White, Color(0xFFD14D8F) to Color.White, Color(0xFFF5CC59) to Color.Black)

/** Zemini belli tasarımlar temadan bağımsız, kendi açık veya koyu renkleriyle çizilir. */
@Composable
fun DesignTheme(design: HomeDesign, settings: Settings, look: Look, content: @Composable () -> Unit) = FixedTheme(design.isDark, settings, look, content)

@Composable
fun FixedTheme(isDark: Boolean?, settings: Settings, look: Look, content: @Composable () -> Unit) {
    if (isDark == null) { content(); return }
    val density = LocalDensity.current
    val view = LocalView.current
    val before = settings.isDark(look)
    // Saat ve pil simgeleri de sayfanın zemininde okunur.
    if (!LocalIsTv.current && isDark != before) DisposableEffect(isDark) {
        val bars = view.context.activity()?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = !isDark
        onDispose { bars?.isAppearanceLightStatusBars = !before }
    }
    OlcTheme(settings, look, isDark) { CompositionLocalProvider(LocalDensity provides density, LocalContentColor provides if (isDark) Color.White else Color.Black, content = content) }
}

private tailrec fun Context.activity(): Activity? = this as? Activity ?: (this as? ContextWrapper)?.baseContext?.activity()

/** Sayfanın ilk zemini. Kapak ve Sayfa onu sonra değiştirir. */
@Composable
fun rememberGround(design: HomeDesign): MutableState<Color> {
    val plain = MaterialTheme.colorScheme.background
    return remember(design, plain) {
        mutableStateOf(when (design) { HomeDesign.Cover -> deep(CoverStart); HomeDesign.Pages -> PageColors[0]; HomeDesign.Strip -> StripGround; else -> plain })
    }
}

private fun deep(color: Color) = lerp(color, Color.Black, 0.25f)

/** Seçilen tasarımla ana sayfa. `rows`: standart görünümün rafları, Kapak'ta afişin altında durur. `extra`: eklenti ve TMDB sıraları. */
@Composable
fun HomeDesigned(
    app: OlcStreamApp, navigator: Navigator, design: HomeDesign, blocks: List<HomeBlock>, ground: MutableState<Color>, hasExtra: Boolean,
    top: LazyListScope.() -> Unit, rows: LazyListScope.() -> Unit, extra: LazyListScope.() -> Unit, list: LazyListState, modifier: Modifier,
) {
    LaunchedEffect(Unit) { app.platformIcons.refresh() }
    when (design) {
        HomeDesign.Cover -> Cover(app, navigator, coversOf(blocks), ground, rows, extra, list, modifier)
        HomeDesign.Board -> Board(app, navigator, blocks, top, extra, list, modifier)
        HomeDesign.Strip -> Strip(app, navigator, blocks, top, extra, list, modifier)
        else -> Pages(app, navigator, blocks, ground, hasExtra, extra, modifier)
    }
}

/** Filmde afiş kartı doldurur, kanalda logo kırpılmadan sığar. */
@Composable
private fun BlockPicture(item: MediaItem, modifier: Modifier, shape: RoundedCornerShape) =
    Artwork(item.shownArtwork, cleanName(item.shownName), modifier, if (item.kind == MediaKind.Live) ContentScale.Fit else ContentScale.Crop, shape = shape)

@Composable
private fun PlatformPicture(app: OlcStreamApp, platform: Platform, modifier: Modifier, shape: RoundedCornerShape) {
    val icons by app.platformIcons.urls.collectAsStateWithLifecycle()
    Artwork(icons[platform], platform.title, modifier, showsName = true, shape = shape)
}

/** Kaçıncı sayfada olunduğu. Sayfa çoksa yalnızca yakındakiler görünür. */
@Composable
private fun PageDots(count: Int, index: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    val first = maxOf(0, minOf(index - 3, count - 7))
    Row(modifier, Arrangement.spacedBy(6.dp)) {
        for (page in first until minOf(count, first + 7)) Box(Modifier.size(if (page == index) 18.dp else 6.dp, 6.dp).background(Color.White.copy(alpha = if (page == index) 1f else 0.4f), CircleShape))
    }
}

// Kapak: ekranın tepesinden başlayan büyük afiş, sayfanın geri kalanı o afişin renginde.

/** Kanalların büyük afişi olmaz. */
fun coversOf(blocks: List<HomeBlock>): List<MediaItem> =
    blocks.firstOrNull { it.isWide || it.isGenre }?.items.orEmpty().filter { it.kind != MediaKind.Live && it.artwork != null }.take(6)

@Composable
private fun Cover(
    app: OlcStreamApp, navigator: Navigator, covers: List<MediaItem>, ground: MutableState<Color>, rows: LazyListScope.() -> Unit, extra: LazyListScope.() -> Unit,
    list: LazyListState, modifier: Modifier,
) {
    val isTv = LocalIsTv.current
    val row = rememberLazyListState()
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val nearest by remember { derivedStateOf { row.layoutInfo.run { visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset) }?.index ?: 0 } } }
    val index = (if (isTv) chosen else nearest).coerceIn(0, maxOf(0, covers.size - 1))
    val current = covers.getOrNull(index)
    val context = LocalContext.current
    LaunchedEffect(current?.id) { current?.shownArtwork?.let { url -> posterColor(context, url)?.let { ground.value = deep(it) } } }
    LazyColumn(modifier, list, PaddingValues(bottom = 24.dp)) { spaced(14.dp) {
        if (current != null) item("kapak") {
            if (isTv) WideCover(app, navigator, current, covers.size, index) { chosen = (index + 1) % covers.size }
            else BoxWithConstraints(contentAlignment = Alignment.BottomCenter) {
                val wide = maxWidth
                val tall = minOf(wide / 0.64f, 720.dp)
                LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row)) {
                    itemsIndexed(covers, key = { _, item -> item.id }) { _, item -> TallCover(app, navigator, item, Modifier.size(wide, tall), ground.value) }
                }
                PageDots(covers.size, index, Modifier.padding(bottom = 10.dp))
            }
        }
        rows()
        extra()
    } }
}

/** Ad, IMDb puanı, oynatma ve favori düğmeleri. `onNext`: televizyonda sıradaki afiş. */
@Composable
private fun CoverButtons(app: OlcStreamApp, navigator: Navigator, item: MediaItem, modifier: Modifier, onNext: (() -> Unit)? = null) {
    val isTv = onNext != null
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val isFavorite = favorites.any { it.id == item.id }
    val rating by produceState<Double?>(null, item.id) { value = quietly { app.extras.titles.value.info(item)?.rating } }
    Column(modifier, Arrangement.spacedBy(if (isTv) 18.dp else 12.dp), if (isTv) Alignment.Start else Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                cleanName(item.shownName), Modifier.weight(1f, fill = false), Color.White, fontSize = if (isTv) 34.sp else 16.sp, lineHeight = if (isTv) 40.sp else 20.sp,
                fontWeight = FontWeight.SemiBold, textAlign = if (isTv) TextAlign.Start else TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            rating?.let { Text("IMDb %.1f".format(it), color = Color.White, fontSize = if (isTv) 18.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val isMovie = item.kind == MediaKind.Movie
            // Dizide hangi bölümün açılacağı dizinin sayfasında belli olur.
            fun start() {
                if (!isMovie) return navigator.open(item)
                val known = app.library.progress.value.firstOrNull { it.item.id == item.id && !it.isFinished }
                app.playback.playMovie(item, known?.position ?: 0)
            }
            Row(
                (if (isTv) Modifier.width(210.dp) else Modifier.weight(1f, fill = false).widthIn(max = 420.dp).fillMaxWidth()).height(48.dp).background(Color.White, CircleShape).tap(CircleShape, first = isTv) { start() },
                Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Icon(if (isMovie) Icons.Rounded.PlayArrow else Icons.Rounded.Info, null, Modifier.size(22.dp), Color.Black)
                Text(if (isMovie) tr("Oynat") else tr("Detaylar"), color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            CoverButton(if (isFavorite) Icons.Rounded.Check else Icons.Rounded.Add, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle")) { app.library.toggleFavorite(item) }
            if (onNext != null) {
                if (isMovie) CoverButton(Icons.Rounded.Info, tr("Detaylar")) { navigator.open(item) }
                CoverButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Sıradaki afiş"), onNext)
            }
        }
    }
}

@Composable
private fun CoverButton(icon: ImageVector, title: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).background(Color.White.copy(alpha = 0.22f), CircleShape).tap(CircleShape, onClick = onClick), Alignment.Center) { Icon(icon, title, tint = Color.White) }

@Composable
private fun TallCover(app: OlcStreamApp, navigator: Navigator, item: MediaItem, modifier: Modifier, ground: Color) {
    Box(modifier.tap(RoundedCornerShape(0.dp)) { navigator.open(item) }, Alignment.BottomCenter) {
        Artwork(item.shownArtwork, cleanName(item.shownName), Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Transparent, ground))))
        CoverButtons(app, navigator, item, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 32.dp))
    }
}

/** Televizyonda afiş yana sığmaz, sağda bütün durur. */
@Composable
private fun WideCover(app: OlcStreamApp, navigator: Navigator, item: MediaItem, count: Int, index: Int, onNext: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 12.dp), Arrangement.spacedBy(28.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(22.dp)) {
            CoverButtons(app, navigator, item, Modifier, onNext)
            PageDots(count, index)
        }
        Artwork(item.shownArtwork, cleanName(item.shownName), Modifier.height(310.dp).aspectRatio(2 / 3f), shape = PosterShape)
    }
}

/** Afişin genel rengi. Üstüne beyaz yazı gelebilsin diye koyultulur. */
internal suspend fun posterColor(context: Context, url: String): Color? = withContext(Dispatchers.Default) {
    val request = ImageRequest.Builder(context).data(url).size(40).precision(Precision.INEXACT).allowHardware(false).build()
    val picture = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap() ?: return@withContext null
    val pixel = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(picture, 8, 8, true), 1, 1, true).getPixel(0, 0)
    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(pixel, it) }
    // Siyah beyaz afişte renk uydurulmaz.
    if (hsv[1] >= 0.08f) hsv[1] = minOf(0.75f, hsv[1] * 1.5f)
    hsv[2] = (hsv[2] * 0.6f).coerceIn(0.14f, 0.3f)
    Color(android.graphics.Color.HSVToColor(hsv))
}

// Hesap

/** Halkada kalan süre, yanında gün ve izleyen cihaz sayısı. Bir yıldan uzun süre tam halkadır. */
@Composable
fun AccountRing(app: OlcStreamApp, account: Account, size: Dp) {
    val result = accountStatus(app, account)
    val status = result?.getOrNull()
    val days = status?.daysLeft
    val colors = MaterialTheme.colorScheme
    val part = if (status == null) 0f else days?.let { (it / 365f).coerceIn(0f, 1f) } ?: 1f
    Row(horizontalArrangement = Arrangement.spacedBy(size * 0.22f), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(size).drawBehind {
            val line = this.size.width * 0.11f
            val side = Size(this.size.width - line, this.size.height - line)
            val start = Offset(line / 2, line / 2)
            drawArc(colors.onSurface.copy(alpha = 0.16f), 0f, 360f, false, start, side, style = Stroke(line))
            if (part > 0) drawArc(Color(if ((days ?: 99) < 7) 0xFFFF9500 else 0xFF34C759), -90f, 360 * part, false, start, side, style = Stroke(line, cap = StrokeCap.Round))
        })
        Column {
            Text(account.name, color = colors.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                statusText(result), color = if (result != null && status == null) colors.error else colors.onSurface, fontSize = if (size > 50.dp) 21.sp else if (size > 40.dp) 16.sp else 15.sp,
                lineHeight = if (size > 50.dp) 25.sp else 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            status?.devices?.let { Text(tr("İzleyen cihaz {1}", it), color = colors.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

// Pano: her raf bir kutu. Afişli raflar boydan boya, ötekiler yan yana.

@Composable
private fun isBroad() = LocalConfiguration.current.screenWidthDp >= 600

@Composable
private fun Board(app: OlcStreamApp, navigator: Navigator, blocks: List<HomeBlock>, top: LazyListScope.() -> Unit, extra: LazyListScope.() -> Unit, list: LazyListState, modifier: Modifier) {
    val broad = isBroad()
    val lines = remember(blocks, broad) { BoardLayout.lines(blocks.map { it.isWide }, if (broad) 3 else 2) }
    val colors = remember(blocks) { blocks.filter { it.isGenre }.mapIndexed { index, block -> block.id to GenreColors[index % GenreColors.size] }.toMap() }
    LazyColumn(modifier, list, PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        top()
        items(lines, key = { "pano" + blocks[it.first()].id }) { line ->
            Row(Modifier.padding(horizontal = 16.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                for (place in line) BoardBox(app, navigator, blocks[place], colors[blocks[place].id], if (broad) 8 else 4, line.size == 1, place == 0, Modifier.weight(1f).fillMaxHeight())
            }
        }
        extra()
    }
}

@Composable
private fun BoardBox(app: OlcStreamApp, navigator: Navigator, block: HomeBlock, color: Pair<Color, Color>?, posters: Int, isAlone: Boolean, first: Boolean, modifier: Modifier) {
    val ground = color?.first ?: MaterialTheme.colorScheme.surfaceContainer
    val text = color?.second ?: MaterialTheme.colorScheme.onSurface
    Column(modifier.heightIn(min = if (block.isGenre) 140.dp else if (block.isWide || isAlone) 0.dp else 196.dp).background(ground, BoxShape).padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().tap(SmallShape, first = first) { navigator.open(block.page) }.heightIn(min = 44.dp).padding(horizontal = 6.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(block.title, Modifier.weight(1f), text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (block.isWide) Text(tr("{1} içerik", block.count), color = text.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
        }
        @Composable fun Picture(item: MediaItem, modifier: Modifier) = BlockPicture(item, modifier.aspectRatio(2 / 3f).tap(SmallShape) { navigator.open(item) }, SmallShape)
        val inside = Modifier.padding(horizontal = 6.dp)
        when {
            block.isWide -> Row(inside, Arrangement.spacedBy(8.dp)) {
                // Az afiş varsa kalanlar büyümez.
                repeat(posters) { place -> block.items.getOrNull(place)?.let { Picture(it, Modifier.weight(1f)) } ?: Spacer(Modifier.weight(1f)) }
            }
            block.isGenre -> Row(inside, Arrangement.spacedBy(8.dp)) { for (item in block.items.take(2)) Picture(item, Modifier.width(56.dp)) }
            block.titles.isNotEmpty() -> Column(Modifier, Arrangement.spacedBy(4.dp)) { block.titles.take(6).forEachIndexed { index, title -> NumberedLine(title, index + 1) { navigator.open(Page.Info(title)) } } }
            block.accounts.isNotEmpty() -> Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
                // Dar kutuya bir hesap sığar, ötekiler başlığa basınca görünür.
                val account = block.accounts.first()
                Box(Modifier.fillMaxWidth().tap(SmallShape) { navigator.open(Page.AccountInfo(account.id)) }.padding(6.dp)) { AccountRing(app, account, 44.dp) }
            }
            else -> Column(inside, Arrangement.spacedBy(10.dp)) {
                // Sütunlar kutuyu doldurur. Yarım kutuda iki, satırı tek başına dolduranda ve geniş ekranda dört simge yan yana durur.
                val across = if (isAlone && posters > 4) 8 else if (isAlone || posters > 4) 4 else 2
                val count = if (posters > 4) 8 else 4
                for (line in block.platforms.take(count).ifEmpty { block.items.take(count) }.chunked(across)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cell = Modifier.weight(1f).aspectRatio(1f)
                    for (one in line) when (one) {
                        is Platform -> PlatformPicture(app, one, cell.tap(IconShape) { navigator.open(Page.PlatformPage(one)) }, IconShape)
                        is MediaItem -> BlockPicture(one, cell.tap(IconShape) { navigator.open(one) }, IconShape)
                    }
                    repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Sıra numarası, küçük afiş ve ad. */
@Composable
private fun NumberedLine(title: TitleInfo, number: Int, onOpen: () -> Unit) =
    Row(Modifier.fillMaxWidth().tap(SmallShape, onClick = onOpen).padding(horizontal = 6.dp, vertical = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text("$number", Modifier.width(18.dp), Color(0xFF007AFF), fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
        Artwork(title.poster, title.name, Modifier.size(32.dp, 46.dp), shape = ThinShape)
        Text(title.name, Modifier.weight(1f), fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }

// Sayfa: her sayfada bir raf. Üstte rafların adı büyük yazar, her sayfanın rengi başkadır.

@Composable
private fun Pages(app: OlcStreamApp, navigator: Navigator, blocks: List<HomeBlock>, ground: MutableState<Color>, hasExtra: Boolean, extra: LazyListScope.() -> Unit, modifier: Modifier) {
    val count = blocks.size + if (hasExtra) 1 else 0
    if (count == 0) return
    val isTv = LocalIsTv.current
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val pager = rememberPagerState(chosen.coerceIn(0, count - 1)) { count }
    val index = (if (isTv) chosen else pager.currentPage).coerceIn(0, count - 1)
    val scope = rememberCoroutineScope()
    val tabs = rememberLazyListState()
    LaunchedEffect(index) {
        ground.value = PageColors[index % PageColors.size]
        if (!isTv) { chosen = index; tabs.animateScrollToItem(index) }
    }
    @Composable fun Shown(place: Int) {
        if (place < blocks.size) BigShelf(app, navigator, blocks[place], Modifier.fillMaxSize())
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = extra)
    }
    Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        LazyRow(Modifier.fillMaxWidth(), tabs, PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(count) { place ->
                val isShown = place == index
                Text(
                    blocks.getOrNull(place)?.title ?: tr("Öneriler"),
                    Modifier.tap(SmallShape, first = place == 0) { if (isTv) chosen = place else scope.launch { pager.animateScrollToPage(place) } }
                        .semantics { selected = isShown }.padding(horizontal = 8.dp, vertical = 5.dp),
                    color = Color.White.copy(alpha = if (isShown) 1f else 0.35f), fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        if (isTv) Box(Modifier.weight(1f)) { androidx.compose.runtime.key(index) { Shown(index) } } else HorizontalPager(pager, Modifier.weight(1f)) { Shown(it) }
        PageDots(count, index, Modifier.padding(bottom = 8.dp))
    }
}

@Composable
private fun BigShelf(app: OlcStreamApp, navigator: Navigator, block: HomeBlock, modifier: Modifier) {
    val shown = growing(block.items.size, 2, isReturning = false, key = block.id)
    val isLive = block.items.firstOrNull()?.kind == MediaKind.Live
    val now = rememberSeconds()
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(if (isLive) 0.dp else 14.dp)) {
        itemsIndexed(block.items.take(shown), key = { _, item -> item.id }, span = { _, _ -> GridItemSpan(if (isLive) maxLineSpan else 1) }) { _, item ->
            if (isLive) ChannelLine(app, item, now) { navigator.open(item) } else Poster(item) { navigator.open(item) }
        }
        itemsIndexed(block.titles, key = { _, title -> title.id }) { place, title -> InfoCard(title, number = place + 1) { navigator.open(Page.Info(title)) } }
        items(block.platforms.size) { index ->
            val platform = block.platforms[index]
            PlatformPicture(app, platform, Modifier.aspectRatio(1f).tap(BoxShape) { navigator.open(Page.PlatformPage(platform)) }, BoxShape)
        }
        items(block.accounts.size, span = { GridItemSpan(maxLineSpan) }) { index ->
            val account = block.accounts[index]
            Box(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.09f), BoxShape).tap(BoxShape) { navigator.open(Page.AccountInfo(account.id)) }.padding(16.dp)) { AccountRing(app, account, 56.dp) }
        }
        if (block.platforms.isEmpty() && shown == block.items.size) item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.padding(top = 10.dp), Alignment.Center) {
                Text(
                    tr("Tümünü gör"), Modifier.background(Color.White.copy(alpha = 0.14f), CircleShape).tap(CircleShape) { navigator.open(block.page) }.padding(horizontal = 20.dp, vertical = 11.dp),
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** Logo, kanal, şimdiki program ve bitiş saati. */
@Composable
private fun ChannelLine(app: OlcStreamApp, item: MediaItem, now: Long, onOpen: () -> Unit) {
    val current = rowProgrammes(app, item, now).firstOrNull { now in it.start until it.end }
    Column {
        Row(Modifier.fillMaxWidth().tap(SmallShape, onClick = onOpen).heightIn(min = 68.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            ChannelLogo(item.artwork, item.shownName, 48.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(item.shownName, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (current != null) Text(current.title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (current != null) Text(hour(current.end), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        }
        Divider()
    }
}

@Composable
private fun Divider() = Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))

// Şerit: raflar ince durur, dokunulan büyür.

@Composable
private fun Strip(app: OlcStreamApp, navigator: Navigator, blocks: List<HomeBlock>, top: LazyListScope.() -> Unit, extra: LazyListScope.() -> Unit, list: LazyListState, modifier: Modifier) {
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val open = if (blocks.any { it.id == opened }) opened else blocks.firstOrNull()?.id
    LazyColumn(modifier, list, PaddingValues(bottom = 24.dp)) {
        top()
        itemsIndexed(blocks, key = { _, block -> "serit" + block.id }) { index, block ->
            val isOpen = block.id == open
            Column(if (isOpen) Modifier.background(Color.White.copy(alpha = 0.05f)) else Modifier) {
                // Başlık iki hâlde de aynı yerdedir, açılınca kumanda üstünde kalır.
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).tap(first = index == 0) { if (isOpen) navigator.open(block.page) else opened = block.id }.padding(8.dp), Arrangement.spacedBy(8.dp)) {
                    val tint = if (isOpen) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.8f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(block.title, Modifier.weight(1f), tint, fontSize = if (isOpen) 22.sp else 15.sp, fontWeight = if (isOpen) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${block.count}", color = if (isOpen) tint else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = if (isOpen) 15.sp else 12.sp)
                        if (isOpen) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Tümünü gör"), Modifier.size(20.dp), tint)
                    }
                    if (!isOpen) ThinPictures(app, block)
                }
                if (isOpen) WidePictures(app, navigator, block)
                Divider()
            }
        }
        extra()
    }
}

/** İnce rafın küçük resimleri. Yana kaymaz, taşanlar kenarda kesilir. */
@Composable
private fun ThinPictures(app: OlcStreamApp, block: HomeBlock) = LazyRow(Modifier.fillMaxWidth(), userScrollEnabled = false, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val poster = Modifier.size(46.dp, 68.dp)
    items(minOf(12, block.platforms.size)) { PlatformPicture(app, block.platforms[it], Modifier.size(46.dp), ThinShape) }
    items(minOf(12, block.items.size)) { place -> block.items[place].let { BlockPicture(it, if (it.kind == MediaKind.Live) Modifier.size(46.dp) else poster, ThinShape) } }
    items(minOf(12, block.titles.size)) { place ->
        Box(contentAlignment = Alignment.BottomStart) {
            Artwork(block.titles[place].poster, block.titles[place].name, poster, shape = ThinShape)
            Text("${place + 1}", Modifier.padding(start = 4.dp), Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)))
        }
    }
    items(minOf(4, block.accounts.size)) { Box(Modifier.padding(end = 12.dp)) { AccountRing(app, block.accounts[it], 36.dp) } }
}

/** Açık rafın büyük kartları. */
@Composable
private fun WidePictures(app: OlcStreamApp, navigator: Navigator, block: HomeBlock) {
    val poster = Modifier.width(LocalLook.current.posters.width.dp)
    LazyRow(Modifier.padding(top = 4.dp, bottom = 14.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(block.platforms.size) { place ->
            val platform = block.platforms[place]
            Column(Modifier.width(104.dp).tap(BoxShape) { navigator.open(Page.PlatformPage(platform)) }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                PlatformPicture(app, platform, Modifier.size(104.dp), BoxShape)
                Text(platform.title, Modifier.padding(bottom = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        itemsIndexed(block.items, key = { _, item -> item.id }) { _, item -> if (item.kind == MediaKind.Live) ChannelCard(item, onOpen = navigator::open) else Poster(item, poster) { navigator.open(item) } }
        itemsIndexed(block.titles, key = { _, title -> title.id }) { place, title -> InfoCard(title, poster, number = place + 1) { navigator.open(Page.Info(title)) } }
        items(block.accounts.size) { place ->
            val account = block.accounts[place]
            Box(Modifier.background(Color.White.copy(alpha = 0.08f), BoxShape).tap(BoxShape) { navigator.open(Page.AccountInfo(account.id)) }.padding(14.dp)) { AccountRing(app, account, 48.dp) }
        }
    }
}

@Composable
fun PlatformsScreen(app: OlcStreamApp, navigator: Navigator) {
    val movies by app.library.catalog(MediaKind.Movie).collectAsStateWithLifecycle()
    val series by app.library.catalog(MediaKind.Series).collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.platformIcons.refresh() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Platformlar"), navigator::back)
        BigShelf(app, navigator, HomeBlock("platformlar", tr("Platformlar"), platforms = (movies.platforms.keys + series.platforms.keys).sortedBy { it.ordinal }, page = Page.Platforms), Modifier.weight(1f))
    }
}

// Tasarımın küçük çizimleriyle seçildiği sayfa.

internal val Blue = Brush.verticalGradient(listOf(Color(0xFF213873), Color(0xFF6187B8), Color(0xFF0F1A33)))
internal val Orange = Brush.verticalGradient(listOf(Color(0xFF521C33), Color(0xFFD16B40), Color(0xFF29121A)))

@Composable
fun HomeDesignScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    DesignPicker(
        tr("Ana sayfa tasarımı"), tr("Rafların hangileri olacağını ve sırasını Görünüm > Ana sayfa düzeni'nden seçersin. Bütün tasarımlar ona uyar."),
        HomeDesign.entries, look.home, { it.title }, { it.note }, navigator, { design -> app.library.updateLook { it.copy(home = design) } }) { HomeSketch(it) }
}

@Composable
fun <T> DesignPicker(title: String, footer: String, designs: List<T>, chosen: T, name: (T) -> String, note: (T) -> String, navigator: Navigator, choose: (T) -> Unit, sketch: @Composable (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        TopBar(title, navigator::back)
        LazyVerticalGrid(
            if (LocalIsTv.current) GridCells.Adaptive(210.dp) else GridCells.Fixed(2), Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            itemsIndexed(designs) { index, design ->
                val isChosen = design == chosen
                Column(Modifier.tap(BoxShape, first = index == 0) { choose(design) }.semantics { selected = isChosen }.padding(4.dp), Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(RoundedCornerShape(18.dp)).border(if (isChosen) 3.dp else 1.dp, if (isChosen) colors.primary else colors.outlineVariant, RoundedCornerShape(18.dp))) { sketch(design) }
                    Row(Modifier.padding(start = 8.dp, top = 4.dp, end = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        if (isChosen) Icon(Icons.Rounded.CheckCircle, tr("Seçili"), Modifier.size(20.dp), tint = colors.primary)
                        Text(name(design), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(note(design), Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp), fontSize = 14.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Hint(footer) }
        }
    }
}

@Composable
private fun RowScope.Cell(brush: Brush, weight: Float = 1f, radius: Dp = 4.dp) = Spacer(Modifier.weight(weight).fillMaxSize().background(brush, RoundedCornerShape(radius)))
private fun gray(alpha: Float) = Brush.verticalGradient(listOf(Color.White.copy(alpha = alpha), Color.White.copy(alpha = alpha)))
private fun plain(color: Long) = Brush.verticalGradient(listOf(Color(color), Color(color)))

@Composable
private fun ColumnScope.Cells(count: Int, modifier: Modifier, alpha: Float = 0.16f) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) { repeat(count) { Cell(gray(alpha)) } }

@Composable
private fun HomeSketch(design: HomeDesign) {
    when (design) {
        HomeDesign.Standard -> Column(Modifier.fillMaxSize().background(Color.Black), Arrangement.spacedBy(7.dp)) {
            Spacer(Modifier.fillMaxWidth().weight(2f).background(Blue))
            Column(Modifier.weight(2f).padding(start = 8.dp, end = 8.dp, bottom = 7.dp), Arrangement.spacedBy(7.dp)) { Cells(5, Modifier.weight(1f)); Cells(5, Modifier.weight(1f)) }
        }
        HomeDesign.Cover -> Column(Modifier.fillMaxSize().background(Orange), Arrangement.spacedBy(10.dp, Alignment.Bottom), Alignment.CenterHorizontally) {
            Spacer(Modifier.size(76.dp, 13.dp).background(Color.White, CircleShape))
            Column(Modifier.background(CoverStart, RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).padding(10.dp)) { Cells(4, Modifier.height(28.dp), 0.25f) }
        }
        HomeDesign.Board -> Column(Modifier.fillMaxSize().background(Color(0xFFF2F2F7)).padding(10.dp), Arrangement.spacedBy(6.dp)) {
            val white = plain(0xFFFFFFFF)
            Row(Modifier.weight(2f), Arrangement.spacedBy(6.dp)) { Cell(Blue, 2f, 9.dp); Cell(white, 1f, 9.dp) }
            Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Cell(plain(0xFF215C40), 1f, 9.dp); Cell(plain(0xFFF5CC59), 1f, 9.dp); Cell(plain(0xFFD14D8F), 1f, 9.dp) }
            Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Cell(white, 2f, 9.dp); Cell(plain(0xFF293DAD), 1f, 9.dp) }
        }
        HomeDesign.Pages -> Column(Modifier.fillMaxSize().background(Maroon).padding(10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterHorizontally) {
            Row(Modifier.height(13.dp), Arrangement.spacedBy(8.dp)) { Cell(gray(1f), 1f, 7.dp); Cell(gray(0.25f), 1f, 7.dp) }
            Row(Modifier.weight(1f)) { Cell(Blue, 1f, 9.dp) }
            PageDots(5, 0)
        }
        HomeDesign.Strip -> Column(Modifier.fillMaxSize().background(StripGround).padding(10.dp), Arrangement.spacedBy(7.dp)) {
            Cells(9, Modifier.height(18.dp))
            Spacer(Modifier.size(52.dp, 8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { Cell(Blue, 1f, 8.dp); Cell(Orange, 1f, 8.dp) }
            Cells(9, Modifier.height(18.dp))
        }
    }
}
