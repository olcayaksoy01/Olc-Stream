package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject

/** Rüzgâr, nem, saatlik ve on günlük tahmin. Kaynak seçilmediyse kaynakların ortalaması. Saatler epoch saniyesidir. */
data class WeatherDetails(
    val feelsLike: Double? = null, val humidity: Int? = null, val wind: Double? = null, val gust: Double? = null,
    /** Rüzgârın estiği yön, derece. */
    val direction: Double? = null, val pressure: Int? = null, val visibility: Double? = null, val uv: Double? = null, val clouds: Int? = null,
    val dewPoint: Double? = null,
    /** Avrupa hava kalitesi ölçüsü, her zaman Open-Meteo'dan. */
    val airQuality: Int? = null,
    val hours: List<Hour>, val days: List<Day>, val zone: ZoneId, val providers: List<WeatherProvider> = listOf(WeatherProvider.OpenMeteo),
    /** Önümüzdeki bir saatte eşit aralıklarla yağış, saatte milimetre. */
    val rainRates: List<Double> = emptyList(),
) {
    /** `chance` yağış olasılığı (yüzde), `rain` o saat düşecek yağış (milimetre). */
    data class Hour(val start: Long, val weather: Weather, val chance: Int?, val gust: Double?, val feelsLike: Double?, val uv: Double?, val rain: Double?, val airQuality: Int? = null)
    data class Day(
        val start: Long, val code: Int, val high: Double, val low: Double, val feelsHigh: Double?, val feelsLow: Double?, val chance: Int?, val rain: Double?,
        val gust: Double?, val uv: Double?, val sunrise: Long?, val sunset: Long?,
    ) { val weather get() = Weather(high, code, true) }

    enum class Kind(val title: String, val symbol: String, val advice: String) {
        Storm(tr("Fırtına"), "🌪️", tr("Mümkünse dışarı çıkma, balkondaki eşyaları içeri al.")),
        Hail(tr("Dolu"), "⛈️", tr("Aracını kapalı yere al, dışarıda kalma.")),
        Thunder(tr("Gök gürültülü fırtına"), "⛈️", tr("Açık alanda ve ağaç altında durma.")),
        Downpour(tr("Şiddetli yağmur"), "🌧️", tr("Su baskını olabilir, alt geçitlerden ve dere kenarından uzak dur.")),
        Snow(tr("Yoğun kar"), "❄️", tr("Yollar kapanabilir, zincirsiz yola çıkma.")),
        Ice(tr("Buzlu yağmur"), "🌨️", tr("Yollar çok kaygan olabilir.")),
        Wind(tr("Kuvvetli rüzgâr"), "💨", tr("Ağaç altında ve tabela yakınında durma.")),
        Heat(tr("Aşırı sıcak"), "🥵", tr("Öğle saatlerinde güneşte kalma, bol su iç.")),
        Frost(tr("Don"), "🥶", tr("Yollarda buzlanma olabilir.")),
        Fog(tr("Sis"), "🌫️", tr("Araç kullanıyorsan yavaş git.")),
    }

    data class Warning(val kind: Kind, val start: Long, val value: Int?) {
        val measure get() = value?.let {
            when (kind) {
                Kind.Storm, Kind.Wind -> tr("Hamle saatte {1} km", it)
                Kind.Downpour -> tr("Saatte {1} mm", it)
                Kind.Heat -> tr("En yüksek {1}°", it)
                Kind.Frost -> tr("En düşük {1}°", it)
                else -> null
            }
        }
    }

    val isRainNear get() = rainRates.any { it >= 0.1 }

    /** Önümüzdeki bir günde dikkat isteyenler, tehlikelisi başta. */
    val warnings: List<Warning> get() {
        fun first(kind: Kind, value: ((Hour) -> Double?)? = null, highest: Boolean = true, matches: (Hour) -> Boolean): Warning? {
            val found = hours.filter(matches).ifEmpty { return null }
            val values = value?.let { found.mapNotNull(it) }.orEmpty()
            return Warning(kind, found[0].start, (if (highest) values.maxOrNull() else values.minOrNull())?.whole())
        }
        // Fırtına: ortalama 8 Beaufort ya da saatte 80 kilometreyi aşan hamle.
        val storm = first(Kind.Storm, { it.gust }) { (it.weather.wind ?: 0.0) >= 62 || (it.gust ?: 0.0) >= 80 }
        return listOfNotNull(
            storm,
            first(Kind.Hail) { it.weather.code == 96 || it.weather.code == 99 },
            first(Kind.Thunder) { it.weather.code == 95 },
            // Saatte 7,5 milimetreyi aşan yağmur şiddetli sayılır.
            first(Kind.Downpour, { it.rain }) { val code = it.weather.code; code == 65 || code == 82 || code !in 71..77 && code != 85 && code != 86 && (it.rain ?: 0.0) >= 7.5 },
            first(Kind.Snow) { it.weather.code == 75 || it.weather.code == 86 },
            first(Kind.Ice) { it.weather.code in setOf(56, 57, 66, 67) },
            if (storm == null) first(Kind.Wind, { it.gust }) { (it.weather.wind ?: 0.0) >= 39 || (it.gust ?: 0.0) >= 60 } else null,
            first(Kind.Heat, { it.weather.temperature }) { it.weather.temperature >= 38 },
            first(Kind.Frost, { it.weather.temperature }, highest = false) { it.weather.temperature <= 0 },
            first(Kind.Fog) { it.weather.code == 45 || it.weather.code == 48 },
        )
    }

    val feelsReason: String? get() {
        val difference = (feelsLike ?: return null) - (hours.firstOrNull()?.weather?.temperature ?: return null)
        return when {
            difference <= -2 -> if ((wind ?: 0.0) >= 10) tr("Rüzgâr daha serin hissettiriyor") else tr("Olduğundan serin hissettiriyor")
            difference >= 2 -> if ((humidity ?: 0) >= 60) tr("Nem daha sıcak hissettiriyor") else tr("Olduğundan sıcak hissettiriyor")
            else -> tr("Gerçek sıcaklığa yakın")
        }
    }

    /**
     * İstasyonun ölçtüğü fark ilk saatlere de eklenir, saatler ilerledikçe söner.
     * `current` verilirse içinde bulunulan saatte saat başının tahmini yerine şimdiki hava yazar.
     */
    fun corrected(by: Double, current: Weather? = null, at: Long = now()): WeatherDetails {
        val list = hours.mapIndexed { index, hour ->
            val change = by * exp(-max(0L, hour.start - at) / (4 * 3600.0))
            val isNow = index == 0 && current != null && at - hour.start in 0..3599
            hour.copy(weather = if (isNow) current else hour.weather.copy(temperature = hour.weather.temperature + change), feelsLike = hour.feelsLike?.plus(change))
        }
        // Şu anki derece günün en yükseği ile en düşüğünün dışında kalmasın.
        val first = list.firstOrNull()?.weather?.temperature
        return copy(feelsLike = feelsLike?.plus(by), hours = list,
            days = days.mapIndexed { index, day -> if (index == 0 && first != null) day.copy(high = max(day.high, first), low = min(day.low, first)) else day })
    }

    /** Simge, gün doğumu gibi ortalaması olmayanlar bu tahminden kalır. */
    internal fun averaged(other: WeatherDetails?, sources: Map<WeatherProvider, Map<Long, Weather>>): WeatherDetails {
        fun mean(vararg values: Double?) = WeatherProvider.mean(values.toList())
        fun mean(vararg values: Int?) = WeatherProvider.mean(values.map { it?.toDouble() })?.whole()
        val otherHours = other?.hours.orEmpty().associateBy { it.start }
        val used = HashSet<WeatherProvider>()
        val newHours = hours.map { hour ->
            val match = otherHours[hour.start]
            val found = sources.mapNotNull { (provider, list) -> list[hour.start]?.also { used += provider } }
            hour.copy(
                weather = WeatherProvider.average(listOfNotNull(hour.weather, match?.weather) + found) ?: hour.weather, chance = mean(hour.chance, match?.chance),
                gust = mean(hour.gust, match?.gust), feelsLike = mean(hour.feelsLike, match?.feelsLike), uv = mean(hour.uv, match?.uv), rain = mean(hour.rain, match?.rain))
        }
        fun day(time: Long): LocalDate = Instant.ofEpochSecond(time).atZone(zone).toLocalDate()
        // Yarısı geçmiş bir günün en yükseği eksik çıkar, yalnızca bütün saatleri olan gün sayılır.
        val fullDays = sources.values.map { list -> list.entries.groupBy({ day(it.key) }, { it.value.temperature }).filterValues { it.size >= 23 } }
        val newDays = days.map { old ->
            val match = other?.days?.firstOrNull { day(it.start) == day(old.start) }
            val found = fullDays.mapNotNull { it[day(old.start)] }
            old.copy(
                high = WeatherProvider.mean(listOf(old.high, match?.high) + found.map { it.max() })!!, low = WeatherProvider.mean(listOf(old.low, match?.low) + found.map { it.min() })!!,
                feelsHigh = mean(old.feelsHigh, match?.feelsHigh), feelsLow = mean(old.feelsLow, match?.feelsLow), chance = mean(old.chance, match?.chance),
                rain = mean(old.rain, match?.rain), gust = mean(old.gust, match?.gust), uv = mean(old.uv, match?.uv))
        }
        return copy(
            feelsLike = mean(feelsLike, other?.feelsLike), humidity = mean(humidity, other?.humidity), gust = mean(gust, other?.gust), pressure = mean(pressure, other?.pressure),
            visibility = mean(visibility, other?.visibility), uv = mean(uv, other?.uv), clouds = mean(clouds, other?.clouds), dewPoint = mean(dewPoint, other?.dewPoint),
            wind = WeatherProvider.mean(listOf(wind, other?.wind) + sources.values.map { list -> hours.firstOrNull()?.let { list[it.start]?.wind } }),
            hours = newHours, days = newDays, rainRates = rainRates.ifEmpty { other?.rainRates.orEmpty() },
            providers = providers + other?.providers.orEmpty() + WeatherProvider.entries.filter { it in used })
    }

    companion object {
        /**
         * `chosen` boşsa kaynakların ortalaması. MET Norveç ve OpenWeather on günlük tahmini saat saat vermez,
         * seçilirlerse Open-Meteo'nunki gösterilir. Foreca yanıt vermezse de öyle.
         */
        suspend fun load(latitude: Double, longitude: Double, chosen: WeatherProvider?, keys: Map<WeatherProvider, String>, fetcher: Fetcher = Http): WeatherDetails = coroutineScope {
            val forecaKey = keys[WeatherProvider.Foreca]?.trim().orEmpty()
            val foreca = async { if (forecaKey.isEmpty() || chosen != null && chosen != WeatherProvider.Foreca) null else quietly { foreca(latitude, longitude, forecaKey, fetcher) } }
            val sources = if (chosen != null) emptyList() else WeatherProvider.entries
                .filter { it != WeatherProvider.OpenMeteo && it != WeatherProvider.Foreca && (!it.needsKey || !keys[it].isNullOrBlank()) }
                .map { provider -> async { provider to provider.loadHours(latitude, longitude, keys[provider]?.trim().orEmpty(), fetcher) } }
            val base = try { Result.success(openMeteo(latitude, longitude, fetcher)) } catch (error: SourceException) { Result.failure(error) }
            val hours = sources.awaitAll().toMap().filterValues { it.isNotEmpty() }
            val known = base.getOrNull()
            val answer = foreca.await() ?: return@coroutineScope base.getOrThrow().averaged(null, hours)
            val air = known?.hours.orEmpty().associate { it.start to it.airQuality }
            val own = answer.copy(zone = known?.zone ?: answer.zone, airQuality = known?.airQuality, hours = answer.hours.map { it.copy(airQuality = air[it.start]) })
            if (chosen == WeatherProvider.Foreca) own else own.averaged(known, hours)
        }

        private suspend fun openMeteo(latitude: Double, longitude: Double, fetcher: Fetcher): WeatherDetails = coroutineScope {
            val place = arrayOf("latitude" to WeatherProvider.rounded(latitude), "longitude" to WeatherProvider.rounded(longitude), "forecast_hours" to 25, "timeformat" to "unixtime")
            val air = async {
                quietly { fetcher.jsonObject(address("https://air-quality-api.open-meteo.com/v1/air-quality", *place, "current" to "european_aqi", "hourly" to "european_aqi")) }
            }
            val details = read(fetcher.jsonObject(address("https://api.open-meteo.com/v1/forecast", *place,
                "current" to "apparent_temperature,relative_humidity_2m,wind_speed_10m,wind_gusts_10m,wind_direction_10m,surface_pressure,visibility,uv_index,cloud_cover,dew_point_2m",
                "hourly" to "temperature_2m,precipitation_probability,precipitation,weather_code,is_day,wind_speed_10m,wind_gusts_10m,apparent_temperature,uv_index",
                "daily" to "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,wind_gusts_10m_max,uv_index_max,apparent_temperature_max,apparent_temperature_min,sunrise,sunset",
                "minutely_15" to "precipitation", "forecast_minutely_15" to 5, "forecast_days" to 10, "timezone" to "auto")))
            val quality = air.await() ?: return@coroutineScope details
            val known = quality.child("hourly")?.let { it.numbers("time").zip(it.numbers("european_aqi")).toMap() }.orEmpty()
            details.copy(airQuality = quality.child("current")?.number("european_aqi")?.toInt(), hours = details.hours.map { it.copy(airQuality = known[it.start.toDouble()]?.toInt()) })
        }

        internal fun read(root: JsonObject): WeatherDetails {
            val current = root.child("current") ?: JsonObject(emptyMap())
            val hourly = root.child("hourly") ?: JsonObject(emptyMap())
            val daily = root.child("daily") ?: JsonObject(emptyMap())
            fun columns(source: JsonObject): (String, Int) -> Double? {
                val lists = source.keys.associateWith { source.numbers(it) }
                return { key, index -> lists[key]?.getOrNull(index) }
            }
            val hour = columns(hourly)
            val day = columns(daily)
            return WeatherDetails(
                feelsLike = current.number("apparent_temperature"), humidity = current.number("relative_humidity_2m")?.whole(), wind = current.number("wind_speed_10m"),
                gust = current.number("wind_gusts_10m"), direction = current.number("wind_direction_10m"), pressure = current.number("surface_pressure")?.whole(),
                visibility = current.number("visibility")?.div(1000), uv = current.number("uv_index"), clouds = current.number("cloud_cover")?.whole(), dewPoint = current.number("dew_point_2m"),
                hours = hourly.numbers("time").indices.mapNotNull { index ->
                    val temperature = hour("temperature_2m", index) ?: return@mapNotNull null
                    val weather = Weather(temperature, hour("weather_code", index)?.toInt() ?: return@mapNotNull null, hour("is_day", index) != 0.0, hour("wind_speed_10m", index))
                    // Saatin yağışı ve olasılığı bir önceki saat içindir.
                    Hour(hour("time", index)!!.toLong(), weather, hour("precipitation_probability", index + 1)?.toInt(), hour("wind_gusts_10m", index),
                        hour("apparent_temperature", index), hour("uv_index", index), hour("precipitation", index + 1))
                },
                days = daily.numbers("time").indices.mapNotNull { index ->
                    Day(day("time", index)?.toLong() ?: return@mapNotNull null, day("weather_code", index)?.toInt() ?: -1, day("temperature_2m_max", index) ?: return@mapNotNull null,
                        day("temperature_2m_min", index) ?: return@mapNotNull null, day("apparent_temperature_max", index), day("apparent_temperature_min", index),
                        day("precipitation_probability_max", index)?.toInt(), day("precipitation_sum", index), day("wind_gusts_10m_max", index), day("uv_index_max", index),
                        day("sunrise", index)?.toLong(), day("sunset", index)?.toLong())
                },
                zone = root.text("timezone").zone(),
                // Her değer kendinden önceki çeyreğin toplamıdır, ilki geçmiştir.
                rainRates = root.child("minutely_15")?.numbers("precipitation").orEmpty().drop(1).flatMap { quarter -> List(5) { (quarter ?: 0.0) * 4 } })
        }

        private suspend fun foreca(latitude: Double, longitude: Double, key: String, fetcher: Fetcher): WeatherDetails? = coroutineScope {
            val units = arrayOf("dataset" to "full", "rounding" to 0, "tempunit" to "C", "windunit" to "KMH")
            suspend fun ask(path: String, vararg items: Pair<String, Any>) = fetcher.jsonObject(
                address("https://weatherapi.foreca.net/api/v1/forecast/$path/${WeatherProvider.rounded(longitude)},${WeatherProvider.rounded(latitude)}", *items),
                mapOf("Authorization" to "Bearer $key"))["forecast"].objects()
            val hours = async { quietly { ask("hourly", *units, "periods" to 26) } }
            val days = async { quietly { ask("daily", *units, "periods" to 10) } }
            val minutes = async { quietly { ask("minutely", "periods" to 60) } }
            readForeca(hours.await() ?: return@coroutineScope null, days.await() ?: return@coroutineScope null, minutes.await().orEmpty(), now())
        }

        internal fun readForeca(hours: List<JsonObject>, days: List<JsonObject>, minutes: List<JsonObject>, at: Long): WeatherDetails? {
            val steps = hours.mapNotNull { step -> (step.text("time")?.seconds() ?: return@mapNotNull null) to step }.filter { it.first > at - 3600 }
            val first = steps.firstOrNull()?.second ?: return null
            val zone = ZoneId.systemDefault()
            return WeatherDetails(
                first.number("feelsLikeTemp"), first.number("relHumidity")?.whole(), first.number("windSpeed"), first.number("windGust"), first.number("windDir"),
                first.number("pressure")?.whole(), first.number("visibility")?.div(1000), first.number("uvIndex"), first.number("cloudiness")?.whole(), first.number("dewPoint"),
                hours = steps.take(25).mapIndexedNotNull { index, (time, step) ->
                    // Yağış, yazan saatte biten bir saat içindir.
                    val next = steps.getOrNull(index + 1)?.second
                    Hour(time, WeatherProvider.foreca(step.text("symbol").orEmpty(), step.number("temperature") ?: return@mapIndexedNotNull null, step.number("windSpeed")),
                        next?.number("precipProb")?.whole(), step.number("windGust"), step.number("feelsLikeTemp"), step.number("uvIndex"), next?.number("precipAccum"))
                },
                days = days.mapNotNull { day ->
                    val start = try { LocalDate.parse(day.text("date").orEmpty()).atStartOfDay(zone).toEpochSecond() } catch (_: java.time.format.DateTimeParseException) { return@mapNotNull null }
                    Day(start, WeatherProvider.forecaCode(day.text("symbol").orEmpty()), day.number("maxTemp") ?: return@mapNotNull null, day.number("minTemp") ?: return@mapNotNull null,
                        day.number("maxFeelsLikeTemp"), day.number("minFeelsLikeTemp"), day.number("precipProb")?.whole(), day.number("precipAccum"), day.number("maxWindGust"),
                        day.number("uvIndex"), day.number("sunriseEpoch")?.toLong(), day.number("sunsetEpoch")?.toLong())
                }.ifEmpty { return null },
                zone = zone, providers = listOf(WeatherProvider.Foreca), rainRates = minutes.mapNotNull { it.number("precipRate") })
        }

        fun compassPoint(direction: Double) = listOf("K", "KKD", "KD", "DKD", "D", "DGD", "GD", "GGD", "G", "GGB", "GB", "BGB", "B", "BKB", "KB", "KKB")[Math.floorMod((direction / 22.5).whole(), 16)]
        fun uvLevel(uv: Double) = when (uv.whole()) { in Int.MIN_VALUE..2 -> tr("Düşük"); in 3..5 -> tr("Orta"); in 6..7 -> tr("Yüksek"); in 8..10 -> tr("Çok yüksek"); else -> tr("Aşırı") }
        fun airLevel(value: Int) = when {
            value <= 20 -> tr("Çok iyi")
            value <= 40 -> tr("İyi")
            value <= 60 -> tr("Orta")
            value <= 80 -> tr("Kötü")
            value <= 100 -> tr("Çok kötü")
            else -> tr("Tehlikeli")
        }
    }
}

