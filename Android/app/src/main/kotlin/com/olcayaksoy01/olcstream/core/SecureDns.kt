package com.olcayaksoy01.olcstream.core

import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps

/** Sunucu adlarının hangi DNS ile çözüleceği. Seçim bütün hesaplar için ortaktır. Kimlikler iPhone'dakilerle aynıdır. */
enum class SecureDns(val id: String, private val server: String?, private val path: String = "dns-query") {
    System("", null), AdGuard("unfiltered.adguard-dns.com", "94.140.14.140"), ControlD("freedns.controld.com", "76.76.2.0", "p0"), DnsSB("doh.dns.sb", "185.222.222.222"),
    Cloudflare("cloudflare-dns.com", "1.1.1.1"), Google("dns.google", "8.8.8.8"), Quad9("dns.quad9.net", "9.9.9.9"), Custom("ozel", null);

    val title get() = when (this) { System -> tr("Cihazın DNS'i"); Custom -> tr("Özel DoH"); else -> id }

    fun resolver(custom: String): Dns {
        val url = when (this) { System -> return Dns.SYSTEM; Custom -> address(custom) ?: return Dns.SYSTEM; else -> "https://$id/$path".toHttpUrl() }
        // DNS sunucusunun kendi adı da çözülmek zorunda kalmasın diye bilinen adresi verilir.
        return DnsOverHttps.Builder().client(OkHttpClient()).url(url).apply { if (server != null) bootstrapDnsHosts(InetAddress.getByName(server)) }.build()
    }

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id } ?: System
        /** Yalnızca güvenli adresler kabul edilir. */
        fun address(text: String): HttpUrl? = text.trim().let { if ("://" in it) it else "https://$it" }.toHttpUrlOrNull()?.takeIf { it.isHttps && '.' in it.host }?.let { if (it.encodedPath == "/") it.newBuilder().encodedPath("/dns-query").build() else it }
    }
}

/** Seçilen DNS'e sorar, yanıt gelmezse cihazın kendi DNS'ine döner. */
object ChosenDns : Dns {
    @Volatile var chosen: Dns = Dns.SYSTEM
    override fun lookup(hostname: String): List<InetAddress> = chosen.let { dns ->
        // Ev ağındaki sunucuların adını dışarıdaki DNS bilmez.
        if (dns === Dns.SYSTEM || '.' !in hostname || hostname.endsWith(".local")) Dns.SYSTEM.lookup(hostname)
        else try { dns.lookup(hostname) } catch (_: UnknownHostException) { Dns.SYSTEM.lookup(hostname) }
    }
}
