package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private fun JsonElement.answers() = (this as? JsonArray)?.filterIsInstance<JsonObject>() ?: listOfNotNull(this as? JsonObject)

/** Şehir listesindeki bir yerin şimdiki havası, günün en yükseği ve en düşüğü. */
data class PlaceWeather(val weather: Weather, val high: Double?, val low: Double?) {
    companion object {
        /** Bütün yerler tek istekle sorulur, yanıt aynı sıradadır. */
        suspend fun load(places: List<Pair<Double, Double>>, fetcher: Fetcher = Http): List<PlaceWeather> {
            if (places.isEmpty()) return emptyList()
            fun list(values: List<Double>) = values.joinToString(",") { ((it * 10).whole() / 10.0).toString() }
            val answers = fetcher.json(address("https://api.open-meteo.com/v1/forecast", "latitude" to list(places.map { it.first }), "longitude" to list(places.map { it.second }),
                "current" to "temperature_2m,weather_code,is_day,wind_speed_10m", "daily" to "temperature_2m_max,temperature_2m_min", "forecast_days" to 1, "timezone" to "auto")).answers()
            return answers.mapNotNull { answer ->
                val daily = answer.child("daily")
                PlaceWeather(answer.child("current")?.let(WeatherProvider::openMeteo) ?: return@mapNotNull null,
                    daily?.numbers("temperature_2m_max")?.firstOrNull(), daily?.numbers("temperature_2m_min")?.firstOrNull())
            }.also { if (it.size != places.size) throw SourceException(tr("Yerlerin havası okunamadı.")) }
        }
    }
}

/** Yazılan il veya ilçe. */
@kotlinx.serialization.Serializable
data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double) {
    companion object {
        suspend fun find(text: String, fetcher: Fetcher = Http): List<Pair<WeatherPlace, String>> =
            fetcher.jsonObject(address("https://geocoding-api.open-meteo.com/v1/search", "name" to text.trim(), "count" to 8, "language" to "tr", "format" to "json"))["results"].objects().mapNotNull {
                WeatherPlace(it.text("name") ?: return@mapNotNull null, it.number("latitude") ?: return@mapNotNull null, it.number("longitude") ?: return@mapNotNull null) to
                    listOfNotNull(it.text("admin1"), it.text("country")).joinToString()
            }
    }
}

enum class MoonPhase(val title: String, val symbol: String) {
    New(tr("Yeni ay"), "🌑"), WaxingCrescent(tr("Büyüyen hilal"), "🌒"), FirstQuarter(tr("İlk dördün"), "🌓"), WaxingGibbous(tr("Büyüyen şişkin ay"), "🌔"),
    Full(tr("Dolunay"), "🌕"), WaningGibbous(tr("Küçülen şişkin ay"), "🌖"), LastQuarter(tr("Son dördün"), "🌗"), WaningCrescent(tr("Küçülen hilal"), "🌘");

    companion object {
        fun at(time: Long): MoonPhase {
            // Yeni ay, dolunay ve dördünler yaklaşık bir gün sürer, arası hilal ya da şişkin aydır.
            val quarters = MoonSky.elongation(time) / 90
            val nearest = quarters.whole()
            return entries[if (abs(quarters - nearest) * 90 <= 6) nearest % 4 * 2 else quarters.toInt() % 4 * 2 + 1]
        }
    }
}

/** Ayın ve güneşin gökteki yeri. Kısa formüllerle hesaplanır (Astronomical Almanac), internet gerekmez. */
object MoonSky {
    private class Moon(val longitude: Double, val latitude: Double, val parallax: Double)
    data class Crossings(val rise: Long?, val set: Long?)

    /** Ayın güneşten uzaklığı, derece. 0 yeni ay, 90 ilk dördün, 180 dolunay. */
    fun elongation(at: Long) = turn(moon(at).longitude - sunLongitude(at))
    /** Aydınlık bölümü, yüzde. */
    fun light(at: Long): Int = moon(at).let { ((1 - cosine(it.latitude) * cosine(it.longitude - sunLongitude(at))) / 2 * 100).whole() }
    /** Dünya'nın merkezine uzaklığı, kilometre. */
    fun distance(at: Long) = 6378.14 / sine(moon(at).parallax)

