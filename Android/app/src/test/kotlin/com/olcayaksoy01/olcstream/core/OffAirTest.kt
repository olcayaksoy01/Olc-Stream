package com.olcayaksoy01.olcstream.core

import org.junit.Test
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class OffAirTest {
    @Test fun tellsStillPicturesFromMovingOnes() {
        val card = IntArray(576) { 40 }
        assertTrue(OffAir.isSame(card, card.clone().also { it[3] = 43 }))
        assertFalse(OffAir.isSame(card, card.clone().also { for (index in 0..39) it[index] = 90 }))
        assertFalse(OffAir.isSame(card, IntArray(576) { 42 }))
        assertFalse(OffAir.isSame(intArrayOf(), intArrayOf()))
    }

    @Test fun tekRenkDuyuruDegildir() {
        assertTrue(OffAir.isFlat(IntArray(576) { 16 }))
        assertFalse(OffAir.isFlat(IntArray(576) { if (it < 40) 20 else 230 }))
    }

    @Test fun averagesBlocks() {
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        val pixels = IntArray(8 * 4) { if (it % 8 < 4) white else black }
        assertArrayEquals(intArrayOf(255, 0), OffAir.gray(pixels, 8, 4))
    }
}
