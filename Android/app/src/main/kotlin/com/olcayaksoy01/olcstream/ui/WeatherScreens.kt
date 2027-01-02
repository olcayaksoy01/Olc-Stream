package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.ClimateMonth
import com.olcayaksoy01.olcstream.core.MoonPhase
import com.olcayaksoy01.olcstream.core.MoonSky
import com.olcayaksoy01.olcstream.core.PlaceWeather
import com.olcayaksoy01.olcstream.core.RadarFrame
import com.olcayaksoy01.olcstream.core.RadarNote
import com.olcayaksoy01.olcstream.core.RainForecast
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.Storm
import com.olcayaksoy01.olcstream.core.Tide
import com.olcayaksoy01.olcstream.core.Weather
import com.olcayaksoy01.olcstream.core.WeatherDetails
import com.olcayaksoy01.olcstream.core.WeatherPlace
import com.olcayaksoy01.olcstream.core.WeatherProvider
import com.olcayaksoy01.olcstream.core.now
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.sky
import com.olcayaksoy01.olcstream.core.whole
import com.olcayaksoy01.olcstream.data.HourExtra
import com.olcayaksoy01.olcstream.data.WeatherState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val dayName = DateTimeFormatter.ofPattern("EEEE", AppLanguage.locale)
private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", AppLanguage.locale)
private val clock = DateTimeFormatter.ofPattern("HH:mm")
private fun Long.at(zone: ZoneId) = Instant.ofEpochSecond(this).atZone(zone)
private fun Long?.clock(zone: ZoneId) = this?.at(zone)?.format(clock) ?: "yok"
private fun Long.dayTitle(zone: ZoneId) = at(zone).toLocalDate().let { if (it == LocalDate.now(zone)) tr("Bugün") else it.format(dayName).replaceFirstChar { letter -> letter.uppercase(AppLanguage.locale) } }

