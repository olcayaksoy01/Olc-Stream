package com.olcayaksoy01.olcstream.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private class Endless(val first: Int, val size: Long) : InputStream() {
    var given = 0L
    override fun read() = if (given >= size) -1 else { given++; first }
    override fun read(b: ByteArray, off: Int, len: Int): Int { if (given >= size) return -1; b.fill(first.toByte(), off, off + len); given += len; return len }
}

class GuideCountryTest {
    private fun file(code: String) = "https://epgshare01.online/epgshare01/epg_ripper_$code.xml.gz"

    @Test fun `Türk akışları başa, ötekiler sona eklenir`() {
        val own = listOf("https://ornek.com/a.xml")
        val germany = GuideCountry.of(file("DE1"))!!
        val list = GuideCountry.turkish[0].addedTo(germany.addedTo(own))
        assertEquals(listOf(file("TR3"), file("TR1")) + own + file("DE1"), list)
        assertTrue(germany.isIn(list))
        assertFalse(GuideCountry.turkish[1].isIn(list))
        // Biri elle eklenmişse yalnızca eksik olan gelir.
        assertEquals(listOf(file("TR1"), file("TR3")), GuideCountry.turkish[0].addedTo(listOf(file("TR3"))))
    }

    @Test fun `İngiltere'nin kodu ülke kodudur`() {
        assertEquals("GB", GuideCountry.of(file("UK1"))!!.code)
        assertEquals("\uD83C\uDDF9\uD83C\uDDF7", GuideCountry.turkish[0].symbol)
        assertNull(GuideCountry.of("https://ornek.com/a.xml"))
    }

    @Test fun `çok büyük dosya yarıda bırakılır`() {
        val packed = Endless(0x1f, 200_000_000)
        assertThrows(SourceException::class.java) { GuideFile.copy(packed, java.io.OutputStream.nullOutputStream()) }
        assertTrue(packed.given < 31_000_000)
        GuideFile.copy(Endless(0x3c, 60_000_000), java.io.OutputStream.nullOutputStream())
        assertEquals(3, ByteArrayOutputStream().also { GuideFile.copy("<a>".byteInputStream(), it) }.size())
    }
}
