package com.olcayaksoy01.olcstream.widget
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Notifier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal val all: Array<Widget> = arrayOf(
    NewFilmsWidget(), NewSeriesWidget(), ResumeWidget(), ChannelsWidget(), SuggestWidget(), FreeFilmsWidget(), RadioWidget(), PlayingWidget(), ShortcutsWidget(), CalendarWidget(), TeamWidget(),
    WeatherWidget(), HoursWidget(), DaysWidget(), FactsWidget(), SkyWidget(), NowWidget(), DayListWidget(), ForecastWidget(), HourFactsWidget(), RainWidget(), RadarWidget(), SunWidget(), MoonWidget(), TideWidget(), StormWidget())

private const val TITLE = 30f

private fun Pen.title(text: String) { line(text, 14f, 10f, 13f, true, accent) }
internal fun Pen.empty(title: String, text: String, place: String = "sekme:Home"): Face {
    ground(); title(title)
    block(text, 14f, 36f, 13f, width - 28, ((height - 44) / 17).toInt().coerceAtLeast(1), color = faint)
    return Face(this, Press.Open(place))
}

private class Card(val name: String, val artwork: String?, val place: String, val fraction: Float? = null)

/** Yan yana afişler. Boya göre iki ile sekiz arası içerik sığar. */
private suspend fun Pen.posters(app: OlcStreamApp, title: String, cards: List<Card>): Face {
    val columns = (width / 92).toInt().coerceIn(1, 4)
    val rows = ((height - TITLE) / 130).toInt().coerceIn(1, 2)
    val shown = cards.take(columns * rows)
    val images = Widget.images(app, shown.map { it.artwork })
    ground(); title(title)
    val (w, h) = (width - 20) / columns to (height - TITLE - 10) / rows
    shown.forEachIndexed { index, card ->
        val (x, y) = 10 + index % columns * w + 3 to TITLE + index / columns * h + 3
        val (cw, ch) = w - 6 to h - 6
        box(x, y, cw, ch, alpha(accent, 0.25f))
        images[index]?.let { picture(it, x, y, cw, ch) }
        shade(x, y + ch * 0.5f, cw, ch * 0.5f)
        block(card.name, x + 6, y + ch - (if (ch > 90) 34 else 20), 11.5f, cw - 12, if (ch > 90) 2 else 1, true, -1)
        card.fraction?.let { box(x + 6, y + ch - 5, cw - 12, 2.5f, 0x66FFFFFF, 2f); box(x + 6, y + ch - 5, (cw - 12) * it, 2.5f, accent, 2f) }
    }
    return Face(this, Press.Open("sekme:Home"), shown.map { Press.Open(it.place) }, columns, hasTitle = true)
}

private fun MediaItem.card() = Card(ProviderTitle.of(name).name, artwork, Notifier.linkTo(this))

class NewFilmsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face = app.library.catalog(MediaKind.Movie).value.newest.take(8).ifEmpty { return pen.empty(tr("Son eklenen filmler"), tr("Hesabını ekleyince yeni filmler burada görünür.")) }.let { pen.posters(app, tr("Son eklenen filmler"), it.map(MediaItem::card)) }
}
class NewSeriesWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face = app.library.catalog(MediaKind.Series).value.newest.take(8).ifEmpty { return pen.empty(tr("Son eklenen diziler"), tr("Hesabını ekleyince yeni diziler burada görünür.")) }.let { pen.posters(app, tr("Son eklenen diziler"), it.map(MediaItem::card)) }
}
class ResumeWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face = app.library.progress.value.filter { !it.isFinished }.take(8).ifEmpty { return pen.empty(tr("İzlemeye devam et"), tr("Yarım bıraktığın film ve diziler burada görünür.")) }
        .let { list -> pen.posters(app, tr("İzlemeye devam et"), list.map { Card(ProviderTitle.of(it.item.name).name, it.item.artwork, Notifier.linkTo(it.item), it.fraction) }) }
}
class SuggestWidget : Widget() {
    /** Öneriler her yenilemede değişir. Aynı saat içinde yeniden çizilirse aynı kalır. */
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val random = Random(System.currentTimeMillis() / 3_600_000)
        val cards = listOf(MediaKind.Movie, MediaKind.Series).flatMap { kind -> app.library.catalog(kind).value.newest.filter { it.artwork != null }.take(400).shuffled(random).take(4) }.shuffled(random)
        return if (cards.isEmpty()) pen.empty(tr("Ne izlesem?"), tr("Hesabını ekleyince öneriler burada görünür.")) else pen.posters(app, tr("Ne izlesem?"), cards.map(MediaItem::card))
    }
}
class FreeFilmsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        quietly { app.library.refreshFilms(emptySet()) }
        val films = app.library.newFilms.value.take(8)
        return if (films.isEmpty()) pen.empty(tr("Yeni ücretsiz filmler"), tr("Yapımcıların ücretsiz yayınladığı filmler burada görünür."), "ucretsiz") else pen.posters(app, tr("Yeni ücretsiz filmler"), films.map { Card(it.title, "https://i.ytimg.com/vi/${it.id}/hqdefault.jpg", "ucretsiz") })
    }
}

