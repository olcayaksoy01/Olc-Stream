package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MoonPhase
import com.olcayaksoy01.olcstream.core.MoonSky
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val moment = DateTimeFormatter.ofPattern("d MMMM EEEE HH:mm", AppLanguage.locale)
private val shortDay = DateTimeFormatter.ofPattern("d MMMM EEE", AppLanguage.locale)
private val monthName = DateTimeFormatter.ofPattern("LLLL yyyy", AppLanguage.locale)
private val hours = DateTimeFormatter.ofPattern("HH:mm")

/** Ayın o anki görüntüsü. Resimler NASA'nın ay haritasından ve yükseklik ölçümünden, altı derece arayla hazırlandı. Yer bilinirse ay oradan göründüğü gibi eğik durur. */
@Composable
fun MoonPicture(time: Long, spot: Pair<Double, Double>?, modifier: Modifier = Modifier) {
    val index = (MoonSky.elongation(time) / 6).roundToInt() % 60
    AsyncImage("file:///android_asset/ay/%02d.webp".format(Locale.ROOT, index), null, modifier.rotate(MoonSky.tilt(time, spot).toFloat()).clip(CircleShape))
}

/** Seçilen saatteki görünüşü, doğuşu, batışı, uzaklığı ve aylık takvimi. */
@Composable
fun MoonScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val zone = state.details?.zone ?: ZoneId.systemDefault()
    fun now() = System.currentTimeMillis() / 1000
    fun Long.at() = Instant.ofEpochSecond(this).atZone(zone)
    var base by remember { mutableStateOf(now()) }
    /** Kaydırıcının saati, `base`den önce veya sonra. */
    var offset by remember { mutableIntStateOf(0) }
    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    val time = base + offset * 3600L
    val spot = state.spot
    val isTv = LocalIsTv.current
    SettingsPage(tr("Ay"), navigator) {
        Column(Modifier.fillMaxWidth().background(Color.Black, CardShape).padding(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            MoonPicture(time, spot, Modifier.size(220.dp))
            Text(MoonPhase.at(time).title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(time.at().format(moment), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp)
            // Kumandayla kaydırıcı zor ayarlanır, saat düğmeyle değişir.
            if (isTv) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((title, step) in listOf(tr("− 6 saat") to -6, tr("− 1 saat") to -1, tr("+ 1 saat") to 1, tr("+ 6 saat") to 6))
                    OutlinedButton({ offset = (offset + step).coerceIn(-72, 72) }, Modifier.tvFocus(CircleShape, first = step == 1)) { Text(title) }
            } else Slider(offset.toFloat(), { offset = it.roundToInt() }, Modifier.widthIn(max = 480.dp), valueRange = -72f..72f)
            if (offset != 0 || kotlin.math.abs(base - now()) >= 3600) OutlinedButton({ base = now(); offset = 0; month = YearMonth.now(zone) }, Modifier.tvFocus(CircleShape)) { Text(tr("Şimdiye dön")) }
        }
        Fact(tr("Aydınlık bölümü"), tr("%{1}", MoonSky.light(time)))
        if (spot != null) {
            val moon = remember(time.at().toLocalDate(), spot) { MoonSky.moonCrossings(time.at().toLocalDate(), zone, spot.first, spot.second) }
            Fact(tr("Doğuşu"), moon.rise?.at()?.format(hours) ?: tr("Bugün doğmuyor"))
            Fact(tr("Batışı"), moon.set?.at()?.format(hours) ?: tr("Bugün batmıyor"))
        }
        Fact(tr("Uzaklığı"), tr("{1} km", String.format(AppLanguage.locale, "%,d", MoonSky.distance(time).roundToInt())))

        ListTitle(tr("Takvim"))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BarButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Önceki ay")) { month = month.minusMonths(1) }
            Text(month.format(monthName).replaceFirstChar { it.uppercase(AppLanguage.locale) }, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            BarButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Sonraki ay")) { month = month.plusMonths(1) }
        }
        Row { for (name in AppLanguage.weekdays(java.time.format.TextStyle.NARROW_STANDALONE)) Text(name, Modifier.weight(1f), fontSize = 12.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val empty = month.atDay(1).dayOfWeek.value - 1
        for (week in (List(empty) { null } + (1..month.lengthOfMonth())).chunked(7)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (place in 0 until 7) {
                val day = week.getOrNull(place)?.let(month::atDay)
                // Gece bakılan ay, günün akşamındaki hâlidir.
                val evening = day?.atTime(21, 0)?.atZone(zone)?.toEpochSecond()
                if (day == null || evening == null) Box(Modifier.weight(1f)) else Column(
                    Modifier.weight(1f).tap(CardShape) { base = evening; offset = 0 }
                        .background(if (day == time.at().toLocalDate()) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent, CardShape).padding(vertical = 6.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    Text("${day.dayOfMonth}", fontSize = 12.sp)
                    MoonPicture(evening, null, Modifier.size(26.dp))
                }
            }
        }

        ListTitle(tr("Sıradakiler"))
        for ((name, next) in listOf(tr("Yeni ay") to 0.0, tr("İlk dördün") to 90.0, tr("Dolunay") to 180.0, tr("Son dördün") to 270.0)) Fact(name, MoonSky.next(next, time).at().format(shortDay))
        Hint(tr("Aydınlık bölümü, ayın bize bakan yüzünün ne kadarını güneşin aydınlattığıdır. Hava bulutluyken de değişmez. Görüntü: NASA."))
    }
}

@Composable
private fun Fact(title: String, value: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
    Text(title, Modifier.weight(1f), fontSize = 16.sp)
    Text(value, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
