package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarMatchTest {
    private fun match(title: String, calendar: String = "Ev") = SportsMatch.isMatch(title, calendar, emptyList())

    @Test fun matches() {
        assertTrue(match("Türkiye vs İtalya"))
        assertTrue(match("Halı saha maçı"))
        assertTrue(match("Ankara - İzmir", "Süper Lig fikstürü"))
    }

    @Test fun meetings() {
        assertFalse(match("Toplantı - Ankara"))
        assertFalse(match("Makarna al"))
    }
}
