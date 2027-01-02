package com.olcayaksoy01.olcstream.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningSkyTest {
    @Test fun bilinmeyenHavaYagissiz() {
        for (month in 1..12) assertEquals(true, Sky.recent(null, 0, month) !in listOf(Sky.Snow, Sky.Rain))
    }

    @Test fun eskiYagisBulutluOlur() {
        val hour = 3_600_000L
        assertEquals(Sky.Snow, Sky.recent(73, hour, 1))
        assertEquals(Sky.Cloudy, Sky.recent(73, 4 * hour, 1))
        assertEquals(Sky.Cloudy, Sky.recent(61, 4 * hour, 7))
        assertEquals(Sky.Clear, Sky.recent(0, 40 * hour, 1))
    }
}
