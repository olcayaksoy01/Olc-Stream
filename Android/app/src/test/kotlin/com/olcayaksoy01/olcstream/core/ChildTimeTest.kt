package com.olcayaksoy01.olcstream.core

import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.Stability
import com.olcayaksoy01.olcstream.data.SubtitleStyle
import com.olcayaksoy01.olcstream.data.TextPlace
import com.olcayaksoy01.olcstream.data.TextSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChildTimeTest {
    @Test fun limitEndsAndStartsAgainNextDay() {
        var time = ChildTime()
        repeat(90) { time = time.plus(10, "1") }
        assertTrue(time.isOver(15, "1"))
        assertFalse(time.isOver(30, "1"))
        assertFalse(time.isOver(0, "1"))
        assertFalse(time.isOver(15, "2"))
        assertEquals(ChildTime("2", 10), time.plus(10, "2"))
        assertEquals(listOf("Kapalı", "45 dakika", "2 saat", "1 saat 15 dakika"), listOf(0, 45, 120, 75).map(ChildTime::name))
    }

    @Test fun oldSubtitleChoicesBecomeSteps() {
        assertEquals(0 to 0, SubtitleStyle().let { it.sizes to it.heights })
        assertEquals(4 to 9, SubtitleStyle(size = TextSize.Large, place = TextPlace.High).let { it.sizes to it.heights })
        assertEquals(-5 to 20, PlayOptions().restored(mapOf("altyaziBoyutAdimi" to -5L, "altyaziKonumAdimi" to 20L)).subtitle.let { it.sizes to it.heights })
        assertEquals(0.5f, SubtitleStyle(sizeStep = -5).factor, 0.001f)
    }

    @Test fun startBufferAndStabilityFollowEachOther() {
        assertEquals(Stability.High to 10, PlayOptions().withStart(10).let { it.stability to it.waitSeconds })
        assertEquals(Stability.Normal to 3, PlayOptions().withStart(3).let { it.stability to it.waitSeconds })
        assertEquals(30, PlayOptions().with(Stability.Highest).startBuffer)
        assertEquals(0, PlayOptions().withStart(5).with(Stability.Normal).waitSeconds)
    }
}
