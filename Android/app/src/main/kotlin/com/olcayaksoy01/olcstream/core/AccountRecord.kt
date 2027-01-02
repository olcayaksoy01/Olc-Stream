package com.olcayaksoy01.olcstream.core

import kotlinx.serialization.Serializable
import kotlin.math.min
import kotlin.math.roundToInt

/** Bir hesabın kanallarının izlenirken ölçülen hızı, görüntüsü ve sorunları. */
@Serializable
data class AccountRecord(val opened: Int = 0, val stalls: Int = 0, val failures: Int = 0, /** Ortalama açılış süresi. */ val seconds: Double? = null, val heights: Map<Int, Int> = emptyMap()) {
    val isMeasured get() = opened + failures >= ENOUGH

    /** En sık görülen görüntü. Eşitlikte daha iyisi yazılır. */
    val picture: String? get() = heights.entries.maxWithOrNull(compareBy({ it.value }, { it.key }))?.key?.let { if (it >= 1440) "4K" else if (it >= 1000) "Full HD" else if (it >= 700) "HD" else "SD" }

    /** Kanal başına düşen sorun. Hiç açılmamak takılmaktan ağırdır. */
    private val trouble get() = (opened + failures).let { if (it == 0) 0.0 else (stalls + 3.0 * failures) / it }

    fun opening(after: Double) = copy(opened = opened + 1, seconds = seconds?.let { it * 0.7 + after * 0.3 } ?: after).faded()
    fun stall() = copy(stalls = stalls + 1)
    fun failure() = copy(failures = failures + 1).faded()
    fun height(value: Int) = if (value > 0) copy(heights = heights + (value to (heights[value] ?: 0) + 1)) else this

    /** Eski ölçümler hafifler, düzelen hesap öne geçebilir. */
    private fun faded() = if (opened + failures <= 200) this else copy(opened = opened / 2, stalls = stalls / 2, failures = failures / 2, heights = heights.mapValues { it.value / 2 }.filterValues { it > 0 })

    companion object {
        const val ENOUGH = 3

        /** Önce sorunsuzluk, sonra hız, sonra görüntü. Eşitlikte verilen sıra korunur. */
        fun <T> ranked(list: List<T>, record: (T) -> AccountRecord): List<T> = list.map { it to record(it) }.sortedWith(
            compareBy<Pair<T, AccountRecord>>({ !it.second.isMeasured }, { (min(it.second.trouble, 10.0) * 4).roundToInt() }, { min(it.second.seconds ?: 60.0, 60.0).roundToInt() },
                { when (it.second.picture) { "4K" -> 0; "Full HD" -> 1; "HD" -> 2; null -> 3; else -> 4 } })).map { it.first }
    }
}
