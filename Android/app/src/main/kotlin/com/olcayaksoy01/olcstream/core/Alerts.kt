package com.olcayaksoy01.olcstream.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** Yağmur, uyarı ve maçtan ne kadar önce haber verileceği. `id` iPhone yedeğindeki adıdır. */
enum class Lead(val id: String, val minutes: Int) {
    QuarterHour("quarterHour", 15), HalfHour("halfHour", 30), Hour("hour", 60), TwoHours("twoHours", 120), ThreeHours("threeHours", 180), SixHours("sixHours", 360);
    val title get() = if (minutes < 60) tr("{1} dakika önce", minutes) else tr("{1} saat önce", minutes / 60)
    val seconds get() = minutes * 60L
    companion object { fun of(id: Any?) = entries.firstOrNull { it.id == id } }
}

@Serializable
data class AlertSettings(
    val isOn: Boolean = false, /** Türü ne olursa olsun eklenen filmler. */ val films: Boolean = true, val genres: Set<Genre> = emptySet(), val episodes: Boolean = true,
    val rain: Boolean = true, val rainLead: Lead = Lead.Hour, val warnings: Boolean = false, val warningLead: Lead = Lead.Hour,
    val matches: Boolean = false, val matchLead: Lead = Lead.Hour, /** Yayın akışında aranacak program adları. */ val followed: List<String> = emptyList(),
)

/** Zamanı gelince gösterilecek bildirim. `at` epoch saniyesi, `open` dokununca açılacak yer. */
@Serializable
data class Reminder(val id: String, val at: Long, val title: String, val text: String, val open: String? = null, val isSilent: Boolean = false)

/** Takip edilen bir programın yaklaşan yayını. */
@Serializable
data class FoundProgramme(val channel: MediaItem, val title: String, val start: Long, val end: Long) { val id get() = "${channel.id}-$start" }

/** Hangi bildirimin ne zaman çıkacağı. Saat ve ağ dışarıdan verilir. */
object AlertPlan {
    /** Gece uyandırmaz, sessizce görünür. */
    fun isNight(at: Long, zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochSecond(at).atZone(zone).hour !in 7..22
    private fun clock(at: Long, zone: ZoneId) = String.format(AppLanguage.locale, "%02d:%02d", Instant.ofEpochSecond(at).atZone(zone).hour, Instant.ofEpochSecond(at).atZone(zone).minute)

    /** `wasAlerted`: son saatlerde haber verildiyse az kalan yağmur için yeniden uyarmaz. */
    fun rain(spells: List<RainForecast.Spell>, lead: Lead, wasAlerted: Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault()) = spells.mapNotNull { spell ->
        val at = (spell.start - lead.seconds).let { if (it > now) it else if (!wasAlerted) now else return@mapNotNull null }
        val kind = if (spell.isSnow) tr("kar") else tr("yağmur")
        Reminder("yagmur-${spell.start}", at, if (spell.isSnow) tr("Kar yaklaşıyor") else tr("Yağmur yaklaşıyor"), tr("Saat {1} civarında {2} bekleniyor. Olasılık %{3}.", clock(spell.start, zone), kind, spell.chance), "hava", isNight(at, zone))
    }

    fun warnings(list: List<WeatherDetails.Warning>, lead: Lead, sent: Set<String>, now: Long, zone: ZoneId = ZoneId.systemDefault()) = list.filter { it.kind.name !in sent }.map { warning ->
        val at = maxOf(now, warning.start - lead.seconds)
        val time = if (warning.start > now) tr("Saat {1} civarında bekleniyor.", clock(warning.start, zone)) else tr("Şu an etkili.")
        Reminder("uyari-${warning.kind.name}", at, tr("{1} uyarısı", warning.kind.title), listOfNotNull(time, warning.measure?.plus("."), warning.kind.advice).joinToString(" "), "hava", isNight(at, zone))
    }

    fun match(match: SportsMatch, lead: Lead, channel: String?, now: Long, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
        val at = match.start - lead.seconds
        if (at <= now) return null
        val place = channel?.let { tr("\nKanal: {1}", it) } ?: match.broadcasters.joinToString { it.name }.ifEmpty { null }?.let { tr("\nOlası kanal: {1}", it) }.orEmpty()
        return Reminder("mac-${match.id}", at, match.title, tr("{1}, saat {2}{3}", match.league, clock(match.start, zone), place), "spor")
    }

    /** Yayın saati bilinmediği için o gün öğlen haber verilir, iki hafta öncesinden kurulur. */
    fun episodes(series: MediaItem, id: String, dates: List<EpisodeDate>, now: Long, zone: ZoneId = ZoneId.systemDefault()) = dates.mapNotNull { episode ->
        val day = try { LocalDate.parse(episode.day) } catch (_: java.time.DateTimeException) { return@mapNotNull null }
        val at = day.atTime(12, 0).atZone(zone).toEpochSecond()
        if (at !in now + 1..now + 14 * 86_400) return@mapNotNull null
        Reminder("bolum-$id-${episode.season}x${episode.number}", at, ProviderTitle.of(series.name).name, tr("Yeni bölüm bugün yayınlanıyor: {1}. sezon {2}. bölüm", episode.season, episode.number), "icerik:${series.id}")
    }

    private val clubs = mapOf("gs" to "Galatasaray", "fb" to "Fenerbahçe", "bjk" to "Beşiktaş", "ts" to "Trabzonspor")

    /** Takımların kısa adları yayın akışında geçmez. Çok kısa ad kabul edilmez. */
    fun followName(typed: String): String? = typed.trim().let { clubs[it.searchKey] ?: it }.takeIf { it.length >= 3 }
}
