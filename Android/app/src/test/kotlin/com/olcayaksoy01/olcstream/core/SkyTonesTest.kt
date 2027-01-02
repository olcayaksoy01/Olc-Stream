package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyTonesTest {
    @Test fun herHavaninRengiVardir() {
        for (code in 0..99) for (isDay in listOf(true, false)) for (wind in listOf(5.0, 45.0, 70.0)) assertTrue("$code", Weather(10.0, code, isDay, wind).sky(null) in SkyTones.all)
        assertEquals("hava-kapali-gece", Weather(9.0, 3, false, 8.0).sky(null))
    }

    @Test fun gunesUfuktaykenGokDogusRengindedir() {
        // Adana, 2 Ocak 2027: gün 07:51'de doğar, 17:33'te batar (UTC+3).
        val adana = 37.0 to 35.3
        assertEquals("hava-dogum", Weather(5.0, 0, true).sky(adana, 1_798_865_460))
        assertEquals("hava-batim", Weather(12.0, 1, true).sky(adana, 1_798_900_380))
        assertEquals("hava-yagmur-gunduz", Weather(12.0, 61, true).sky(adana, 1_798_900_380))
    }

    @Test fun bulutHavayaGoreSiklasir() {
        assertEquals(0f to 0f, clouds("hava-acik-gece"))
        assertTrue(clouds("hava-kapali-gece").first > clouds("hava-bulutlu-gece").first)
    }
}
