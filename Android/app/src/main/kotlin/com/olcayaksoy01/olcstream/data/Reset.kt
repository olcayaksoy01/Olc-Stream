package com.olcayaksoy01.olcstream.data

import android.content.Context
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.lenientJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException

/**
 * Ayarları ilk hâline döndürür. Hesaplar, favoriler, izlenenler, profiller, kilitler, elle verilen adlar, sıralar ve anahtarlar kalır.
 * Bellektekiler üstüne yazmasın diye uygulama ardından yeniden başlatılmalıdır.
 */
object Reset {
    private val settings = mapOf(
        "ayarlar" to listOf("oynatici", "gorunum", "gorunumEk", "renk", "kanalBaslat", "sonrakiBolum", "televizyon", "profilSor", "sadeBasliklar", AppLanguage.KEY),
        "ekler" to listOf("satirlar", "gizliSatirlar", "acilanSatirlar", "sadeAnaSayfa", "sadeFavoriler", "hesapKapsulleri", "hesapSayisi", "hesapBilgiSayisi", "sekmeler", "yeniIcerik"),
        "hava" to listOf("acik", "hissedilen", "ek", "uyarilar", "kaynak"),
        "spor" to listOf("ligler"),
        "goruntu" to listOf("oran"),
        "takvim" to listOf("takvimeBolumEkle"),
        "ekranKoruyucu" to com.olcayaksoy01.olcstream.core.ScenerySource.entries.map { it.name })

    fun run(context: Context) {
        fun open(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        for ((name, keys) in settings) open(name).edit().apply { keys.forEach(::remove) }.commit()
        // Dili seçilmemiş eski kurulum Türkçe sayılır, burada ise cihazın diline dönülür.
        open("ayarlar").edit().putString(AppLanguage.KEY, AppLanguage.System.code).putBoolean(DONE, true).commit()
        rewrite(context, "ayarlar", "oynatma", PlayOptions.serializer()) { PlayOptions(customDns = it.customDns, agent = it.agent, agents = it.agents, lastSection = it.lastSection, lastAudio = it.lastAudio, seriesAudio = it.seriesAudio) }
        rewrite(context, "bildirimler", "ayarlar", com.olcayaksoy01.olcstream.core.AlertSettings.serializer()) { com.olcayaksoy01.olcstream.core.AlertSettings(followed = it.followed) }
    }

    private fun <T> rewrite(context: Context, file: String, key: String, serializer: KSerializer<T>, change: (T) -> T) {
        val saved = context.getSharedPreferences(file, Context.MODE_PRIVATE)
        val old = saved.getString(key, null) ?: return
        val new = try { lenientJson.encodeToString(serializer, change(lenientJson.decodeFromString(serializer, old))) } catch (_: SerializationException) { null }
        saved.edit().putString(key, new).commit()
    }

    /** Yeniden açılınca bir kez "Ayarlar ilk haline döndü." demek için. */
    fun wasDone(context: Context) = context.getSharedPreferences("ayarlar", Context.MODE_PRIVATE).let { saved -> saved.getBoolean(DONE, false).also { if (it) saved.edit().remove(DONE).apply() } }
    private const val DONE = "sifirlandi"
}
