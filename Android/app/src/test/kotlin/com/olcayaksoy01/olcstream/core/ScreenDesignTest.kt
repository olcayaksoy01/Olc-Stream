package com.olcayaksoy01.olcstream.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class ScreenDesignTest {
    @Test fun programmesFillTheLine() {
        val list = listOf(Programme("A", 50, 120), Programme("B", 150, 200), Programme("C", 190, 500))
        val blocks = TimeBlock.of(list, 100, 300)
        assertEquals(listOf<Pair<String?, Long>>("A" to 20, null to 30, "B" to 50, "C" to 100), blocks.map { it.programme?.title to it.seconds })
        assertEquals(200L, blocks.sumOf { it.seconds })
        assertEquals(listOf(200L), TimeBlock.of(emptyList(), 100, 300).map { it.seconds })
    }

    @Test fun daysGoFromNewToOld() {
        fun film(id: String, at: Long) = MediaItem(id = id, account = "h", kind = MediaKind.Movie, name = id, addedAt = at)
        val days = AddedDay.of(listOf(film("a", 86_400), film("b", 0), film("c", 86_400 * 3 + 5), film("d", 86_400 + 60)), ZoneId.of("UTC"))
        assertEquals(listOf(LocalDate.of(1970, 1, 4), LocalDate.of(1970, 1, 2), null), days.map { it.date })
        assertEquals(listOf("d", "a"), days[1].items.map { it.id })
        assertTrue(AddedDay.of(emptyList()).isEmpty())
    }
}
