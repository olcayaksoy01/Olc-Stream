package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardPaceTest {
    @Test fun `seçenekler ve adları iPhone'daki gibi`() {
        assertEquals(listOf("Kapalı", "Otomatik (rastgele)", "Otomatik (şarkı bitince)", "5 saniye"), CardSection.Radio.choices.take(4).map(CardSection.Radio::title))
        assertEquals(listOf("Kapalı", "Otomatik", "5 saniye"), CardSection.Camera.choices.take(3).map(CardSection.Camera::title))
        assertEquals("8 saat", CardSection.Home.title(CardSection.Home.choices.last()))
        assertEquals(mapOf("home" to -3, "radio" to 30), CardPace.read("home=-3;radio=30;camera=-3;yok=5;movie=7"))
    }

    @Test fun `süre seçime göre`() {
        assertNull(CardPace.wait(CardPace.OFF, false)); assertNull(CardPace.wait(CardPace.UNTIL_END, false))
        assertTrue(CardPace.wait(CardPace.UNTIL_END, true) in CardPace.seconds)
        assertEquals(20, CardPace.wait(20, false))
    }

    @Test fun `şarkı adı değişince biter, ilk on saniye sayılmaz`() {
        val watch = SongWatch(120)
        assertFalse(watch.isOver("a", 3)); assertFalse(watch.isOver("b", 8)); assertFalse(watch.isOver("b", 60)); assertTrue(watch.isOver("c", 61))
        assertFalse(SongWatch(120).isOver(null, 119)); assertTrue(SongWatch(120).isOver(null, 120))
    }
}
