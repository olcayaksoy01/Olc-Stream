package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MatchCenter
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.SportsKind
import com.olcayaksoy01.olcstream.core.SportsLeague
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.SportsMatch.State
import com.olcayaksoy01.olcstream.core.SportsTeam
import com.olcayaksoy01.olcstream.core.now
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.whole
import com.olcayaksoy01.olcstream.data.shownName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val clock = DateTimeFormatter.ofPattern("HH:mm")
private fun Long.local() = Instant.ofEpochSecond(this).atZone(ZoneId.systemDefault())
internal fun SportsMatch.dayTitle(): String = start.local().toLocalDate().let {
    when (it) { LocalDate.now() -> tr("Bugün"); LocalDate.now().plusDays(1) -> tr("Yarın"); LocalDate.now().minusDays(1) -> tr("Dün"); else -> it.format(DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)) }
}
/** Karttaki kısa tarih: "15 Oca Cum 20:00", "Bugün 20:00". */
internal fun SportsMatch.shortTime(): String {
    val day = start.local().toLocalDate()
    val name = when (day) { LocalDate.now() -> tr("Bugün"); LocalDate.now().plusDays(1) -> tr("Yarın"); LocalDate.now().minusDays(1) -> tr("Dün"); else -> day.format(DateTimeFormatter.ofPattern("d MMM EEE", AppLanguage.locale)) }
    return when { state() == State.Postponed -> tr("Ertelendi"); state() == State.Finished || !hasClock -> name; else -> "$name ${clockText()}" }
}
internal fun SportsMatch.clockText(): String = if (hasClock) start.local().format(clock) else tr("Saati belli değil")

