package com.olcayaksoy01.olcstream.widget
import android.graphics.Paint
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.MoonPhase
import com.olcayaksoy01.olcstream.core.MoonSky
import com.olcayaksoy01.olcstream.core.RadarFrame
import com.olcayaksoy01.olcstream.core.RainForecast
import com.olcayaksoy01.olcstream.core.Storm
import com.olcayaksoy01.olcstream.core.Sun
import com.olcayaksoy01.olcstream.core.Tide
import com.olcayaksoy01.olcstream.core.Weather
import com.olcayaksoy01.olcstream.core.WeatherDetails
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.core.whole
import com.olcayaksoy01.olcstream.data.WeatherState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private fun Long.text(pattern: String, zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochSecond(this).atZone(zone).format(DateTimeFormatter.ofPattern(pattern, AppLanguage.locale))
private val now get() = System.currentTimeMillis() / 1000
private val center = Paint.Align.CENTER

private fun Pen.sky(weather: Weather?) = when {
    weather == null -> ground(0xFF4A6A94.toInt(), 0xFF2A3D5C.toInt(), -1)
    !weather.isDay -> ground(0xFF1B2444.toInt(), 0xFF0C1124.toInt(), -1)
    weather.isWet -> ground(0xFF5C7186.toInt(), 0xFF34465A.toInt(), -1)
    weather.code >= 3 -> ground(0xFF6C8CAB.toInt(), 0xFF47627F.toInt(), -1)
    else -> ground(0xFF2F86D6.toInt(), 0xFF1B5DA8.toInt(), -1)
}

private fun Pen.ask(app: OlcStreamApp, title: String): Face {
    sky(null); line(title, 14f, 12f, 13f, true)
    block(if (app.weather.needsPlace) tr("Uygulamada hava sayfasını açıp yerini seç ya da konum izni ver.") else tr("Hava alınamadı. İnternet bağlantını kontrol et."), 14f, 34f, 13f, width - 28, 4, color = faint)
    return Face(this, Press.Open("hava"))
}

private suspend fun OlcStreamApp.air(): WeatherState? {
    weather.refresh()
    // Konum ya da sunucu gecikirse eldeki hava çizilir, yenisi gelince widget'lar yeniden çizilir.
    if (withTimeoutOrNull(5_500) { weather.settle() } == null) library.scope.launch { weather.settle(); if (weather.state.value.run { this.weather != null && problem == null }) Widget.refreshSoon(this@air) }
    return weather.state.value.takeIf { it.weather != null }
}

private fun WeatherDetails.ahead() = hours.filter { it.start > now - 3600 }

/** Saatlerin simgesi, derecesi ve aralarındaki çizgi. */
private fun Pen.hourLine(hours: List<WeatherDetails.Hour>, zone: ZoneId, y: Float, height: Float, extra: ((WeatherDetails.Hour) -> String?)? = null) {
    val count = (width / 48).toInt().coerceIn(3, 8)
    val shown = hours.take(count)
    if (shown.size < 2) return
    val step = (width - 20) / shown.size
    val (low, high) = shown.minOf { it.weather.temperature } to shown.maxOf { it.weather.temperature }
    val top = y + 46
    val bottom = y + height - if (extra != null) 22 else 8
    val places = shown.mapIndexed { index, hour -> 10 + step * (index + 0.5f) to bottom - ((hour.weather.temperature - low) / (high - low).coerceAtLeast(1.0)).toFloat() * (bottom - top - 16).coerceAtLeast(0f) }
    if (bottom - top > 30) curve(places, 0xFFFFD35C.toInt(), fillTo = bottom)
    shown.forEachIndexed { index, hour ->
        val (x, place) = places[index]
        line(if (index == 0) tr("Şimdi") else hour.start.text("HH", zone), x, y, 11f, color = faint, width = step, align = center)
        line(hour.weather.symbol, x, y + 13, 16f, width = step + 8, align = center)
        line(hour.weather.temperatureText, x, (if (bottom - top > 30) place - 18 else y + 34), 12.5f, true, width = step + 4, align = center)
        extra?.invoke(hour)?.let { line(it, x, y + height - 16, 10.5f, color = faint, width = step + 2, align = center) }
    }
}

private fun Pen.dayRows(days: List<WeatherDetails.Day>, zone: ZoneId, y: Float, height: Float, startsToday: Boolean = true) {
    val shown = days.take((height / 25).toInt().coerceAtLeast(1))
    val (low, high) = (shown.minOfOrNull { it.low } ?: return) to shown.maxOf { it.high }
    val row = height / shown.size
    shown.forEachIndexed { index, day ->
        val top = y + index * row + row / 2 - 9
        line(if (index == 0 && startsToday) tr("Bugün") else day.start.text("EEE", zone), 14f, top, 13f, true, width = 50f)
        line(day.weather.symbol, 66f, top - 1, 15f, width = 24f)
        line("${day.low.whole()}°", width - (if (isSmall) 46 else 140), top, 13f, color = faint, width = 34f, align = Paint.Align.RIGHT)
        line("${day.high.whole()}°", width - 14, top, 13f, true, width = 34f, align = Paint.Align.RIGHT)
        if (!isSmall) {
            val (start, room) = width - 132 to 84f
            val span = (high - low).coerceAtLeast(1.0)
            box(start, top + 7, room, 4f, alpha(-1, 0.2f), 2f)
            box(start + ((day.low - low) / span * room).toFloat(), top + 7, ((day.high - day.low) / span * room).toFloat().coerceAtLeast(4f), 4f, 0xFFFFD35C.toInt(), 2f)
        }
    }
}

/** Küçükte şimdiki hava, ortada saatler, büyükte günler de görünür. */
class WeatherWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Hava durumu"))
        val weather = state.weather!!
        with(pen) {
            sky(weather)
            line(state.city ?: tr("Bulunduğun yer"), 14f, 12f, 14f, true, width = width - 60)
            line(weather.symbol, width - 14, 10f, 26f, width = 44f, align = Paint.Align.RIGHT)
            line(state.temperatureText.orEmpty(), 14f, 28f, 38f, width = width - 70)
            val today = state.details?.days?.firstOrNull()
            val facts = listOfNotNull(weather.summary, today?.let { "↑${it.high.whole()}° ↓${it.low.whole()}°" })
            val details = state.details
            if (isSmall || details == null) { line(facts.first(), 14f, height - 44, 13f, true); facts.getOrNull(1)?.let { line(it, 14f, height - 27, 12f, color = faint) } }
            else {
                line(facts.joinToString("  "), 92f, 44f, 13f, color = faint)
                val room = if (isTall) 96f else height - 84
                if (room >= 52) hourLine(details.ahead(), details.zone, 80f, room)
                if (isTall) dayRows(details.days, details.zone, 182f, height - 190)
            }
        }
        return Face(pen, Press.Open("hava"))
    }
}

