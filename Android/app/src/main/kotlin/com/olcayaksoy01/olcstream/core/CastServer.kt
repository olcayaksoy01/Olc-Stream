package com.olcayaksoy01.olcstream.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.math.BigInteger
import java.net.Socket
import java.net.URI
import java.security.KeyPair
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.X509ExtendedKeyManager
import kotlin.concurrent.thread
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * iPhone'daki Olc Stream'in "Televizyona gönder" düğmesinin aradığı alıcı. iPhone yayını VLC'nin Chromecast diliyle gönderir,
 * bu sınıf o dilin yayın açmaya yeten kadarını bilir. Yalnızca gönderen cihazın kendi sunduğu adres açılır.
 */
class CastServer(context: SSLContext, private val screen: Screen) {
    /** Yayını gösteren taraf. Çağrılar ağın iş parçacığından gelir. */
    interface Screen {
        fun open(address: String, title: String, isLive: Boolean)
        fun play()
        fun pause()
        fun stop()
        val now: Now
        /** Güvenli bağlantı kurulamadı. */
        fun failed(error: Exception) = Unit
    }

    enum class Playing { Idle, Buffering, Playing, Paused }
    data class Now(val playing: Playing = Playing.Idle, val seconds: Double = 0.0, val hasFailed: Boolean = false)

    private val server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
    val port: Int = server.localPort
    private val senders = CopyOnWriteArrayList<Sender>()

    init { thread(name = "yayin-alici", isDaemon = true) { listen() } }

    fun close() {
        try { server.close() } catch (_: IOException) {}
        senders.forEach { it.close() }
    }

    /** Ekrandaki durum değişince gönderene bildirilir, yoksa beklemeyi sürdürür. */
    fun changed() = senders.forEach { sender -> thread(isDaemon = true) { sender.tell() } }

