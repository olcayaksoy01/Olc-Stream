package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.data.InfoBar
import com.olcayaksoy01.olcstream.data.shownName

private fun Programme.passed(now: Long) = ((now - start).toFloat() / (end - start).coerceAtLeast(1)).coerceIn(0f, 1f)
private fun Programme.hours() = "${hour(start)} – ${hour(end)}"

/** Tam ekranda açık kanalın adı, şimdiki ve sıradaki programı. */
@Composable
fun ChannelBar(app: OlcStreamApp, channel: MediaItem, programmes: List<Programme>, style: InfoBar, modifier: Modifier = Modifier) {
    val now = rememberSeconds()
    val color = Tint.entries.firstOrNull { it.id == app.library.options.collectAsStateWithLifecycle().value.guideColor }?.let { Color(it.dark) } ?: MaterialTheme.colorScheme.primary
    val current = programmes.firstOrNull { now in it.start until it.end }
    val isBoxed = style == InfoBar.Corner || style == InfoBar.Panel
    Row(
        modifier.widthIn(max = when (style) { InfoBar.Corner -> 360.dp; InfoBar.Panel -> 2000.dp; else -> 600.dp })
            .then(if (isBoxed) Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(22.dp)).padding(14.dp) else Modifier.padding(horizontal = 8.dp, vertical = 4.dp)),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (style == InfoBar.Corner) Box(Modifier.size(58.dp).drawBehind {
            // Köşe'de programın ne kadarının geçtiğini resmin çevresindeki halka gösterir.
            if (current == null) return@drawBehind
            val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.White.copy(alpha = 0.2f), size.minDimension / 2 - line.width, style = line)
            drawArc(color, -90f, 360 * current.passed(now), false, androidx.compose.ui.geometry.Offset(line.width, line.width), Size(size.width - line.width * 2, size.height - line.width * 2), style = line)
        }, Alignment.Center) { Artwork(channel.artwork, channel.shownName, Modifier.size(40.dp), ContentScale.Fit, shape = CircleShape) }
        else if (style != InfoBar.Simple) Artwork(channel.artwork, channel.shownName, Modifier.size(56.dp), ContentScale.Fit, shape = RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f, fill = style != InfoBar.Simple || current != null), Arrangement.spacedBy(4.dp)) {
            Line(channel.shownName, 17, FontWeight.Bold)
            val strip = if (style == InfoBar.Flow && current != null) programmes.filter { it.end > now }.sortedBy { it.start }.take(3) else emptyList()
            if (strip.size > 1) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) { for (one in strip) Box1(one, now, color, Modifier.weight(1f)) }
            else if (current != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Line(current.title, 15, FontWeight.SemiBold, Modifier.weight(1f))
                    Line(current.hours(), 13, alpha = 0.7f)
                    Line(tr("{1} dk", ((current.end - now) / 60).coerceAtLeast(1)), 13, FontWeight.SemiBold)
                }
                if (style != InfoBar.Corner) Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    drawRoundRect(Color.White.copy(alpha = 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
                    drawRoundRect(color, size = Size(size.width * current.passed(now), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
                }
                if (style != InfoBar.Simple) programmes.filter { it.start > now }.minByOrNull { it.start }?.let { Line("${it.hours()}  ${it.title}", 12, alpha = 0.7f) }
            }
        }
    }
}

@Composable
private fun Line(text: String, size: Int, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, alpha: Float = 1f) =
    Text(text, modifier, color = Color.White.copy(alpha = alpha), fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Box1(programme: Programme, now: Long, color: Color, modifier: Modifier) {
    val corner = RoundedCornerShape(7.dp)
    Column(modifier.background(Color.White.copy(alpha = 0.14f), corner).then(if (programme.start <= now) programme.passed(now).let { part -> Modifier.background(Brush.horizontalGradient(part to color.copy(alpha = 0.55f), part to Color.Transparent), corner) } else Modifier)
        .padding(horizontal = 8.dp, vertical = 5.dp)) {
        Line(programme.title, 13, FontWeight.SemiBold)
        Line(programme.hours(), 11, alpha = 0.7f)
    }
}

/** Bilgi barının görünümü örneklerden seçilir. */
@Composable
fun InfoBarScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val channel = remember { MediaItem("ornek", "", MediaKind.Live, "Olc Stream", category = "") }
    val programmes = remember {
        val start = System.currentTimeMillis() / 1000 - 50 * 60
        listOf(Programme(tr("Film"), start, start + 90 * 60), Programme(tr("Haberler"), start + 90 * 60, start + 135 * 60), Programme(tr("Dizi"), start + 135 * 60, start + 195 * 60))
    }
    SettingsPage(tr("Canlı TV bilgi barı"), navigator) {
        for (style in InfoBar.entries) {
            Option(style.title, options.infoBar == style, first = options.infoBar == style) { app.library.updateOptions { it.copy(infoBar = style) } }
            Box(Modifier.fillMaxWidth().widthIn(max = 640.dp).aspectRatio(3.2f).background(Brush.verticalGradient(listOf(Color(0xFF4C667F), Color(0xFF14211C))), CardShape).padding(12.dp), Alignment.BottomStart) {
                ChannelBar(app, channel, programmes, style)
            }
        }
        Hint(tr("Kanal tam ekranda açılınca altta kısa süre görünür. Akış'ta programlar yan yana dizilir, Köşe'de programın ne kadarının geçtiğini resmin çevresindeki halka gösterir."))
    }
}