/** Saatlik tahmin. Altındaki ek bilgi uygulamadaki seçimle aynıdır. */
class HoursWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Saatlik tahmin"))
        val details = state.details ?: return pen.ask(app, tr("Saatlik tahmin"))
        with(pen) {
            sky(state.weather)
            line(tr("Saatlik tahmin"), 14f, 11f, 13f, true, width = width * 0.6f)
            line(tr("Yağış %"), width - 14, 12f, 11f, color = faint, width = 60f, align = Paint.Align.RIGHT)
            hourLine(details.ahead(), details.zone, 34f, height - 42) { hour -> hour.chance?.let { tr("%{1}", it) } }
        }
        return Face(pen, Press.Open("hava"))
    }
}

class DaysWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Günlük tahmin"))
        val details = state.details ?: return pen.ask(app, tr("Günlük tahmin"))
        with(pen) { sky(state.weather); line("${state.city ?: tr("Günlük tahmin")}  ${state.temperatureText}", 14f, 11f, 13f, true); dayRows(details.days, details.zone, 32f, height - 40) }
        return Face(pen, Press.Open("hava"))
    }
}

class FactsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Hava ayrıntıları"))
        val details = state.details ?: return pen.ask(app, tr("Hava ayrıntıları"))
        val facts = listOfNotNull(
            details.feelsLike?.let { tr("Hissedilen") to "${it.whole()}°" }, state.rainChance?.let { tr("Yağış") to tr("%{1}", it) }, details.wind?.let { tr("Rüzgâr") to tr("{1} km/sa", it.whole()) }, details.humidity?.let { tr("Nem") to tr("%{1}", it) },
            details.uv?.let { tr("UV") to "${it.whole()} ${WeatherDetails.uvLevel(it)}" }, details.airQuality?.let { tr("Hava kalitesi") to "$it" }, details.pressure?.let { tr("Basınç") to tr("{1} hPa", it) }, details.visibility?.let { tr("Görüş") to tr("{1} km", (if (it > 1000) it / 1000 else it).whole()) })
        with(pen) {
            sky(state.weather)
            line("${state.temperatureText}  ${state.weather!!.summary}", 14f, 11f, 15f, true)
            val columns = if (isSmall) 1 else 2
            val lines = ((height - 44) / 24).toInt().coerceIn(1, 4)
            facts.take(lines * columns).forEachIndexed { index, (name, value) ->
                val (x, y) = 14 + index % columns * (width / 2) to 40 + index / columns * ((height - 48) / lines)
                val room = width / columns - 28
                line(name, x, y, 12f, color = faint, width = room * 0.55f)
                line(value, x + room, y, 12.5f, true, width = room * 0.5f, align = Paint.Align.RIGHT)
            }
        }
        return Face(pen, Press.Open("hava"))
    }
}