internal fun String?.zone(): ZoneId = try { this?.let(ZoneId::of) } catch (_: java.time.DateTimeException) { null } ?: ZoneId.systemDefault()

/** Yaklaşan yağış, Open-Meteo'nun saatlik tahmininden. İstenirse MET Norveç'in gördüğü yağış da eklenir. */
class RainForecast(val spells: List<Spell>, private val known: List<Spell>, val hours: List<Hour>) {
    data class Spell(val start: Long, val end: Long, val isSnow: Boolean, val chance: Int)
    data class Hour(val start: Long, val chance: Int)

    /** Önümüzdeki altı saatin en yüksek yağış olasılığı. */
    val chance get() = hours.take(6).maxOfOrNull { it.chance }

    /** O an süren ya da ondan sonraki ilk yağış. */
    fun spell(at: Long) = known.firstOrNull { it.end > at }

    companion object {
        /** "3 sa." veya "2 gün 4 sa." Bir saatten azı beşer dakika söylenir, tahmin saatliktir. */
        fun wait(from: Long, to: Long): String {
            val minutes = max(0L, to - from) / 60.0
            if (minutes < 58) return tr("{1} dk", max(5, ceil(minutes / 5).toInt() * 5))
            val hours = (minutes / 60).whole()
            return if (hours < 24) tr("{1} sa.", hours) else if (hours % 24 == 0) tr("{1} gün", hours / 24) else tr("{1} gün {2} sa.", hours / 24, hours % 24)
        }

        /** Konum onda bir dereceye (yaklaşık on kilometre) yuvarlanır. */
        suspend fun load(latitude: Double, longitude: Double, length: Int = 25, fetcher: Fetcher = Http): RainForecast = coroutineScope {
            val other = async {
                quietly {
                    WeatherProvider.metWetHours(fetcher.jsonObject(address("https://api.met.no/weatherapi/locationforecast/2.0/compact",
                        "lat" to WeatherProvider.rounded(latitude), "lon" to WeatherProvider.rounded(longitude))))
                }
            }
            val root = fetcher.jsonObject(address("https://api.open-meteo.com/v1/forecast", "latitude" to (latitude * 10).whole() / 10.0, "longitude" to (longitude * 10).whole() / 10.0,
                "hourly" to "precipitation,precipitation_probability,weather_code", "forecast_hours" to length, "timeformat" to "unixtime"))
            read(root, other.await().orEmpty(), now())
        }

        internal fun read(root: JsonObject, other: Map<Long, Boolean>, at: Long): RainForecast {
            val hourly = root.child("hourly") ?: throw SourceException(tr("Yağış tahmini okunamadı."))
            val times = hourly.numbers("time").map { it?.toLong() ?: 0 }
            val (rain, chances, codes) = listOf("precipitation", "precipitation_probability", "weather_code").map { hourly.numbers(it) }
            /** Bildirim yalnızca belirgin yağış içindir, kalan süre çisentiyi ve düşük olasılığı da sayar. */
            fun spells(least: Double, chanceLeast: Int, others: Map<Long, Boolean> = emptyMap()): List<Spell> {
                val spells = ArrayList<Spell>()
                // Saatlerin yağışı bir önceki saatin toplamıdır, bu yüzden yağış o saatten bir saat önce başlar.
                var dry = 2
                times.forEachIndexed { index, time ->
                    val chance = chances.getOrNull(index)?.toInt() ?: 0
                    val seen = others[time]
                    if (((rain.getOrNull(index) ?: 0.0) < least || chance < chanceLeast) && seen == null) { dry++; return@forEachIndexed }
                    val isSnow = codes.getOrNull(index)?.toInt() in setOf(71, 73, 75, 77, 85, 86) || seen == true
                    // Bir saatlik ara aynı yağış sayılır.
                    if (dry >= 2 || spells.isEmpty()) spells += Spell(time - 3600, time, isSnow, chance)
                    else spells += spells.removeAt(spells.lastIndex).let { it.copy(end = time, chance = max(it.chance, chance)) }
                    dry = 0
                }
                return spells
            }
            return RainForecast(
                // Şu an yağıyorsa haber vermenin anlamı yoktur.
                spells(0.2, 50).filter { it.start > at }, spells(0.1, 20, other),
                times.mapIndexedNotNull { index, time -> if (time <= at) null else Hour(time - 3600, chances.getOrNull(index)?.toInt() ?: return@mapIndexedNotNull null) })
        }
    }
}

