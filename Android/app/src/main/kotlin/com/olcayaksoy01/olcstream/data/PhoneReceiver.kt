package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import com.olcayaksoy01.olcstream.core.AppBackup
import com.olcayaksoy01.olcstream.core.PhoneBackup
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Yedek dosyasını aynı Wi-Fi'deki telefonun tarayıcısından alır. Yalnızca sayfası açıkken çalışır ve yalnızca dosya kabul eder.
 * Dosya zaten şifrelidir, parolası buradan geçmez, bu cihazda yazılır.
 */
class PhoneReceiver(private val onFile: (ByteArray) -> Unit) {
    private val code = (1000 + SecureRandom().nextInt(9000)).toString()
    private val server = ServerSocket(0, 8)
    private var misses = 0

    /** Telefonda açılacak adres. Cihaz bir ağa bağlı değilse `null`. */
    val address: String? = localAddress()?.let { "http://$it:${server.localPort}/$code" }

    init { thread(name = "yedek-alici", isDaemon = true) { listen() } }

    fun close() = server.close()

    private fun listen() {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: IOException) { break }
            thread(isDaemon = true) {
                try { socket.use { it.soTimeout = 20_000; answer(it) } } catch (_: IOException) {}
            }
        }
    }

    private fun answer(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val request = line(input).split(' ')
        var length = 0
        while (true) {
            val header = line(input)
            if (header.isEmpty()) break
            if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: -1
        }
        val isOurs = request.getOrNull(1)?.trim('/') == code
        // Adresteki sayıyı deneyerek bulmaya çalışana kapanır.
        if (!isOurs) { if (request.getOrNull(1) != "/favicon.ico" && ++misses > 20) close(); return reply(socket, "404 Not Found", tr("Adres yanlış. Televizyondaki adresi olduğu gibi yaz.")) }
        if (request[0] != "POST") return reply(socket, "200 OK", page, "text/html")
        if (length !in 1..MAX) return reply(socket, "413 Payload Too Large", tr("Dosya boş ya da çok büyük."))
        val data = ByteArray(length)
        var read = 0
        while (read < length) { val count = input.read(data, read, length - read); if (count < 0) return; read += count }
        if (!PhoneBackup.isBackup(data) && !AppBackup.isBackup(data)) return reply(socket, "400 Bad Request", tr("Bu dosya bir Olc Stream yedeği değil."))
        onFile(data)
        reply(socket, "200 OK", tr("Yedek gönderildi. Şimdi öteki ekranda yedeğin parolasını yaz."))
    }

    private fun line(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte < 0 || byte == '\n'.code) break
            if (bytes.size() > 8192) throw IOException("uzun satır")
            bytes.write(byte)
        }
        return bytes.toString("UTF-8").trimEnd('\r')
    }

    private fun reply(socket: Socket, status: String, text: String, type: String = "text/plain") {
        val body = text.toByteArray()
        socket.getOutputStream().run {
            write("HTTP/1.1 $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
            write(body)
            flush()
        }
    }

    private companion object {
        const val MAX = 64 * 1024 * 1024

        fun localAddress(): String? = try {
            NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }.sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
                .flatMap { it.inetAddresses.asSequence() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        } catch (_: IOException) { null }

        val page = """
            <!doctype html><html lang="tr"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Olc Stream yedeği</title>
            <style>body{font:18px -apple-system,sans-serif;margin:0;padding:32px 20px;background:#111;color:#eee;text-align:center}
            label{display:block;margin:28px 0;padding:20px;border-radius:18px;background:#8b5cf6;color:#fff;font-weight:600}input{display:none}</style>
            <h2>Olc Stream yedeği</h2><p>Ayarlar'dan aldığın yedek dosyasını seç.</p>
            <label>Dosyayı seç<input type="file" id="f"></label><p id="s"></p>
            <script>f.onchange=async()=>{if(!f.files[0])return;s.textContent='Gönderiliyor...';
            try{s.textContent=await(await fetch(location.href,{method:'POST',body:f.files[0]})).text()}catch(e){s.textContent='Gönderilemedi. İki cihaz aynı Wi-Fi ağında olmalı.'}f.value=''}</script></html>
        """.trimIndent()
    }
}