/** Satır satır liste: logo, ad ve sağdaki kısa yazı. */
private suspend fun Pen.rows(app: OlcStreamApp, title: String, rows: List<Triple<String, String?, String?>>, presses: List<Press>, press: Press): Face {
    val count = ((height - TITLE - 8) / 44).toInt().coerceIn(1, 4)
    val columns = if (width > 260) 2 else 1
    val shown = rows.take(count * columns)
    val lines = (shown.size + columns - 1) / columns
    val images = Widget.images(app, shown.map { it.second }, 128)
    ground(); title(title)
    val (w, h) = (width - 20) / columns to (height - TITLE - 8) / lines
    shown.forEachIndexed { index, (name, _, detail) ->
        val (x, y) = 10 + index % columns * w + 2 to TITLE + index / columns * h + 2
        val middle = y + (h - 4) / 2
        box(x, y, w - 4, h - 4, alpha(ink, 0.07f))
        val image = images[index]
        if (image != null) { box(x + 6, middle - 15, 30f, 30f, alpha(-1, 0.9f), 8f); picture(image, x + 8, middle - 13, 26f, 26f, 6f, fits = true) }
        else { dot(x + 21, middle, 15f, alpha(accent, 0.3f)); line(name.take(1).uppercase(AppLanguage.locale), x + 21, middle - 9, 14f, true, align = Paint.Align.CENTER, width = 20f) }
        line(name, x + 44, middle - if (detail == null) 9 else 15, 13.5f, true, width = w - 56)
        if (detail != null) line(detail, x + 44, middle + 2, 11f, color = faint, width = w - 56)
    }
    return Face(this, press, presses.take(shown.size), columns, hasTitle = true)
}

class ChannelsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val channels = (app.library.favorites.value.filter { it.kind == MediaKind.Live } + app.library.recentChannels.value).distinctBy { it.id }.take(8)
        if (channels.isEmpty()) return pen.empty(tr("Kanallarım"), tr("Favori ve son izlediğin kanallar burada görünür."), "sekme:Live")
        return pen.rows(app, tr("Kanallarım"), channels.map { Triple(it.name, it.artwork, null) }, channels.map { Press.Open(Notifier.linkTo(it)) }, Press.Open("sekme:Live"))
    }
}

class RadioWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val playing = app.radio.state.value
        val stations = (app.library.favoriteStations.value).take(8)
        if (stations.isEmpty()) return pen.empty(tr("Radyo"), tr("Uygulamada favorilere eklediğin radyolar burada görünür, dokununca uygulama açılmadan çalar."), "sekme:Radio")
        return pen.rows(app, tr("Radyo"), stations.map { Triple(it.name, it.logo, if (it.id == playing.station?.id) if (playing.isPlaying) playing.song ?: tr("Çalıyor, durdurmak için dokun") else if (playing.isLoading) tr("Açılıyor") else tr("Duraklatıldı") else null) },
            stations.map { if (it.id == playing.station?.id) Press.Toggle else Press.Station(it.id) }, Press.Open("sekme:Radio"))
    }
}

