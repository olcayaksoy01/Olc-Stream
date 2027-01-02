package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.data.PlayerChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val sources = listOf(Source("a", "Ev", listOf("a.ts", "a.m3u8")), Source("b", "Yazlık", listOf("b.ts", "b.m3u8")))

    private fun steps(choice: PlayerChoice, failure: Failure, needsVlc: Set<String> = emptySet()): List<String> {
        val plan = Plan(sources, choice) { it in needsVlc }
        return buildList { do add(plan.current!!.let { it.url + if (it.tool == Tool.Exo) "" else " " + it.tool.name.lowercase() }) while (plan.advance(failure)) }
    }

    @Test fun acilmayanBicimVlcyeGecer() = assertEquals(listOf("a.ts", "a.ts vlc", "b.ts", "b.ts vlc"), steps(PlayerChoice.Automatic, Failure.Format))

    @Test fun geriCevrilenYayindaHerAdresDenenir() =
        assertEquals(listOf("a.ts", "a.m3u8", "a.ts vlc", "b.ts", "b.m3u8", "b.ts vlc"), steps(PlayerChoice.Automatic, Failure.Refused))

    @Test fun ulasilmayanSunucudaOtekiHesabaGecilir() = assertEquals(listOf("a.ts", "b.ts", "b.ts vlc"), steps(PlayerChoice.Automatic, Failure.Unreachable))

    @Test fun secimeUyulur() {
        assertEquals(listOf("a.ts", "b.ts"), steps(PlayerChoice.Exo, Failure.Format))
        assertEquals("a.ts vlc", steps(PlayerChoice.Vlc, Failure.Refused).first())
        assertEquals("a.ts vlc", steps(PlayerChoice.Automatic, Failure.Refused, setOf("a")).first())
    }

    @Test fun secilenOynaticininYedegiVardir() {
        assertEquals(listOf("a.ts mpv", "a.ts", "a.ts vlc", "b.ts mpv", "b.ts", "b.ts vlc"), steps(PlayerChoice.Mpv, Failure.Format))
        assertEquals("a.ts system", steps(PlayerChoice.System, Failure.Format).first())
    }

    @Test fun buyukGoruntuBaskaOynaticiyaVerilmez() {
        assertEquals(listOf("a.ts", "b.ts"), steps(PlayerChoice.Automatic, Failure.TooBig))
        val plan = Plan(sources, PlayerChoice.Vlc, isTooBig = { it == "a" })
        assertEquals("b.ts", plan.current!!.url)
        assertEquals(1, plan.source)
    }

    @Test fun hlsListesiVlcyeVerilmez() {
        val plan = Plan(listOf(Source("a", "Ev", listOf("a.m3u8"))), PlayerChoice.Automatic, guardsHls = true)
        assertTrue(plan.advance(Failure.Format))
        assertEquals(Attempt("a.m3u8", Tool.Mpv), plan.current)
    }

    @Test fun hesapYoksaDenenecekYoktur() {
        val plan = Plan(emptyList(), PlayerChoice.Automatic)
        assertEquals(null, plan.current)
        assertFalse(plan.advance(Failure.Refused))
        assertTrue(plan.source == 0)
    }
}
