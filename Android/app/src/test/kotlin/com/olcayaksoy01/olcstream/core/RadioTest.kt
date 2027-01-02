package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTest {
    private fun station(name: String, tags: String) = RadioStation(name, name, "https://a.b/$name", country = "TR", tags = tags)

    @Test fun genresComeFromWholeWords() {
        assertEquals(setOf(RadioGenre.TurkishPop, RadioGenre.Pop), RadioGenre.of("Radyo A", "türkçe pop"))
        assertTrue(RadioGenre.Rock in RadioGenre.of("Metal FM", ""))
        assertFalse(RadioGenre.Pop in RadioGenre.of("Popüler FM", ""))
        assertTrue(RadioGenre.Nineties in RadioGenre.of("90'lar Radyo", ""))
        assertEquals(RadioGenre.entries.size, RadioGenre.general.size + RadioGenre.ofCountries.size)
    }

    @Test fun mixedStationsLeaveTurkishGenres() {
        val pure = (1..5).map { station("Radyo $it", "arabesk") }
        assertEquals(pure, RadioGenre.Arabesk.unmixed(pure + station("Karma", "arabesk, pop, türkü")))
        val few = pure.take(2) + station("Karma", "arabesk, pop")
        assertEquals(few, RadioGenre.Arabesk.unmixed(few))
    }

    @Test fun accountStationKeepsNoAddress() {
        val station = RadioStation.of(MediaItem("x:1", "x", MediaKind.Live, "Radyo", direct = "http://parola"))
        assertEquals("x:1", station.accountItem)
        assertEquals("", station.url)
        assertNull(station("a", "").accountItem)
        assertEquals("Almanya", RadioCountry.name("DE"))
    }
}
