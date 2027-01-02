package com.olcayaksoy01.olcstream.core

import kotlin.math.abs

/** Hava sayfasının zemin renkleri, iPhone'dakiyle aynı. Beyaz yazı okunacak kadar koyudur. Renkler 0xRRGGBB. */
data class SkyTones(val top: Int, val bottom: Int, /** Yalnızca gün doğumu ve batımında: sayfanın ortası ve kartlar. */ val middle: Int? = null, val card: Int? = null) {
    companion object {
        fun of(sky: String) = all[sky] ?: SkyTones(0x171C47, 0x2E3566)

        val all = mapOf(
            "hava-acik-gunduz" to SkyTones(0x2468AE, 0x3F86C2),
            "hava-acik-gece" to SkyTones(0x171C47, 0x2E3566),
            "hava-parcali-gunduz" to SkyTones(0x2C659F, 0x447DAF),
            "hava-parcali-gece" to SkyTones(0x1A1B4B, 0x2F3768),
            "hava-bulutlu-gunduz" to SkyTones(0x45617B, 0x5A7791),
            "hava-bulutlu-gece" to SkyTones(0x151D37, 0x2F3B57),
            "hava-kapali-gunduz" to SkyTones(0x425467, 0x5A6B7D),
            "hava-kapali-gece" to SkyTones(0x242446, 0x3E4E78),
            "hava-ruzgar-gunduz" to SkyTones(0x2C647F, 0x427D97),
            "hava-ruzgar-gece" to SkyTones(0x0F1F53, 0x293B70),
            "hava-yagmur-gunduz" to SkyTones(0x1B4D6A, 0x3A6685),
            "hava-yagmur-gece" to SkyTones(0x0B2536, 0x24435A),
            "hava-saganak-gunduz" to SkyTones(0x0E3D61, 0x2F5C80),
            "hava-saganak-gece" to SkyTones(0x061C30, 0x1D3D58),
            "hava-simsek-gunduz" to SkyTones(0x361E5A, 0x54397F),
            "hava-simsek-gece" to SkyTones(0x241440, 0x3B2A5E),
            "hava-dolu-gunduz" to SkyTones(0x0F4F58, 0x2F6D76),
            "hava-dolu-gece" to SkyTones(0x06262C, 0x1E464E),
            "hava-kar-gunduz" to SkyTones(0x4C647A, 0x607A93),
            "hava-kar-gece" to SkyTones(0x233243, 0x3F5268),
            "hava-sulukar-gunduz" to SkyTones(0x415E78, 0x55738C),
            "hava-sulukar-gece" to SkyTones(0x1E2F42, 0x38506A),
            "hava-tipi-gunduz" to SkyTones(0x566473, 0x69798A),
            "hava-tipi-gece" to SkyTones(0x38414B, 0x4F5A66),
            "hava-firtina-gunduz" to SkyTones(0x1E4D65, 0x3D6780),
            "hava-firtina-gece" to SkyTones(0x0E2331, 0x2A4152),
            "hava-buz-gunduz" to SkyTones(0x26607C, 0x3C7893),
            "hava-buz-gece" to SkyTones(0x153158, 0x2B4B78),
            "hava-sis-gunduz" to SkyTones(0x574F64, 0x6F6A84),
            "hava-sis-gece" to SkyTones(0x1D1A22, 0x3A3848),
            "hava-toz-gunduz" to SkyTones(0x6E5227, 0x86693C),
            "hava-toz-gece" to SkyTones(0x3D2811, 0x5A4020),
            "hava-dogum" to SkyTones(0x202F4E, 0x84687F, 0x464A6D, 0x3E3478),
            "hava-batim" to SkyTones(0x232B4F, 0x8C6273, 0x55486C, 0x3E3478),
        )
    }
}

/** Gökyüzünün durumu: renkleri ve bulutun sıklığını belirler. */
fun Weather.sky(spot: Pair<Double, Double>?, at: Long = now()): String {
    val wind = wind ?: 0.0
    val isSnow = code in 71..77 || code == 85 || code == 86
    val name = when {
        isSnow && wind >= 39 -> "tipi"
        wind >= 62 && code < 95 -> "firtina"
        code in 0..3 && wind >= 39 -> "ruzgar"
        code in 0..3 && temperature <= -5 -> "buz"
        else -> when (code) {
            0 -> "acik"
            1 -> "parcali"
            2 -> "bulutlu"
            3 -> "kapali"
            7 -> "toz"
            18, 19 -> "firtina"
            45, 48 -> "sis"
            56, 57, 66, 67 -> "buz"
            in 51..55, in 61..64 -> "yagmur"
            65, in 80..82 -> "saganak"
            68, 69, 83, 84 -> "sulukar"
            in 71..77, 85, 86 -> "kar"
            96, 99 -> "dolu"
            in 95..98 -> "simsek"
            else -> "bulutlu"
        }
    }
    // Güneş ufka beş dereceden yakınsa gök doğuş veya batış rengindedir.
    if (spot != null && code in 0..2 && name in setOf("acik", "parcali", "bulutlu")) {
        val height = Sun.height(spot.first, spot.second, at)
        if (abs(height) <= 5) return if (Sun.height(spot.first, spot.second, at + 600) > height) "hava-dogum" else "hava-batim"
    }
    return "hava-$name-${if (isDay) "gunduz" else "gece"}"
}

/** Uzak ve yakın bulut katmanının yoğunluğu, 0 ile 1 arası. */
fun clouds(sky: String): Pair<Float, Float> = when (sky.removePrefix("hava-").substringBefore('-')) {
    "acik" -> 0f to 0f
    "parcali", "dogum", "batim" -> 0f to 0.6f
    "bulutlu", "ruzgar", "buz" -> 0.45f to 0.6f
    "sis", "toz" -> 0.7f to 0f
    else -> 0.85f to 0.7f
}
