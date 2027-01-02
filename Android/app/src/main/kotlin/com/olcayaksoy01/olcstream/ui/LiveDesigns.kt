package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ScreenDesign
import com.olcayaksoy01.olcstream.core.TimeBlock
import com.olcayaksoy01.olcstream.data.shownName
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

// Canlı'nın ekran tasarımları: görüntünün altındaki bilgi ve kanal satırları.

private val DeskBlue = Color(0xFF0A84FF)
private val TimeGreen = Color(0xFF40CC9E)
private val magazineDate = DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)

/** Zaman'da ekrana sığan süre, şu andan önce görünen bölüm ve bir okun atladığı süre, saniye. */
private const val SPAN = 105 * 60L
private const val PAST = 4 * 60L
private const val JUMP = 90 * 60L
private val LOGOS = 50.dp

private fun Programme.elapsed(now: Long) = if (end > start) ((now - start).toFloat() / (end - start)).coerceIn(0f, 1f) else 0f
private fun Programme.minutesLeft(now: Long) = maxOf(1, (end - now + 59) / 60)
private fun List<Programme>.at(now: Long) = firstOrNull { now in it.start until it.end }
private fun List<Programme>.after(now: Long) = filter { it.start > now }.minByOrNull { it.start }

/** Satırın yayın akışı. Hızla kaydırılırken geçilen kanallar için sorulmaz, süren program bitmeden yeniden sorulmaz. */
@Composable
internal fun rowProgrammes(app: OlcStreamApp, item: MediaItem, now: Long): List<Programme> {
    var programmes by remember(item.id) { mutableStateOf<List<Programme>>(emptyList()) }
    val time by rememberUpdatedState(now)
    LaunchedEffect(item.id) {
        delay(300)
        while (true) {
            if (programmes.none { it.end > time }) {
                programmes = app.library.programmes(item)
                // Akışı olmayan kanal için bir daha sorulmaz.
                if (programmes.none { it.end > time }) return@LaunchedEffect
            }
            delay(60_000)
        }
    }
    return programmes
}

@Composable
private fun DesignLogo(item: MediaItem, size: Dp) = Box(Modifier.size(size).background(Color.White.copy(alpha = 0.92f), RoundedCornerShape(size * 0.24f)).padding(3.dp)) {
    Artwork(item.artwork, item.shownName, Modifier.fillMaxSize(), ContentScale.Fit, shape = RoundedCornerShape(size * 0.2f))
}

/** Programın ne kadarının geçtiğini gösteren ince çizgi. */
@Composable
private fun ElapsedLine(programme: Programme, now: Long, color: Color, modifier: Modifier = Modifier.fillMaxWidth()) = Spacer(modifier.height(2.5.dp).drawBehind {
    val round = CornerRadius(size.height / 2)
    drawRoundRect(color.copy(alpha = 0.22f), cornerRadius = round)
    drawRoundRect(color, size = Size(size.width * programme.elapsed(now), size.height), cornerRadius = round)
})

@Composable
private fun Line(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, weight: FontWeight? = null, family: FontFamily? = null, lines: Int = 1) =
    Text(text, modifier, color, fontSize = size, lineHeight = size * 1.25f, fontWeight = weight, fontFamily = family, maxLines = lines, overflow = TextOverflow.Ellipsis)

// region Görüntünün çevresi

