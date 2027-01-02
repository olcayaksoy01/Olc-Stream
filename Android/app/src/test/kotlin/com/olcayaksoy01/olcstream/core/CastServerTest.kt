package com.olcayaksoy01.olcstream.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyPairGenerator
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CastServerTest {
    private class Television : CastServer.Screen {
        val done = mutableListOf<String>()
        override var now = CastServer.Now()
        override fun open(address: String, title: String, isLive: Boolean) { done += "$address $title $isLive"; now = CastServer.Now(CastServer.Playing.Playing, 3.0) }
        override fun play() { done += "oynat" }
        override fun pause() { done += "duraklat" }
        override fun stop() { done += "kapat" }
    }

    private fun context() = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().let { OwnCertificate.context(it.private, OwnCertificate.of(it)) }

    @Test fun phoneOpensItsOwnStream() {
        val screen = Television()
        val server = CastServer(context(), screen)
        val anyone = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, type: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, type: String) = chain[0].verify(chain[0].publicKey)
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyone), null) }.socketFactory.createSocket("127.0.0.1", server.port).use { socket ->
            socket.soTimeout = 5_000
            val output = DataOutputStream(socket.getOutputStream()); val input = DataInputStream(socket.getInputStream())
            fun ask(space: String, to: String, text: String): String {
                val data = CastMessage("sender-vlc", to, "urn:x-cast:com.google.cast.$space", text).data()
                output.writeInt(data.size); output.write(data); output.flush()
                return CastMessage.parse(ByteArray(input.readInt()).also(input::readFully))!!.text
            }
            assertEquals("", ask("tp.deviceauth", "receiver-0", ""))
            assertTrue("PONG" in ask("tp.heartbeat", "receiver-0", """{"type":"PING"}"""))
            assertTrue("applications" !in ask("receiver", "receiver-0", """{"type":"GET_STATUS","requestId":1}"""))
            assertTrue("CC1AD845" in ask("receiver", "receiver-0", """{"type":"LAUNCH","appId":"CC1AD845","requestId":2}"""))
            assertTrue("LOAD_FAILED" in ask("media", "olcstream-1", """{"type":"LOAD","media":{"contentId":"http://10.9.9.9/a"},"requestId":3}"""))
            assertTrue("BUFFERING" in ask("media", "olcstream-1", """{"type":"LOAD","media":{"contentId":"http://127.0.0.1:8010/a","streamType":"LIVE","metadata":{"title":"Kanal"}},"requestId":4}"""))
            assertTrue("PLAYING" in ask("media", "olcstream-1", """{"type":"GET_STATUS","requestId":5}"""))
            ask("media", "olcstream-1", """{"type":"PAUSE","requestId":6}""")
        }
        Thread.sleep(300)
        // Telefon bağlantıyı kesince yayın da kapanır.
        assertEquals(listOf("http://127.0.0.1:8010/a Kanal true", "duraklat", "kapat"), screen.done)
        server.close()
    }
}
