package com.olcayaksoy01.olcstream.core

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(text: String) = lenientJson.parseToJsonElement(text)
private fun map(text: String) = json(text) as JsonObject

class DiscoverTest {
    private fun asset(name: String) = File("src/main/assets/$name.json").readText()

    @Test fun ucretsizListelerOkunur() {
        val free = FreeContent(asset("ucretsiz-filmler"), asset("ucretsiz-canli"), asset("resmi-kanallar"))
        assertTrue(free.films.size > 50 && free.genres.size > 3)
        assertTrue((free.films.map { it.id } + free.broadcasts.flatMap { it.videos }.map { it.id }).all { FilmFeed.videoId.matches(it) })
        assertEquals(free.featured(5).map { it.id }.distinct(), free.featured(5).map { it.id })
        assertTrue(free.provinces.any { it.name == "İstanbul" && it.count > 1 })
        assertTrue(free.abroad.isNotEmpty() && free.broadcasts.none { it.title.startsWith("Kameralar") })
        assertTrue((FreeContent.turkey + FreeContent.world + FreeContent.onlyOnSite + FreeContent.services).all { it.address.startsWith("http") })
    }

    @Test fun filmBasliklari() {
        assertEquals("Siccin 9", FilmFeed.name("Siccin 9 I Full Film 4K I Türk Korku Filmi"))
        assertEquals("Hababam Sınıfı", FilmFeed.name("Hababam Sınıfı | Tek Parça Film"))
        assertTrue(FilmFeed.isFullFilm("Ayla | Full HD Tek Parça"))
        assertTrue(!FilmFeed.isFullFilm("Ayla Film Fragman") && !FilmFeed.isFullFilm("Yeni şarkı"))
    }

    @Test fun kameralar() {
        val caltrans = json("""{"data":[{"cctv":{"inService":"true","location":{"locationName":"I-110 : (196) Avenue 26 Off Ramp","nearbyPlace":"Los Angeles"},
            "imageData":{"streamingVideoURL":"https://a/b.m3u8","static":{"currentImageURL":"https://a/b.jpg"}}}},{"cctv":{"inService":"false","location":{},"imageData":{"streamingVideoURL":"https://a/c.m3u8"}}}]}""")
        assertEquals(listOf(TrafficCamera("https://a/b.m3u8", "I-110: Avenue 26 Off Ramp", "Los Angeles", "https://a/b.m3u8", "https://a/b.jpg")), CameraRegion.LosAngeles.read(caltrans))
        val london = json("""[{"id":"1","commonName":"A1","additionalProperties":[{"key":"available","value":"true"},{"key":"videoUrl","value":"https://v.mp4"}]}]""")
        assertEquals("https://v.mp4", CameraRegion.London.read(london).single().stream)
    }
}

class WeatherTest {
    @Test fun ortalama() {
        assertEquals(20.0, WeatherProvider.steadyMean(listOf(20.0, 20.0, 20.0, 30.0))!!, 0.001)
        val sky = WeatherProvider.average(listOf(Weather(10.0, 3, true), Weather(12.0, 61, true), Weather(14.0, 61, true)))!!
        assertEquals("Yağmurlu" to "12°", sky.summary to sky.temperatureText)
        assertEquals("Tipi", Weather(-2.0, 73, true, 45.0).summary)
        assertEquals("Açık", Weather(10.0, 0, false).summary)
    }

