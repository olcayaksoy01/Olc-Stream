package com.olcayaksoy01.olcstream.core

import java.net.URLEncoder
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.doubleOrNull

internal fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
internal fun JsonObject.child(key: String): JsonObject? = this[key] as? JsonObject
internal fun JsonObject.numbers(key: String): List<Double?> = (this[key] as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull }.orEmpty()
internal fun Double.whole() = roundToInt()

/** Adresin sonuna sorguyu ekler. */
internal fun address(base: String, vararg items: Pair<String, Any>) =
    base + items.joinToString("&", "?") { (key, value) -> "$key=" + URLEncoder.encode(value.toString(), "UTF-8").replace("+", "%20") }

@OptIn(ExperimentalSerializationApi::class)
internal suspend fun Fetcher.json(url: String, headers: Map<String, String> = emptyMap(), body: String? = null, method: String? = null): JsonElement = try {
    send(url, headers, body, method) { lenientJson.decodeFromStream<JsonElement>(it) }
} catch (_: SerializationException) { throw SourceException(tr("Sunucunun yanıtı okunamadı.")) }

internal suspend fun Fetcher.jsonObject(url: String, headers: Map<String, String> = emptyMap(), body: String? = null, method: String? = null): JsonObject =
    json(url, headers, body, method) as? JsonObject ?: throw SourceException(tr("Sunucunun yanıtı okunamadı."))

internal suspend fun <T> quietly(work: suspend () -> T?): T? = try { work() } catch (_: SourceException) { null }

/** Şu anki hava. `code` Dünya Meteoroloji Örgütü'nün kodu, `wind` saatte kilometre. */
data class Weather(val temperature: Double, val code: Int, val isDay: Boolean, val wind: Double? = null) {
    val temperatureText get() = "${temperature.whole()}°"
    /** Çisenti, yağmur, kar, dolu ya da gök gürültülü yağış. */
    val isWet get() = code in 51..99
    val summary get() = condition.first
    val symbol get() = condition.second

    /** Gece mi gündüz mü olduğu güneşin o andaki yerine göre yazılır. Kaynakların bilgisi yarım saat geriden gelebilir. */
    fun lit(latitude: Double, longitude: Double, at: Long = now()) = copy(isDay = Sun.isDay(latitude, longitude, at))

    private val condition: Pair<String, String> get() {
        val wind = wind ?: 0.0
        val isSnow = code in 71..77 || code == 85 || code == 86
        // Türkiye'de fırtına uyarısı 8 Beaufort'tan (saatte 62 km) başlar, 6 Beaufort (39 km) kuvvetli rüzgârdır.
        if (isSnow && wind >= 39) return tr("Tipi") to "🌬️"
        if (wind >= 62 && code < 95) return tr("Fırtına") to "💨"
        if (code in 0..3) {
            if (wind >= 39) return tr("Rüzgârlı") to "💨"
            if (temperature <= -5) return tr("Ayaz") to "🥶"
        }
        return when (code) {
            0 -> if (isDay) tr("Güneşli") to "☀️" else (if (AppLanguage.current == AppLanguage.Turkish) "Açık" else tr("Açık hava")) to "🌙"
            1 -> tr("Az bulutlu") to if (isDay) "🌤️" else "☁️"
            2 -> tr("Parçalı bulutlu") to if (isDay) "⛅" else "☁️"
            3 -> (if (AppLanguage.current == AppLanguage.Turkish) "Kapalı" else tr("Kapalı hava")) to "☁️"
            7 -> tr("Tozlu") to "🌫️"
            18 -> tr("Fırtına") to "💨"
            19 -> tr("Hortum") to "🌪️"
            45 -> tr("Sisli") to "🌫️"
            48 -> tr("Kırağılı sis") to "🌫️"
            56, 57, 66, 67 -> tr("Buzlu yağmur") to "🌨️"
            in 51..55 -> tr("Çisenti") to "🌦️"
            65 -> tr("Kuvvetli yağmur") to "🌧️"
            in 61..64 -> tr("Yağmurlu") to "🌧️"
            68, 69, 83, 84 -> tr("Sulu kar") to "🌨️"
            75 -> tr("Yoğun kar") to "❄️"
            in 71..77 -> tr("Karlı") to "🌨️"
            in 80..82 -> tr("Sağanak yağışlı") to "🌧️"
            85, 86 -> tr("Kar sağanağı") to "🌨️"
            96, 99 -> tr("Dolu") to "⛈️"
            in 95..98 -> tr("Gök gürültülü") to "⛈️"
            else -> "" to "☁️"
        }
    }
}