    /** Kuzey kutbu yukarıda duran resmin, gökte göründüğü gibi olması için saat yönünde döneceği açı. */
    fun tilt(at: Long, spot: Pair<Double, Double>?): Double {
        val moon = moon(at)
        val (ascension, declination) = equatorial(moon.longitude, moon.latitude)
        // Ayın ekseni, tutulum düzleminin kutbuna neredeyse diktir (1,5 derece).
        val axis = arc(cosine(66.561) * sine(270 - ascension), sine(66.561) * cosine(declination) - cosine(66.561) * sine(declination) * cosine(270 - ascension))
        if (spot == null) return -axis
        val angle = starTime(at, spot.second) - ascension
        return arc(sine(angle), sine(spot.first) / cosine(spot.first) * cosine(declination) - sine(declination) * cosine(angle)) - axis
    }

    /** Ayın o gün doğduğu ve battığı an. Ay bazı günler hiç doğmaz ya da batmaz. */
    fun moonCrossings(day: LocalDate, zone: ZoneId, latitude: Double, longitude: Double) = crossings(day, zone) { time ->
        val moon = moon(time)
        // Ayın üst kenarı, havanın ışığı kırması ve Dünya'nın yarıçapı hesaba katılır.
        altitude(moon.longitude, moon.latitude, time, latitude, longitude) - (0.7275 * moon.parallax - 0.567)
    }

    /** Güneşin ufkun altından geçtiği anlar. -6 ilk ve son ışıklardır. */
    fun sunCrossings(day: LocalDate, zone: ZoneId, latitude: Double, longitude: Double, degrees: Double = -0.833) =
        crossings(day, zone) { altitude(sunLongitude(it), 0.0, it, latitude, longitude) - degrees }

    private fun crossings(day: LocalDate, zone: ZoneId, height: (Long) -> Double): Crossings {
        var time = day.atStartOfDay(zone).toEpochSecond()
        val end = day.plusDays(1).atStartOfDay(zone).toEpochSecond()
        var before = height(time)
        var rise: Long? = null
        var set: Long? = null
        while (time < end) {
            val next = min(time + 600, end)
            val after = height(next)
            if ((before < 0) != (after < 0)) {
                val moment = time + ((next - time) * before / (before - after)).toLong()
                if (after >= 0) rise = rise ?: moment else set = set ?: moment
            }
            time = next
            before = after
        }
        return Crossings(rise, set)
    }

    /** Ayın güneşten uzaklığının sıradaki `target` derece olduğu an. 0 yeni ay, 180 dolunay. */
    fun next(target: Double, after: Long): Long {
        val perDay = 360 / 29.530588853
        var result = after + (turn(target - elongation(after)) / perDay * 86_400).toLong()
        repeat(6) { result += ((turn(target - elongation(result) + 180) - 180) / perDay * 86_400).toLong() }
        // Tam o anda sorulunca bir öncekine düşebilir.
        return if (result > after) result else next(target, after + 86_400)
    }

    private fun sine(degrees: Double) = sin(degrees * PI / 180)
    private fun cosine(degrees: Double) = cos(degrees * PI / 180)
    private fun arc(y: Double, x: Double) = atan2(y, x) * 180 / PI
    private fun turn(degrees: Double) = degrees.mod(360.0)
    /** 1 Ocak 2000 öğleninden beri geçen gün. */
    private fun days(time: Long) = (time - 946_728_000) / 86_400.0

    private fun moon(time: Long): Moon {
        val t = days(time) / 36_525
        fun wave(size: Double, start: Double, speed: Double) = size * sine(start + speed * t)
        fun swing(size: Double, start: Double, speed: Double) = size * cosine(start + speed * t)
        return Moon(
            218.32 + 481_267.881 * t + wave(6.29, 135.0, 477_198.87) - wave(1.27, 259.3, -413_335.36) + wave(0.66, 235.7, 890_534.22) +
                wave(0.21, 269.9, 954_397.74) - wave(0.19, 357.5, 35_999.05) - wave(0.11, 186.5, 966_404.03),
            wave(5.13, 93.3, 483_202.02) + wave(0.28, 228.2, 960_400.89) - wave(0.28, 318.3, 6_003.15) - wave(0.17, 217.6, -407_332.21),
            0.9508 + swing(0.0518, 135.0, 477_198.87) + swing(0.0095, 259.3, -413_335.36) + swing(0.0078, 235.7, 890_534.22) + swing(0.0028, 269.9, 954_397.74))
    }

