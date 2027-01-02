package com.olcayaksoy01.olcstream.core

import java.io.InputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServersTest {
    /** Adreste geçen ilk parçaya göre yanıt verir. */
    private class Fake(private vararg val answers: Pair<String, String>) : Fetcher {
        override suspend fun <T> fetch(url: String, read: (InputStream) -> T): T =
            read((answers.firstOrNull { it.first in url }?.second ?: throw SourceException("yok: $url")).byteInputStream())
    }

    @Test fun jellyfin() = runBlocking {
        val server = Jellyfin(Account("a", "Ev", "http://ev", "u", "anahtar", kind = "media", extra = "d"), Fake(
            "/Views" to """{"Items":[{"Id":"k","Name":"Filmler","CollectionType":"movies"},{"Id":"s","Name":"Müzik","CollectionType":"music"}]}""",
            "Ids=" to """{"Items":[{"Id":"7","Overview":"Konu","RunTimeTicks":54000000000,"MediaSources":[{"Id":"m","Container":"mov,mp4"}]}]}""",
            "/Items?" to """{"TotalRecordCount":1,"Items":[{"Id":"7","Name":"Deneme","Genres":["Dram"],"DateCreated":"2026-01-02T03:04:05.1234567Z"}]}""",
            "/MediaSegments" to """{"Items":[{"Type":"Intro","StartTicks":10000000,"EndTicks":600000000}]}"""))
        val catalog = server.catalog(MediaKind.Movie)
        assertEquals(listOf("Filmler"), catalog.categories.map { it.name })
        val film = catalog.items.single()
        assertEquals("Dram", film.genre)
        assertTrue(film.addedAt > 0)
        assertEquals("90 dk", server.details(film).duration)
        val streams = server.streams(film, null)
        assertTrue(streams[0].startsWith("http://ev/Videos/7/stream.mov?"))
        assertTrue("master.m3u8" in streams[1])
        assertEquals(SkipSpan("Jeneriği atla", 1_000, 60_000), server.skips(film, null).single())
    }

    @Test fun stalkerHidesAddresses() = runBlocking {
        val account = Stalker.account("a", "Ev", "http://kutu.com/c/", "00-1a-79-12-34-56")
        assertEquals("00:1A:79:12:34:56", account.username)
        val server = Stalker(account, Fake(
            "handshake" to """{"js":{"token":"t"}}""", "get_genres" to """{"js":[{"id":"*","title":"All"},{"id":"3","title":"Ulusal"}]}""",
            "get_all_channels" to """{"js":{"data":[{"id":"5","name":"Bir","tv_genre_id":"3","cmd":"ffmpeg http://gizli/kullanici/parola/5"},{"id":"6","name":"İki","tv_genre_id":"3","cmd":"ffrt http://localhost/ch/6_"}]}}""",
            "create_link" to """{"js":{"cmd":"ffmpeg http://yayin/5?play=1"}}"""))
        val catalog = server.catalog(MediaKind.Live)
        assertEquals(listOf("Ulusal"), catalog.categories.map { it.name })
        assertFalse("gizli" in catalog.items[0].direct!!)
        assertEquals("ffrt http://localhost/ch/6_", catalog.items[1].direct)
        assertEquals(listOf("http://yayin/5?play=1"), server.streams(catalog.items[0], null))
    }

    @Test fun addon() = runBlocking {
        val server = Addon(Account("a", "Ek", "https://ek/manifest.json", kind = "addon"), Fake(
            "manifest.json" to """{"id":"x","name":"Ek","resources":["catalog",{"name":"stream"}],"catalogs":[{"type":"movie","id":"yeni","name":"Yeni"},{"type":"movie","id":"ara","extra":[{"name":"search","isRequired":true}]}]}""",
            "/catalog/" to """{"metas":[{"id":"tt1","name":"Film","genres":["Dram"]}]}""",
            "/stream/movie/tt1" to """{"streams":[{"infoHash":"x"},{"url":"https://v/1.mp4"}]}"""))
        val catalog = server.catalog(MediaKind.Movie)
        assertEquals(listOf("Yeni"), catalog.categories.map { it.name })
        assertEquals(listOf("https://v/1.mp4"), server.streams(catalog.items.single(), null))
    }

    @Test fun plex() = runBlocking {
        val server = Plex(Account("a", "Plex", "", "makine", "izin", kind = "plex", extra = "c"), Fake(
            "resources" to """[{"provides":"server","clientIdentifier":"makine","accessToken":"t","connections":[{"uri":"https://p:32400","relay":false}]}]""",
            "/identity" to """{"MediaContainer":{"machineIdentifier":"makine"}}""",
            "/sections/1/all" to """{"MediaContainer":{"totalSize":1,"Metadata":[{"ratingKey":"9","title":"Film","thumb":"/t/9"}]}}""",
            "/library/sections" to """{"MediaContainer":{"Directory":[{"key":"1","type":"movie","title":"Filmler"}]}}""",
            "/library/metadata/9" to """{"MediaContainer":{"Metadata":[{"ratingKey":"9","Media":[{"Part":[{"key":"/parts/9/f.mkv"}]}]}]}}"""))
        val film = server.catalog(MediaKind.Movie).items.single()
        assertEquals("https://p:32400/t/9", film.artwork)
        assertTrue(server.streams(film, null)[0].startsWith("https://p:32400/parts/9/f.mkv?"))
    }
}