internal fun now() = System.currentTimeMillis() / 1000

object Sun {
    // Güneş, ışığı kırıldığı için ufkun biraz altındayken doğar.
    fun isDay(latitude: Double, longitude: Double, at: Long) = height(latitude, longitude, at) > -0.83

    /** Güneşin ufuktan yüksekliği, derece. */
    fun height(latitude: Double, longitude: Double, at: Long): Double {
        val radians = PI / 180
        val days = at / 86_400.0 + 2_440_587.5 - 2_451_545
        val anomaly = (357.529 + 0.98560028 * days) * radians
        val ecliptic = (280.459 + 0.98564736 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly)) * radians
        val tilt = 23.439 * radians
        val ascension = atan2(cos(tilt) * sin(ecliptic), cos(ecliptic))
        val declination = asin(sin(tilt) * sin(ecliptic))
        val hour = ((18.697374558 + 24.06570982441908 * days) * 15 + longitude) * radians - ascension
        val place = latitude * radians
        return asin(sin(place) * sin(declination) + cos(place) * cos(declination) * cos(hour)) / radians
    }
}

/** Hava durumunu veren servisler. Anahtar isteyenlere kullanıcının kendi ücretsiz anahtarıyla sorulur. */
enum class WeatherProvider(val id: String, val title: String) {
    OpenMeteo("openMeteo", "Open-Meteo"), MetNorway("metNorway", tr("MET Norveç")), OpenWeather("openWeather", "OpenWeather"), Foreca("foreca", "Foreca"),
    WeatherApi("weatherAPI", "WeatherAPI"), PirateWeather("pirateWeather", "Pirate Weather"), Tomorrow("tomorrow", "Tomorrow.io"),
    VisualCrossing("visualCrossing", "Visual Crossing"), Weatherbit("weatherbit", "Weatherbit");

    val needsKey get() = this != OpenMeteo && this != MetNorway

    /** Birden fazla kaynak varsa hava bunların ortalamasıdır. `correction` yakındaki gerçek ölçüme göre eklenen derece. */
    data class Report(val providers: List<WeatherProvider>, val weather: Weather, val correction: Double = 0.0, val station: WeatherStation? = null)

    private fun request(lat: String, lon: String, key: String): Pair<String, Map<String, String>> = when (this) {
        OpenMeteo -> address("https://api.open-meteo.com/v1/forecast", "latitude" to lat, "longitude" to lon, "current" to "temperature_2m,weather_code,is_day,wind_speed_10m") to emptyMap()
        MetNorway -> address("https://api.met.no/weatherapi/locationforecast/2.0/compact", "lat" to lat, "lon" to lon) to emptyMap()
        OpenWeather -> address("https://api.openweathermap.org/data/2.5/weather", "lat" to lat, "lon" to lon, "units" to "metric", "appid" to key) to emptyMap()
        // Yer "boylam,enlem" sırasıyla yazılır.
        Foreca -> address("https://weatherapi.foreca.net/api/v1/current/$lon,$lat", "tempunit" to "C") to mapOf("Authorization" to "Bearer $key")
        WeatherApi -> address("https://api.weatherapi.com/v1/current.json", "key" to key, "q" to "$lat,$lon") to emptyMap()
        PirateWeather -> pirate(lat, lon, key, "minutely,hourly,alerts")
        Tomorrow -> address("https://api.tomorrow.io/v4/weather/realtime", "location" to "$lat,$lon", "units" to "metric") to mapOf("apikey" to key)
        VisualCrossing -> visualCrossing("$lat,$lon/today", key, "current") to emptyMap()
        Weatherbit -> address("https://api.weatherbit.io/v2.0/current", "lat" to lat, "lon" to lon, "key" to key) to emptyMap()
    }

