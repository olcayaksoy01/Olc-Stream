package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsTest {
    private fun channel(name: String) = MediaItem(name, "a", MediaKind.Live, name)
    private val channels = listOf("TR: ATV HD", "TR: beIN Sports Haber", "TR: beIN Sports 1 HD", "TR: beIN Sports 2 HD", "HT Spor", "TR: S Sport 2", "A Spor").map(::channel)

    @Test fun yabanciKanallarTurkiyedekilerdenSonra() {
        val names = listOf("UK: Sky Sports Main Event HD", "TR: Diema Sport 2 4K", "TR: GO3 Extra Sport 8", "beIN SPORTS 3", "Sky Cinema")
        val found = Broadcaster.likelyChannels(names.map { MediaItem(it, "h", MediaKind.Live, it, category = "1") })
        assertEquals(listOf("beIN SPORTS 3", "UK: Sky Sports Main Event HD", "TR: Diema Sport 2 4K", "TR: GO3 Extra Sport 8"), found.getValue("4328").map { it.name })
    }

    @Test fun findsFirstChannelOfEachBroadcaster() {
        val first = Broadcaster.firstChannels(channels).mapValues { it.value.name }
        assertEquals("TR: beIN Sports 1 HD", first["beIN Sports"])
        assertEquals("TR: ATV HD", first["ATV"])
        assertEquals("HT Spor", first["HT Spor"])
        assertFalse("TRT 1" in first)
    }

    @Test fun listsLikelyChannelsByLeague() {
        val likely = Broadcaster.likelyChannels(channels).mapValues { entry -> entry.value.map { it.name } }
        assertEquals(listOf("TR: ATV HD", "A Spor"), likely["4490"])
        assertEquals(listOf("TR: S Sport 2", "HT Spor"), likely["4337"])
        assertEquals(listOf("TR: beIN Sports 1 HD", "TR: beIN Sports 2 HD"), likely["4370"])
        assertTrue(Broadcaster.byLeague.getValue("4339").single().hasManyChannels)
        assertFalse(Broadcaster.byLeague.getValue("4490").any { it.hasManyChannels })
    }

    @Test fun matchesListedChannelByExactNumber() {
        val bein = ListedChannel("BeIn Sports 1 Turkey", "Turkey")
        assertTrue(bein.matches(channel("TR: beIN Sports 1 HD")))
        assertFalse(bein.matches(channel("TR: beIN Sports 10 HD")))
        assertFalse(bein.matches(channel("FR: beIN Sports 1")))
        val sky = ListedChannel("Sky Sports Main Event HD", "United Kingdom")
        assertTrue(sky.matches(channel("UK: Sky Sports Main Event FHD")))
        assertFalse(sky.matches(channel("DE: Sky Sports Main Event")))
    }
}
