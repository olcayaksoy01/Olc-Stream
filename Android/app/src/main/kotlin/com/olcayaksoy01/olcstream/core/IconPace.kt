package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Uygulama simgesinin kendiliğinden değişmesi. Adlar ve süreler iPhone'dakiyle aynıdır. */
object IconPace {
    enum class Mode(val title: String, val phone: String) { InOrder(tr("Otomatik (sırayla)"), "sirayla"), Random(tr("Otomatik (rastgele)"), "rastgele") }

    val hours = listOf(1, 3, 6, 8, 12, 24, 48)
    fun title(hours: Int) = if (hours < 24) tr("{1} saat", hours) else tr("{1} saat ({2} gün)", hours, hours / 24)

    /** 12 saate kadar geçen süreye, 1 ve 2 günde takvim gününe bakılır. `changedAt`: son değiştiği an, milisaniye. Saat geri alındıysa beklemez. */
    fun isDue(hours: Int, changedAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (changedAt <= 0 || changedAt > now) return true
        if (hours < 24) return now - changedAt >= hours * 3_600_000L
        fun day(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
        return ChronoUnit.DAYS.between(day(changedAt), day(now)) >= hours / 24
    }

    /** Sıradaki simge. Sırayla giderken sona gelince baştan başlar. Değişecek başka simge yoksa boştur. */
    fun next(mode: Mode, icons: List<String>, current: String): String? = when (mode) {
        Mode.InOrder -> icons.getOrNull((icons.indexOf(current) + 1) % icons.size.coerceAtLeast(1))?.takeIf { it != current }
        Mode.Random -> icons.filter { it != current }.randomOrNull()
    }
}
