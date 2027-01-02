package com.olcayaksoy01.olcstream.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CastServer
import com.olcayaksoy01.olcstream.core.OwnCertificate
import com.olcayaksoy01.olcstream.player.Status
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.ssl.SSLContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Televizyondaki Olc Stream'i, aynı Wi-Fi'deki iPhone'un "Televizyona gönder" listesine ekler. Yalnızca uygulama ekrandayken açıktır. */
class TvReceiver(private val app: OlcStreamApp) : CastServer.Screen {
    private val main = Handler(Looper.getMainLooper())
    private val network by lazy { app.getSystemService(Context.NSD_SERVICE) as NsdManager }
    private var work: Job? = null
    private var server: CastServer? = null
    private var announced: NsdManager.RegistrationListener? = null
    /** Telefonun gönderdiği yayın. Televizyonda açılan başka yayına telefon karışamaz. */
    @Volatile private var address: String? = null

    // Telefon yayını televizyonun saatine göre gönderir. Canlı yayının kendi süresi olmadığı için oynanan süre burada sayılır.
    private var played = 0L
    private var since = 0L
    @Synchronized private fun count(isPlaying: Boolean) {
        if (since > 0) played += android.os.SystemClock.elapsedRealtime() - since
        since = if (isPlaying) android.os.SystemClock.elapsedRealtime() else 0
    }
    @Synchronized private fun clock() = played + if (since > 0) android.os.SystemClock.elapsedRealtime() - since else 0
    @Synchronized private fun restart() { played = 0; since = 0 }

    fun start() {
        if (work != null) return
        work = app.library.scope.launch(Dispatchers.IO) {
            // Zayıf televizyonda ana sayfanın açılışıyla yarışmasın.
            delay(6_000)
            try {
                val new = CastServer(identity(), this@TvReceiver)
                try { ensureActive() } catch (error: java.util.concurrent.CancellationException) { new.close(); throw error }
                main.post { if (work == null) new.close() else { server = new; announce(new.port) } }
            } catch (error: IOException) { Log.w("OlcStream", "Alıcı açılmadı", error) } catch (error: GeneralSecurityException) { Log.w("OlcStream", "Alıcı açılmadı", error) }
            app.playback.state.map { it.status }.distinctUntilChanged().collect { count(it == Status.Playing); server?.changed() }
        }
    }

    fun close() {
        work?.cancel(); work = null
        announced?.let { try { network.unregisterService(it) } catch (_: IllegalArgumentException) {} }
        announced = null
        server?.close(); server = null
        if (isOurs) app.playback.stop()
        address = null
    }

    private fun announce(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = NAME; serviceType = "_googlecast._tcp"; setPort(port)
            // ca: görüntü (1) ve ses (4).
            for ((key, value) in listOf("id" to "01cay0000000000000000000000001", "fn" to NAME, "md" to "Olc Stream", "ve" to "05", "ca" to "5", "st" to "0")) setAttribute(key, value)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { Log.i("OlcStream", "Alıcı hazır: $port") }
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) { Log.w("OlcStream", "Alıcı duyurulamadı: $code") }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) = Unit
        }
        announced = listener
        network.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    /** Anahtar bu cihazda üretilir ve cihazdan çıkmaz. */
    private fun identity(): SSLContext {
        val saved = app.getSharedPreferences("alici", Context.MODE_PRIVATE)
        fun read(name: String) = saved.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) }
        var key = read("anahtar")?.let { KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(it)) }
        var certificate = read("sertifika")?.let { CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(it)) as X509Certificate }
        if (key == null || certificate == null) {
            val keys: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            key = keys.private; certificate = OwnCertificate.of(keys)
            saved.edit().putString("anahtar", Base64.encodeToString(key.encoded, Base64.NO_WRAP)).putString("sertifika", Base64.encodeToString(certificate.encoded, Base64.NO_WRAP)).apply()
        }
        return OwnCertificate.context(key, certificate)
    }

    private val isOurs get() = address != null && app.playback.state.value.item?.direct == address

    override fun open(address: String, title: String, isLive: Boolean) {
        this.address = address
        restart()
        main.post {
            // Çocuk modunda telefondan yayın açılmaz.
            if (app.library.child.value.isOn) this.address = null else app.playback.playFree(title, address)
            server?.changed()
        }
    }
    override fun play() { main.post { if (isOurs && app.playback.state.value.status == Status.Paused) app.playback.togglePause() } }
    override fun pause() { main.post { if (isOurs && app.playback.state.value.status == Status.Playing) app.playback.togglePause() } }
    override fun stop() { main.post { if (isOurs) app.playback.stop(); address = null } }

    override fun failed(error: Exception) { Log.w("OlcStream", "Alıcıya bağlanılamadı", error) }

    override val now: CastServer.Now get() {
        if (address == null) return CastServer.Now()
        val state = app.playback.state.value
        // Yayın ana iş parçacığında açılana kadar ekranda bir önceki vardır.
        if (state.item?.direct != address) return CastServer.Now(if (state.isOn) CastServer.Playing.Buffering else CastServer.Playing.Idle)
        return CastServer.Now(when (state.status) { Status.Loading -> CastServer.Playing.Buffering; Status.Playing -> CastServer.Playing.Playing; Status.Paused -> CastServer.Playing.Paused; else -> CastServer.Playing.Idle },
            clock() / 1000.0, hasFailed = state.status == Status.Failed)
    }

    private companion object { const val NAME = "Olc Stream TV" }
}
