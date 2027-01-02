package com.olcayaksoy01.olcstream.core

import com.olcayaksoy01.olcstream.player.Outside
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutsideTest {
    @Test fun `oteki oynaticinin bildirdigi yer`() {
        assertEquals(60_000L to 90_000L, Outside.place(60_000, 90_000, false, 0))
        assertEquals(60_000L to 80_000L, Outside.place(60_000, null, false, 80_000))
        assertEquals(90_000L to 90_000L, Outside.place(null, 90_000, true, 0))
        assertNull(Outside.place(2_000, 90_000, false, 0))
        assertNull(Outside.place(-1, 90_000, false, 0))
        assertNull(Outside.place(60_000, 0, false, 0))
    }
}