    private fun sunLongitude(time: Long): Double {
        val days = days(time)
        val anomaly = 357.528 + 0.9856003 * days
        return 280.460 + 0.9856474 * days + 1.915 * sine(anomaly) + 0.02 * sine(2 * anomaly)
    }

    /** Gökteki yeri: sağ açıklık ve yükselim. */
    private fun equatorial(longitude: Double, latitude: Double): Pair<Double, Double> {
        val slope = 23.439
        return arc(sine(longitude) * cosine(slope) - sine(latitude) / cosine(latitude) * sine(slope), cosine(longitude)) to
            asin(sine(latitude) * cosine(slope) + cosine(latitude) * sine(slope) * sine(longitude)) * 180 / PI
    }

    private fun starTime(time: Long, longitude: Double) = turn(280.46062 + 360.98564737 * days(time) + longitude)

    private fun altitude(longitude: Double, latitude: Double, time: Long, placeLatitude: Double, placeLongitude: Double): Double {
        val (ascension, declination) = equatorial(longitude, latitude)
        return asin(sine(placeLatitude) * sine(declination) + cosine(placeLatitude) * cosine(declination) * cosine(starTime(time, placeLongitude) - ascension)) * 180 / PI
    }
}

/** En yakın denizin saat saat yüksekliği (Open-Meteo Marine). Gelgitin yanında rüzgâr ve basıncın etkisi de içindedir. */
class Tide(val points: List<Point>, val distance: Double) {
    /** Ortalama deniz yüzeyine göre, metre. */
    data class Point(val time: Long, val height: Double)
    data class Turn(val time: Long, val height: Double, val isHigh: Boolean)

    /** Denizin en çok yükseldiği veya alçaldığı anlar. */
    val turns: List<Turn> = points.windowed(3).mapNotNull { (a, b, c) ->
        val isHigh = b.height > a.height && b.height >= c.height
        if (!isHigh && !(b.height < a.height && b.height <= c.height)) return@mapNotNull null
        // Tepe iki saatin arasında olabilir, üç noktadan geçen eğrinin tepesi alınır.
        val bend = a.height - 2 * b.height + c.height
        val shift = if (bend == 0.0) 0.0 else (a.height - c.height) / (2 * bend)
        Turn(b.time + (shift * 3600).toLong(), b.height - (a.height - c.height) * shift / 4, isHigh)
    }

    companion object {
        /** Yakında (yaklaşık 180 kilometre) deniz yoksa boştur. Karadaki noktalar boş gelir, en yakın dolu nokta denizdir. */
        suspend fun load(latitude: Double, longitude: Double, fetcher: Fetcher = Http): Tide? {
            val width = max(0.2, cos(latitude * PI / 180))
            val spots = listOf(latitude to longitude) + listOf(0.1, 0.25, 0.5, 1.0, 1.6).flatMap { reach ->
                (0 until 8).map { side -> latitude + reach * cos(side * PI / 4) to longitude + reach * sin(side * PI / 4) / width }
            }.filter { abs(it.first) < 90 && abs(it.second) <= 180 }
            fun list(values: List<Double>) = values.joinToString(",") { ((it * 100).whole() / 100.0).toString() }
            val seas = fetcher.json(address("https://marine-api.open-meteo.com/v1/marine", "latitude" to list(spots.map { it.first }), "longitude" to list(spots.map { it.second }),
                "hourly" to "sea_level_height_msl", "forecast_days" to 3, "timeformat" to "unixtime")).answers().map(::read)
            val found = seas.indexOfFirst { it.isNotEmpty() }
            if (found < 0 || seas.size != spots.size) return null
            return Tide(seas[found], hypot(spots[found].first - latitude, (spots[found].second - longitude) * cos(latitude * PI / 180)) * 111.2)
        }

        private fun read(answer: JsonObject): List<Point> = answer.child("hourly")?.let { hourly ->
            hourly.numbers("time").zip(hourly.numbers("sea_level_height_msl")).mapNotNull { (time, height) -> Point(time?.toLong() ?: return@mapNotNull null, height ?: return@mapNotNull null) }
        }.orEmpty()
    }
}

