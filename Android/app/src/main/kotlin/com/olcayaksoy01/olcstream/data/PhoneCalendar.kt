package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.SportsTeam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** Telefondaki bütün takvimler. Kayıtlar yalnızca ekranda gösterilir, hiçbir yere gönderilmez. */
class PhoneCalendar(private val context: Context) {
    /** `start`: bütün gün süren kayıtta boştur. */
    data class Entry(val title: String, val calendar: String, val color: Int, val day: LocalDate, val start: Instant?)

    private val preferences = context.getSharedPreferences("takvim", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    val isAllowed get() = PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var addsEpisodes: Boolean
        get() = preferences.getBoolean("takvimeBolumEkle", false)
        set(value) = preferences.edit().putBoolean("takvimeBolumEkle", value).apply()

    /** Ayın kayıtları, güne göre. Uygulamanın eklediği bölümler sayfada zaten vardır. */
    suspend fun month(month: YearMonth): Map<LocalDate, List<Entry>> =
        read(month.atDay(1), month.plusMonths(1).atDay(1)).sortedWith(compareBy({ it.start != null }, { it.start })).groupBy { it.day }

    suspend fun ahead(days: Long): List<Entry> = LocalDate.now().let { read(it, it.plusDays(days)) }.filter { it.start == null || it.start > Instant.now().minusSeconds(3600) }.sortedWith(compareBy({ it.day }, { it.start }))

    /** Takvimlerdeki maçlar, önümüzdeki iki ay. */
    suspend fun matches(teams: List<SportsTeam>): List<Entry> {
        val today = LocalDate.now()
        return read(today, today.plusMonths(2)).filter { (it.start == null || it.start > Instant.now()) && SportsMatch.isMatch(it.title, it.calendar, teams) }
            .distinctBy { listOf(it.title, it.start ?: it.day) }.sortedWith(compareBy({ it.day }, { it.start }))
    }

    private suspend fun read(from: LocalDate, until: LocalDate): List<Entry> = withContext(Dispatchers.IO) {
        if (!isAllowed) return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        // Bütün gün süren kayıtlar UTC ile yazılır, kenardaki günler kaçmasın diye bir gün geniş bakılır.
        val uri = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, until.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val own = preferences.getLong("takvimKimligi", -1)
        val found = ArrayList<Entry>()
        try {
            resolver.query(uri, arrayOf(Instances.TITLE, Instances.CALENDAR_DISPLAY_NAME, Instances.DISPLAY_COLOR, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.CALENDAR_ID), null, null, null)?.use { row ->
                while (row.moveToNext()) {
                    if (row.getLong(6) == own) continue
                    val isAllDay = row.getInt(5) == 1
                    val place = if (isAllDay) ZoneOffset.UTC else zone
                    val begin = Instant.ofEpochMilli(row.getLong(3))
                    val first = begin.atZone(place).toLocalDate()
                    // Gece yarısı biten kayıt ertesi güne taşmaz.
                    val last = maxOf(first, Instant.ofEpochMilli(maxOf(row.getLong(4) - 1, row.getLong(3))).atZone(place).toLocalDate())
                    var day = maxOf(first, from)
                    while (day <= last && day < until) {
                        found += Entry(row.getString(0)?.ifBlank { null } ?: tr("Adsız"), row.getString(1).orEmpty(), row.getInt(2), day, begin.takeIf { !isAllDay && day == first })
                        day = day.plusDays(1)
                    }
                }
            }
        } catch (_: SecurityException) { }
        found
    }

    /** Bölümleri uygulamanın kendi takvimine yazar, öteki takvimlere dokunmaz. `isComplete` değilse eksik kalan dizilerin kayıtları silinmez. */
    suspend fun write(episodes: List<Pair<String, LocalDate>>, isComplete: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (!isAllowed) return@withContext false
        try {
            val target = ownCalendar() ?: return@withContext false
            val today = LocalDate.now()
            val missing = episodes.filter { it.second >= today && it.second < today.plusYears(2) }.toMutableSet()
            resolver.query(Events.CONTENT_URI, arrayOf(Events._ID, Events.TITLE, Events.DTSTART), "${Events.CALENDAR_ID} = ? AND ${Events.DTSTART} >= ?", arrayOf("$target", "${today.utc}"), null)?.use { row ->
                while (row.moveToNext()) {
                    val isKnown = missing.remove(row.getString(1).orEmpty() to Instant.ofEpochMilli(row.getLong(2)).atZone(ZoneOffset.UTC).toLocalDate())
                    if (!isKnown && isComplete) resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, row.getLong(0)), null, null)
                }
            }
            for ((title, day) in missing) resolver.insert(Events.CONTENT_URI, ContentValues().apply {
                put(Events.CALENDAR_ID, target); put(Events.TITLE, title); put(Events.DTSTART, day.utc); put(Events.DTEND, day.plusDays(1).utc)
                put(Events.ALL_DAY, 1); put(Events.EVENT_TIMEZONE, "UTC"); put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
            })
            true
        } catch (_: SecurityException) { false } catch (_: IllegalArgumentException) { false }
    }

    /** Yalnızca uygulamanın açtığı takvimi siler. */
    suspend fun removeOwnCalendar(): Boolean = withContext(Dispatchers.IO) {
        val id = preferences.getLong("takvimKimligi", -1)
        if (id < 0) return@withContext true
        try {
            resolver.delete(ContentUris.withAppendedId(Calendars.CONTENT_URI.asOwner(), id), "${Calendars.ACCOUNT_NAME} = ?", arrayOf(NAME))
            preferences.edit().remove("takvimKimligi").apply()
            true
        } catch (_: SecurityException) { false } catch (_: IllegalArgumentException) { false }
    }

    private fun ownCalendar(): Long? {
        val saved = preferences.getLong("takvimKimligi", -1)
        if (saved >= 0) resolver.query(ContentUris.withAppendedId(Calendars.CONTENT_URI, saved), arrayOf(Calendars.ACCOUNT_NAME), null, null, null)?.use { if (it.moveToFirst() && it.getString(0) == NAME) return saved }
        val made = resolver.insert(Calendars.CONTENT_URI.asOwner(), ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, NAME); put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL); put(Calendars.NAME, NAME); put(Calendars.CALENDAR_DISPLAY_NAME, NAME)
            put(Calendars.CALENDAR_COLOR, 0xFFAF52DE.toInt()); put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, NAME)
            put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1)
        }) ?: return null
        return ContentUris.parseId(made).also { preferences.edit().putLong("takvimKimligi", it).apply() }
    }

    private val LocalDate.utc get() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Hesaba bağlı olmayan takvimi yalnızca "eşitleyen" açıp silebilir. */
    private fun android.net.Uri.asOwner() = buildUpon().appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, NAME).appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()

    companion object {
        const val NAME = "Olc Stream"
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
    }
}
