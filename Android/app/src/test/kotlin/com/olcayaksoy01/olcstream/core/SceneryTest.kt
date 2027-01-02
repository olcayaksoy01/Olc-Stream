package com.olcayaksoy01.olcstream.core

import java.io.InputStream
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class SceneryTest {
    private fun read(text: String) = lenientJson.parseToJsonElement(text) as JsonObject

    @Test fun commonsPhotoCarriesItsCredit() {
        val photos = ScenerySource.photos(read("""{"query":{"pages":{
            "1":{"title":"File:Lake_at_dawn.jpg","imageinfo":[{"thumburl":"https://u/1920px-Lake.jpg","width":6000,"height":4000,"extmetadata":{"Artist":{"value":"<a href=\"x\">Ada &amp; Can</a>"},"LicenseShortName":{"value":"CC BY-SA 4.0"}}}]},
            "2":{"title":"File:Dik.jpg","imageinfo":[{"thumburl":"https://u/d.jpg","width":3000,"height":4000}]},
            "3":{"title":"File:Silinmiş.jpg"}}}}"""))
        assertEquals(listOf(Scene("https://u/1920px-Lake.jpg", "Lake at dawn", "Ada & Can · CC BY-SA 4.0 · Wikimedia Commons", 6000, 4000)), photos)
    }

    @Test fun spaceSkipsHugeOriginals() {
        val scenes = ScenerySource.space(read("""{"collection":{"items":[{"data":[{"title":"Nebula"}],"links":[
            {"href":"http://n/orig.jpg","render":"image","width":9000,"height":5000},{"href":"http://n/large.jpg","render":"image","width":1920,"height":1080},{"href":"http://n/small.jpg","render":"image","width":640,"height":360}]}]}}"""))
        assertEquals("https://n/large.jpg", scenes.single().address)
    }

    @Test fun keyedSourcesAreReadAndNeedTheirKey() = runBlocking {
        val asked = mutableListOf<Pair<String, Map<String, String>>>()
        val fetcher = object : Fetcher {
            override suspend fun <T> fetch(url: String, read: (InputStream) -> T): T = error(url)
            override suspend fun <T> send(url: String, headers: Map<String, String>, body: String?, method: String?, read: (InputStream) -> T): T {
                asked += url to headers
                return read((when {
                    "unsplash" in url -> """[{"width":5000,"height":3000,"description":null,"urls":{"raw":"https://i/a?ixid=1"},"user":{"name":"Ece"}}]"""
                    "pexels" in url -> """{"photos":[{"width":5000,"height":3000,"alt":"Göl","photographer":"Can","src":{"original":"https://p/a.jpg"}}]}"""
                    else -> """{"hits":[{"imageWidth":5000,"imageHeight":3000,"user":"Su","largeImageURL":"https://x/a.jpg"}]}"""
                }).byteInputStream())
            }
        }
        val keyed = ScenerySource.entries.filter { it.keyPage != null }
        assertEquals(emptyList<Scene>(), keyed.flatMap { it.scenes(fetcher, 1) })
        assertEquals(0, asked.size)
        assertEquals(listOf("https://i/a?ixid=1&w=1920&q=80&fm=jpg&fit=max", "https://p/a.jpg?auto=compress&cs=tinysrgb&w=1920", "https://x/a.jpg"), keyed.flatMap { it.scenes(fetcher, 1, "K") }.map { it.address })
        assertEquals(listOf("Client-ID K", "K", null), asked.map { it.second["Authorization"] })
    }

    /** Yalnızca elle çalıştırılır: CANLI=1. */
    @Test fun liveSources() = runBlocking {
        assumeTrue(System.getenv("CANLI") == "1")
        for (source in ScenerySource.entries) println("KAYNAK $source " + quietly { source.scenes(Http, 20000) }.let { "${it?.size} ${it?.firstOrNull()}" })
    }
}