    private fun listen() {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: IOException) { if (server.isClosed) return else continue }
            if (senders.size >= 4) { try { socket.close() } catch (_: IOException) {}; continue }
            val sender = Sender(socket)
            senders += sender
            thread(isDaemon = true) { try { sender.run() } finally { senders -= sender; sender.close(); if (sender.hasOpened && senders.none { it.hasOpened }) screen.stop() } }
        }
    }

    private inner class Sender(private val socket: Socket) {
        var hasOpened = false
        private var session = 0
        private var id = "sender-0"
        private val output by lazy { DataOutputStream(socket.getOutputStream().buffered()) }

        fun close() { try { socket.close() } catch (_: IOException) {} }

        fun run() {
            try {
                // Gönderen beş saniyede bir yoklar, uzun sessizlik bağlantının koptuğunu gösterir.
                socket.soTimeout = 30_000
                val input = DataInputStream(socket.getInputStream().buffered())
                while (true) {
                    val size = input.readInt()
                    if (size !in 1..MAX) return
                    answer(CastMessage.parse(ByteArray(size).also(input::readFully)) ?: return)
                }
            } catch (error: IOException) { failed(error) } catch (_: SerializationException) {} catch (_: IllegalArgumentException) {}
        }

        private fun answer(message: CastMessage) {
            if (message.space == AUTH) return send(CastMessage(message.to, message.from, AUTH, binary = EMPTY_AUTH))
            val json = Json.parseToJsonElement(message.text) as? JsonObject ?: return
            val request = json.number("requestId") ?: 0
            when (message.space) {
                HEARTBEAT -> if (json.text("type") == "PING") send(CastMessage(message.to, message.from, HEARTBEAT, """{"type":"PONG"}"""))
                RECEIVER -> {
                    if (json.text("type") == "STOP") { hasOpened = false; screen.stop() }
                    send(CastMessage("receiver-0", message.from, RECEIVER, receiver(request, runs = json.text("type") != "STOP" && (json.text("type") == "LAUNCH" || hasLaunched)).toString()))
                }
                MEDIA -> {
                    id = message.from
                    when (json.text("type")) {
                        "LOAD" -> {
                            val media = json["media"] as? JsonObject
                            val address = media?.text("contentId").orEmpty()
                            if (!isOwn(address)) return send(CastMessage(TRANSPORT, id, MEDIA, """{"type":"LOAD_FAILED","requestId":$request}"""))
                            session++
                            hasOpened = true
                            screen.open(address, (media?.get("metadata") as? JsonObject)?.text("title") ?: "iPhone", media?.text("streamType") != "BUFFERED")
                            // Ekran daha haber vermeden sorulursa bir önceki yayının durumu gitmesin.
                            return tell(request, Now(Playing.Buffering))
                        }
                        "PLAY" -> screen.play()
                        "PAUSE" -> screen.pause()
                        "STOP" -> { hasOpened = false; screen.stop(); return tell(request, Now()) }
                    }
                    tell(request)
                }
            }
        }

        private var hasLaunched = false
        private fun receiver(request: Int, runs: Boolean): JsonObject {
            hasLaunched = runs
            return buildJsonObject {
                put("type", "RECEIVER_STATUS"); put("requestId", request)
                put("status", buildJsonObject {
                    if (runs) put("applications", JsonArray(listOf(buildJsonObject {
                        put("appId", "CC1AD845"); put("displayName", "Olc Stream"); put("sessionId", TRANSPORT); put("transportId", TRANSPORT); put("statusText", "")
                        put("namespaces", JsonArray(listOf(buildJsonObject { put("name", MEDIA) })))
                    })))
                    put("volume", buildJsonObject { put("level", 1.0); put("muted", false) })
                })
            }
        }

        /** Ağdaki başka biri televizyona rastgele adres açtıramasın: yayın, bağlanan telefonun kendisinden gelmelidir. */
        private fun isOwn(address: String) = try { URI(address).let { it.scheme == "http" && it.host?.trim('[', ']') == socket.inetAddress.hostAddress?.substringBefore('%') } } catch (_: java.net.URISyntaxException) { false }

        fun tell(request: Int = 0, now: Now = screen.now) {
            if (session == 0) return
            try {
                send(CastMessage(TRANSPORT, id, MEDIA, buildJsonObject {
                    put("type", "MEDIA_STATUS"); put("requestId", request)
                    put("status", JsonArray(listOf(buildJsonObject { status(now) })))
                }.toString()))
            } catch (_: IOException) {}
        }

        private fun JsonObjectBuilder.status(now: Now) {
            put("mediaSessionId", session); put("playbackRate", 1); put("supportedMediaCommands", 3)
            put("playerState", now.playing.name.uppercase(java.util.Locale.ROOT)); put("currentTime", now.seconds)
            if (now.playing == Playing.Idle) put("idleReason", if (now.hasFailed) "ERROR" else "FINISHED")
            put("volume", buildJsonObject { put("level", 1.0); put("muted", false) })
        }

        private fun send(message: CastMessage) = synchronized(output) {
            val data = message.data()
            output.writeInt(data.size); output.write(data); output.flush()
        }
    }

    private fun failed(error: IOException) { if (error is SSLException) screen.failed(error) }

    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(name: String) = (get(name) as? JsonPrimitive)?.intOrNull

    companion object {
        private const val MAX = 64 * 1024
        private const val TRANSPORT = "olcstream-1"
        private const val AUTH = "urn:x-cast:com.google.cast.tp.deviceauth"
        private const val HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        private const val RECEIVER = "urn:x-cast:com.google.cast.receiver"
        private const val MEDIA = "urn:x-cast:com.google.cast.media"
        /** İmzası olmayan yanıt. Google'ın imzasını arayan uygulamalar bu alıcıyı Chromecast saymaz, VLC aramaz. */
        private val EMPTY_AUTH = byteArrayOf(0x12, 4, 0x0A, 0, 0x12, 0)
    }
}

