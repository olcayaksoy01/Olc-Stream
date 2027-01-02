package com.olcayaksoy01.olcstream.core

import kotlin.math.abs

/** Duran duyuru, donmuş ya da siyah görüntü. Kareler küçültülmüş ve gridir, 0-255. */
object OffAir {
    /** Görüntü parça parça ortalanır, sıkıştırmanın oynattığı tek tek noktalar sayılmaz. */
    fun gray(pixels: IntArray, width: Int, height: Int, block: Int = 4): IntArray {
        val across = width / block
        return IntArray(across * (height / block)) { place ->
            var sum = 0
            for (y in 0 until block) for (x in 0 until block) {
                val pixel = pixels[(place / across * block + y) * width + place % across * block + x]
                sum += ((pixel shr 16 and 255) * 30 + (pixel shr 8 and 255) * 59 + (pixel and 255) * 11) / 100
            }
            sum / (block * block)
        }
    }

    /** Siyah ya da tek renk: duyuru değil, henüz açılmakta olan görüntü de olabilir. */
    fun isFlat(picture: IntArray) = picture.isEmpty() || picture.max() - picture.min() < 24

    fun isSame(first: IntArray, second: IntArray): Boolean {
        if (first.isEmpty() || first.size != second.size) return false
        var total = 0
        for (index in first.indices) { val change = abs(first[index] - second[index]); if (change > 6) return false; total += change }
        return total <= first.size
    }
}
