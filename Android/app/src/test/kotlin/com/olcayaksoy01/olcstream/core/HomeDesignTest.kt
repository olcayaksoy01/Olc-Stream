package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDesignTest {
    @Test fun wideBoxesStandAloneAndHalvesPairUp() {
        assertEquals(emptyList<List<Int>>(), BoardLayout.lines(emptyList(), 2))
        // Geniş kutudan önce yalnız kalan yarım kutu genişler.
        assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3), listOf(4), listOf(5)), BoardLayout.lines(listOf(true, true, false, false, true, false), 2))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3)), BoardLayout.lines(listOf(false, true, false, false), 2))
    }

    @Test fun broadScreensFitThree() = assertEquals(listOf(listOf(0, 1, 2), listOf(3)), BoardLayout.lines(List(4) { false }, 3))
}