/** Son iki saatin yağış radarı, RainViewer'dan. Kişisel kullanım için ücretsizdir, haritada kaynağı yazılır. */
data class RadarFrame(val time: Long, private val base: String) {
    // 2 renk düzeni, 1_1 yumuşatma ve karın ayrı rengi.
    fun tile(z: Int, x: Int, y: Int) = "$base/256/$z/$x/$y/2/1_1.png"

    companion object {
        /** Radar bundan yakını vermez. */
        const val DEEPEST = 7

        /** Bir yere en yakın dört kare, en yakın büyütmede. */
        fun around(latitude: Double, longitude: Double): List<Pair<Int, Int>> {
            val count = 1 shl DEEPEST
            val angle = latitude * Math.PI / 180
            val left = Math.floor((longitude + 180) / 360 * count - 0.5).toInt()
            val top = Math.floor((1 - kotlin.math.asinh(Math.tan(angle)) / Math.PI) / 2 * count - 0.5).toInt()
            return listOf(0, 1).flatMap { y -> listOf(0, 1).map { x -> (left + x).mod(count) to top + y } }.filter { it.second in 0 until count }
        }

        suspend fun load(fetcher: Fetcher = Http): List<RadarFrame> = read(fetcher.jsonObject("https://api.rainviewer.com/public/weather-maps.json"))
        internal fun read(root: JsonObject): List<RadarFrame> {
            val host = root.text("host")?.takeIf { it.startsWith("https://") } ?: throw SourceException(tr("Radar okunamadı."))
            return root.child("radar")?.get("past").objects().mapNotNull { RadarFrame(it.integer("time") ?: return@mapNotNull null, host + (it.text("path") ?: return@mapNotNull null)) }.sortedBy { it.time }
        }
    }
}