/** Gönderenle konuşulan dilin zarfı (protobuf): kimden, kime, konu, metin. */
class CastMessage(val from: String, val to: String, val space: String, val text: String = "", private val binary: ByteArray? = null) {
    fun data(): ByteArray = ByteArrayOutputStream().apply {
        fun size(value: Int) { var rest = value; while (rest > 127) { write(rest and 127 or 128); rest = rest ushr 7 }; write(rest) }
        fun field(number: Int, value: ByteArray) { write(number shl 3 or 2); size(value.size); write(value) }
        write(8); write(0)
        field(2, from.toByteArray()); field(3, to.toByteArray()); field(4, space.toByteArray())
        write(40); write(if (binary != null) 1 else 0)
        if (binary != null) field(7, binary) else field(6, text.toByteArray())
    }.toByteArray()

    companion object {
        fun parse(data: ByteArray): CastMessage? {
            var place = 0
            fun number(): Long { var value = 0L; var shift = 0; while (true) { if (place >= data.size || shift > 63) throw EOFException(); val byte = data[place++].toInt(); value = value or ((byte and 127).toLong() shl shift); if (byte >= 0) return value; shift += 7 } }
            val fields = HashMap<Int, String>()
            while (place < data.size) {
                val key = number().toInt()
                when (key and 7) {
                    0 -> number()
                    2 -> { val size = number(); if (size < 0 || size > data.size - place) return null; fields[key ushr 3] = String(data, place, size.toInt()); place += size.toInt() }
                    else -> return null
                }
            }
            return CastMessage(fields[2] ?: return null, fields[3] ?: return null, fields[4] ?: return null, fields[6].orEmpty())
        }
    }
}

/** Kendi imzaladığı sertifika. Android bunu kurmak için hazır bir sınıf vermez, bu yüzden elle yazılır. */
object OwnCertificate {
    /** Tek anahtarı ve sertifikayı sunan taraf. Anahtar deposundan geçmez, çünkü depo cihazdan cihaza başka davranır. */
    fun context(key: PrivateKey, certificate: X509Certificate): SSLContext {
        val only = object : X509ExtendedKeyManager() {
            private fun name(type: String?) = if (type == null || type.startsWith("RSA")) "alici" else null
            override fun chooseServerAlias(type: String?, issuers: Array<Principal>?, socket: Socket?) = name(type)
            override fun chooseEngineServerAlias(type: String?, issuers: Array<Principal>?, engine: SSLEngine?) = name(type)
            override fun getServerAliases(type: String?, issuers: Array<Principal>?) = name(type)?.let { arrayOf(it) }
            override fun chooseClientAlias(types: Array<String>?, issuers: Array<Principal>?, socket: Socket?): String? = null
            override fun getClientAliases(type: String?, issuers: Array<Principal>?): Array<String>? = null
            override fun getCertificateChain(alias: String?) = arrayOf(certificate)
            override fun getPrivateKey(alias: String?) = key
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf<KeyManager>(only), null, null) }
    }

    fun of(keys: KeyPair): X509Certificate {
        fun part(tag: Int, vararg parts: ByteArray): ByteArray {
            val size = parts.sumOf { it.size }
            val head = when { size < 128 -> byteArrayOf(size.toByte()); size < 256 -> byteArrayOf(0x81.toByte(), size.toByte()); else -> byteArrayOf(0x82.toByte(), (size shr 8).toByte(), size.toByte()) }
            return parts.fold(byteArrayOf(tag.toByte()) + head) { all, next -> all + next }
        }
        // sha256WithRSAEncryption
        val method = part(0x30, part(6, byteArrayOf(42, -122, 72, -122, -9, 13, 1, 1, 11)), part(5))
        val name = part(0x30, part(0x31, part(0x30, part(6, byteArrayOf(85, 4, 3)), part(12, "Olc Stream".toByteArray()))))
        val body = part(0x30, part(0xA0, part(2, byteArrayOf(2))), part(2, BigInteger(63, SecureRandom()).add(BigInteger.ONE).toByteArray()), method, name,
            part(0x30, part(23, "260101000000Z".toByteArray()), part(23, "460101000000Z".toByteArray())), name, keys.public.encoded)
        val signature = Signature.getInstance("SHA256withRSA").run { initSign(keys.private); update(body); sign() }
        return CertificateFactory.getInstance("X.509").generateCertificate(part(0x30, body, method, part(3, byteArrayOf(0), signature)).inputStream()) as X509Certificate
    }
}
