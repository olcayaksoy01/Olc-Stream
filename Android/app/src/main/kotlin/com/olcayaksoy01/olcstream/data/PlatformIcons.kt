package com.olcayaksoy01.olcstream.data

import android.content.Context
import com.olcayaksoy01.olcstream.core.Fetcher
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.Platform
import com.olcayaksoy01.olcstream.core.integer
import com.olcayaksoy01.olcstream.core.jsonObject
import com.olcayaksoy01.olcstream.core.objects
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.text
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Platform simgelerinin adresleri. Uygulamada resim taşınmaz, App Store'dan haftada bir sorulur. */
class PlatformIcons(context: Context) {
    private val preferences = context.getSharedPreferences("platformSimgeleri", Context.MODE_PRIVATE)
    private val mutableUrls = MutableStateFlow(Platform.entries.mapNotNull { platform -> preferences.getString(platform.name, null)?.let { platform to it } }.toMap())
    val urls: StateFlow<Map<Platform, String>> = mutableUrls
    private var isLoading = false

    suspend fun refresh() {
        val age = System.currentTimeMillis() - preferences.getLong("zaman", 0)
        if (isLoading || (urls.value.isNotEmpty() && age in 0..WEEK)) return
        isLoading = true
        try {
            val found = load()
            if (found.isEmpty()) return
            mutableUrls.value += found
            preferences.edit().apply { for ((platform, url) in found) putString(platform.name, url) }.putLong("zaman", System.currentTimeMillis()).apply()
        } finally {
            isLoading = false
        }
    }

    companion object {
        private const val WEEK = 7 * 86_400_000L

        /** App Store kimlikleri, bulundukları mağazaya göre. BluTV'nin artık uygulaması yok. */
        private val APPS = mapOf(
            "tr" to mapOf(
                363_590_051L to Platform.Netflix, 545_519_333L to Platform.Prime, 1_446_075_923L to Platform.Disney, 1_666_653_815L to Platform.Hbo, 1_174_078_549L to Platform.Apple,
                1_543_402_064L to Platform.Exxen, 1_516_180_910L to Platform.Gain, 1_615_398_541L to Platform.Tod, 1_668_441_657L to Platform.Tabii, 626_148_774L to Platform.Mubi,
                835_880_015L to Platform.TvPlus, 1_139_761_721L to Platform.Puhu, 603_336_861L to Platform.Bein),
            "us" to mapOf(530_168_168L to Platform.Paramount, 376_510_438L to Platform.Hulu, 1_498_327_873L to Platform.Discovery))

        internal suspend fun load(fetcher: Fetcher = Http): Map<Platform, String> = buildMap {
            for ((store, apps) in APPS) {
                val answer = quietly { fetcher.jsonObject("https://itunes.apple.com/lookup?id=${apps.keys.joinToString(",")}&country=$store") } ?: continue
                for (app in answer["results"].objects()) put(apps[app.integer("trackId")] ?: continue, app.text("artworkUrl512") ?: continue)
            }
        }
    }
}
