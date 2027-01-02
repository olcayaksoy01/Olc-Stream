package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.data.shownArtwork
import com.olcayaksoy01.olcstream.data.shownName

val CardShape = RoundedCornerShape(18.dp)
val ChipShape = RoundedCornerShape(8.dp)
private val LogoShape = RoundedCornerShape(10.dp)
val PosterShape = RoundedCornerShape(12.dp)

/** Dokunma ve televizyon kumandasıyla seçme. `first`: sayfa açılınca kumanda burada başlar. */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tap(shape: Shape = CardShape, onLongClick: (() -> Unit)? = null, first: Boolean = false, onClick: () -> Unit) = composed {
    // Dalga ve kırpma yalnızca dokunurken görünür. Eski Android'de kırpılan her parça ayrı katmandır, televizyonda her biri çizimi uzatır.
    if (LocalIsTv.current) return@composed tvFocus(shape, first).combinedClickable(interactionSource = null, indication = null, onLongClick = onLongClick, onClick = onClick)
    val source = remember { MutableInteractionSource() }
    tvFocus(shape, first).clip(shape)
        .combinedClickable(interactionSource = source, indication = ripple(), onLongClick = onLongClick, onClick = onClick)
}

/** Gri kutu, ince kenar. Seçili olan uygulamanın rengiyle çevrilir. */
@Composable
fun FramedCard(
    modifier: Modifier = Modifier, isSelected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: (() -> Unit)? = null,
    first: Boolean = false, content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val target = if (isSelected) colors.primary else colors.outlineVariant
    val edge = if (LocalIsTv.current) target else animateColorAsState(target, label = "kenar").value
    Row(
        modifier.fillMaxWidth().background(colors.surfaceContainer, CardShape)
            .then(if (isSelected) Modifier.background(colors.primary.copy(alpha = 0.14f), CardShape) else Modifier)
            .border(if (isSelected) 1.5.dp else 1.dp, edge, CardShape)
            .then(if (onClick != null) Modifier.tap(CardShape, onLongClick, first, onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

/** Kategori satırı: solda ad, sağda sayı. */
@Composable
fun CountRow(title: String, count: Int?, modifier: Modifier = Modifier, first: Boolean = false, onClick: () -> Unit) {
    FramedCard(modifier, onClick = onClick, first = first) {
        Text(tr(title), Modifier.weight(1f), fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (count != null) Text("$count", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Alanını dolduran, köşeleri yuvarlak resim. Kırpma katmanı istemez. */
private class RoundPicture(private val bitmap: Bitmap, private val radius: Float) : Painter() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    override val intrinsicSize get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
        shader.setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate((size.width - bitmap.width * scale) / 2, (size.height - bitmap.height * scale) / 2) })
        paint.shader = shader
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, paint) }
    }
}

/** Resim yoksa ya da açılmazsa adın baş harfleri görünür. */
@Composable
fun Artwork(url: String?, name: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop, showsName: Boolean = false, shape: RoundedCornerShape? = null) {
    val isTv = LocalIsTv.current
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    // Televizyonda köşeler resmin kendisinde yuvarlanır, her afiş için ayrı katman kurulmaz.
    val radius = if (isTv && shape != null && scale == ContentScale.Crop) with(LocalDensity.current) { shape.topStart.toPx(Size(1_000f, 1_000f), this) } else 0f
    var hasPicture by remember(url) { mutableStateOf(false) }
    Box(if (shape == null) modifier.background(color) else if (isTv) modifier.background(color, shape) else modifier.clip(shape).background(color), contentAlignment = Alignment.Center) {
        if (!hasPicture) {
            val text = if (showsName) name else name.split(' ', ':', '|').filter { word -> word.any(Char::isLetterOrDigit) }.take(2).joinToString("") { it.take(1) }
            Text(
                text, Modifier.padding(6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold,
                fontSize = if (showsName) 13.sp else 15.sp, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        if (url == null) return@Box
        if (isTv) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = scale, clipToBounds = false, transform = { state ->
            if (state !is AsyncImagePainter.State.Success) state else { hasPicture = true; (state.result.image as? BitmapImage)?.takeIf { scale == ContentScale.Crop }?.let { state.copy(painter = RoundPicture(it.bitmap, radius)) } ?: state }
        }) else AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = scale, onSuccess = { hasPicture = true })
    }
}

@Composable
fun ChannelLogo(url: String?, name: String, size: Dp = 46.dp) =
    Artwork(url, name, Modifier.size(size), ContentScale.Fit, shape = LogoShape)

/** Arkada iş sürüyor. Televizyonda durur: dönen halka zayıf işlemciye bütün ekranı sürekli yeniden çizdirir. */
@Composable
fun Busy() {
    if (LocalIsTv.current) Icon(Icons.Rounded.HourglassTop, tr("Yenileniyor"), Modifier.padding(12.dp).size(22.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    else CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.dp)
}

/** Afiş kaydırdıkça yeniden kurulur, adı her seferinde baştan ayıklanmasın. */
/** Yılı ve kalite ekleri ayıklanmış ad. */
fun cleanName(name: String): String = titles.get(name).name

private val titles = object : android.util.LruCache<String, ProviderTitle>(1_000) { override fun create(key: String) = ProviderTitle.of(key) }

@Composable
fun Poster(item: MediaItem, modifier: Modifier = Modifier, progress: Float? = null, subtitle: String? = null, onLongClick: (() -> Unit)? = null, first: Boolean = false, onClick: () -> Unit) {
    val title = remember(item.shownName) { titles.get(item.shownName) }
    Column(modifier.tap(PosterShape, onLongClick, first, onClick)) {
        Box {
            Artwork(item.shownArtwork, title.name, Modifier.fillMaxWidth().aspectRatio(2 / 3f), showsName = true, shape = PosterShape)
            if (progress != null) LinearProgressIndicator(
                progress = { progress }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp).height(4.dp), trackColor = Color.Black.copy(alpha = 0.5f), drawStopIndicator = {})
        }
        Text(
            title.name, Modifier.padding(start = 6.dp, top = 6.dp, end = 4.dp), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        val detail = subtitle ?: title.year?.toString()
        Text(detail.orEmpty(), Modifier.padding(start = 6.dp, end = 4.dp, bottom = 5.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
fun ShelfHeader(title: String, onMore: (() -> Unit)? = null, action: @Composable () -> Unit) =
    Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { ShelfTitle(title, onMore) }; action() }

@Composable
fun ShelfTitle(title: String, onMore: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(if (onMore != null) Modifier.tap(RoundedCornerShape(8.dp), onClick = onMore) else Modifier).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // Hazır listelerin adı ("Kameralar") Türkçe saklanır, burada çevrilir.
        Text(tr(title), fontSize = 19.sp, fontWeight = FontWeight.Bold)
        if (onMore != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Televizyonda uzun sıralar ilk açılışta her karede biraz daha kurulur, hepsi tek karede ekranı dondururdu. `enough`: ekranı dolduran sayı,
 * gerisi görünmediği için beklemez. Geri dönülen sayfada yer kaybolmasın diye hemen tamdır. `key` değişince baştan başlar.
 */
@Composable
fun growing(size: Int, start: Int, isReturning: Boolean, enough: Int = 10, step: Int = 1, key: Any? = null): Int {
    if (!LocalIsTv.current) return size
    val page = LocalPageFocus.current
    var shown by remember(key) { mutableIntStateOf(if (isReturning || page?.wanted != null) Int.MAX_VALUE else start) }
    LaunchedEffect(key) { while (shown < minOf(size, enough)) { withFrameNanos { }; shown += step }; shown = Int.MAX_VALUE }
    return minOf(size, shown)
}

/** Seçenek düğmesi. Televizyonda Material'inki yerine aynı görünen sade bir kutu çizilir, kategori satırı onlarla doludur. */
@Composable
fun FilterChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) {
    if (!LocalIsTv.current) { androidx.compose.material3.FilterChip(selected, onClick, label, modifier); return }
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.combinedClickable(interactionSource = null, indication = null, role = Role.Checkbox, onClick = onClick).semantics { this.selected = selected }
            .then(if (selected) Modifier.background(colors.secondaryContainer, ChipShape) else Modifier.border(1.dp, colors.outlineVariant, ChipShape))
            .height(36.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant, LocalTextStyle provides MaterialTheme.typography.labelLarge, content = label)
    }
}

@Composable
fun PosterShelf(title: String, list: List<MediaItem>, onMore: (() -> Unit)? = null, first: Boolean = false, onOpen: (MediaItem) -> Unit) {
    if (list.isEmpty()) return
    val row = rememberLazyListState()
    val shown = growing(minOf(list.size, 30), 1, row.firstVisibleItemIndex > 0)
    // Başa eklenen yeniler solda gizli kalmasın.
    val top = remember { arrayOf(list.first().id) }
    // Kumandanın üstünde durduğu afiş ekrandan çıkarılmaz.
    val hasFocus = remember { booleanArrayOf(false) }
    if (top[0] != list.first().id) { top[0] = list.first().id; if (row.firstVisibleItemIndex == 0 && !hasFocus[0]) SideEffect { row.requestScrollToItem(0) } }
    Column {
        ShelfTitle(title, onMore)
        LazyRow(Modifier.onFocusChanged { hasFocus[0] = it.hasFocus }, state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(list.take(shown), key = { _, item -> item.id }) { index, item -> Poster(item, Modifier.width(LocalLook.current.posters.width.dp), first = first && index == 0) { onOpen(item) } }
        }
    }
}

/** Sayfa başlığı. Alt sayfalarda solda geri düğmesi bulunur. */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) BarButton(Icons.AutoMirrored.Rounded.ArrowBack, tr("Geri"), onClick = onBack)
        Text(tr(title), Modifier.weight(1f).padding(vertical = 8.dp), fontSize = if (onBack == null) 26.sp else 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
    if (onBack == null) LocalUnderBar.current?.invoke()
}

@Composable
fun BarButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, onClick: () -> Unit) {
    if (LocalIsTv.current) {
        Box(modifier.tap(CircleShape, onClick = onClick).size(48.dp), Alignment.Center) { Icon(icon, label, tint = tint) }
        return
    }
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, modifier.tvFocus(RoundedCornerShape(50)), interactionSource = source) {
        Icon(icon, label, tint = tint)
    }
}

@Composable
fun Notice(icon: ImageVector, title: String, text: String?, modifier: Modifier = Modifier, button: String? = null, onClick: () -> Unit = {}) {
    Column(
        modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        Icon(icon, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (text != null) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (button != null) Button(onClick, Modifier.padding(top = 6.dp).tvFocus(RoundedCornerShape(50), first = true)) { Text(button) }
    }
}