@Composable
internal fun Small(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, modifier, color, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
internal fun SportsPageFrame(title: String, navigator: Navigator, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    TopBar(title, navigator::back) { actions() }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun Badge(url: String?, size: Int = 28) = AsyncImage(url?.let { "$it/small" }, null, Modifier.size(size.dp), contentScale = ContentScale.Fit)

@Composable
internal fun MatchRow(match: SportsMatch, channel: String?, first: Boolean = false, onClick: () -> Unit) = FramedCard(onClick = onClick, first = first) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val state = match.state()
        Row {
            Small("${match.league} · ${match.dayTitle()}", Modifier.weight(1f))
            when (state) {
                State.Playing -> Small(tr("Sürüyor"), color = MaterialTheme.colorScheme.error)
                State.Postponed -> Small(tr("Ertelendi"))
                State.Finished -> Small(tr("Bitti"))
                State.Waiting -> {}
            }
        }
        if (!match.hasSides) Row { Text(match.title, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text(match.clockText()) }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(match.home.name, Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Badge(match.home.badge)
            Text(if (state == State.Waiting || match.score == null) match.clockText() else match.score!!, fontWeight = FontWeight.Bold)
            Badge(match.away.badge)
            Text(match.away.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        }
        if (channel != null && state != State.Finished) Small(channel, color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SportsSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.sports.state.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SportsTeam>>(emptyList()) }
    var note by remember { mutableStateOf<String?>(null) }
    var league by remember { mutableStateOf<String?>(null) }
    var key by remember { mutableStateOf(state.key) }
    LaunchedEffect(text) {
        note = null
        results = emptyList()
        if (text.trim().length < 3) return@LaunchedEffect
        delay(700)
        try { results = app.sports.search(text.trim()); if (results.isEmpty()) note = tr("Takım bulunamadı. Aşağıdan ligini seçerek de bulabilirsin.") } catch (error: SourceException) { note = error.message }
    }
    LaunchedEffect(league) { league?.let { app.sports.load(it) } }
    LaunchedEffect(key) { delay(1_000); if (key.trim() != app.sports.state.value.key) app.sports.setKey(key) }
    SportsPageFrame(tr("Takımlar ve ligler"), navigator) {
        item("ara") { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Takım ara")) }, singleLine = true, shape = CardShape) }
        note?.let { item("not") { Small(it) } }
        fun teams(list: List<SportsTeam>, prefix: String) = items(list, { prefix + it.id }) { team ->
            FramedCard(onClick = { app.sports.toggle(team) }) {
                Badge(team.badge)
                Column(Modifier.weight(1f)) { Text(team.name); Small(team.leagues.mapNotNull { SportsLeague.known(it)?.name }.joinToString()) }
                Icon(if (state.isFavorite(team.id)) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (state.isFavorite(team.id)) tr("Takımlarımdan çıkar") else tr("Takımlarıma ekle"), tint = MaterialTheme.colorScheme.primary)
            }
        }
        teams(results, "sonuc")
        if (text.isEmpty()) {
            if (state.teams.isNotEmpty()) { item("benim") { ListTitle(tr("Takımlarım")) }; teams(state.teams, "benim") }
            item("lig") {
                Column {
                    ListTitle(tr("Ligden takım seç"))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(SportsLeague.all.filter { it.hasTeams }) { FilterChip(league == it.id, { league = if (league == it.id) null else it.id }, { Text(it.name) }, Modifier.tvFocus(ChipShape)) } }
                }
            }
            league?.let { id -> val list = app.sports.teams(id).filter { !state.isFavorite(it.id) }; if (list.isEmpty()) item("bekle") { Small(tr("Takımlar alınıyor")) } else teams(list, "lig") }
            leagues(app, state)
            item("anahtar") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ListTitle(tr("Maç merkezi"))
                    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Highlightly anahtarı")) }, singleLine = true, shape = CardShape)
                    Small(tr("Canlı skor, istatistik, tablo ve kadrolar Highlightly'den gelir. Ücretsiz anahtarını highlightly.net adresinden alıp bir kez eklemen yeterli."))
                }
            }
        }
    }
}

private enum class MatchPart(val title: String) { Channels(tr("Kanallar")), Statistics(tr("İstatistik")), Table(tr("Tablolar")), Today(tr("Bugün")), Lineups(tr("Kadrolar")) }

@Composable
fun MatchScreen(app: OlcStreamApp, navigator: Navigator, match: SportsMatch) {
    val state by app.sports.state.collectAsStateWithLifecycle()
    val key = state.key
    val gate = rememberAlertGate(app)
    val reminded by app.notifier.matches.collectAsStateWithLifecycle()
    var part by rememberSaveable { mutableStateOf(MatchPart.Channels) }
    var center by remember { mutableStateOf<MatchCenter?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var adds by rememberSaveable { mutableStateOf(false) }
    var wanted by rememberSaveable { mutableStateOf("") }
    val offered by produceState(emptyList<MediaItem>(), adds, wanted) {
        value = if (!adds || wanted.trim().length < 2) emptyList() else { delay(300); withContext(Dispatchers.Default) { app.library.catalog(MediaKind.Live).value.search(wanted, 30).filter { it.kind == MediaKind.Live } } }
    }
    LaunchedEffect(match.id) { app.sports.askChannels(match); app.sports.findChannels(match) }
    LaunchedEffect(key) {
        if (key.isEmpty()) return@LaunchedEffect
        val client = MatchCenter.Client(key)
        try {
            val id = client.find(match)
            if (id == null) { problem = tr("Bu maçın canlı bilgisi yok."); return@LaunchedEffect }
            // Günlük hak sınırlı olduğu için yalnızca maç sürerken iki dakikada bir yenilenir.
            while (true) { center = client.center(id); if (center?.isOver == true || match.state() != State.Playing) break; delay(120_000) }
        } catch (error: SourceException) { problem = error.message }
    }
    val table by produceState(emptyList<Pair<String, List<MatchCenter.Row>>>(), part, center?.id) { center?.takeIf { part == MatchPart.Table }?.let { value = quietly { MatchCenter.Client(key).standings(it.league, it.season) }.orEmpty() } }
    val lineups by produceState<List<MatchCenter.Lineup>?>(null, part, center?.id) { center?.takeIf { part == MatchPart.Lineups }?.let { value = quietly { MatchCenter.Client(key).lineups(it.id) }.orEmpty() } }
    SportsPageFrame(match.league, navigator) {
        item("skor") {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (match.hasSides) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Badge(match.home.badge, 64); Text(match.home.name, textAlign = TextAlign.Center) }
                    Text(center?.score ?: match.score?.takeIf { match.state() != State.Waiting } ?: if (match.hasSides) match.clockText() else match.title, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    if (match.hasSides) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Badge(match.away.badge, 64); Text(match.away.name, textAlign = TextAlign.Center) }
                }
                Small(listOfNotNull("${match.dayTitle()} ${match.clockText()}", center?.let { stateName(it.state) + (it.minute?.takeIf { _ -> !center!!.isOver }?.let { minute -> " $minute'" } ?: "") }, center?.penalties?.let { tr("Penaltılar {1}", it) }).joinToString(" · "))
            }
        }
        if (match.start > now()) item("hatirlat") {
            OutlinedButton({ gate { app.notifier.toggle(match) } }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(if (reminded.any { it.id == match.id }) tr("Hatırlatılacak") else tr("Hatırlat")) }
        }
        item("bolum") { LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(MatchPart.entries) { FilterChip(part == it, { part = it }, { Text(it.title) }, Modifier.tvFocus(ChipShape, first = it == MatchPart.Channels)) } } }
        if (part == MatchPart.Channels) {
            fun play(channel: MediaItem) = navigator.watch(channel)
            val programmes = state.channels[match.id].orEmpty().associate { it.first.id to it.second.title }
            val certain = state.certain(match)
            val named = (match.broadcasters.map { it.name } + state.listed[match.id]?.first.orEmpty().map { it.name } + match.foreignBroadcasters.map { it.name }).distinct()
            if (named.isNotEmpty()) item("yayincilar") { Column { ListTitle(tr("Eşleşen yayıncılar")); Small(named.joinToString(" · "), Modifier.padding(horizontal = 4.dp)) } }
            if (certain.isNotEmpty()) item("kesin") { ListTitle(tr("Maçı gösteren kanallar: {1}", certain.size)) }
            items(certain, { "k${it.id}" }) { channel ->
                val isAdded = state.added[match.id].orEmpty().any { it.id == channel.id }
                MatchChannel(app, channel, programmes[channel.id] ?: if (isAdded) tr("Sen ekledin") else null, if (isAdded) ({ app.sports.toggle(channel, match) }) else null) { play(channel) }
            }
            val likely = state.likely[match.leagueId].orEmpty().filter { channel -> certain.none { it.id == channel.id } }.take(30)
            if (match.broadcasters.isNotEmpty() || likely.isNotEmpty()) item("olasi") { ListTitle(if (likely.isEmpty()) tr("Olası kanal hesabında yok") else tr("Olası kanallar: {1}", likely.size)) }
            items(likely, { "o${it.id}" }) { channel -> MatchChannel(app, channel, null, null) { play(channel) } }
            if (certain.isEmpty() && likely.isEmpty()) item("yok") { Small(tr("Hesaplarında bu maçı gösteren kanal bulunamadı. Yayın akışı maça az kala dolar.")) }
            if (match.state() != State.Finished) {
                item("ekle") { OutlinedButton({ adds = !adds }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(if (adds) tr("Kanal eklemeyi kapat") else tr("Kanal ekle")) } }
                if (adds) {
                    item("eklenecek") { OutlinedTextField(wanted, { wanted = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Kanal ara")) }, singleLine = true, shape = CardShape) }
                    items(offered, { "e${it.id}" }) { channel -> MatchChannel(app, channel, if (certain.any { it.id == channel.id }) tr("Eklendi") else tr("Eklemek için dokun"), null) { app.sports.toggle(channel, match) } }
                }
            }
        } else if (part == MatchPart.Today) {
            val day = match.dayTitle()
            items(state.matches.filter { (it.leagueId in state.leagues || it.leagueId == match.leagueId || it.id == match.id) && it.dayTitle() == day }.sortedBy { it.start }, { "g${it.id}" }) { one -> DayRow(one, one.id == match.id) { if (one.id != match.id) navigator.open(Page.Match(one)) } }
            item("gunNotu") { Small(tr("Spor ayarlarında seçtiğin liglerin o günkü maçları.")) }
        } else if (key.isEmpty()) item("anahtar") { CountRow(tr("Ücretsiz anahtar ekle"), null) { navigator.open(Page.SportsSettings) } }
        else if (center == null) item("bekle") { Small(problem ?: tr("Maç bilgisi alınıyor")) }
        else when (part) {
            MatchPart.Statistics -> {
                if (center!!.statistics.isEmpty()) item("yok") { Small(tr("İstatistikler maç başlayınca gelir.")) }
                items(center!!.statistics) { StatisticRow(it) }
                item("olaylar") { ListTitle(tr("Olay akışı")) }
                if (center!!.events.isEmpty()) item("yok") { Small(tr("Henüz olay yok.")) }
                items(center!!.events) { event ->
                    FramedCard {
                        Text("${event.minute}'", Modifier.width(44.dp), fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) {
                            Text("${eventName(event.kind)}${event.player?.let { ", $it" } ?: ""}")
                            Small((if (event.isHome) match.home.name else match.away.name) + (event.other?.let { if (event.kind == "Substitution") tr(", çıkan {1}", it) else tr(", asist {1}", it) } ?: ""))
                        }
                    }
                }
                val next = state.matches.filter { it.leagueId == match.leagueId && it.id != match.id && it.state() == State.Waiting }.take(6)
                if (next.isNotEmpty()) item("siradaki") { ListTitle(tr("Sıradaki")) }
                items(next, { "s${it.id}" }) { one -> MatchRow(one, one.broadcasters.firstOrNull()?.name) { navigator.open(Page.Match(one)) } }
            }
            MatchPart.Table -> {
                if (table.isEmpty()) item("yok") { Small(tr("Puan tablosu alınıyor veya bu kupada tablo yok.")) }
                for ((name, rows) in table) {
                    item("t$name") { ListTitle(name) }
                    items(rows, { "$name${it.team}" }) { row ->
                        FramedCard {
                            Text("${row.position}", Modifier.width(26.dp))
                            Text(row.name, Modifier.weight(1f), fontWeight = if (row.team == center!!.homeId || row.team == center!!.awayId) FontWeight.Bold else FontWeight.Normal)
                            Small(tr("{1} maç, averaj {2}", row.played, row.difference))
                            Text("${row.points}", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            MatchPart.Lineups -> {
                if (lineups.isNullOrEmpty()) item("yok") { Small(if (lineups == null) tr("Kadrolar alınıyor") else tr("Kadrolar maça yaklaşık bir saat kala açıklanır.")) }
                items(lineups.orEmpty()) { team ->
                    FramedCard {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${team.team} ${team.formation}", fontWeight = FontWeight.Bold)
                            if (team.rows.size > 1) Pitch(team.rows) else Text(team.starters.joinToString("\n"), fontSize = 14.sp)
                            if (team.substitutes.isNotEmpty()) Small(tr("Yedekler: {1}", team.substitutes.joinToString()))
                        }
                    }
                }
            }
            MatchPart.Channels, MatchPart.Today -> {}
        }
    }
}

/** İlk on bir, sahadaki yerleriyle. Kaleci üstte. */
@Composable
private fun Pitch(rows: List<List<Pair<String, String>>>) = Column(Modifier.fillMaxWidth().background(Color(0xFF1A6B33), CardShape).padding(horizontal = 6.dp, vertical = 16.dp), Arrangement.spacedBy(14.dp)) {
    for (players in rows) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        for ((number, name) in players) Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Box(Modifier.size(32.dp).background(Color(0xFFFF9800), CircleShape), Alignment.Center) { Text(number.ifEmpty { "–" }, color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Text(name, color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun DayRow(match: SportsMatch, isCurrent: Boolean, onClick: () -> Unit) = FramedCard(onClick = onClick) {
    val weight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
    Text(if (match.hasSides) match.home.name else match.title, Modifier.weight(1f), fontWeight = weight, maxLines = 1, textAlign = if (match.hasSides) TextAlign.End else TextAlign.Start)
    Text(match.score?.takeIf { match.state() != State.Waiting } ?: match.clockText(), fontWeight = FontWeight.Bold)
    if (match.hasSides) Text(match.away.name, Modifier.weight(1f), fontWeight = weight, maxLines = 1)
}

/** Maçı veren kanal ve hangi hesaplarda olduğu. */
@Composable
private fun MatchChannel(app: OlcStreamApp, channel: MediaItem, note: String?, onRemove: (() -> Unit)?, onClick: () -> Unit) {
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val places = remember(live, channel.id, accounts) { val own = live.variants(channel).map { it.account }.distinct(); accounts.filter { it.id in own }.map { it.name } }
    FramedCard(onClick = onClick) {
        ChannelLogo(channel.artwork, channel.shownName)
        Column(Modifier.weight(1f)) {
            Text(channel.shownName)
            if (places.isNotEmpty()) Small(places.joinToString(" · "), color = MaterialTheme.colorScheme.primary)
            note?.let { Small(it) }
        }
        if (onRemove != null) BarButton(Icons.Rounded.Close, tr("Kanalı çıkar"), onClick = onRemove)
    }
}

@Composable
private fun StatisticRow(it: MatchCenter.Statistic) = Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    fun text(value: Double) = if (it.isShare) tr("%{1}", (value * 100).whole()) else if (value % 1 == 0.0) "${value.toInt()}" else String.format(AppLanguage.locale, "%.2f", value)
    Row { Text(text(it.home), fontWeight = FontWeight.Bold); Text(statisticName(it.name), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 14.sp); Text(text(it.away), fontWeight = FontWeight.Bold) }
    val (first, second) = MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val total = it.home + it.away
        val middle = if (total <= 0) size.width / 2 else (size.width * it.home / total).toFloat()
        drawLine(first, Offset(0f, size.height / 2), Offset(middle, size.height / 2), size.height, StrokeCap.Butt)
        drawLine(second, Offset(middle, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Butt)
    }
}

private val statisticNames = mapOf(
    "possession" to tr("Topla oynama"), "ball possession" to tr("Topla oynama"), "total shots" to tr("Şut"), "shots total" to tr("Şut"), "shots" to tr("Şut"),
    "shots on target" to tr("İsabetli şut"), "shots off target" to tr("İsabetsiz şut"), "blocked shots" to tr("Engellenen şut"), "shots accuracy" to tr("Şut isabeti"), "shots within penalty area" to tr("Ceza sahası içinden şut"),
    "shots outside penalty area" to tr("Ceza sahası dışından şut"), "corners" to tr("Korner"), "corner kicks" to tr("Korner"), "offsides" to tr("Ofsayt"), "fouls" to tr("Faul"),
    "yellow cards" to tr("Sarı kart"), "red cards" to tr("Kırmızı kart"), "goalkeeper saves" to tr("Kurtarış"), "saves" to tr("Kurtarış"), "total passes" to tr("Pas"),
    "passes total" to tr("Pas"), "successful passes" to tr("İsabetli pas"), "passes accuracy" to tr("Pas isabeti"), "pass accuracy" to tr("Pas isabeti"), "expected goals" to tr("Gol beklentisi"),
    "big chances" to tr("Net pozisyon"), "free kicks" to tr("Serbest vuruş"), "throw-ins" to tr("Taç"), "goal kicks" to tr("Aut"), "crosses" to (if (AppLanguage.current == AppLanguage.Turkish) "Orta" else tr("Ceza sahasına orta")),
    "tackles" to tr("Top kapma"), "interceptions" to tr("Pas arası"),
)
private fun statisticName(name: String) = statisticNames[name.lowercase(Locale.ROOT)] ?: name

private val eventNames = mapOf(
    "Goal" to tr("Gol"), "Own Goal" to tr("Kendi kalesine"), "Penalty" to tr("Penaltı golü"), "Missed Penalty" to tr("Kaçan penaltı"), "Yellow Card" to tr("Sarı kart"),
    "Red Card" to tr("Kırmızı kart"), "Substitution" to tr("Oyuncu değişikliği"), "VAR Goal Confirmed" to tr("VAR: Gol geçerli"), "VAR Goal Cancelled" to tr("VAR: Gol iptal"), "VAR Goal Cancelled - Offside" to tr("VAR: Ofsayt, gol iptal"),
    "VAR Penalty" to tr("VAR: Penaltı"), "VAR Penalty Cancelled" to tr("VAR: Penaltı iptal"),
)
private fun eventName(name: String) = eventNames[name] ?: name

private fun stateName(state: String) = when (state) {
    "Not started" -> tr("Başlamadı")
    "First half" -> tr("İlk yarı")
    "Half time" -> tr("Devre arası")
    "Second half" -> tr("İkinci yarı")
    "Extra time" -> tr("Uzatmalar")
    "Break time" -> tr("Ara")
    "Penalties" -> tr("Penaltılar")
    "Finished", "Finished after penalties", "Finished after extra time" -> tr("Bitti")
    "Postponed" -> tr("Ertelendi")
    "Cancelled" -> tr("İptal edildi")
    "Abandoned" -> tr("Yarıda kaldı")
    "Awarded" -> tr("Hükmen")
    "Suspended", "Interrupted" -> tr("Durdu")
    else -> state
}