/** Tasarımın en üstteki başlığı: Dergi'de günün vakti ve tarih, Mozaik'te bölümün adı. */
@Composable
fun LiveTitle(design: ScreenDesign, now: Long) {
    if (design == ScreenDesign.Mosaic) Line(tr("Canlı TV"), 30.sp, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), weight = FontWeight.Bold)
    if (design != ScreenDesign.Magazine) return
    val time = remember(now / 60) { LocalDateTime.now() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
        Line(when (time.hour) { in 5..10 -> tr("Bu sabah"); in 11..16 -> tr("Bugün"); in 17..21 -> tr("Bu akşam"); else -> tr("Bu gece") }, 33.sp, Modifier.weight(1f).alignByBaseline(), weight = FontWeight.Black, family = FontFamily.Serif)
        Line(time.format(magazineDate), 13.sp, Modifier.alignByBaseline(), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Görüntünün altında açık kanalın programı. Standart kendi kartını kullanır, Mozaik'te bu bilgi görüntünün üstünde yazar. */
@Composable
fun DesignedNow(design: ScreenDesign, item: MediaItem, programmes: List<Programme>, now: Long, isFavorite: Boolean, onStar: () -> Unit, onFull: () -> Unit) {
    if (design == ScreenDesign.Mosaic) return
    val current = programmes.at(now)
    val next = programmes.after(now)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val title = current?.title ?: item.shownName
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), if (design == ScreenDesign.Magazine) Alignment.Bottom else Alignment.CenterVertically) {
        if (design == ScreenDesign.Stage || design == ScreenDesign.Time) DesignLogo(item, 44.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(if (design == ScreenDesign.Magazine) 8.dp else 3.dp)) {
            when (design) {
                ScreenDesign.Stage -> {
                    if (current != null) Line(tr("{1} · {2} dk kaldı", item.shownName, current.minutesLeft(now)), 12.sp, color = soft)
                    Line(title, 22.sp, weight = FontWeight.Bold)
                    if (current != null) ElapsedLine(current, now, Color.White)
                    if (next != null) Line(tr("Sonra: {1} {2}", hour(next.start), next.title), 12.sp, color = soft)
                }
                ScreenDesign.Magazine -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MagazineLabel(tr("Canlı"))
                        Line(listOfNotNull(item.shownName, current?.let { "${hour(it.start)} – ${hour(it.end)}" }).joinToString(", "), 12.sp, color = soft)
                    }
                    Line(title, 22.sp, weight = FontWeight.Bold, family = FontFamily.Serif, lines = 2)
                }
                else -> {
                    Line(title, 17.sp, weight = FontWeight.SemiBold)
                    val detail = if (design == ScreenDesign.Desk) next?.let { tr("Sonra: {1} {2}", hour(it.start), it.title) } else current?.let { tr("{1} dk kaldı", it.minutesLeft(now)) }
                    val parts = listOfNotNull(item.shownName.takeIf { current != null }, detail)
                    if (parts.isNotEmpty()) Line(parts.joinToString(", "), 12.sp, color = soft)
                }
            }
        }
        NowButton(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"), onStar)
        NowButton(Icons.Rounded.OpenInFull, tr("Tam ekran"), onFull)
    }
}

@Composable
private fun NowButton(icon: ImageVector, title: String, onClick: () -> Unit) = Box(Modifier.size(44.dp).background(LocalContentColor.current.copy(alpha = 0.1f), CircleShape).tap(CircleShape, onClick = onClick), Alignment.Center) {
    Icon(icon, title, Modifier.size(21.dp))
}

/** Görüntünün alt kenarı: Sahne'de siyaha karışır, Mozaik'te programın adı yazar. */
@Composable
fun BoxScope.DesignedFoot(design: ScreenDesign, item: MediaItem?, programmes: List<Programme>, now: Long, onFull: () -> Unit) {
    if (design == ScreenDesign.Stage) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))))
    if (design != ScreenDesign.Mosaic || item == null) return
    val current = programmes.at(now)
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Line(current?.title ?: item.shownName, 17.sp, color = Color.White, weight = FontWeight.SemiBold)
            if (current != null) Line(tr("{1}, {2} dk kaldı", item.shownName, current.minutesLeft(now)), 12.sp, color = Color.White)
        }
        // Televizyonda açık kanala bir daha basınca tam ekran olur.
        if (!LocalIsTv.current) Box(Modifier.size(44.dp).background(Color.White, RoundedCornerShape(12.dp)).tap(RoundedCornerShape(12.dp), onClick = onFull), Alignment.Center) {
            Icon(Icons.Rounded.OpenInFull, tr("Tam ekran"), Modifier.size(21.dp), Color.Black)
        }
    }
}

// endregion
// region Satırlar