/** Kasırga, tayfun veya siklon (GDACS, Avrupa Komisyonu ve Birleşmiş Milletler'in ortak afet uyarı servisi). */
data class Storm(val name: String, val isActive: Boolean, val end: Long?, val wind: Double?, val latitude: Double, val longitude: Double) {
    companion object {
        /** Önce sürenler, en kuvvetlisi başta. Süren yoksa en son biten. */
        suspend fun latest(fetcher: Fetcher = Http): List<Storm> {
            val today = Instant.ofEpochSecond(now()).atZone(ZoneOffset.UTC).toLocalDate()
            return read(fetcher.jsonObject(address("https://www.gdacs.org/gdacsapi/api/events/geteventlist/SEARCH", "eventlist" to "TC", "fromDate" to today.minusDays(30), "toDate" to today.plusDays(1), "alertlevel" to "Green;Orange;Red")))
        }

        internal fun read(root: JsonObject): List<Storm> {
            val storms = root["features"].objects().mapNotNull { feature ->
                val facts = feature.child("properties")?.takeIf { it.text("eventtype") == "TC" } ?: return@mapNotNull null
                val spot = (feature.child("geometry")?.get("coordinates") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }?.takeIf { it.size >= 2 } ?: return@mapNotNull null
                Storm(shortName(facts.text("name") ?: facts.text("eventname").orEmpty()), facts.text("iscurrent")?.lowercase() == "true", facts.text("todate")?.let { "${it}Z".seconds() },
                    facts.child("severitydata")?.number("severity"), spot[1], spot[0])
            }
            return storms.filter { it.isActive }.sortedByDescending { it.wind ?: 0.0 }.ifEmpty { listOfNotNull(storms.maxByOrNull { it.end ?: 0 }) }
        }

        /** "Tropical Cyclone ZITA-26" yerine "Zita". */
        internal fun shortName(name: String): String = name.substringAfterLast(' ').let { it.substringBeforeLast('-').ifEmpty { it } }.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase(Locale.ROOT) }
    }
}

/** Bir yerin aylık ortalamaları, son beş tam yılın ölçümlerinden (Open-Meteo arşivi). `rain` ayın toplamı (mm), `sun` günde güneşli saat. */
data class ClimateMonth(val month: Int, val high: Double, val low: Double, val rain: Double, val sun: Double) {
    companion object {
        suspend fun load(latitude: Double, longitude: Double, fetcher: Fetcher = Http): List<ClimateMonth> {
            val year = LocalDate.now().year
            return read(fetcher.jsonObject(address("https://archive-api.open-meteo.com/v1/archive", "latitude" to (latitude * 10).whole() / 10.0, "longitude" to (longitude * 10).whole() / 10.0,
                "start_date" to "${year - 5}-01-01", "end_date" to "${year - 1}-12-31", "daily" to "temperature_2m_max,temperature_2m_min,precipitation_sum,sunshine_duration", "timezone" to "auto")))
        }

        internal fun read(root: JsonObject): List<ClimateMonth> {
            val daily = root.child("daily") ?: throw SourceException(tr("İklim bilgisi okunamadı."))
            val times = (daily["time"] as? JsonArray)?.map { (it as JsonPrimitive).content }.orEmpty()
            val (highs, lows, rains, suns) = listOf("temperature_2m_max", "temperature_2m_min", "precipitation_sum", "sunshine_duration").map { daily.numbers(it) }
            return times.indices.groupBy { times[it].substring(5, 7).toInt() }.toSortedMap().mapNotNull { (month, days) ->
                fun average(list: List<Double?>) = WeatherProvider.mean(days.map { list.getOrNull(it) })
                ClimateMonth(month, average(highs) ?: return@mapNotNull null, average(lows) ?: return@mapNotNull null,
                    days.sumOf { rains.getOrNull(it) ?: 0.0 } / days.map { times[it].take(4) }.distinct().size, (average(suns) ?: 0.0) / 3600)
            }
        }
    }
}