/** Çalan radyo. Alt yarısında önceki, çal/durdur ve sonraki düğmeleri durur. */
class PlayingWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val state = app.radio.state.value
        val favorites = app.library.favoriteStations.value
        val station = state.station ?: favorites.firstOrNull() ?: return pen.empty(tr("Şimdi çalan"), tr("Radyo açınca çalan şarkı burada görünür."), "sekme:Radio")
        val image = images(app, listOf(station.logo)).first()
        val canSkip = favorites.any { it.id != station.id }
        with(pen) {
            ground(); line(tr("Şimdi çalan"), 14f, 10f, 13f, true, accent)
            val bottom = height - 42
            val size = minOf(bottom - 36, width * 0.34f, 90f).coerceAtLeast(24f).let { if (isSmall) minOf(it, 40f) else it }
            box(14f, 32f, size, size, alpha(accent, 0.25f)); image?.let { picture(it, 14f, 32f, size, size, fits = true) }
            val x = 24 + size
            val lines = if (bottom - 32 > 54) 2 else 1
            val y = block(state.song ?: station.name, x, 32f, 14f, width - x - 12, lines, true)
            if (state.song != null && y + 15 < bottom) line(station.name, x, y, 12f, color = faint)
            fun sign(text: String, place: Int) { dot(width * (place * 2 + 1) / 6, bottom + 18, 16f, alpha(accent, 0.18f)); line(text, width * (place * 2 + 1) / 6, bottom + 9, 15f, true, align = Paint.Align.CENTER, width = 34f) }
            if (canSkip) sign("«", 0)
            // Resim yazıya dönüşmesin diye düz işaretler çizilir.
            sign(if (state.isPlaying) "❚❚" else "▶\uFE0E", 1)
            if (canSkip) sign("»", 2)
        }
        val open = Press.Open("sekme:Radio")
        val play = if (state.station == null) Press.Station(station.id) else Press.Toggle
        return Face(pen, open, listOf(open, open, open, if (canSkip) Press.Skip(-1) else play, play, if (canSkip) Press.Skip(1) else play), 3)
    }
}

class ShortcutsWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face = with(pen) {
        val all = listOf(Triple(tr("Canlı TV"), "📺", "sekme:Live"), Triple(tr("Filmler"), "🎬", "sekme:Movie"), Triple(tr("Diziler"), "🍿", "sekme:Series"), Triple(tr("Radyo"), "📻", "sekme:Radio"), Triple(tr("Hava"), "⛅", "hava"), Triple(tr("Spor"), "⚽", "spor"), Triple(tr("Keşfet"), "🧭", "sekme:Discover"), Triple(tr("Takvim"), "📅", "takvim"))
        val columns = if (isSmall) 2 else 4
        val shown = all.take(if (isTall && !isSmall) 8 else 4)
        val lines = shown.size / columns
        ground()
        val (w, h) = (width - 16) / columns to (height - 16) / lines
        shown.forEachIndexed { index, (name, symbol, _) ->
            val (x, y) = 8 + index % columns * w + 3 to 8 + index / columns * h + 3
            box(x, y, w - 6, h - 6, alpha(accent, 0.18f), 16f)
            line(symbol, x + (w - 6) / 2, y + h / 2 - 26, 22f, align = Paint.Align.CENTER, width = w)
            line(name, x + (w - 6) / 2, y + h / 2 + 4, 12.5f, true, align = Paint.Align.CENTER, width = w - 12)
        }
        Face(this, Press.Open("sekme:Home"), shown.map { Press.Open(it.third) }, columns)
    }
}

class CalendarWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val today = LocalDate.now()
        val titles = app.extras.titles.value
        val episodes = app.notifier.followedSeries().take(12).flatMap { series ->
            val info = titles.info(series) ?: return@flatMap emptyList()
            quietly { titles.guide.episodeDates(info.id) }.orEmpty().filter { it.day >= today.toString() }.map { it.day to "${ProviderTitle.of(series.name).name}  ${it.season}x${it.number}" }
        }
        val zone = ZoneId.systemDefault()
        val reminders = app.notifier.reminders.value.map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString() to it.title }
        // Telefonun takvimi, izin verildiyse. Uygulamanın eklediği bölümler yukarıda zaten var.
        val own = app.calendar.ahead(14).map { it.day.toString() to (it.start?.atZone(zone)?.format(DateTimeFormatter.ofPattern("HH:mm  ")).orEmpty() + it.title) }
        val entries = (episodes + reminders + own).filter { it.first >= today.toString() }.distinct().sortedBy { it.first }
        with(pen) {
            ground()
            line(today.format(DateTimeFormatter.ofPattern("EEEE", AppLanguage.locale)).uppercase(AppLanguage.locale), 14f, 12f, 12f, true, accent)
            var y = line(today.dayOfMonth.toString() + " " + today.format(DateTimeFormatter.ofPattern("MMMM", AppLanguage.locale)), 14f, 26f, 22f, true) + 4
            if (entries.isEmpty()) block(tr("Takvimindeki kayıtlar, takip ettiğin dizilerin yeni bölümleri ve kurduğun hatırlatmalar burada görünür."), 14f, y, 12f, width - 28, 4, color = faint)
            for ((day, name) in entries) {
                if (y > height - 36) break
                val date = LocalDate.parse(day)
                line(if (date == today) tr("Bugün") else if (date == today.plusDays(1)) tr("Yarın") else date.format(DateTimeFormatter.ofPattern("d MMM EEE", AppLanguage.locale)), 14f, y, 10.5f, color = accent)
                y = line(name, 14f, y + 13, 13f, true) + 3
            }
        }
        return Face(pen, Press.Open("takvim"))
    }
}