/** Ana sayfadaki küçük hava satırı. */
@Composable
fun WeatherStrip(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { while (true) { app.weather.refresh(); delay(10 * 60_000) } }
    if (!state.isOn) return
    FramedCard(Modifier.padding(horizontal = 16.dp), onClick = { navigator.open(Page.Weather) }) {
        val weather = state.weather
        if (weather == null) {
            Text("🌤️", fontSize = 24.sp)
            Text(if (app.weather.needsPlace) tr("Hava durumu için yerini seç") else state.problem ?: tr("Hava alınıyor"), Modifier.weight(1f))
        } else {
            Text(weather.symbol, fontSize = 30.sp)
            Column(Modifier.weight(1f)) {
                Text("${state.temperatureText} ${weather.summary}", fontWeight = FontWeight.Medium)
                val warning = state.details?.warnings?.firstOrNull()?.takeIf { state.showsWarnings }?.kind?.title
                Text(listOfNotNull(state.city, warning ?: state.rainChance?.takeIf { it >= 20 }?.let { tr("Yağış %{1}", it) }).joinToString(" · "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.details?.days?.firstOrNull()?.let { Text("${it.high.whole()}° / ${it.low.whole()}°", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun WeatherPage(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack) { actions() }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun WeatherScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed -> if (allowed) app.weather.refresh(force = true) else navigator.open(Page.WeatherPlaces) }
    LaunchedEffect(Unit) { app.weather.refresh() }
    val weather = state.weather
    val details = state.details
    val sky = remember(weather, state.spot, now() / 300) { weather?.sky(state.spot).orEmpty() }
    WeatherSky(sky) { WeatherPage(tr("Hava"), navigator::back, {
        if (weather != null) BarButton(Icons.Rounded.Share, tr("Paylaş")) {
            val text = "${state.city ?: tr("Hava")}: ${weather.temperatureText} ${weather.summary}" + (details?.days?.firstOrNull()?.let { tr(", en yüksek {1}°, en düşük {2}°", it.high.whole(), it.low.whole()) } ?: "")
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
        }
        BarButton(Icons.Rounded.Place, tr("Yerler")) { navigator.open(Page.WeatherPlaces) }
    }) {
        if (weather == null) {
            item("bos") {
                if (state.isLoading) Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() }
                else if (app.weather.needsPlace) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Small(tr("Hava için yaklaşık konumuna izin ver veya yerini elle yaz. Tam konumun hiçbir yere gönderilmez."))
                    CountRow(tr("Konumumu kullan"), null, first = true) { permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
                    CountRow(tr("Yerini yaz"), null) { navigator.open(Page.WeatherPlaces) }
                } else Notice(Icons.Rounded.CloudOff, tr("Hava alınamadı"), state.problem, button = tr("Yeniden dene")) { app.weather.refresh(force = true) }
            }
            item("ayar") { CountRow(tr("Hava ayarları"), null) { navigator.open(Page.WeatherSettings) } }
            return@WeatherPage
        }
        item("simdi") { Now(state) }
        if (details == null) { item("bekle") { Small(tr("Tahmin alınıyor")) }; return@WeatherPage }
        val zone = details.zone
        if (state.showsWarnings) items(details.warnings, { "uyari${it.kind}" }) { warning ->
            FramedCard {
                Text(warning.kind.symbol, fontSize = 26.sp)
                Column(Modifier.weight(1f)) {
                    Text("${warning.kind.title}, ${warning.start.clock(zone)}", fontWeight = FontWeight.SemiBold)
                    Small(listOfNotNull(warning.measure, warning.kind.advice).joinToString(". "))
                }
            }
        }
        if (details.isRainNear) item("yagmur") { RainCard(details.rainRates) }
        item("saatlik") { Hourly(details, state) }
        item("gunler") { Days(details, state.feels) }
        item("ruzgar") { Column { WindCard(details) { navigator.open(Page.WeatherChart(tr("Rüzgâr"))) } } }
        item("ay") { Column { MoonCard(details, state.spot) { navigator.open(Page.Moon) } } }
        item("gunes") { Column { SunCard(details, state.spot) } }
        item("kartlar") { Cards(details) { navigator.open(Page.WeatherChart(it)) } }
        item("deniz") { state.spot?.let { TideCard(it, zone) } }
        item("radar") { CountRow(tr("Hava radarı"), null) { navigator.open(Page.Radar) } }
        item("iklim") { CountRow(tr("Aylık ortalamalar"), null) { navigator.open(Page.Climate) } }
        item("kasirga") { Storms() }
        item("ayar") { CountRow(tr("Hava ayarları"), null) { navigator.open(Page.WeatherSettings) } }
        item("kaynak") {
            Small(tr("Kaynak: {1}.", WeatherProvider.names(details.providers)) + (state.station?.let { tr(" Derece, {1} km uzaktaki {2} ölçümüne göre düzeltildi.", it.distance, it.name) } ?: ""))
        }
    } }
}

@Composable
private fun Now(state: WeatherState) = Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val weather = state.weather ?: return@Column
    Text(state.city ?: tr("Bulunduğun yer"), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    Text(state.temperatureText.orEmpty(), fontSize = 88.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold)
    Text(weather.summary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val details = state.details ?: return@Column
    (if (state.feels) tr("Gerçek {1}", weather.temperatureText) else details.feelsLike?.let { tr("Hissedilen {1}°", it.whole()) })?.let { Text(it, fontSize = 15.sp) }
    details.days.firstOrNull()?.let { Text(tr("En yüksek {1}° · En düşük {2}°", it.high.whole(), it.low.whole()), fontSize = 15.sp) }
    // Nem, rüzgâr, hava kalitesi ve UV, tek bakışta.
    val facts = listOfNotNull(details.humidity?.let { tr("Nem") to tr("%{1}", it) }, details.wind?.let { tr("Rüzgâr") to tr("{1} km/sa", it.whole()) }, details.airQuality?.let { (if (AppLanguage.current == AppLanguage.Turkish) "Hava" else "AQI") to "$it" }, details.uv?.let { tr("UV") to "${it.whole()}" })
    Box(Modifier.padding(top = 14.dp, bottom = 10.dp).fillMaxWidth().height(1.5.dp).background(Color.White.copy(alpha = 0.35f)))
    Row(Modifier.fillMaxWidth()) {
        for ((name, value) in facts) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(value, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun RainCard(rates: List<Double>) = FramedCard {
    val color = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val first = rates.indexOfFirst { it >= 0.1 }
        val minutes = first * 60 / rates.size
        Text(if (first == 0) tr("Şu an yağış var") else tr("{1} dakika sonra yağış başlıyor", minutes), fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxWidth().height(50.dp)) {
            val top = max(2.5, rates.max())
            val width = size.width / rates.size
            rates.forEachIndexed { index, rate ->
                val height = (rate / top * size.height).toFloat()
                drawRect(color, Offset(index * width, size.height - height), androidx.compose.ui.geometry.Size(width * 0.8f, height))
            }
        }
        Row { Small(tr("Şimdi"), Modifier.weight(1f)); Small(tr("1 saat")) }
    }
}

@Composable
private fun Hourly(details: WeatherDetails, state: WeatherState) = Column {
    ListTitle(tr("Saatlik tahmin"))
    LazyRow(Modifier.bleed(16.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(details.hours, { it.start }) { hour ->
            Column(
                Modifier.clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer).tap {}.padding(horizontal = 12.dp, vertical = 10.dp).width(54.dp),
                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Small(if (hour === details.hours[0]) tr("Şimdi") else hour.start.clock(details.zone))
                Text(hour.weather.symbol, fontSize = 24.sp)
                Text("${(hour.feelsLike.takeIf { state.feels } ?: hour.weather.temperature).whole()}°", fontWeight = FontWeight.SemiBold)
                Text(hour.chance?.takeIf { it >= 10 }?.let { tr("%{1}", it) }.orEmpty(), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                val extra = when (state.extra) {
                    HourExtra.None -> null
                    HourExtra.Wind -> hour.weather.wind?.let { tr("{1} km", it.whole()) }
                    HourExtra.Gust -> hour.gust?.let { tr("{1} km", it.whole()) }
                    HourExtra.Feels -> hour.feelsLike?.let { "${it.whole()}°" }
                    HourExtra.Uv -> hour.uv?.let { "UV ${it.whole()}" }
                    HourExtra.Rain -> hour.rain?.let { String.format(AppLanguage.locale, "%.1f mm", it) }
                    HourExtra.Air -> hour.airQuality?.toString()
                }
                if (state.extra != HourExtra.None) Text(extra.orEmpty(), fontSize = 11.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Günlerin en yüksek ve en düşük çizgisi. Güne dokununca, telefonda parmak yana kayınca, televizyonda kumanda üstüne gelince o gün seçilir. */
@Composable
private fun Days(details: WeatherDetails, feels: Boolean) {
    val days = details.days
    if (days.isEmpty()) return
    fun high(day: WeatherDetails.Day) = day.feelsHigh.takeIf { feels } ?: day.high
    fun low(day: WeatherDetails.Day) = day.feelsLow.takeIf { feels } ?: day.low
    var chosen by remember(days.size) { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    val top = days.maxOf(::high)
    val span = max(1.0, top - days.minOf(::low))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ListTitle(tr("10 günlük tahmin"))
        Box(Modifier.fillMaxWidth().clip(CardShape).background(colors.surfaceContainer).padding(vertical = 10.dp, horizontal = 6.dp).pointerInput(days.size) { detectHorizontalDragGestures { change, _ -> chosen = (change.position.x / size.width * days.size).toInt().coerceIn(days.indices) } }) {
            Row {
                days.forEachIndexed { index, day ->
                    val isChosen = index == chosen
                    Column(
                        Modifier.weight(1f).onFocusChanged { if (it.isFocused) chosen = index }.tap(DayShape) { chosen = index }.semantics { selected = isChosen }
                            .background(if (isChosen) colors.onSurface.copy(alpha = 0.16f) else Color.Transparent, DayShape).padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                        Text(day.weather.symbol, fontSize = 17.sp)
                        Text("${high(day).whole()}°", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.height(DAY_LINES.dp))
                        Text("${low(day).whole()}°", fontSize = 14.sp, color = colors.onSurfaceVariant)
                        Text(if (index == 0) tr("Bgn") else day.start.at(details.zone).format(shortDay), fontSize = 12.sp, maxLines = 1, color = if (isChosen) colors.onSurface else colors.onSurfaceVariant, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            val warm = colors.primary
            val cold = colors.onSurfaceVariant
            // Sıcaklıkların yazıları üstte ve altta, çizgiler aradaki boşlukta durur.
            Canvas(Modifier.matchParentSize().padding(top = 8.dp + 52.dp, bottom = 8.dp + 46.dp)) {
                fun line(value: (WeatherDetails.Day) -> Double, color: Color) {
                    val points = days.mapIndexed { index, day -> Offset(size.width * (index + 0.5f) / days.size, ((top - value(day)) / span * size.height).toFloat()) }
                    points.zipWithNext { from, to -> drawLine(color, from, to, 2.dp.toPx(), StrokeCap.Round) }
                    for (point in points) drawCircle(color, 3.dp.toPx(), point)
                }
                line(::high, warm)
                line(::low, cold)
            }
        }
        ChosenDay(details, days[chosen], feels, days.minOf(::low), top)
    }
}

/** Grafikte seçilen günün bilgileri. Bilinmeyen satır görünmez. */
@Composable
private fun ChosenDay(details: WeatherDetails, day: WeatherDetails.Day, feels: Boolean, lowest: Double, highest: Double) = FramedCard {
    val colors = MaterialTheme.colorScheme
    val zone = details.zone
    val low = day.feelsLow.takeIf { feels } ?: day.low
    val high = day.feelsHigh.takeIf { feels } ?: day.high
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(day.weather.symbol, fontSize = 34.sp)
            Column(Modifier.weight(1f)) {
                val date = day.start.at(zone)
                Text((if (date.toLocalDate() == LocalDate.now(zone)) tr("Bugün, ") else "") + date.format(fullDay), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Small(day.weather.summary)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${low.whole()}°", color = colors.onSurfaceVariant)
            Canvas(Modifier.weight(1f).height(6.dp)) {
                fun x(value: Double) = ((value - lowest) / max(1.0, highest - lowest)).toFloat().coerceIn(0f, 1f) * size.width
                val middle = size.height / 2
                drawLine(colors.surfaceVariant, Offset(0f, middle), Offset(size.width, middle), size.height, StrokeCap.Round)
                drawLine(colors.primary, Offset(x(low), middle), Offset(x(high), middle), size.height, StrokeCap.Round)
            }
            Text("${high.whole()}°", fontWeight = FontWeight.SemiBold)
        }
        val others = if (feels) day.low to day.high else if (day.feelsLow != null && day.feelsHigh != null) day.feelsLow to day.feelsHigh else null
        for ((title, value) in listOfNotNull(
            others?.let { (if (feels) tr("Gerçek") else tr("Hissedilen")) to "${it.first.whole()}° / ${it.second.whole()}°" }, day.chance?.let { tr("Yağış olasılığı") to tr("%{1}", it) },
            day.rain?.let { tr("Yağış") to String.format(AppLanguage.locale, "%.1f mm", it) }, day.gust?.let { tr("Ani rüzgâr") to tr("{1} km/sa", it.whole()) }, day.uv?.let { tr("En yüksek UV") to "${it.whole()} (${WeatherDetails.uvLevel(it)})" },
            day.sunrise?.let { tr("Gün doğumu") to it.clock(zone) }, day.sunset?.let { tr("Gün batımı") to it.clock(zone) }, (day.start + 12 * 3600).let { tr("Ay") to "${MoonPhase.at(it).symbol} ${MoonPhase.at(it).title}" }))
            Row { Text(title, Modifier.weight(1f), fontSize = 16.sp, color = colors.onSurfaceVariant); Text(value, fontSize = 16.sp) }
    }
}

private val fullDay = DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)
private const val DAY_LINES = 84
private val DayShape = RoundedCornerShape(12.dp)
private val shortDay = DateTimeFormatter.ofPattern("EEE", AppLanguage.locale)

/** Rüzgârın geldiği yönü yuvarlak uç, gittiği yönü ok gösterir. */
@Composable
private fun WindCard(details: WeatherDetails, onClick: () -> Unit) {
    val wind = details.wind ?: return
    val direction = details.direction
    ListTitle(tr("Rüzgâr"))
    FactCard(onClick, {
        Fact(tr("Rüzgâr"), tr("{1} km/sa", wind.whole()), isLast = details.gust == null && direction == null)
        details.gust?.let { Fact(tr("Ani rüzgâr"), tr("{1} km/sa", it.whole()), isLast = direction == null) }
        if (direction != null) Fact(tr("Yön"), "${direction.whole()}° ${WeatherDetails.compassPoint(direction)}", isLast = true)
    }) {
        if (direction != null) Box(Modifier.size(136.dp), Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                for (step in 0 until 120) {
                    val degrees = step * 3.0
                    // Harflerin yeri boş kalır.
                    if (abs(degrees % 90 - 45) > 34) continue
                    val isStrong = step % 10 == 0
                    val turn = degrees * PI / 180
                    fun point(inset: Float) = (size.width / 2 - inset.dp.toPx()).let { Offset(center.x + (sin(turn) * it).toFloat(), center.y - (cos(turn) * it).toFloat()) }
                    drawLine(Color.White.copy(alpha = if (isStrong) 0.55f else 0.25f), point(2f), point(13f), (if (isStrong) 1.5f else 1f).dp.toPx())
                }
                rotate(direction.toFloat()) {
                    val middle = center.x
                    val bottom = size.height
                    drawCircle(Color.White, 6.dp.toPx(), Offset(middle, 6.dp.toPx()))
                    drawLine(Color.White, Offset(middle, 12.dp.toPx()), Offset(middle, 32.dp.toPx()), 2.5.dp.toPx())
                    drawLine(Color.White, Offset(middle, bottom - 30.dp.toPx()), Offset(middle, bottom - 11.dp.toPx()), 2.5.dp.toPx())
                    drawPath(Path().apply { moveTo(middle - 7.dp.toPx(), bottom - 12.dp.toPx()); lineTo(middle + 7.dp.toPx(), bottom - 12.dp.toPx()); lineTo(middle, bottom); close() }, Color.White)
                }
            }
            for ((letter, place) in listOf("K" to Alignment.TopCenter, "D" to Alignment.CenterEnd, "G" to Alignment.BottomCenter, "B" to Alignment.CenterStart))
                Text(letter, Modifier.align(place), fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.72f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${wind.whole()}", fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                Text(tr("km/sa"), fontSize = 12.sp, lineHeight = 14.sp)
            }
        }
    }
}

@Composable
private fun MoonCard(details: WeatherDetails, spot: Pair<Double, Double>?, onClick: () -> Unit) {
    val time = now()
    val zone = details.zone
    // Bugün doğuyorsa doğduğu, yoksa yarın doğacağı an.
    val rise = remember(spot, time / 3600) {
        spot?.let { (latitude, longitude) -> LocalDate.now(zone).let { day -> MoonSky.moonCrossings(day, zone, latitude, longitude).rise ?: MoonSky.moonCrossings(day.plusDays(1), zone, latitude, longitude).rise } }
    }
    val days = remember(time / 3600) { ((MoonSky.next(180.0, time) - time) / 86_400.0).whole() }
    ListTitle(tr("Ay"))
    FactCard(onClick, {
        Text(MoonPhase.at(time).title, Modifier.padding(bottom = 4.dp), fontWeight = FontWeight.SemiBold)
        Fact(tr("Aydınlık"), tr("%{1}", MoonSky.light(time)))
        if (rise != null) Fact(tr("Doğuşu"), rise.clock(zone))
        Fact(tr("Dolunay"), if (days == 0) tr("Bugün") else tr("{1} gün sonra", days), isLast = true)
    }) { MoonPicture(time, spot, Modifier.size(128.dp)) }
}

/** Güneşin gün boyunca ufka göre yolu ve şimdiki yeri. */
@Composable
private fun SunCard(details: WeatherDetails, spot: Pair<Double, Double>?) {
    val day = details.days.firstOrNull() ?: return
    val sunrise = day.sunrise ?: return
    val sunset = day.sunset ?: return
    if (sunrise >= sunset) return
    val zone = details.zone
    val time = now()
    val start = LocalDate.now(zone).atStartOfDay(zone).toEpochSecond()
    val light = remember(spot, time / 3600) { spot?.let { MoonSky.sunCrossings(LocalDate.now(zone), zone, it.first, it.second, -6.0) } }
    ListTitle(tr("Güneş"))
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, CardShape).tap(CardShape) {}.padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val noon = (sunrise + sunset) / 2.0 - start
            fun point(seconds: Double) = Offset((seconds / 86_400 * size.width).toFloat(), (8.dp.toPx() + (1 - cos((seconds - noon) / 86_400 * 2 * PI)) / 2 * (size.height - 16.dp.toPx())).toFloat())
            val path = Path().apply { point(0.0).let { moveTo(it.x, it.y) }; for (step in 1..96) point(step / 96.0 * 86_400).let { lineTo(it.x, it.y) } }
            val horizon = point((sunrise - start).toDouble()).y
            clipRect(bottom = horizon) { drawPath(path, SunColor, style = Stroke(3.dp.toPx())) }
            clipRect(top = horizon) { drawPath(path, Color.White.copy(alpha = 0.3f), style = Stroke(3.dp.toPx())) }
            drawLine(Color.White.copy(alpha = 0.4f), Offset(0f, horizon), Offset(size.width, horizon), 1.dp.toPx())
            drawCircle(if (time in sunrise..sunset) SunColor else Color(0xFFB8BCC4), 7.dp.toPx(), point((time - start).coerceIn(0, 86_400).toDouble()))
        }
        val minutes = (sunset - sunrise) / 60
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text("↑ ${sunrise.clock(zone)}", fontSize = 15.sp); Small(tr("{1} sa {2} dk gündüz", minutes / 60, minutes % 60)); Text("↓ ${sunset.clock(zone)}", fontSize = 15.sp) }
        if (light != null) Column {
            light.rise?.let { Fact(tr("İlk ışıklar"), it.clock(zone), isLast = light.set == null) }
            light.set?.let { Fact(tr("Son ışıklar"), it.clock(zone), isLast = true) }
        }
    }
}

private val SunColor = Color(0xFFFFA726)

/** Solda bilgi satırları, sağda resim. */
@Composable
private fun FactCard(onClick: () -> Unit, facts: @Composable () -> Unit, picture: @Composable () -> Unit) =
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, CardShape).tap(CardShape, onClick = onClick).padding(14.dp),
        Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { facts() }
        picture()
    }

@Composable
private fun Fact(title: String, value: String, isLast: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
        Text(title, fontSize = 15.sp)
        Text(value, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!isLast) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.2f)))
}

/** Saatlik tahmini de gelen ölçüler. */
private val hourlyFacts = setOf(tr("Hissedilen"), tr("UV"), tr("Hava kalitesi"), tr("Bugünkü yağış"))

/** `onOpen`: ölçünün saatlik çizgisi. */
@Composable
private fun Cards(details: WeatherDetails, onOpen: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    ListTitle(tr("Ayrıntılar"))
    val cards = listOfNotNull<Triple<String, String, String?>>(
        details.uv?.let { Triple(tr("UV"), "${it.whole()}", WeatherDetails.uvLevel(it)) },
        details.feelsLike?.let { Triple(tr("Hissedilen"), "${it.whole()}°", details.feelsReason) },
        details.days.firstOrNull()?.rain?.let { Triple(tr("Bugünkü yağış"), String.format(AppLanguage.locale, "%.1f mm", it), null) },
        details.visibility?.let { Triple(tr("Görüş"), tr("{1} km", it.whole()), null) },
        details.humidity?.let { Triple(tr("Nem"), tr("%{1}", it), null) },
        details.pressure?.let { Triple(tr("Basınç"), tr("{1} hPa", it), null) },
        details.airQuality?.let { Triple(tr("Hava kalitesi"), "$it", WeatherDetails.airLevel(it)) },
        details.dewPoint?.let { Triple(tr("Çiy noktası"), "${it.whole()}°", null) },
        details.clouds?.let { Triple(tr("Bulutluluk"), tr("%{1}", it), null) },
    )
    for (pair in cards.chunked(2)) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((title, value, note) in pair) Column(
            Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer, CardShape).tap(CardShape) { if (title in hourlyFacts) onOpen(title) }.padding(14.dp), Arrangement.spacedBy(4.dp)) {
            Small(title)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            if (!note.isNullOrEmpty()) Small(note)
        }
        if (pair.size == 1) Box(Modifier.weight(1f))
    }
    Small(tr("Hissedilen, UV, hava kalitesi ve yağışın saatlik çizgisi için seç."), Modifier.padding(start = 4.dp))
}

@Composable
private fun Curve(values: List<Double>, modifier: Modifier, dashed: List<Double?> = emptyList(), mark: Float? = null) {
    val color = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier) {
        val known = values + dashed.filterNotNull()
        if (values.size < 2) return@Canvas
        val low = known.min()
        val span = max(0.1, known.max() - low)
        fun path(list: List<Double>) = Path().apply {
            list.forEachIndexed { index, value ->
                val x = size.width * index / (list.size - 1)
                val y = (size.height * (1 - (value - low) / span)).toFloat()
                if (index == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        if (dashed.isNotEmpty() && dashed.all { it != null }) drawPath(path(dashed.filterNotNull()), line, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
        drawPath(path(values), color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        if (mark != null) drawLine(line, Offset(size.width * mark, 0f), Offset(size.width * mark, size.height), 1.dp.toPx())
    }
}

@Composable
private fun TideCard(spot: Pair<Double, Double>, zone: ZoneId) {
    val tide by produceState<Tide?>(null, spot) { value = quietly { Tide.load(spot.first, spot.second) } }
    val sea = tide ?: return
    val time = now()
    val shown = sea.points.filter { it.time in time - 3600..time + 24 * 3600 }.ifEmpty { return }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ListTitle(tr("Deniz seviyesi"))
        FramedCard {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val next = sea.turns.firstOrNull { it.time > time }
                Text(next?.let { (if (it.isHigh) tr("Yükseliyor") else tr("Alçalıyor")) + tr(", {1} saatine kadar", it.time.clock(zone)) } ?: tr("Deniz durgun"), fontWeight = FontWeight.SemiBold)
                Curve(shown.map { it.height }, Modifier.fillMaxWidth().height(60.dp))
                Small(sea.turns.filter { it.time > time }.take(4).joinToString(" · ") { "${if (it.isHigh) "↑" else "↓"} ${it.time.clock(zone)} ${(it.height * 100).whole()} cm" })
                Small(tr("En yakın deniz {1} km uzakta. Denizcilik için kullanılmaz.", sea.distance.whole()))
            }
        }
    }
}

@Composable
private fun Storms() {
    val storms by produceState(emptyList<Storm>()) { value = quietly { Storm.latest() }.orEmpty() }
    if (storms.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ListTitle(tr("Dünyadaki kasırgalar"))
        for (storm in storms.take(5)) FramedCard {
            Text("🌀", fontSize = 24.sp)
            Column(Modifier.weight(1f)) {
                Text(storm.name, fontWeight = FontWeight.Medium)
                Small((if (storm.isActive) tr("Sürüyor") else tr("Bitti")) + (storm.wind?.let { tr(", en yüksek rüzgâr saatte {1} km", it.whole()) } ?: ""))
            }
        }
    }
}

@Composable
fun WeatherPlacesScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<WeatherPlace, String>>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    val answers by produceState(emptyMap<WeatherPlace, PlaceWeather>(), state.places) {
        value = quietly { state.places.zip(PlaceWeather.load(state.places.map { it.latitude to it.longitude })).toMap() }.orEmpty()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) { app.weather.choose(null); app.weather.refresh(force = true); navigator.back() } else note = tr("Konum izni verilmedi.") }
    LaunchedEffect(text) {
        note = null
        if (text.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(500)
        try { results = app.weather.search(text); if (results.isEmpty()) note = tr("Bu yer bulunamadı. İlle birlikte yazmayı dene, örneğin: Kadıköy, İstanbul.") }
        catch (error: SourceException) { note = error.message }
    }
    WeatherPage(tr("Yerler"), navigator::back) {
        item("ara") { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("İl veya ilçe ekle")) }, singleLine = true, shape = CardShape) }
        note?.let { item("not") { Small(it) } }
        items(results, { "sonuc${it.first}" }) { (place, area) ->
            FramedCard(onClick = { app.weather.choose(place); navigator.back() }) {
                Column(Modifier.weight(1f)) { Text(place.name); Small(area) }
                androidx.compose.material3.Icon(Icons.Rounded.Add, tr("Ekle"))
            }
        }
        if (text.isEmpty()) {
            item("konum") {
                FramedCard(onClick = { if (app.weather.isAllowed) { app.weather.choose(null); navigator.back() } else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                    androidx.compose.material3.Icon(Icons.Rounded.LocationOn, null)
                    Text(tr("Mevcut konum"), Modifier.weight(1f))
                    if (state.place == null && app.weather.isAllowed) Small(tr("Seçili"))
                }
            }
            items(state.places, { "yer$it" }) { place ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FramedCard(Modifier.weight(1f), onClick = { app.weather.choose(place); navigator.back() }) {
                        val answer = answers[place]
                        Text(answer?.weather?.symbol ?: "📍", fontSize = 24.sp)
                        Column(Modifier.weight(1f)) {
                            Text(place.name, fontWeight = if (state.place == place) FontWeight.Bold else FontWeight.Normal)
                            if (answer?.high != null && answer.low != null) Small("${answer.high.whole()}° / ${answer.low.whole()}°")
                        }
                        Text(answer?.weather?.temperatureText.orEmpty(), fontSize = 22.sp)
                    }
                    BarButton(Icons.Rounded.Delete, tr("{1} yerini sil", place.name)) { app.weather.remove(place) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    WeatherPage(tr("Saat ve hava durumu"), navigator::back) {
        item("sayfa") { CountRow(tr("Hava durumu sayfasını aç"), null, first = true) { navigator.open(Page.Weather) } }
        item("yer") { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ClockChoices(app) } }
        item("kaynak") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ListTitle(tr("Kaynak"))
                Option(tr("Dinamik (kaynakların ortalaması)"), state.chosen == null) { app.weather.update { it.copy(chosen = null) } }
                for (provider in WeatherProvider.entries) if (!provider.needsKey || !state.keys[provider].isNullOrBlank()) Option(provider.title, state.chosen == provider) { app.weather.update { it.copy(chosen = provider) } }
            }
        }
        item("anahtar") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ListTitle(tr("Kendi anahtarların"))
                Small(tr("Yalnızca elindekileri ekle, boş olanlar kullanılmaz. Anahtarlar servislerin kendi sitesinden ücretsiz alınır ve bu cihazda kalır."))
                for (provider in WeatherProvider.entries.filter { it.needsKey }) {
                    var key by remember(provider) { mutableStateOf(state.keys[provider].orEmpty()) }
                    LaunchedEffect(key) { delay(1_200); if (key.trim() != app.weather.state.value.keys[provider]) app.weather.update { it.copy(keys = it.keys + (provider to key.trim())) } }
                    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("{1} anahtarı", provider.title)) }, singleLine = true, shape = CardShape,
                        supportingText = if (key.isBlank()) null else ({ Text(if (provider in state.providers) tr("Çalışıyor") else if (state.isLoading) tr("Deneniyor") else tr("Yanıt vermedi")) }))
                }
            }
        }
        item("uyari") { SwitchRow(tr("Uyarıları göster"), state.showsWarnings) { on -> app.weather.update { it.copy(showsWarnings = on) } } }
        item("his") { SwitchRow(tr("Hissedilen sıcaklığı göster"), state.feels) { on -> app.weather.update { it.copy(feels = on) } } }
        item("ek") {
            Column {
                ListTitle(tr("Saatlik ek bilgi"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (extra in HourExtra.entries) FilterChip(state.extra == extra, { app.weather.update { it.copy(extra = extra) } }, { Text(extra.title) }, Modifier.tvFocus(ChipShape))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherChartScreen(app: OlcStreamApp, navigator: Navigator, measure: String) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val details = state.details ?: return
    val measures = listOf<Triple<String, String, (WeatherDetails.Hour) -> Double?>>(
        Triple(tr("Sıcaklık"), "°") { it.weather.temperature }, Triple(tr("Hissedilen"), "°") { it.feelsLike }, Triple(tr("Yağış"), " mm") { it.rain }, Triple(tr("Yağış olasılığı"), "%") { it.chance?.toDouble() },
        Triple(tr("Rüzgâr"), " km/sa") { it.weather.wind }, Triple(tr("UV"), "") { it.uv }, Triple(tr("Hava kalitesi"), "") { it.airQuality?.toDouble() })
    var chosen by remember { mutableIntStateOf(measures.indexOfFirst { it.first == if (measure == tr("Bugünkü yağış")) tr("Yağış") else measure }.coerceAtLeast(0)) }
    val (title, unit, read) = measures[chosen]
    val values = details.hours.mapNotNull(read)
    WeatherPage(tr("Saatlik çizgiler"), navigator::back) {
        item("olcu") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { measures.forEachIndexed { index, it -> FilterChip(index == chosen, { chosen = index }, { Text(it.first) }, Modifier.tvFocus(ChipShape)) } }
        }
        item("cizgi") {
            FramedCard {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (values.size < 2) { Small(tr("{1} bilgisi gelmedi.", title)); return@Column }
                    fun text(value: Double) = if (unit == " mm") String.format(AppLanguage.locale, "%.1f mm", value) else if (unit == "%") tr("%{1}", value.whole()) else "${value.whole()}$unit"
                    Text(tr("En düşük {1}, en yüksek {2}", text(values.min()), text(values.max())), fontWeight = FontWeight.SemiBold)
                    Curve(values, Modifier.fillMaxWidth().height(180.dp), if (title == tr("Rüzgâr")) details.hours.map { it.gust } else emptyList())
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { for (index in listOf(0, 6, 12, 18, 24)) details.hours.getOrNull(index)?.let { Small(it.start.clock(details.zone)) } }
                    if (title == tr("Rüzgâr")) Small(tr("Düz çizgi rüzgâr, kesikli çizgi ani rüzgâr."))
                }
            }
        }
    }
}

@Composable
fun ClimateScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val spot = state.spot ?: return
    var attempt by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    val months by produceState(emptyList<ClimateMonth>(), spot, attempt) { problem = null; try { value = ClimateMonth.load(spot.first, spot.second) } catch (error: SourceException) { problem = error.message } }
    val other = remember(state.places, state.place) { state.places.filter { it != state.place } }
    var compared by remember { mutableStateOf<WeatherPlace?>(null) }
    val otherMonths by produceState(emptyList<ClimateMonth>(), compared) { value = compared?.let { place -> quietly { ClimateMonth.load(place.latitude, place.longitude) } }.orEmpty() }
    WeatherPage(tr("Aylık ortalamalar"), navigator::back) {
        if (problem != null) item("hata") { Notice(Icons.Rounded.CloudOff, tr("Ortalamalar alınamadı"), problem, button = tr("Yeniden dene")) { attempt++ } }
        else if (months.isEmpty()) item("bekle") { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() } }
        if (other.isNotEmpty() && months.isNotEmpty()) item("kiyas") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(other) { place -> FilterChip(compared == place, { compared = if (compared == place) null else place }, { Text(tr("{1} ile karşılaştır", place.name)) }, Modifier.tvFocus(ChipShape)) } }
        }
        items(months, { it.month }) { month ->
            FramedCard(onClick = {}) {
                Text(java.time.Month.of(month.month).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, AppLanguage.locale).replaceFirstChar { it.uppercase(AppLanguage.locale) }, Modifier.width(76.dp), fontWeight = FontWeight.Medium)
                Column(Modifier.weight(1f)) {
                    fun line(it: ClimateMonth) = tr("{1}° / {2}°, {3} mm, günde {4} sa. güneş", it.high.whole(), it.low.whole(), it.rain.whole(), it.sun.whole())
                    Small(line(month))
                    otherMonths.firstOrNull { it.month == month.month }?.let { Text("${compared?.name}: ${line(it)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        item("not") { Small(tr("Son beş yılın ölçümlerinden, Open-Meteo arşivi.")) }
    }
}

/** Son karede yakında tek bir renkli nokta bile yoksa doğru. Kare alınamazsa boştur. */
private suspend fun RadarFrame.isDry(context: android.content.Context, latitude: Double, longitude: Double): Boolean? {
    val tiles = RadarFrame.around(latitude, longitude)
    for ((x, y) in tiles) {
        val picture = context.imageLoader.execute(ImageRequest.Builder(context).data(tile(RadarFrame.DEEPEST, x, y)).allowHardware(false).build()).image?.toBitmap() ?: return null
        val isEmpty = withContext(Dispatchers.Default) { IntArray(picture.width * picture.height).also { picture.getPixels(it, 0, picture.width, 0, 0, picture.width, picture.height) }.none { it ushr 24 >= 24 } }
        if (!isEmpty) return false
    }
    return true.takeIf { tiles.isNotEmpty() }
}

/** Haritanın üstünde şu anki durum ve uyarılar. Basınca yalnızca ilk satır kalır, harita açılır. */
@Composable
private fun RadarNotes(weather: Weather?, details: WeatherDetails?, isDry: Boolean?, modifier: Modifier) {
    val zone = details?.zone ?: ZoneId.systemDefault()
    val notes = remember(weather, details, isDry) {
        val now = System.currentTimeMillis() / 1000
        RadarNote.list(weather, details, isDry, now) { (if (it.at(zone).toLocalDate() == now.at(zone).toLocalDate()) "" else tr("yarın ")) + it.clock(zone) }
    }
    if (notes.isEmpty()) return
    var isOpen by remember { mutableStateOf(true) }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.padding(horizontal = 12.dp, vertical = 10.dp).widthIn(max = 520.dp).fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape).tap(shape) { isOpen = !isOpen }
            .padding(horizontal = 14.dp, vertical = 11.dp), Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
            for (note in if (isOpen) notes else notes.take(1)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(note.symbol, Modifier.width(24.dp), fontSize = 16.sp)
                Text(note.text, fontSize = 15.sp, fontWeight = if (note.isWarning) FontWeight.Bold else FontWeight.Medium)
            }
        }
        Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (isOpen) tr("Kısalt") else tr("Hepsini göster"), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Son iki saatin yağış radarı, harita üstünde oynatılır. */
@Composable
fun RadarScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.weather.state.collectAsStateWithLifecycle()
    val spot = state.spot ?: return
    var attempt by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    val frames by produceState(emptyList<RadarFrame>(), attempt) { problem = null; try { value = RadarFrame.load() } catch (error: SourceException) { problem = error.message } }
    var index by remember(frames) { mutableIntStateOf(max(0, frames.size - 1)) }
    val context = LocalContext.current
    val isDry by produceState<Boolean?>(null, frames, spot) { value = null; value = frames.lastOrNull()?.isDry(context, spot.first, spot.second) }
    var isPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(isPlaying, frames) { while (isPlaying && frames.isNotEmpty()) { delay(if (index == frames.size - 1) 1_600 else 600); index = (index + 1) % frames.size } }
    var zoom by remember { mutableIntStateOf(6) }
    fun tileX(longitude: Double, zoom: Int) = (longitude + 180) / 360 * 2.0.pow(zoom)
    fun tileY(latitude: Double, zoom: Int) = (1 - asinh(tan(latitude * PI / 180)) / PI) / 2 * 2.0.pow(zoom)
    // Haritanın ortası, büyütmeden bağımsız olsun diye 0 ile 1 arasında tutulur.
    var x by remember(spot) { mutableDoubleStateOf(tileX(spot.second, 0)) }
    var y by remember(spot) { mutableDoubleStateOf(tileY(spot.first, 0)) }
    val scale = 2.0.pow(zoom)
    val side = 256.dp
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Hava radarı"), navigator::back) {
            BarButton(Icons.Rounded.Remove, tr("Uzaklaş")) { zoom = (zoom - 1).coerceAtLeast(4) }
            BarButton(Icons.Rounded.Add, tr("Yakınlaş")) { zoom = (zoom + 1).coerceAtMost(RadarFrame.DEEPEST) }
        }
        if (problem != null) { Notice(Icons.Rounded.CloudOff, tr("Radar alınamadı"), problem, button = tr("Yeniden dene")) { attempt++ }; return@Column }
        val pixels = with(LocalDensity.current) { side.toPx() }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(zoom) { detectDragGestures { change, drag -> change.consume(); x -= drag.x / pixels / scale; y = (y - drag.y / pixels / scale).coerceIn(0.05, 0.95) } }) {
            val left = x * scale - maxWidth / side / 2
            val top = y * scale - maxHeight / side / 2
            val columns = floor(left).toInt()..floor(left + maxWidth / side).toInt()
            val rows = floor(top).toInt()..floor(top + maxHeight / side).toInt()
            for (column in columns) for (row in rows) if (row in 0 until scale.toInt()) {
                val place = Modifier.offset(side * (column - left).toFloat(), side * (row - top).toFloat()).size(side)
                val wrapped = column.mod(scale.toInt())
                AsyncImage("https://tile.openstreetmap.org/$zoom/$wrapped/$row.png", null, place, contentScale = ContentScale.FillBounds)
                // Bütün kareler bir arada durur ki oynarken yanıp sönmesin.
                frames.forEachIndexed { position, frame -> if (position == index || isPlaying) AsyncImage(frame.tile(zoom, wrapped, row), null, place.alpha(if (position == index) 0.75f else 0f), contentScale = ContentScale.FillBounds) }
            }
            val pinX = side * (tileX(spot.second, zoom) - left).toFloat()
            val pinY = side * (tileY(spot.first, zoom) - top).toFloat()
            Box(Modifier.offset(pinX - 7.dp, pinY - 7.dp).size(14.dp).clip(CircleShape).background(Color.White).padding(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            RadarNotes(state.weather, state.details, isDry, Modifier.align(Alignment.TopCenter))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BarButton(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (isPlaying) tr("Durdur") else tr("Oynat")) { isPlaying = !isPlaying }
            Small(tr("Mavi hafif, sarı ve kırmızı kuvvetli yağış. Radar: RainViewer, harita: © OpenStreetMap katkıcıları."), Modifier.weight(1f))
            Text(frames.getOrNull(index)?.time?.clock(ZoneId.systemDefault()).orEmpty(), fontWeight = FontWeight.SemiBold)
        }
    }
}
