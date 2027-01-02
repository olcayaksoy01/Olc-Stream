package com.olcayaksoy01.olcstream.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.serialization.Serializable

/** Neyin ne kadar izlendiği. Yalnızca bu cihazda durur. */
@Serializable
data class WatchStats(private val days: Map<String, Day> = emptyMap()) {
    @Serializable
    data class Title(val kind: MediaKind, val name: String, val seconds: Double)
    @Serializable
    data class Day(val kinds: Map<MediaKind, Double> = emptyMap(), val hours: List<Double> = List(24) { 0.0 }, val titles: List<Title> = emptyList())

    fun adding(seconds: Double, kind: MediaKind, name: String, at: LocalDateTime = LocalDateTime.now()): WatchStats {
        val key = at.toLocalDate().toString()
        val day = days[key] ?: Day()
        val old = day.titles.firstOrNull { it.kind == kind && it.name == name }
        return copy(days = days + (key to Day(day.kinds + (kind to (day.kinds[kind] ?: 0.0) + seconds), day.hours.mapIndexed { hour, value -> if (hour == at.hour) value + seconds else value },
            day.titles.filter { it !== old } + Title(kind, name, (old?.seconds ?: 0.0) + seconds))))
    }

    /** Ayın bugüne kadarki bütün günleri, izlenmeyenler sıfırdır. */
    class Month(val days: List<Pair<LocalDate, Double>>, val kinds: Map<MediaKind, Double>, val hours: List<Double>, val titles: List<Title>) {
        val total get() = kinds.values.sum()
        val watchedDays get() = days.count { it.second > 0 }
        /** Yalnızca izlenen günlerin ortalaması. */
        val average get() = if (watchedDays > 0) total / watchedDays else 0.0
        /** Art arda izlenen en çok gün. */
        val longestStreak: Int get() { var best = 0; var current = 0; for ((_, seconds) in days) { current = if (seconds > 0) current + 1 else 0; best = maxOf(best, current) }; return best }
    }

    fun month(of: YearMonth, today: LocalDate = LocalDate.now()): Month {
        val dates = (1..of.lengthOfMonth()).map(of::atDay).filter { it <= today }
        val found = dates.mapNotNull { days[it.toString()] }
        return Month(dates.map { it to (days[it.toString()]?.kinds?.values?.sum() ?: 0.0) }, MediaKind.entries.associateWith { kind -> found.sumOf { it.kinds[kind] ?: 0.0 } },
            List(24) { hour -> found.sumOf { it.hours.getOrElse(hour) { 0.0 } } }, found.flatMap { it.titles }.groupBy { it.kind to it.name }.map { (key, list) -> Title(key.first, key.second, list.sumOf { it.seconds }) }.sortedByDescending { it.seconds })
    }
}
