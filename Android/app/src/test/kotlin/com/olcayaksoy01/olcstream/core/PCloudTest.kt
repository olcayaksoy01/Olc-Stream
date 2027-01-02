package com.olcayaksoy01.olcstream.core

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PCloudTest {
    private val session = PCloudSession("gizli", "eapi.pcloud.com")
    private fun kind(work: () -> Unit) = try { work(); null } catch (error: PCloudException) { error.kind }

    @Test fun `geri donen adresten oturum alinir`() {
        assertEquals(session, PCloudClient.session("olcstream://pcloud#access_token=gizli&token_type=bearer&userid=1&locationid=2&hostname=eapi.pcloud.com&state=a-1", "a-1"))
        assertEquals("eapi.pcloud.com", PCloudClient.session("olcstream://pcloud#access_token=x&locationid=2&state=a", "a").host)
        assertEquals(PCloudException.Kind.Unexpected, kind { PCloudClient.session("olcstream://pcloud#access_token=x&state=b", "a") })
        assertEquals(PCloudException.Kind.Unexpected, kind { PCloudClient.session("olcstream://pcloud#access_token=x&hostname=kotu.example&state=a", "a") })
        assertEquals(PCloudException.Kind.Denied, kind { PCloudClient.session("olcstream://pcloud#error=access_denied&state=a", "a") })
    }

    @Test fun `anahtar adreste degil govdede gider ve dosya klasore konur`() = runBlocking {
        val sent = ArrayList<Pair<String, String>>()
        val client = PCloudClient { url, body: RequestBody? ->
            sent += url to Buffer().also { body?.writeTo(it) }.readUtf8()
            (when (url.substringAfterLast('/')) {
                "createfolderifnotexists" -> """{"result":0,"metadata":{"name":"Olc Stream","isfolder":true,"folderid":77}}"""
                "listfolder" -> """{"result":0,"metadata":{"isfolder":true,"folderid":77,"contents":[
                    {"name":"Olc Stream 2027-01-01.olcyedek","isfolder":false,"fileid":1,"modified":"Fri, 01 Jan 2027 10:00:00 +0000"},
                    {"name":"resim.jpg","isfolder":false,"fileid":2},{"name":"alt","isfolder":true,"folderid":5},
                    {"name":"Olc Stream Android 2027-01-02.olcyedek","isfolder":false,"fileid":12345678901,"modified":"Sat, 02 Jan 2027 10:00:00 +0000"}]}}"""
                "uploadfile" -> """{"result":0,"fileids":[9]}"""
                else -> """{"result":2094,"error":"x"}"""
            }).toByteArray()
        }
        client.upload(session, "a.olcyedek", "veri".toByteArray())
        assertTrue(sent.none { "gizli" in it.first })
        val upload = sent.last().second
        assertTrue(upload.indexOf("name=\"folderid\"") in 1 until upload.indexOf("filename=\"a.olcyedek\""))
        assertTrue("77" in upload && "veri" in upload)
        assertEquals(listOf(12345678901, 1L), client.backups(session).map { it.id })
        try { client.email(session); fail() } catch (error: PCloudException) { assertEquals(PCloudException.Kind.SignedOut, error.kind) }
    }

    @Test fun `baska cihazdaki izin beklenir`() = runBlocking {
        var isGranted = false
        val client = PCloudClient { url, _ -> assertFalse("?" in url); (if (isGranted) """{"result":0,"access_token":"gizli","locationid":2}""" else """{"result":1022,"error":"x"}""").toByteArray() }
        assertNull(client.waiting("api.pcloud.com", "istek"))
        isGranted = true
        assertEquals(session, client.waiting("api.pcloud.com", "istek"))
    }

    @Test fun `yalniz kendi eski yedekleri silinir`() {
        val own = (1..9).map { PCloudFile(it.toLong(), CloudBackupName.name(LocalDate.of(2027, 1, it), false), null) }
        val others = listOf("Olc Stream 2026-01-01.olcyedek", "Olc Stream Android TV 2026-01-01.olcyedek", "Olc Stream Android benim.olcyedek").mapIndexed { index, name -> PCloudFile(100L + index, name, null) }
        assertEquals(listOf(2L, 1L), CloudBackupName.expired(own + others, false).map { it.id })
        assertEquals("Olc Stream Android TV 2027-01-02.olcyedek", CloudBackupName.name(LocalDate.of(2027, 1, 2), true))
    }

    @Test fun `ozet sirayla degismez icerikle degisir`() {
        fun backup(vararg values: Pair<String, AppBackup.Value>) = AppBackup(settings = mapOf("ayarlar" to linkedMapOf(*values)))
        val a = "a" to AppBackup.Value(text = "1"); val b = "b" to AppBackup.Value(set = linkedSetOf("x", "y"))
        assertEquals(backup(a, b).digest(), backup("b" to AppBackup.Value(set = linkedSetOf("y", "x")), a, "yenilendi" to AppBackup.Value(long = 5)).digest())
        assertFalse(backup(a).digest() == backup("a" to AppBackup.Value(text = "2")).digest())
    }
}