private fun Modifier.opens(page: ScreenPage, index: Int, item: MediaItem, shape: RoundedCornerShape) =
    tap(shape, { page.star(item) }, first = index == page.start) { page.onOpen(item) }.semantics { selected = item.id == page.open }

/** Sahne: siyah zeminde logo, kanal, program ve çizgisi. */
@Composable
internal fun StageChannels(app: OlcStreamApp, page: ScreenPage) {
    val now = rememberSeconds()
    PageList(page, padding = PaddingValues(8.dp), gap = 2) { index, item ->
        val current = rowProgrammes(app, item, now).at(now)
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier.fillMaxWidth().background(Color.White.copy(alpha = if (item.id == page.open) 0.2f else 0f), shape).opens(page, index, item, shape).height(60.dp).padding(horizontal = 10.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            DesignLogo(item, 42.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                Line(item.shownName, 16.sp, color = Color.White, weight = FontWeight.SemiBold)
                if (current != null) { Line(current.title, 12.sp, color = Color.White.copy(alpha = 0.65f)); ElapsedLine(current, now, Color.White) }
            }
            Starred(page, item)
        }
    }
}

/** Dergi: program adı manşet, altında kanal ve sıradaki. */
@Composable
internal fun MagazineChannels(app: OlcStreamApp, page: ScreenPage) {
    val now = rememberSeconds()
    PageList(page, padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { index, item ->
        val programmes = rowProgrammes(app, item, now)
        val current = programmes.at(now)
        val next = programmes.after(now)
        Row(
            Modifier.fillMaxWidth().drawBehind { drawLine(Color.Black.copy(alpha = 0.15f), Offset(0f, size.height), Offset(size.width, size.height)) }.opens(page, index, item, RoundedCornerShape(8.dp)).height(68.dp).padding(horizontal = 4.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            DesignLogo(item, 44.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Line(current?.title ?: item.shownName, 17.sp, color = if (item.id == page.open) MagazineRed else Color.Black, weight = FontWeight.Bold, family = FontFamily.Serif)
                if (current != null) {
                    Line(listOfNotNull(item.shownName, next?.let { "${hour(it.start)} ${it.title}" }).joinToString(" · "), 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ElapsedLine(current, now, MagazineRed)
                }
            }
            Starred(page, item)
        }
    }
}

/** Masa: sık satırlar, sağda programın bitiş saati. */
@Composable
internal fun DeskChannels(app: OlcStreamApp, page: ScreenPage) {
    val now = rememberSeconds()
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val line = MaterialTheme.colorScheme.outlineVariant
    PageList(page, padding = PaddingValues(0.dp)) { index, item ->
        val current = rowProgrammes(app, item, now).at(now)
        Row(
            Modifier.fillMaxWidth().background(if (item.id == page.open) DeskBlue.copy(alpha = 0.4f) else Color.Transparent).drawBehind { drawLine(line, Offset(60.dp.toPx(), size.height), Offset(size.width, size.height)) }
                .opens(page, index, item, RoundedCornerShape(4.dp)).height(52.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            DesignLogo(item, 36.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Line(item.shownName, 15.sp, weight = FontWeight.SemiBold)
                if (current != null) Line(current.title, 12.sp, color = soft)
            }
            Starred(page, item)
            if (current != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Line(hour(current.end), 12.sp, color = soft)
                ElapsedLine(current, now, DeskBlue, Modifier.width(52.dp))
            }
        }
    }
}

/** Mozaik: renkli karo, koyu bölüm programın geçen süresidir. */
@Composable
internal fun MosaicChannel(app: OlcStreamApp, page: ScreenPage, index: Int, item: MediaItem, color: Color, now: Long) {
    val current = rowProgrammes(app, item, now).at(now)
    val shape = RoundedCornerShape(20.dp)
    val past = current?.elapsed(now) ?: 0f
    Column(
        Modifier.height(112.dp).clip(shape).background(color).drawBehind { drawRect(Color.Black.copy(alpha = 0.22f), size = Size(size.width * past, size.height)) }
            .then(if (item.id == page.open) Modifier.border(3.dp, Color.White, shape) else Modifier).opens(page, index, item, shape).padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            DesignLogo(item, 36.dp)
            if (item.id in page.stars) Icon(Icons.Rounded.Star, tr("Favori"), Modifier.size(18.dp), Color.White)
        }
        Spacer(Modifier.weight(1f))
        Line(current?.title ?: item.shownName, 15.sp, color = Color.White, weight = FontWeight.Bold)
        if (current != null) Line(item.shownName, 12.sp, color = Color.White.copy(alpha = 0.8f))
    }
}

// endregion
// region Zaman

/** Kanalların yayını saat çizgisinde, logolar solda sabit. Kırmızı çizgi şu andır, oklar sonraki saatlere götürür. */
@Composable
internal fun TimeChannels(app: OlcStreamApp, page: ScreenPage) {
    val now = rememberSeconds()
    var step by remember { mutableIntStateOf(0) }
    val start = (now - PAST) / 60 * 60 + step * JUMP
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        val wide = maxWidth - LOGOS
        fun place(time: Long) = wide * ((time - start).toFloat() / SPAN)
        Column {
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeArrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Önceki saatler"), step > 0) { step-- }
                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.CenterStart) {
                    for (mark in ((start + 1799) / 1800 * 1800) until start + SPAN step 1800) {
                        val x = place(mark)
                        // Şimdiki saatin ve sağdaki okun altında kalan yazılmaz.
                        if (x < wide - LOGOS - 36.dp && (step > 0 || x > 62.dp)) Line(hour(mark), 12.sp, Modifier.offset(x = x), MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (step == 0) Line(hour(now), 12.sp, Modifier.background(Color.Red, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp), Color.White, FontWeight.Bold)
                }
                TimeArrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Sonraki saatler"), step < 7) { step++ }
            }
            PageList(
                page, Modifier.weight(1f).drawWithContent {
                    drawContent()
                    val x = (LOGOS + place(now)).toPx()
                    if (step == 0) drawLine(Color.Red, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                }, PaddingValues(vertical = 4.dp), gap = 6) { index, item ->
                val programmes = rowProgrammes(app, item, now)
                val blocks = remember(programmes, start) { TimeBlock.of(programmes, start, start + SPAN) }
                val isOpen = item.id == page.open
                Row(Modifier.fillMaxWidth().opens(page, index, item, RoundedCornerShape(8.dp)).semantics { contentDescription = item.shownName }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(LOGOS)) { DesignLogo(item, 40.dp) }
                    if (blocks.none { it.programme != null }) TimeBar(item.shownName, tr("Yayın akışı yok"), if (isOpen) 0.3f else 0.08f, wide)
                    else for (block in blocks) {
                        val width = wide * (block.seconds.toFloat() / SPAN)
                        val programme = block.programme
                        if (programme == null) { Spacer(Modifier.width(width)); continue }
                        val isNow = now in programme.start until programme.end
                        TimeBar(programme.title, if (isNow) tr("Bitiş {1}", hour(programme.end)) else hour(programme.start), if (isNow) { if (isOpen) 0.5f else 0.28f } else 0.12f, width)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeArrow(icon: ImageVector, title: String, isOn: Boolean, onClick: () -> Unit) = Box(
    Modifier.width(LOGOS).fillMaxHeight().then(if (isOn) Modifier.tap(RoundedCornerShape(8.dp), onClick = onClick) else Modifier), Alignment.Center) {
    Icon(icon, title, tint = LocalContentColor.current.copy(alpha = if (isOn) 1f else 0.3f))
}

@Composable
private fun TimeBar(title: String, detail: String, alpha: Float, width: Dp) = Box(Modifier.width(width).padding(end = if (width > 6.dp) 3.dp else 0.dp)) {
    Column(Modifier.fillMaxWidth().height(46.dp).background(TimeGreen.copy(alpha = alpha), RoundedCornerShape(8.dp)).padding(horizontal = if (width > 27.dp) 8.dp else 0.dp), Arrangement.Center) {
        // Birkaç dakikalık programa yazı sığmaz.
        if (width > 27.dp) {
            Line(title, 13.sp, weight = FontWeight.SemiBold)
            Line(detail, 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// endregion
