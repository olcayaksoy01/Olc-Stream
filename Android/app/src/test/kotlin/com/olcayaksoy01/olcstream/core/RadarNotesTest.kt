package com.olcayaksoy01.olcstream.core

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarNotesTest {
    private fun texts(codes: List<Int>, gust: Double = 10.0, now: Int? = null, isDry: Boolean? = true): List<String> {
        val hours = codes.mapIndexed { index, code -> WeatherDetails.Hour(1000L + index * 3600, Weather(5.0, code, true), 0, if (index == 1) gust else 10.0, null, null, null) }
        val details = WeatherDetails(wind = 11.6, direction = 225.0, hours = hours, days = emptyList(), zone = ZoneId.of("Europe/Istanbul"))
        return RadarNote.list(now?.let { Weather(5.0, it, true) }, details, isDry, 1200) { "05:00" }.map { it.text }
    }

    @Test fun calmDay() = assertEquals(
        listOf("Şu an yakınında yağış yok", "Rüzgâr saatte 12 km, yönü güneybatı", "24 saat içinde fırtına, dolu, kar ve sis beklenmiyor"), texts(listOf(0, 1)))

    @Test fun rainAndWarnings() {
        assertEquals(listOf("Yakınında yağış var", "Yağmurlu, 05:00"), texts(listOf(0, 61), isDry = false).take(2))
        assertTrue(texts(listOf(71, 73), now = 71).first().startsWith("Şu an "))
        assertTrue("Sis, şu an" in texts(listOf(45, 3)))
        assertTrue("Dolu, 05:00" in texts(listOf(0, 96)))
        val storm = texts(listOf(0, 3), gust = 90.0)
        assertTrue("Fırtına, 05:00 · Hamle saatte 90 km" in storm)
        assertEquals("24 saat içinde dolu, kar ve sis beklenmiyor", storm.last())
        assertTrue(RadarNote.list(null, null, null, 0) { "" }.isEmpty())
    }
}