    private fun hourlyRequest(lat: String, lon: String, key: String): Pair<String, Map<String, String>> = when (this) {
        OpenWeather -> address("https://api.openweathermap.org/data/2.5/forecast", "lat" to lat, "lon" to lon, "units" to "metric", "appid" to key) to emptyMap()
        WeatherApi -> address("https://api.weatherapi.com/v1/forecast.json", "key" to key, "q" to "$lat,$lon", "days" to 3, "aqi" to "no", "alerts" to "no") to emptyMap()
        PirateWeather -> pirate(lat, lon, key, "currently,minutely,alerts")
        Tomorrow -> address("https://api.tomorrow.io/v4/weather/forecast", "location" to "$lat,$lon", "timesteps" to "1h", "units" to "metric") to mapOf("apikey" to key)
        VisualCrossing -> visualCrossing("$lat,$lon", key, "hours,fcst") to emptyMap()
        Weatherbit -> address("https://api.weatherbit.io/v2.0/forecast/hourly", "lat" to lat, "lon" to lon, "hours" to 48, "key" to key) to emptyMap()
        else -> request(lat, lon, key)
    }

    internal fun weather(root: JsonObject, at: Long = now()): Weather? = when (this) {
        OpenMeteo -> root.child("current")?.let { openMeteo(it) }
        MetNorway -> metSteps(root).let { steps -> (steps.lastOrNull { it.first <= at } ?: steps.firstOrNull())?.let { metWeather(it.second) } }
        OpenWeather -> openWeather(root)
        Foreca -> root.child("current")?.let { foreca(it.text("symbol").orEmpty(), it.number("temperature") ?: return null, it.number("windSpeed")?.times(3.6)) }
        WeatherApi -> root.child("current")?.let(::weatherApi)
        PirateWeather -> root.child("currently")?.let { pirateWeather(it, root) }
        Tomorrow -> root.child("data")?.let { tomorrow(it, root.child("location")) }
        VisualCrossing -> root.child("currentConditions")?.let { visualCrossingWeather(it, root) }
        Weatherbit -> root["data"].objects().firstOrNull()?.let(::weatherbit)
    }

    /** Saat saat tahmin, epoch saniyesine göre. */
    internal fun hours(root: JsonObject): Map<Long, Weather> = when (this) {
        // Sonraki günler altı saatte bir verilir, en yüksek ve en düşüğü tutmaz.
        MetNorway -> metSteps(root).filter { it.second.child("next_1_hours") != null }.mapNotNull { (time, data) -> metWeather(data)?.let { time to it } }.toMap()
        OpenWeather -> openWeatherHours(root)
        WeatherApi -> root.child("forecast")?.get("forecastday").objects().flatMap { it["hour"].objects() }.timed("time_epoch", ::weatherApi)
        PirateWeather -> root.child("hourly")?.get("data").objects().timed("time") { pirateWeather(it, root) }
        Tomorrow -> root.child("timelines")?.get("hourly").objects().mapNotNull { hour -> tomorrow(hour, root.child("location"))?.let { (hour.text("time")?.seconds() ?: return@mapNotNull null) to it } }.toMap()
        VisualCrossing -> root["days"].objects().flatMap { it["hours"].objects() }.timed("datetimeEpoch") { visualCrossingWeather(it, root) }
        Weatherbit -> root["data"].objects().timed("ts", ::weatherbit)
        else -> emptyMap()
    }

