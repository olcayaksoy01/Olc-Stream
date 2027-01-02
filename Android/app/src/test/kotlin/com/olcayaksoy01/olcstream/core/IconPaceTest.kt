package com.olcayaksoy01.olcstream.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconPaceTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2027, 1, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test fun `saatler gecen sureye, gunler takvime bakar`() {
        assertFalse(IconPace.isDue(1, at(1, 10), at(1, 10, 59), zone))
        assertTrue(IconPace.isDue(1, at(1, 10), at(1, 11), zone))
        assertFalse(IconPace.isDue(12, at(1, 20), at(2, 7), zone))
        assertTrue(IconPace.isDue(24, at(1, 23, 50), at(2, 0, 5), zone))
        assertFalse(IconPace.isDue(48, at(1, 1), at(2, 23), zone))
        assertTrue(IconPace.isDue(48, at(1, 23), at(3, 1), zone))
        assertTrue(IconPace.isDue(6, 0, at(1, 1), zone))
    }

    @Test fun `sirayla sona gelince bastan baslar`() {
        val icons = listOf("a", "b", "c")
        assertEquals("b", IconPace.next(IconPace.Mode.InOrder, icons, "a"))
        assertEquals("a", IconPace.next(IconPace.Mode.InOrder, icons, "c"))
        assertEquals("a", IconPace.next(IconPace.Mode.InOrder, icons, "baska"))
        assertNull(IconPace.next(IconPace.Mode.InOrder, listOf("a"), "a"))
        assertNull(IconPace.next(IconPace.Mode.InOrder, emptyList(), "a"))
        assertTrue(IconPace.next(IconPace.Mode.Random, icons, "a") in listOf("b", "c"))
        assertNull(IconPace.next(IconPace.Mode.Random, listOf("a"), "a"))
    }
}
