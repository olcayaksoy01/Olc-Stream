package com.olcayaksoy01.olcstream.core

import java.util.Locale

/** Radar haritasının üstünde yazan kısa bilgi: yağış, rüzgâr, sis ve önümüzdeki bir günün uyarıları. iPhone'dakiyle aynı. */
data class RadarNote(val symbol: String, val text: String, val isWarning: Boolean = false) {
    companion object {
        private val winds = listOf(tr("kuzey"), tr("kuzeydoğu"), tr("doğu"), tr("güneydoğu"), tr("güney"), tr("güneybatı"), tr("batı"), tr("kuzeybatı"))

        /** `isDry`: son karede yakında yağış yok, kare alınamadıysa boş. `time`: saati yazar, "yarın 07:00" gibi. */
        fun list(weather: Weather?, details: WeatherDetails?, isDry: Boolean?, now: Long, time: (Long) -> String): List<RadarNote> = buildList {
            val isWet = weather?.isWet == true
            if (weather != null && isWet) add(RadarNote(weather.symbol, tr("Şu an {1}", weather.summary.let { if (AppLanguage.current == AppLanguage.German) it else it.lowercase(AppLanguage.locale) })))
            else if (isDry != null) add(if (isDry) RadarNote("✅", tr("Şu an yakınında yağış yok")) else RadarNote("🌧️", tr("Yakınında yağış var")))
            if (details == null) return@buildList
            if (!isWet) details.hours.firstOrNull { it.start > now && it.weather.isWet }?.let { add(RadarNote(it.weather.symbol, "${it.weather.summary}, ${time(it.start)}")) }
            val warnings = details.warnings
            for (warning in warnings) add(RadarNote(warning.kind.symbol, listOfNotNull("${warning.kind.title}, ${if (warning.start > now) time(warning.start) else tr("şu an")}", warning.measure).joinToString(" · "), true))
            details.wind?.let { wind ->
                val direction = details.direction?.let { winds[Math.floorMod(Math.round(it / 45).toInt(), 8)] }
                add(RadarNote("💨", tr("Rüzgâr saatte {1} km", wind.whole()) + (direction?.let { tr(", yönü {1}", it) } ?: "")))
            }
            val kinds = warnings.map { it.kind }.toSet()
            val snows = details.hours.any { it.weather.code in 71..77 || it.weather.code == 85 || it.weather.code == 86 }
            val absent = listOfNotNull(
                tr("fırtına").takeIf { WeatherDetails.Kind.Storm !in kinds && WeatherDetails.Kind.Thunder !in kinds }, tr("dolu").takeIf { WeatherDetails.Kind.Hail !in kinds },
                tr("kar").takeIf { !snows }, tr("sis").takeIf { WeatherDetails.Kind.Fog !in kinds })
            if (details.hours.isNotEmpty() && absent.isNotEmpty()) {
                val names = if (absent.size > 1) absent.dropLast(1).joinToString(", ") + " ve " + absent.last() else absent[0]
                add(RadarNote("👍", tr("24 saat içinde {1} beklenmiyor", names)))
            }
        }
    }
}
