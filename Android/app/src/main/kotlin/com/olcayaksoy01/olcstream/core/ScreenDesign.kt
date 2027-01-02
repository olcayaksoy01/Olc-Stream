package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Canlı, Film ve Dizi ekranlarının görünümü. `phone`: iPhone yedeğindeki adı. */
enum class ScreenDesign(val phone: String, val title: String, val note: String) {
    Standard("standart", tr("Standart"), tr("Şimdiki görünüm")),
    Stage("sahne", tr("Sahne"), tr("Görüntü bütün ekranı kaplar")),
    Magazine("dergi", tr("Dergi"), tr("Açık renkli, büyük başlıklı")),
    Time("zaman", tr("Zaman"), tr("Her şey saate göre")),
    Desk("masa", tr("Masa"), tr("Sütunlu, sık liste")),
    Mosaic("mozaik", tr("Mozaik"), tr("Renkli büyük karolar"));

    /** Zemini sabit renkli tasarımlarda yazılar temaya uymaz. Boşsa tema geçerlidir. */
    val isDark: Boolean? get() = when (this) { Stage, Time -> true; Magazine -> false; else -> null }
}

/** Film ve dizilerin eklendiği günler, yeniden eskiye. Günü bilinmeyenler sonda, `date` boş. */
class AddedDay(val date: LocalDate?, val items: List<MediaItem>) {
    companion object {
        fun of(items: List<MediaItem>, zone: ZoneId = ZoneId.systemDefault()): List<AddedDay> {
            val (dated, others) = items.partition { it.addedAt > 0 }
            val days = dated.sortedByDescending { it.addedAt }.groupBy { Instant.ofEpochSecond(it.addedAt).atZone(zone).toLocalDate() }.map { (day, list) -> AddedDay(day, list) }
            return if (others.isEmpty()) days else days + AddedDay(null, others)
        }
    }
}

/** Saat çizgisindeki bir parça. Yayını bilinmeyen aralıkta `programme` boştur. */
class TimeBlock(val seconds: Long, val programme: Programme?) {
    companion object {
        /** `start` ile `end` arası boşluksuz parçalara bölünür, parçaların toplamı hep aralık kadardır. */
        fun of(programmes: List<Programme>, start: Long, end: Long): List<TimeBlock> = buildList {
            var at = start
            for (programme in programmes.sortedBy { it.start }) {
                val from = maxOf(programme.start, at)
                val to = minOf(programme.end, end)
                if (to <= from) continue
                if (from > at) add(TimeBlock(from - at, null))
                add(TimeBlock(to - from, programme))
                at = to
            }
            if (at < end) add(TimeBlock(end - at, null))
        }
    }
}
