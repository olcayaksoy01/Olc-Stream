package com.olcayaksoy01.olcstream.core

import com.olcayaksoy01.olcstream.data.LiveOpening
import com.olcayaksoy01.olcstream.data.Look
import com.olcayaksoy01.olcstream.data.PictureColor
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.PosterSize
import com.olcayaksoy01.olcstream.data.StationSongs
import com.olcayaksoy01.olcstream.data.TextSize
import com.olcayaksoy01.olcstream.data.TextStyle
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.util.zip.GZIPOutputStream
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private fun channel(name: String) = MediaItem("a/Live-1", "a", MediaKind.Live, name)

class FeaturesTest {
    @Test fun altyaziOkunur() {
        val text = "1\r\n00:00:01,500 --> 00:00:03,000\r\n<i>Merhaba</i>\r\ndünya\r\n\r\n2\r\n00:00:02,000 --> 00:00:04,000\r\n{\\an8}Üstteki\r\n3\r\n01:00:00,000 --> 01:00:01,000\r\nson"
        val cues = SubtitleFile.read(text.toByteArray())
        assertEquals(listOf("Merhaba\ndünya", "Üstteki", "son"), cues.map { it.text })
        assertNull(SubtitleFile.at(cues, 1_000))
        assertEquals("Merhaba\ndünya\nÜstteki", SubtitleFile.at(cues, 2_500))
        assertEquals("Üstteki", SubtitleFile.at(cues, 3_000))
        assertEquals("son", SubtitleFile.at(cues, 3_600_500))
    }

    @Test fun altyaziKodlamalari() {
        val line = "1\n00:01.000 --> 00:02.000\nşağı İğne"
        for (data in listOf(line.toByteArray(charset("windows-1254")), line.toByteArray(), "\uFEFF$line".toByteArray(Charsets.UTF_16LE), "WEBVTT\n\n$line".toByteArray()))
            assertEquals("şağı İğne", SubtitleFile.read(data).single().text)
        assertTrue(SubtitleFile.read(byteArrayOf()).isEmpty())
        assertTrue(SubtitleFile.parse("--> \nboş").isEmpty())
    }

    private val guide = """<?xml version="1.0"?><!DOCTYPE tv SYSTEM "http://ornek.test/xmltv.dtd"><tv><channel id="trt1"><display-name>TRT 1</display-name></channel>
        <programme channel="trt1" start="20270101200000 +0300" stop="20270101210000 +0300"><title>Haber &amp; Hava</title></programme>
        <programme channel="trt1" start="20270101190000 +0300" stop="20270101200000 +0300"><title>Önceki</title></programme></tv>"""