/** Şimdiki hava ve önümüzdeki saatler, büyük boyda sonraki beş gün. */
class SkyWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Hava tahmini"))
        val details = state.details ?: return pen.ask(app, tr("Hava tahmini"))
        val weather = state.weather!!
        with(pen) {
            sky(weather)
            line(state.city ?: tr("Bulunduğun yer"), 14f, 10f, 13.5f, true, width = width * 0.55f)
            line(state.temperatureText.orEmpty(), 14f, 25f, 32f, width = width / 2)
            val right = Paint.Align.RIGHT
            line(weather.symbol, width - 14, 9f, 16f, width = 40f, align = right)
            line(weather.summary, width - 14, 30f, 12f, true, width = width * 0.42f, align = right)
            details.days.firstOrNull()?.let { line("↑${it.high.whole()}° ↓${it.low.whole()}°", width - 14, 46f, 12f, width = width * 0.42f, align = right) }
            val hours = details.hours.filter { it.start > now }.take(6)
            val step = (width - 20) / 6
            hours.forEachIndexed { index, hour ->
                val x = 10 + step * (index + 0.5f)
                line(hour.start.text("HH", details.zone), x, 72f, 11f, color = faint, width = step, align = center)
                line(hour.weather.symbol, x, 86f, 16f, width = step + 6, align = center)
                line(hour.weather.temperatureText, x, 107f, 12.5f, true, width = step + 4, align = center)
            }
            if (isTall) { box(14f, 130f, width - 28, 1f, alpha(-1, 0.3f), 0f); dayRows(details.days.drop(1).take(5), details.zone, 136f, height - 144, startsToday = false) }
        }
        return Face(pen, Press.Open("hava"))
    }
}