    @Test fun kaynaklar() {
        val met = map("""{"properties":{"timeseries":[{"time":"2027-01-01T03:00:00Z","data":{"instant":{"details":{"air_temperature":5.5,"wind_speed":10}},
            "next_1_hours":{"summary":{"symbol_code":"lightrainshowers_night"},"details":{"precipitation_amount":0.4}}}}]}}""")
        assertEquals(Weather(5.5, 80, false, 36.0), WeatherProvider.MetNorway.weather(met, 1798772400))
        assertEquals(mapOf(1798776000L to false), WeatherProvider.metWetHours(met))
        val open = map("""{"list":[{"dt":0,"main":{"temp":0},"wind":{"speed":1},"weather":[{"id":800,"icon":"01d"}]},{"dt":10800,"main":{"temp":3},"wind":{"speed":1},"weather":[{"id":500,"icon":"10d"}]}]}""")
        val hours = WeatherProvider.OpenWeather.hours(open)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), hours.values.map { it.temperature })
        assertEquals(listOf(0, 0, 61, 61), hours.values.map { it.code })
        assertEquals(listOf(68, 95, 85, 45, -1), listOf("d411", "d240", "n422", "d600", "?").map(WeatherProvider::forecaCode))
    }

    private val details = WeatherDetails.read(map("""{"timezone":"Europe/Istanbul","current":{"apparent_temperature":1,"relative_humidity_2m":70,"wind_speed_10m":20},
        "hourly":{"time":[0,3600,7200],"temperature_2m":[5,-1,3],"precipitation_probability":[1,20,30],"precipitation":[0,1,9],"weather_code":[0,61,95],"is_day":[1,1,0],"wind_speed_10m":[1,2,3],"wind_gusts_10m":[5,85,7],"apparent_temperature":[1,2,3],"uv_index":[0,1,2]},
        "daily":{"time":[0],"weather_code":[61],"temperature_2m_max":[4],"temperature_2m_min":[0]},"minutely_15":{"precipitation":[9,0,0.5]}}"""))

    @Test fun ayrintilar() {
        assertEquals(listOf(20, 30, null), details.hours.map { it.chance })
        assertEquals(listOf(WeatherDetails.Kind.Storm, WeatherDetails.Kind.Thunder, WeatherDetails.Kind.Downpour, WeatherDetails.Kind.Frost), details.warnings.map { it.kind })
        assertEquals("Hamle saatte 85 km", details.warnings[0].measure)
        assertEquals("Rüzgâr daha serin hissettiriyor", details.feelsReason)
        assertEquals(List(5) { 0.0 } + List(5) { 2.0 }, details.rainRates)
        val fixed = details.corrected(2.0, Weather(8.0, 3, true), 600)
        assertEquals(8.0, fixed.hours[0].weather.temperature, 0.0)
        assertEquals(8.0, fixed.days[0].high, 0.0)
        assertTrue(fixed.hours[2].weather.temperature in 4.0..5.0)
    }

    @Test fun yagmur() {
        val rain = RainForecast.read(map("""{"hourly":{"time":[3600,7200,10800,14400,18000],"precipitation":[0,1,0,1,0],"precipitation_probability":[0,60,10,80,0],"weather_code":[0,61,0,61,0]}}"""), emptyMap(), 0)
        assertEquals(listOf(RainForecast.Spell(3600, 14400, false, 80)), rain.spells)
        assertEquals(80, rain.chance)
        assertEquals(listOf("5 dk", "25 dk", "3 sa.", "1 gün", "2 gün 4 sa."), listOf(60L, 1300, 10800, 86400, 187200).map { RainForecast.wait(0, it) })
    }

    @Test fun ayVeGunes() {
        // 3 Ocak 2026 10:03 UTC dolunay, 18 Ocak 2026 19:52 UTC yeni ay.
        assertEquals(MoonPhase.Full, MoonPhase.at(1767434580))
        assertTrue(abs(MoonSky.next(0.0, 1767434580) - 1768765920) < 3600)
        val zone = ZoneId.of("Europe/Istanbul")
        val sun = MoonSky.sunCrossings(LocalDate.of(2027, 1, 1), zone, 41.01, 28.98)
        // İstanbul'da 1 Ocak: 08:28 ve 17:46.
        assertTrue(abs(sun.rise!! - LocalDate.of(2027, 1, 1).atTime(8, 28).atZone(zone).toEpochSecond()) < 240)
        assertTrue(abs(sun.set!! - LocalDate.of(2027, 1, 1).atTime(17, 46).atZone(zone).toEpochSecond()) < 240)
    }

    @Test fun istasyon() {
        val metar = json("""[{"name":"Tarsus/Çukurova Intl, ME, TR","obsTime":1800,"temp":12,"lat":36.9,"lon":35.1,"elev":10},{"name":"Uzak","obsTime":1800,"temp":1,"lat":39,"lon":35,"elev":1}]""")
        val stations = WeatherStation.nearest(metar, 36.9, 35.1, 2000)
        assertEquals("Tarsus/Çukurova Havalimanı", stations.single().name)
        assertEquals(2.0, WeatherStation.correction(stations, json("""{"hourly":{"time":[0,3600],"temperature_2m":[9,11]}}"""))!!.first, 0.01)
        assertNull(WeatherStation.correction(stations, json("""{"hourly":{"time":[0,3600],"temperature_2m":[30,31]}}""")))
    }

    @Test fun denizVeKasirga() {
        val tide = Tide(listOf(0.0, 1.0, 0.0, -1.0, 0.0).mapIndexed { index, height -> Tide.Point(index * 3600L, height) }, 1.0)
        assertEquals(listOf(true, false), tide.turns.map { it.isHigh })
        assertEquals("Zita", Storm.shortName("Tropical Cyclone ZITA-26"))
    }
}
