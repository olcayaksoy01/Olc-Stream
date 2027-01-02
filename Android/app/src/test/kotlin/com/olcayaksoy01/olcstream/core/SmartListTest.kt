package com.olcayaksoy01.olcstream.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartListTest {
    private fun film(id: Int, name: String, rating: Double? = null, genre: String? = null, added: Long = 0) =
        MediaItem("h/Movie-$id", "h", MediaKind.Movie, name, category = "1", remoteId = id, genre = genre, addedAt = added, rating = rating)
    private val now = 1_800_000_000L
    private val catalog = Catalog.merge(MediaKind.Movie, listOf("h" to RawCatalog(listOf(Category("1", "Filmler")), listOf(
        film(1, "Uzak Yol (2020)", 7.5, "Korku", now - 86_400), film(2, "Çınar (1999)", 8.2, "Komedi", now - 40 * 86_400), film(3, "Deniz 4K (2024)", null, "Korku", now - 2 * 86_400), film(4, "Ayna (2021)", 5.1, "Korku, Komedi", now)))))
    private fun names(list: SmartList) = list.items(catalog, now).map { it.remoteId }
    private val list = SmartList("a", "Liste", MediaKind.Movie)

    @Test fun puanVeEklenmeZamaniBirlikteSaklanir() {
        val item = catalog.item("h/Movie-2")!!
        assertEquals(8.2, item.rating!!, 0.001)
        assertEquals(now - 40 * 86_400, item.addedAt)
        assertEquals(null, catalog.item("h/Movie-3")!!.rating)
    }

    @Test fun kurallar() {
        assertEquals(listOf(4, 1, 3, 2), names(list))
        assertEquals(listOf(2, 1), names(list.copy(rating = 7.0, order = SmartList.Order.Rating)))
        assertEquals(listOf(4, 1, 3), names(list.copy(genres = listOf(Genre.Horror))))
        assertEquals(listOf(3, 4, 1), names(list.copy(firstYear = 2020, order = SmartList.Order.Year)))
        assertEquals(listOf(3), names(list.copy(onlyUltraHD = true)))
        assertEquals(listOf(4, 1), names(list.copy(days = 1)))
        assertEquals(listOf(2), names(list.copy(word = "cinar")))
        assertEquals(listOf(4, 2, 3, 1), names(list.copy(order = SmartList.Order.Name)))
    }

    @Test fun iPhoneListesi() {
        val found = fromPhoneLists("""[{"id":"X","name":"İyi","kind":"movie","minimumRating":7.5,"genres":["Korku"],"onlyUltraHD":true,"addedWithinDays":30,"word":"","order":"Puan"}]""")
        assertEquals(listOf(SmartList("X", "İyi", MediaKind.Movie, 7.5, listOf(Genre.Horror), onlyUltraHD = true, days = 30, order = SmartList.Order.Rating)), found)
    }

    @Test fun silinenKelimeler() {
        assertEquals("Uzak Yol", "Uzak Yol (DUBLAJ)".removingWords(listOf("dublaj")))
        assertEquals("Film HDR", "Film HDR - HD".removingWords(listOf("hd")))
        assertEquals("Çocuk", "TÜRKÇE Çocuk".removingWords(listOf("turkce")))
        assertEquals("Dublaj", "Dublaj".removingWords(listOf("dublaj")))
    }
}