/** Büyük yazıyla sıcaklık ve hava. */
class NowWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Mevcut hava"))
        val weather = state.weather!!
        with(pen) {
            sky(weather)
            line(state.city ?: tr("Bulunduğun yer"), 14f, 12f, 13f, true)
            line(state.temperatureText.orEmpty(), 14f, height / 2 - 34, 54f, width = width - 24)
            line("${weather.symbol} ${weather.summary}", 14f, height - 30, 14f, true)
        }
        return Face(pen, Press.Open("hava"))
    }
}

/** Şimdiki sıcaklık ve sonraki dört gün. */
class DayListWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Gün listesi"))
        val details = state.details ?: return pen.ask(app, tr("Gün listesi"))
        with(pen) {
            sky(state.weather)
            line(state.temperatureText.orEmpty(), 14f, 8f, 28f, width = width / 2)
            line(state.weather!!.symbol, width - 14, 11f, 22f, width = 40f, align = Paint.Align.RIGHT)
            dayRows(details.days.drop(1).take(4), details.zone, 46f, height - 54, startsToday = false)
        }
        return Face(pen, Press.Open("hava"))
    }
}

/** Üstündeki başlığa basınca saatlik ve günlük tahmin arasında geçer. */
class ForecastWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Saatlik ve günlük tahmin"))
        val details = state.details ?: return pen.ask(app, tr("Saatlik ve günlük tahmin"))
        val isDaily = turns(app).getInt("tahmin", 0) == 1
        with(pen) {
            sky(state.weather)
            val room = (width - 20) / 2
            listOf(tr("Saatlik"), tr("Günlük")).forEachIndexed { index, title ->
                val isOn = isDaily == (index == 1)
                if (isOn) box(10 + index * room, 6f, room, 22f, alpha(-1, 0.28f), 11f)
                line(title, 10 + room * (index + 0.5f), 10f, 12f, isOn, color = if (isOn) ink else faint, width = room - 8, align = center)
            }
            if (isDaily) dayRows(details.days, details.zone, 34f, height - 42) else hourLine(details.ahead(), details.zone, 36f, height - 44) { hour -> hour.chance?.let { tr("%{1}", it) } }
        }
        return Face(pen, Press.Turn("tahmin", if (isDaily) 0 else 1), listOf(Press.Open("hava")), hasTitle = true)
    }
}

/** Sıcaklık çizgisinin altında yağış, UV veya rüzgâr. Başlığa basınca sıradakine geçer. */
class HourFactsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.air() ?: return pen.ask(app, tr("Saatlik tahmin ve ayrıntı"))
        val details = state.details ?: return pen.ask(app, tr("Saatlik tahmin ve ayrıntı"))
        val kind = turns(app).getInt("ayrinti", 0).coerceIn(0, 2)
        with(pen) {
            sky(state.weather)
            line(tr("Saatlik tahmin"), 14f, 11f, 13f, true, width = width * 0.5f)
            line(listOf(tr("Yağış %"), tr("UV"), tr("Ani rüzgâr km/sa"))[kind] + " ›", width - 14, 12f, 11.5f, true, width = width * 0.42f, align = Paint.Align.RIGHT)
            hourLine(details.ahead(), details.zone, 34f, height - 42) { hour -> when (kind) { 0 -> hour.chance?.let { tr("%{1}", it) }; 1 -> hour.uv?.let { "${it.whole()}" }; else -> hour.gust?.let { "${it.whole()}" } } }
        }
        return Face(pen, Press.Turn("ayrinti", (kind + 1) % 3), listOf(Press.Open("hava")), hasTitle = true)
    }
}

class RainWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val spot = app.weather.lastSpot ?: return pen.ask(app, tr("Yağmura kalan süre"))
        val forecast = quietly { RainForecast.load(spot.first, spot.second, 168) }
        val spell = forecast?.spell(now)
        with(pen) {
            ground(0xFF3D6C9E.toInt(), 0xFF203F66.toInt(), -1)
            val name = if (spell?.isSnow == true) tr("Kar") else tr("Yağmur")
            line(if (spell?.isSnow == true) "❄️" else "🌧️", 14f, 12f, 26f, width = 40f)
            when {
                forecast == null -> block(tr("Yağış tahmini alınamadı."), 14f, 52f, 14f, width - 28, 3)
                spell == null -> block(tr("Yedi gün içinde yağış görünmüyor."), 14f, 52f, 15f, width - 28, 3, true)
                else -> {
                    val isOn = spell.start <= now
                    line(if (isOn) tr("{1} sürüyor, bitmesine", name) else if (spell.isSnow) tr("Kara kalan") else tr("Yağmura kalan"), 14f, 48f, 13f, color = faint)
                    line(RainForecast.wait(now, if (isOn) spell.end else spell.start), 14f, 64f, 26f, true)
                    line(tr("Olasılık %{1}", spell.chance), 14f, height - 42, 12.5f)
                    line(spell.start.text("EEEE HH:mm"), 14f, height - 25, 12f, color = faint)
                }
            }
        }
        return Face(pen, Press.Open("hava"))
    }
}

class RadarWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val spot = app.weather.lastSpot ?: return pen.ask(app, tr("Hava radarı"))
        val frame = quietly { RadarFrame.load() }?.lastOrNull()
        val zoom = 6
        val all = 1 shl zoom
        val x = (spot.second + 180) / 360 * all
        val y = (1 - asinh(tan(spot.first * PI / 180)) / PI) / 2 * all
        val side = 200f
        with(pen) {
            ground(0xFFDCE6EC.toInt(), 0xFFDCE6EC.toInt(), 0xFF1B1A1F.toInt())
            val (left, top) = x - width / 2 / side to y - height / 2 / side
            val tiles = (floor(left).toInt()..floor(left + width / side).toInt()).flatMap { column -> (floor(top).toInt()..floor(top + height / side).toInt()).map { column to it } }.filter { it.second in 0 until all }
            val maps = images(app, tiles.map { (column, row) -> "https://tile.openstreetmap.org/$zoom/${column.mod(all)}/$row.png" }, 256)
            val rain = if (frame == null) emptyList() else images(app, tiles.map { (column, row) -> frame.tile(zoom, column.mod(all), row) }, 256)
            canvas.save()
            canvas.clipPath(android.graphics.Path().apply { addRoundRect(0f, 0f, this@with.width, this@with.height, 22f, 22f, android.graphics.Path.Direction.CW) })
            for (layer in listOf(maps, rain)) layer.forEachIndexed { index, image -> if (image != null) picture(image, ((tiles[index].first - left) * side).toFloat(), ((tiles[index].second - top) * side).toFloat(), side + 0.5f, side + 0.5f, 0f) }
            canvas.restore()
            dot(width / 2, height / 2, 7f, -1); dot(width / 2, height / 2, 4.5f, accent)
            box(8f, 8f, 108f, 22f, 0xCCFFFFFF.toInt(), 11f)
            line(if (frame == null) tr("Radar alınamadı") else tr("Radar  {1}", frame.time.text("HH:mm")), 16f, 12f, 11.5f, true, width = 96f)
            line("RainViewer, © OpenStreetMap", width - 8, height - 15, 8f, width = width - 20, align = Paint.Align.RIGHT)
        }
        return Face(pen, Press.Open("radar"))
    }
}

class SunWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val spot = app.weather.lastSpot ?: return pen.ask(app, tr("Gün doğumu ve batımı"))
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        fun at(day: Long) = MoonSky.sunCrossings(today.plusDays(day), zone, spot.first, spot.second)
        val (first, second) = at(0) to at(1)
        val isDay = Sun.isDay(spot.first, spot.second, now)
        val next = listOfNotNull(first.rise, first.set, second.rise, second.set).filter { it > now }.minOrNull()
        val rises = next == first.rise || next == second.rise
        with(pen) {
            if (isDay) ground(0xFF4C9BE0.toInt(), 0xFFF0A35E.toInt(), -1) else ground(0xFF1C2347.toInt(), 0xFF3B2C55.toInt(), -1)
            line(if (rises) tr("Gün doğumu") else tr("Gün batımı"), 14f, 12f, 13f, true)
            line(next?.text("HH:mm") ?: "–", 14f, 28f, 28f, true)
            val start = today.atStartOfDay(zone).toEpochSecond()
            val horizon = height * 0.74f
            val reach = height * 0.24f
            fun place(time: Long) = 14 + (time - start) / 86_400f * (width - 28) to horizon - (Sun.height(spot.first, spot.second, time) / 75).toFloat() * reach
            curve((0..24).map { place(start + it * 3600L) }, alpha(-1, 0.75f), 2f)
            box(14f, horizon, width - 28, 1f, alpha(-1, 0.5f), 0f)
            place(now).let { (x, y) -> dot(x, y, 7f, alpha(0xFFFFE27A.toInt(), 0.5f)); dot(x, y, 4.5f, 0xFFFFE27A.toInt()) }
            line("↑ ${first.rise?.text("HH:mm") ?: "–"}", 14f, height - 22, 12f, width = width / 2 - 14)
            line("↓ ${first.set?.text("HH:mm") ?: "–"}", width - 14, height - 22, 12f, width = width / 2 - 14, align = Paint.Align.RIGHT)
        }
        return Face(pen, Press.Open("hava"))
    }
}

class MoonWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochSecond(now).atZone(zone).toLocalDate()
        with(pen) {
            ground(0xFF1B2040.toInt(), 0xFF090B18.toInt(), -1)
            val area = if (isTall) height * 0.55f else height
            val radius = if (isSmall) minOf(width, area) * 0.24f else minOf(area * 0.34f, width * 0.2f)
            val x = if (isSmall) width / 2 else 20 + radius
            moon(x, if (isSmall) 16 + radius else area / 2, radius, MoonSky.elongation(now))
            val phase = MoonPhase.at(now)
            val crossings = app.weather.lastSpot?.let { MoonSky.moonCrossings(today, zone, it.first, it.second) }
            val times = crossings?.let { tr("Doğuş {1}  Batış {2}", it.rise?.text("HH:mm") ?: "–", it.set?.text("HH:mm") ?: "–") }
            if (isSmall) {
                line(phase.title, width / 2, 24 + radius * 2, 14f, true, width = width - 20, align = center)
                line(tr("%{1} aydınlık", MoonSky.light(now)), width / 2, 42 + radius * 2, 12f, color = faint, width = width - 20, align = center)
            } else {
                val left = x + radius + 18
                var y = line(phase.title, left, area / 2 - 42, 17f, true)
                y = line(tr("%{1} aydınlık", MoonSky.light(now)), left, y, 13f, color = faint)
                times?.let { y = line(it, left, y, 12.5f) }
                line(tr("Dolunay {1}", MoonSky.next(180.0, now).text("d MMMM")), left, y, 12.5f)
            }
            if (isTall) {
                val columns = 7
                val step = (width - 20) / columns
                val row = (height - area - 8) / 2
                for (index in 0 until 14) {
                    val day = today.plusDays(index.toLong()).atTime(21, 0).atZone(zone).toEpochSecond()
                    val (cx, cy) = 10 + step * (index % columns + 0.5f) to area + row * (index / columns)
                    moon(cx, cy + row * 0.32f, minOf(step, row) * 0.26f, MoonSky.elongation(day))
                    line(day.text("d"), cx, cy + row * 0.62f, 11f, color = faint, width = step, align = center)
                }
            }
        }
        return Face(pen, Press.Open("ay"))
    }
}

class TideWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val spot = app.weather.lastSpot ?: return pen.ask(app, tr("Gelgit"))
        val tide = quietly { Tide.load(spot.first, spot.second) }
        with(pen) {
            ground(0xFF1B6C8F.toInt(), 0xFF0B3550.toInt(), -1)
            line(tr("Gelgit"), 14f, 12f, 13f, true)
            if (tide == null) { block(tr("Yakınında deniz yok ya da bilgi alınamadı."), 14f, 36f, 13f, width - 28, 4, color = faint); return Face(this, Press.Open("hava")) }
            val points = tide.points.filter { it.time in now - 6 * 3600..now + 18 * 3600 }
            val current = points.minByOrNull { kotlin.math.abs(it.time - now) }
            line(current?.let { tr("%+d cm").format((it.height * 100).whole()) } ?: "–", 14f, 28f, 24f, true)
            val (low, high) = (points.minOfOrNull { it.height } ?: 0.0) to (points.maxOfOrNull { it.height } ?: 1.0)
            val (top, bottom) = 66f to height - 46
            fun place(point: Tide.Point) = 10 + (point.time - points.first().time) / (24 * 3600f) * (width - 20) to bottom - ((point.height - low) / (high - low).coerceAtLeast(0.01)).toFloat() * (bottom - top).coerceAtLeast(4f)
            curve(points.map(::place), 0xFF9BE4FF.toInt(), fillTo = height - 42)
            current?.let { place(it).let { (x, y) -> dot(x, y, 4.5f, -1) } }
            val turns = tide.turns.filter { it.time > now }.take(if (isSmall) 2 else 3)
            turns.forEachIndexed { index, turn ->
                val x = 14 + index * (width - 20) / turns.size
                line(if (turn.isHigh) tr("Yükselir") else tr("Alçalır"), x, height - 36, 10.5f, color = faint, width = width / turns.size - 10)
                line(turn.time.text("HH:mm"), x, height - 23, 12.5f, true, width = width / turns.size - 10)
            }
        }
        return Face(pen, Press.Open("hava"))
    }
}

class StormWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val storms = quietly { Storm.latest() }
        with(pen) {
            ground(0xFF4B4F6B.toInt(), 0xFF1F2236.toInt(), -1)
            line(tr("Fırtına takibi"), 14f, 12f, 13f, true)
            val storm = storms?.firstOrNull()
            if (storm == null) { block(if (storms == null) tr("Fırtına bilgisi alınamadı.") else tr("Son bir ayda kasırga yok."), 14f, 36f, 13f, width - 28, 3, color = faint); return Face(this, Press.Open("hava")) }
            line("🌀", width - 14, 10f, 26f, width = 40f, align = Paint.Align.RIGHT)
            var y = line(storm.name, 14f, 34f, 22f, true, width = width - 60)
            y = line(if (storm.isActive) tr("Şu an sürüyor") else tr("Bitti") + (storm.end?.let { ", ${it.text("d MMMM")}" } ?: ""), 14f, y, 13f, color = if (storm.isActive) 0xFFFFB86B.toInt() else faint)
            storm.wind?.let { y = line(tr("Rüzgâr saatte {1} km", it.whole()), 14f, y + 2, 13f) }
            line(String.format(AppLanguage.locale, "%.1f° %s, %.1f° %s", kotlin.math.abs(storm.latitude), if (storm.latitude >= 0) tr("Kuzey") else tr("Güney"), kotlin.math.abs(storm.longitude), if (storm.longitude >= 0) tr("Doğu") else tr("Batı")), 14f, y, 12f, color = faint)
            if (isTall) storms.drop(1).take(((height - y - 30) / 20).toInt().coerceAtLeast(0)).forEachIndexed { index, other -> line("${other.name}  ${other.wind?.let { tr("{1} km/sa", it.whole()) }.orEmpty()}", 14f, y + 28 + index * 20, 12.5f) }
            line(tr("Kaynak: GDACS"), width - 12, height - 17, 9f, color = faint, width = width - 24, align = Paint.Align.RIGHT)
        }
        return Face(pen, Press.Open("hava"))
    }
}
