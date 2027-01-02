package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarTilesTest {
    @Test fun nearestFourTiles() {
        // Adana z7'de 76,56 x 49,7 noktasındadır.
        assertEquals(listOf(76 to 49, 77 to 49, 76 to 50, 77 to 50), RadarFrame.around(36.99, 35.33))
        assertTrue(RadarFrame.around(0.0, 180.0).all { it.first in 0..127 })
    }
}