    @Test fun yayinAkisiDosyasi() {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(guide.toByteArray()) } }.toByteArray()
        for (data in listOf(guide.toByteArray(), packed)) {
            val list = GuideFile.read(data.inputStream(), now = 1_798_819_200).of(channel("TR: TRT 1 FHD"))
            assertEquals(listOf("Önceki", "Haber & Hava"), list.map { it.title })
            // 20:00 +0300 = 17:00 UTC
            assertEquals(1_798_822_800, list[1].start)
        }
        assertThrows(SourceException::class.java) { GuideFile.read("<html><body>yok".byteInputStream()) }
    }

    @Test fun iyiHesapOneGecer() {
        val records = mapOf(
            "a" to AccountRecord().opening(1.0).opening(1.0).failure(), "b" to AccountRecord().opening(4.0).opening(4.0).opening(4.0).height(1080),
            "c" to AccountRecord().opening(1.0).opening(1.0).opening(1.0).height(720), "d" to AccountRecord().opening(0.1))
        assertEquals(listOf("c", "b", "a", "d"), AccountRecord.ranked(listOf("a", "b", "c", "d")) { records.getValue(it) })
        assertEquals("Full HD", records.getValue("b").picture)
        assertEquals(listOf("x", "y"), AccountRecord.ranked(listOf("x", "y")) { AccountRecord() })
    }

    @Test fun bolumBildirimi() {
        val zone = ZoneId.of("Europe/Istanbul")
        val now = 1_798_786_800L
        val series = MediaItem("a/Series-1", "a", MediaKind.Series, "TR | Dizi (2020)")
        val list = AlertPlan.episodes(series, "tt1", listOf(EpisodeDate(1, 2, "x", "2027-01-02"), EpisodeDate(1, 1, "x", "2026-12-01"), EpisodeDate(1, 9, "x", "2027-03-01"), EpisodeDate(1, 3, "x", "bozuk")), now, zone)
        assertEquals(listOf("bolum-tt1-1x2"), list.map { it.id })
        assertEquals("Galatasaray", AlertPlan.followName(" GS "))
        assertNull(AlertPlan.followName("ab"))
    }

    @Test fun iPhoneAyarlari() {
        val options = PlayOptions().restored(mapOf("atlamaSuresi" to 30L, "canliAcilis" to "lastChannel", "jenerikDugmesi" to false, "iyilestirmeRenk" to "cinema", "altyaziBoyutu" to "large", "yenilemeSaati" to 12L, "yayinBicimi" to "hls"))
        assertEquals(30, options.skip)
        assertEquals(LiveOpening.LastChannel, options.opening)
        assertFalse(options.showsSkip)
        assertTrue(options.showsNext && options.hlsFirst)
        assertEquals(PictureColor.Cinema, options.enhance.color)
        assertEquals(TextSize.Large, options.subtitle.size)
        assertEquals(PlayOptions(), PlayOptions().restored(mapOf("atlamaSuresi" to 7L, "canliAcilis" to "yok", "bilinmeyen" to 1)))

        val look = Look().restored(mapOf("yaziStili" to "klasik", "afisBoyutu" to "buyuk", "bolumDuzeni" to "yatay", "simgeTemasi" to "", "simgeRengi" to "altin", "simgeHepKoyu" to true))
        assertEquals(listOf(TextStyle.Serif, PosterSize.Large, true, "altin_koyu"), listOf(look.text, look.posters, look.episodesAcross, look.shownIcon))
        assertEquals("tema_ay", look.restored(mapOf("simgeTemasi" to "ay")).shownIcon)
        assertEquals(listOf("Featured", "Movie:a/12", null), listOf("gorsel", "kategori|movie|a/12", "kategori|yok|x").map(HomeRow::fromPhone))
    }

    @Test fun kendiYedegimiz() {
        val backup = AppBackup(mapOf("hesaplar" to "[çok gizli]"), mapOf("favoriler.json" to "W10="), mapOf("ayarlar" to mapOf("renk" to AppBackup.Value(text = "mor"), "sayi" to AppBackup.Value(long = 5), "acik" to AppBackup.Value(switch = false))))
        val data = backup.seal(AppBackup.key("parola123"))
        assertTrue(AppBackup.isBackup(data))
        assertFalse(PhoneBackup.isBackup(data))
        assertFalse("gizli" in String(data, Charsets.ISO_8859_1))
        assertEquals(backup, AppBackup.open(data, "parola123"))
        assertThrows(SourceException::class.java) { AppBackup.open(data, "parola124") }
        assertThrows(SourceException::class.java) { AppBackup.open("OLCY1".toByteArray() + ByteArray(40), "x") }
    }

    @Test fun radyodaCalanSarki() {
        fun stream(vararg titles: String) = Buffer().also { out ->
            for (title in titles) {
                out.write(ByteArray(100))
                val bytes = if (title.isEmpty()) byteArrayOf() else "StreamTitle='$title';".toByteArray()
                val blocks = (bytes.size + 15) / 16
                out.writeByte(blocks).write(bytes).write(ByteArray(blocks * 16 - bytes.size))
            }
        }
        assertEquals("Barış Manço - Gülpembe", StationSongs.title(stream("Barış Manço - Gülpembe"), 100))
        assertEquals("Ajda's Song", StationSongs.title(stream("", "Ajda's Song"), 100))
        assertNull(StationSongs.title(stream("", "", ""), 100))
    }
}
