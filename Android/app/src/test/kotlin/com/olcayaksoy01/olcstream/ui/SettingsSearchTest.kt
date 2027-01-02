package com.olcayaksoy01.olcstream.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test fun finds() {
        assertEquals(listOf("Saat ve hava durumu"), foundSettings("bağlantı bilgisi", false).map { it.first.title })
        assertEquals("Hesaplar", foundSettings("epg yenile", false).single().first.title)
        assertTrue(foundSettings("ekran koruyucu", false).isEmpty())
        assertEquals("Televizyon ve ekran koruyucu", foundSettings("EKRAN koruyucu", true).single().first.title)
        assertTrue(foundSettings("  ", true).isEmpty())
    }
}