class TeamWidget : Widget() {
    override suspend fun draw(app: OlcStreamApp, pen: Pen): Face {
        val team = app.sports.state.value.teams.firstOrNull() ?: return pen.empty(tr("Favori takım"), tr("Spor sayfasında takımını seçince maçları burada görünür."), "spor")
        app.sports.refresh(); withTimeoutOrNull(5_500) { app.sports.settle() }
        val now = System.currentTimeMillis() / 1000
        val own = app.sports.state.value.matches.filter { it.home.id == team.id || it.away.id == team.id }.sortedBy { it.start }
        val next = own.firstOrNull { it.start > now - 2 * 3600 && it.home.score == null } ?: own.firstOrNull { it.start > now - 2 * 3600 }
        val last = own.lastOrNull { it.start < now && it.home.score != null && it !== next }
        val match = next ?: last ?: return pen.empty(team.name, tr("Yakında maçı görünmüyor."), "spor")
        val badges = images(app, listOf(match.home.badge, match.away.badge), 160)
        with(pen) {
            ground()
            line(match.league, 14f, 10f, 12f, true, accent)
            val size = minOf(54f, height * 0.3f)
            val y = 34f
            for ((index, side) in listOf(match.home, match.away).withIndex()) {
                val x = if (index == 0) width * 0.22f else width * 0.78f
                badges[index]?.let { picture(it, x - size / 2, y, size, size, 4f, fits = true) } ?: dot(x, y + size / 2, size / 2, alpha(accent, 0.3f))
                line(side.name, x, y + size + 5, 12f, true, width = width * 0.4f, align = Paint.Align.CENTER)
            }
            val moment = Instant.ofEpochSecond(match.start).atZone(ZoneId.systemDefault())
            line(if (match.home.score != null) "${match.home.score} - ${match.away.score}" else moment.format(DateTimeFormatter.ofPattern("HH:mm")), width / 2, y + size / 2 - 12, 19f, true, width = width * 0.3f, align = Paint.Align.CENTER)
            line(moment.format(DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)), width / 2, y + size + 23, 12f, color = faint, width = width - 24, align = Paint.Align.CENTER)
            if (last != null && last !== match && height > y + size + 62) line(tr("Son maç: {1} {2} - {3} {4}", last.home.name, last.home.score, last.away.score, last.away.name), width / 2, height - 26, 11.5f, color = faint, width = width - 24, align = Paint.Align.CENTER)
        }
        return Face(pen, Press.Open("spor"))
    }
}

/** Radyo widget'ının düğmeleri. */
class WidgetActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.app
        val id = intent.getStringExtra("radyo")
        intent.getStringExtra("sec")?.let { name ->
            Widget.turns(context).edit().putInt(name, intent.getIntExtra("deger", 0)).apply()
            Widget.refresh(app, ForecastWidget(), HourFactsWidget())
            return
        }
        val waiting = goAsync()
        app.library.scope.launch {
            try {
                app.library.isReady.first { it }
                val state = app.radio.state.value
                val step = intent.getIntExtra("adim", 0)
                val favorites = app.library.favoriteStations.value
                if (step != 0 && favorites.isNotEmpty()) {
                    val place = favorites.indexOfFirst { it.id == state.station?.id }
                    app.radio.play(favorites[if (place < 0) 0 else (place + step).mod(favorites.size)])
                } else if (id == null && state.station != null) app.radio.toggle()
                else (app.library.favoriteStations.value.firstOrNull { it.id == id } ?: app.library.favoriteStations.value.firstOrNull())?.let(app.radio::play)
            } finally { waiting.finish() }
        }
    }
}