    internal suspend fun loadHours(latitude: Double, longitude: Double, key: String, fetcher: Fetcher): Map<Long, Weather> {
        val (url, headers) = hourlyRequest(rounded(latitude), rounded(longitude), key)
        return quietly { hours(fetcher.jsonObject(url, headers)) }.orEmpty()
    }

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }

        /** "Open-Meteo, MET Norveç ortalaması" */
        fun names(list: List<WeatherProvider>) = list.joinToString { it.title } + if (list.size > 1) tr(" ortalaması") else ""

        /** Konum yaklaşık iki kilometreye yuvarlanır, tam yer gönderilmez. */
        internal fun snapped(degrees: Double) = (degrees * 50).roundToInt() / 50.0
        internal fun rounded(degrees: Double) = snapped(degrees).toString()

        internal fun mean(values: List<Double?>): Double? = values.filterNotNull().ifEmpty { null }?.average()

        /** Üç ve daha çok kaynakta ortancadan üç dereceden fazla sapan katılmaz. */
        internal fun steadyMean(values: List<Double>): Double? {
            if (values.size < 3) return mean(values)
            val sorted = values.sorted()
            val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
            return mean(values.filter { abs(it - median) <= 3 }) ?: median
        }

        /** Gökyüzünün ortalaması olmaz: en çok kaynağın dediği, eşitlikte sıradaki ilk kaynağınki alınır. */
        internal fun average(list: List<Weather>): Weather? {
            val first = list.firstOrNull() ?: return null
            val known = list.filter { it.code >= 0 }
            val votes = known.groupingBy { it.symbol }.eachCount()
            val sky = known.firstOrNull { votes[it.symbol] == votes.values.max() } ?: first
            return Weather(steadyMean(list.map { it.temperature })!!, sky.code, first.isDay, mean(list.map { it.wind }))
        }

        /** `chosen` boşsa bütün kaynaklara sorar, ortalamalarını alır ve yakındaki istasyonun ölçümüyle düzeltir. */
        suspend fun current(latitude: Double, longitude: Double, chosen: WeatherProvider?, keys: Map<WeatherProvider, String>, fetcher: Fetcher = Http): Report? = coroutineScope {
            val providers = (chosen?.let(::listOf) ?: entries).filter { !it.needsKey || !keys[it].isNullOrBlank() }
            val measured = if (chosen == null) async { withTimeoutOrNull(6_000) { WeatherStation.correction(snapped(latitude), snapped(longitude), fetcher) } } else null
            val reports = providers.map { provider ->
                async {
                    val (url, headers) = provider.request(rounded(latitude), rounded(longitude), keys[provider]?.trim().orEmpty())
                    quietly { provider.weather(fetcher.jsonObject(url, headers)) }?.let { provider to it }
                }
            }.awaitAll().filterNotNull()
            val weather = average(reports.map { it.second.lit(latitude, longitude) }) ?: return@coroutineScope null.also { measured?.cancel() }
            val found = measured?.await()
            Report(reports.map { it.first }, weather.copy(temperature = weather.temperature + (found?.first ?: 0.0)), found?.first ?: 0.0, found?.second)
        }

        private fun List<JsonObject>.timed(key: String, read: (JsonObject) -> Weather?) =
            mapNotNull { hour -> read(hour)?.let { (hour.number(key)?.toLong() ?: return@mapNotNull null) to it } }.toMap()

        internal fun openMeteo(it: JsonObject): Weather? =
            Weather(it.number("temperature_2m") ?: return null, it.number("weather_code")?.toInt() ?: -1, it.number("is_day") != 0.0, it.number("wind_speed_10m"))

        private fun metSteps(root: JsonObject) = root.child("properties")?.get("timeseries").objects()
            .mapNotNull { step -> (step.text("time")?.seconds() ?: return@mapNotNull null) to (step.child("data") ?: return@mapNotNull null) }

        private fun metWeather(data: JsonObject): Weather? {
            val details = data.child("instant")?.child("details") ?: return null
            val symbol = data.child("next_1_hours")?.child("summary")?.text("symbol_code").orEmpty()
            return Weather(details.number("air_temperature") ?: return null, metCode(symbol), !symbol.endsWith("_night"), details.number("wind_speed")?.times(3.6))
        }

        /** MET Norveç'in yağış beklediği saatlerin bitişi, değeri kar olup olmadığıdır. */
        internal fun metWetHours(root: JsonObject): Map<Long, Boolean> = buildMap {
            for ((time, data) in metSteps(root)) {
                // İlk günler saat saat, sonrakiler altı saatlik toplamla gelir.
                val hourly = data.child("next_1_hours")
                val next = hourly ?: data.child("next_6_hours") ?: continue
                if ((next.child("details")?.number("precipitation_amount") ?: 0.0) < if (hourly != null) 0.1 else 0.5) continue
                for (hour in 1..if (hourly != null) 1 else 6) put(time + hour * 3600, "snow" in next.child("summary")?.text("symbol_code").orEmpty())
            }
        }

        private fun openWeather(it: JsonObject): Weather? {
            val sky = it["weather"].objects().firstOrNull()
            return Weather(it.child("main")?.number("temp") ?: return null, sky?.number("id")?.let { id -> openWeatherCode(id.toInt()) } ?: -1,
                sky?.text("icon")?.endsWith("n") != true, it.child("wind")?.number("speed")?.times(3.6))
        }

        /** Üç saatte bir gelir, aradaki saatler iki yanındakinden hesaplanır. */
        private fun openWeatherHours(root: JsonObject): Map<Long, Weather> = buildMap {
            val steps = root["list"].objects().mapNotNull { step -> openWeather(step)?.let { (step.integer("dt") ?: return@mapNotNull null) to it } }
            for ((from, to) in steps.zipWithNext()) for (time in from.first until to.first step 3600) {
                val share = (time - from.first).toDouble() / (to.first - from.first)
                val (a, b) = from.second to to.second
                put(time, (if (share < 0.5) a else b).copy(temperature = a.temperature + (b.temperature - a.temperature) * share,
                    wind = if (a.wind != null && b.wind != null) a.wind + (b.wind - a.wind) * share else a.wind))
            }
            steps.lastOrNull()?.let { put(it.first, it.second) }
        }

        internal fun foreca(symbol: String, temperature: Double, wind: Double?) = Weather(temperature, forecaCode(symbol), !symbol.startsWith("n"), wind)

        private fun weatherApi(it: JsonObject): Weather? =
            Weather(it.number("temp_c") ?: return null, weatherApiCode(it.child("condition")?.number("code")?.toInt() ?: -1), it.number("is_day") == 1.0, it.number("wind_kph"))

        private fun pirate(lat: String, lon: String, key: String, without: String) =
            // Anahtar adreste değil başlıkta gider. "ca": derece Celsius, rüzgâr saatte kilometre.
            address("https://api.pirateweather.net/forecast/key/$lat,$lon", "units" to "ca", "exclude" to without) to mapOf("apikey" to key)

        private fun pirateWeather(it: JsonObject, root: JsonObject): Weather? {
            val icon = it.text("icon").orEmpty()
            val code = when (icon) {
                "clear-day", "clear-night" -> 0
                "partly-cloudy-day", "partly-cloudy-night" -> 2
                "cloudy" -> 3
                "fog" -> 45
                "rain" -> 61
                "sleet" -> 68
                "snow" -> 71
                "thunderstorm" -> 95
                // Rüzgârlı havada gökyüzünü ayrıca söylemez.
                "wind" -> (it.number("cloudCover") ?: 0.0).let { clouds -> if (clouds > 0.7) 3 else if (clouds > 0.3) 2 else 0 }
                else -> -1
            }
            val time = it.number("time") ?: return null
            val isDay = icon.endsWith("-day") || !icon.endsWith("-night") && root.child("daily")?.get("data").objects()
                .any { day -> (day.number("sunriseTime") ?: return@any false) <= time && time < (day.number("sunsetTime") ?: return@any false) }
            return Weather(it.number("temperature") ?: return null, code, isDay, it.number("windSpeed"))
        }

        private fun tomorrow(it: JsonObject, place: JsonObject?): Weather? {
            val values = it.child("values") ?: return null
            // Gündüz olup olmadığını söylemez, güneşin yerinden bulunur.
            val isDay = Sun.isDay(place?.number("lat") ?: 0.0, place?.number("lon") ?: 0.0, it.text("time")?.seconds() ?: now())
            return Weather(values.number("temperature") ?: return null, tomorrowCode(values.number("weatherCode")?.toInt() ?: 0), isDay, values.number("windSpeed")?.times(3.6))
        }

        private fun visualCrossing(place: String, key: String, sections: String) = address(
            "https://weather.visualcrossing.com/VisualCrossingWebServices/rest/services/timeline/$place", "unitGroup" to "metric", "iconSet" to "icons2",
            "include" to sections, "elements" to "datetime,datetimeEpoch,temp,windspeed,cloudcover,icon", "contentType" to "json", "key" to key)

        private fun visualCrossingWeather(it: JsonObject, root: JsonObject): Weather? {
            val icon = it.text("icon").orEmpty()
            val clouds = it.number("cloudcover") ?: 0.0
            val code = when {
                icon.startsWith("clear") -> 0
                icon.startsWith("partly-cloudy") -> 2
                icon == "cloudy" -> 3
                icon == "fog" -> 45
                icon == "rain" -> 61
                icon.startsWith("showers") -> 80
                icon == "sleet" || icon == "rain-snow" || icon == "hail" -> 68
                icon == "snow" -> 71
                icon.startsWith("snow-showers") -> 85
                icon.startsWith("thunder") -> 95
                icon == "wind" -> if (clouds > 70) 3 else if (clouds > 30) 2 else 0
                else -> -1
            }
            val time = it.number("datetimeEpoch")?.toLong() ?: now()
            return Weather(it.number("temp") ?: return null, code, Sun.isDay(root.number("latitude") ?: 0.0, root.number("longitude") ?: 0.0, time), it.number("windspeed"))
        }

        private fun weatherbit(it: JsonObject): Weather? {
            val id = it.child("weather")?.number("code")?.toInt() ?: -1
            // Kodları OpenWeather'ınkilere benzer, birkaçı ayrılır.
            val code = when (id) { 610 -> 68; 751 -> 45; 900 -> 61; else -> openWeatherCode(id) }
            return Weather(it.number("temp") ?: return null, code, it.text("pod") != "n", it.number("wind_spd")?.times(3.6))
        }

        /** "lightrainshowers_day" gibi bir simge adı. */
        private fun metCode(symbol: String): Int {
            val name = symbol.substringBefore('_')
            val isHeavy = name.startsWith("heavy")
            return when {
                "thunder" in name -> 95
                "sleet" in name -> 68
                "snow" in name -> if ("showers" in name) 85 else if (isHeavy) 75 else 71
                "rain" in name -> if ("showers" in name) 80 else if (isHeavy) 65 else 61
                name == "clearsky" -> 0
                name == "fair" -> 1
                name == "partlycloudy" -> 2
                name == "fog" -> 45
                name == "cloudy" -> 3
                else -> -1
            }
        }

        /** "d432": gündüz, bulutluluk (6 sis), yağış (2 sağanak, 4 gök gürültüsü), yağışın türü (0 yağmur, 1 sulu kar, 2 kar). */
        internal fun forecaCode(symbol: String): Int {
            val digits = symbol.drop(1).mapNotNull { it.digitToIntOrNull() }
            if (digits.size != 3) return -1
            val (clouds, rain, kind) = digits
            return when {
                rain in 1..3 && kind == 1 -> 68
                rain == 4 -> 95
                rain == 2 -> if (kind == 2) 85 else 80
                rain == 1 || rain == 3 -> if (kind == 2) 71 else 61
                else -> when (clouds) { 0 -> 0; 1 -> 1; 2, 5 -> 2; 3, 4 -> 3; 6 -> 45; else -> -1 }
            }
        }

        private fun weatherApiCode(id: Int) = when (id) {
            1000 -> 0
            1003 -> 2
            1006, 1009 -> 3
            1030, 1135, 1147 -> 45
            1150, 1153 -> 51
            1072, 1168, 1171 -> 56
            1063, 1180, 1183, 1186, 1189 -> 61
            1192, 1195 -> 65
            1198, 1201 -> 66
            1069, 1204, 1207, 1237, 1249, 1252, 1261, 1264 -> 68
            1066, 1210, 1213, 1216, 1219 -> 71
            1114, 1117, 1222, 1225 -> 75
            1240, 1243, 1246 -> 80
            1255, 1258 -> 85
            1087, 1273, 1276, 1279, 1282 -> 95
            else -> -1
        }

        private fun tomorrowCode(id: Int) = when (id) {
            1000 -> 0
            1100 -> 1
            1101 -> 2
            1001, 1102 -> 3
            2000, 2100 -> 45
            4000 -> 51
            4001, 4200 -> 61
            4201 -> 65
            5000, 5001, 5100 -> 71
            5101 -> 75
            6000 -> 56
            6001, 6200, 6201 -> 66
            7000, 7101, 7102 -> 68
            8000 -> 95
            else -> -1
        }

        private fun openWeatherCode(id: Int) = when (id) {
            in 200..299 -> 95
            in 300..399 -> 51
            in 502..504 -> 65
            511 -> 66
            in 500..519 -> 61
            in 520..599 -> 80
            602 -> 75
            in 611..616 -> 68
            in 620..622 -> 85
            in 600..699 -> 71
            731, 751, 761, 762 -> 7
            771 -> 18
            781 -> 19
            in 700..799 -> 45
            800 -> 0
            801 -> 1
            802 -> 2
            803, 804 -> 3
            else -> -1
        }
    }
}

internal fun String.seconds(): Long? = try { OffsetDateTime.parse(this).toEpochSecond() } catch (_: java.time.format.DateTimeParseException) { try { Instant.parse(this).epochSecond } catch (_: java.time.format.DateTimeParseException) { null } }

/** Havalimanlarındaki gerçek ölçümler. Türkiye'dekileri Meteoroloji Genel Müdürlüğü yapar, NOAA herkese açık yayınlar. */
data class WeatherStation(val name: String, val distance: Int, val latitude: Double, val longitude: Double, val elevation: Double, val temperature: Double, val time: Long) {
    companion object {
        /** Bundan uzaktaki istasyon o yerin havasını anlatmaz. */
        private const val REACH = 80.0
        private const val OLDEST = 90 * 60

        /**
         * Yakındaki istasyonlarda ölçülen sıcaklıkla Open-Meteo'nun aynı yer ve an için söylediğinin farkı.
         * Yalnızca fark taşındığı için istasyonun daha yüksekte ya da denize yakın olması sonucu bozmaz.
         */
        suspend fun correction(latitude: Double, longitude: Double, fetcher: Fetcher = Http): Pair<Double, WeatherStation>? {
            val height = REACH / 111
            val width = height / max(0.2, cos(latitude * PI / 180))
            val box = listOf(latitude - height, longitude - width, latitude + height, longitude + width).joinToString(",") { ((it * 100).roundToInt() / 100.0).toString() }
            val stations = nearest(quietly { fetcher.json(address("https://aviationweather.gov/api/data/metar", "bbox" to box, "format" to "json")) } ?: return null, latitude, longitude, now())
            if (stations.isEmpty()) return null
            val forecast = quietly {
                fetcher.json(address("https://api.open-meteo.com/v1/forecast", "latitude" to stations.joinToString(",") { it.latitude.toString() },
                    "longitude" to stations.joinToString(",") { it.longitude.toString() }, "elevation" to stations.joinToString(",") { it.elevation.toString() },
                    "hourly" to "temperature_2m", "past_hours" to 3, "forecast_hours" to 2, "timeformat" to "unixtime"))
            }
            return correction(stations, forecast ?: return null)
        }

        internal fun nearest(root: JsonElement, latitude: Double, longitude: Double, at: Long): List<WeatherStation> = root.objects().mapNotNull { metar ->
            val lat = metar.number("lat") ?: return@mapNotNull null
            val lon = metar.number("lon") ?: return@mapNotNull null
            val north = (lat - latitude) * 111
            val east = (lon - longitude) * 111 * cos(latitude * PI / 180)
            val distance = sqrt(north * north + east * east)
            val time = metar.number("obsTime")?.toLong() ?: return@mapNotNull null
            if (distance >= REACH || abs(at - time) >= OLDEST) return@mapNotNull null
            val name = metar.text("name").orEmpty().substringBefore(',').split(' ').filter { it !in setOf("Arpt", "Intl", "Airport") }.joinToString(" ") + tr(" Havalimanı")
            WeatherStation(name, distance.whole(), lat, lon, metar.number("elev") ?: return@mapNotNull null, metar.number("temp") ?: return@mapNotNull null, time)
        }.sortedBy { it.distance }.take(3)

        internal fun correction(stations: List<WeatherStation>, forecast: JsonElement): Pair<Double, WeatherStation>? {
            // Tek yer sorulunca liste gelmez.
            val answers = (forecast as? JsonArray)?.filterIsInstance<JsonObject>() ?: listOf(forecast as? JsonObject ?: return null)
            if (answers.size != stations.size) return null
            val errors = stations.zip(answers).mapNotNull { (station, answer) ->
                val hourly = answer.child("hourly") ?: return@mapNotNull null
                // Ölçüm saat başında yapılmaz, iki saatin arası hesaplanır.
                val known = hourly.numbers("time").zip(hourly.numbers("temperature_2m")).mapNotNull { (time, value) -> (time ?: return@mapNotNull null) to (value ?: return@mapNotNull null) }
                val before = known.lastOrNull { it.first <= station.time } ?: return@mapNotNull null
                val after = known.firstOrNull { it.first >= station.time } ?: return@mapNotNull null
                val expected = if (after.first > before.first) before.second + (after.second - before.second) * (station.time - before.first) / (after.first - before.first) else before.second
                val error = station.temperature - expected
                // On dereceden büyük fark tahminin değil ölçümün hatasıdır.
                if (abs(error) > 10) null else Triple(station, error, 1 - station.distance / REACH)
            }
            val total = errors.sumOf { it.third }
            val nearest = errors.firstOrNull() ?: return null
            return if (total <= 0) null else errors.sumOf { it.second * it.third } / total * nearest.third to nearest.first
        }
    }
}
