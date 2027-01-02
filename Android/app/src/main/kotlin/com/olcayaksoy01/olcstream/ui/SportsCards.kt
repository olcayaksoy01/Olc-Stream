package com.olcayaksoy01.olcstream.ui
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SportsMotorsports
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.SportsTennis
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SportsKind
import com.olcayaksoy01.olcstream.core.SportsLeague
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.SportsMatch.State
import com.olcayaksoy01.olcstream.core.SportsTeam
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.PhoneCalendar
import com.olcayaksoy01.olcstream.data.SportsState
import com.olcayaksoy01.olcstream.data.shownName
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val MatchShape = RoundedCornerShape(18.dp)
private val SmallShape = RoundedCornerShape(12.dp)
private val LineShape = RoundedCornerShape(10.dp)
private val Night = Color(0xFF14214D)

private val SportsKind.icon get() = when (this) {
    SportsKind.Football -> Icons.Rounded.SportsSoccer
    SportsKind.Basketball -> Icons.Rounded.SportsBasketball
    SportsKind.Motor -> Icons.Rounded.SportsMotorsports
    SportsKind.Tennis -> Icons.Rounded.SportsTennis
}
private val SportsKind.color get() = when (this) {
    SportsKind.Football -> Color(0xFF216B42)
    SportsKind.Basketball -> Color(0xFF995421)
    SportsKind.Motor -> Color(0xFF991F24)
    SportsKind.Tennis -> Color(0xFF5C701A)
}

/** Takımın kendi rengi. Beyaz yazı okunsun diye biraz koyulaşır. */
private fun SportsState.color(team: String): Color? = teams.firstOrNull { it.id == team }?.color?.takeIf { it.startsWith("#") }?.drop(1)?.toIntOrNull(16)
    ?.let { Color(((it shr 16) and 0xFF) * 3 / 4, ((it shr 8) and 0xFF) * 3 / 4, (it and 0xFF) * 3 / 4) }

/** "Spor radarı": takımların maçları, bugünün canlı maçları, sonuçlar ve hangi kanalda oldukları. */
@Composable
fun SportsScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.sports.state.collectAsStateWithLifecycle()
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf<SportsKind?>(null) }
    LaunchedEffect(Unit) { while (true) { app.sports.refresh(); delay(5 * 60_000) } }
    LaunchedEffect(live, state.matches.size) { app.sports.findChannels(); app.sports.askChannels() }
    // Listeler yalnızca maçlar veya seçim değişince yeniden süzülür.
    val lists = remember(state.matches, state.teams, state.leagues, kind) {
        fun List<SportsMatch>.chosen() = filter { kind == null || it.kind == kind }
        val (playing, today) = state.today.chosen().partition { it.state() == State.Playing }
        Lists(state.own.take(8), playing.take(12), today.take(20), state.results, state.later.chosen().take(12), state.others.size)
    }
    val kinds = remember(state.leagues) { SportsKind.entries.filter { kind -> state.leagues.any { SportsLeague.known(it)?.kind == kind } } }
    val isTv = LocalIsTv.current
    val list = rememberLazyListState()
    ReturnsToTop(navigator, list)
    // Kartlar ağırdır, televizyonda bölümler birer birer kurulur.
    val shown = growing(10, 2, isReturning = list.firstVisibleItemIndex > 0)
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Spor radarı"), navigator::back) {
            if (state.isLoading) Busy() else BarButton(Icons.Rounded.Refresh, tr("Yenile")) { app.sports.refresh(isForced = true) }
            BarButton(Icons.Rounded.Tune, tr("Spor ayarları")) { navigator.open(Page.SportsSettings) }
        }
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            var count = 0
            fun part(key: String, content: @Composable () -> Unit) { if (count++ < shown) item(key) { content() } }
            fun row(key: String, title: String?, matches: List<SportsMatch>, tile: @Composable (SportsMatch) -> Unit) {
                if (matches.isEmpty()) return
                part(key) {
                    Column {
                        if (title != null) ShelfTitle(title)
                        LazyRow(state = returningRow(navigator), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(matches, { it.id }) { tile(it) } }
                    }
                }
            }
            // Üstteki satır boşken de durur: sonradan eklenirse liste eskisine tutunur, sayfa aşağı kaymış görünür.
            if (lists.own.isEmpty() && state.teams.isNotEmpty()) part("ust") { Spacer(Modifier.height(1.dp)) }
            if (lists.own.isNotEmpty()) row("ust", null, lists.own) { match -> Tile(app, navigator, state, match, 250.dp, first = match.id == lists.own[0].id) { BigCard(state, match) } }
            else if (state.teams.isEmpty()) part("ust") {
                FramedCard(Modifier.padding(horizontal = 16.dp), onClick = { navigator.open(Page.SportsSettings) }, first = true) {
                    Icon(Icons.Rounded.SportsSoccer, null, Modifier.size(36.dp), MaterialTheme.colorScheme.primary)
                    Column { Text(tr("Favori takımını seç"), fontWeight = FontWeight.Bold); Small(tr("Sıradaki maçları ve son sonuçları burada görünür.")) }
                }
            }
            part("takimlar") {
                Column {
                    ShelfTitle(tr("Favori takımlar"))
                    LazyRow(state = returningRow(navigator), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { TeamCircle(tr("Takım ekle"), { navigator.open(Page.SportsSettings) }, first = lists.own.isEmpty() && state.teams.isNotEmpty()) { Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary) } }
                        items(state.teams, { it.id }) { team -> TeamCircle(team.name, { navigator.open(Page.Matches(team = team)) }) { Badge(team.badge, 46) } }
                    }
                }
            }
            row("sonuc", tr("Son sonuçlar"), lists.results) { match -> Tile(app, navigator, state, match, 176.dp) { SmallCard(state, match) } }
            part("dal") {
                Column {
                    ShelfTitle(tr("Spora göre göz at"))
                    LazyRow(state = returningRow(navigator), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(false, { navigator.open(Page.Leagues) }, { Text(tr("Sporlar ve ligler")) }, Modifier.tvFocus(ChipShape)) }
                        item { FilterChip(kind == null, { kind = null }, { Text(tr("Hepsi")) }, Modifier.tvFocus(ChipShape)) }
                        items(kinds) { chip ->
                            Row(Modifier.tap(ChipShape) { kind = chip }.background(chip.color.copy(alpha = if (kind == chip) 1f else 0.45f), ChipShape).height(34.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                Icon(chip.icon, null, Modifier.size(16.dp), Color.White)
                                Text(chip.title, color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            row("simdi", tr("Şu an canlı"), lists.playing) { match -> Tile(app, navigator, state, match, 250.dp, isLive = true) { BigCard(state, match) } }
            row("bugun", tr("Bugün canlıda"), lists.today) { match -> Tile(app, navigator, state, match, 230.dp) { TodayCard(match) } }
            row("sonra", tr("Kaçırma"), lists.later) { match -> Tile(app, navigator, state, match, 176.dp) { SmallCard(state, match) } }
            if (lists.count > 0) part("hepsi") { CountRow(tr("Diğer maçlar"), lists.count, Modifier.padding(horizontal = 16.dp)) { navigator.open(Page.Matches()) } }
            else if (state.matches.isEmpty()) part("bos") { Small(state.problem ?: if (state.isLoading) tr("Maçlar alınıyor") else tr("Seçtiğin liglerde yakında maç yok."), Modifier.padding(horizontal = 16.dp)) }
            part("lig") {
                Column {
                    ShelfTitle(tr("Lige göre göz at"))
                    LazyRow(state = returningRow(navigator), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.leagues.mapNotNull(SportsLeague::known), { it.id }) { league ->
                            Row(Modifier.tap(CircleShape) { navigator.open(Page.Matches(league)) }.background(league.kind.color, CircleShape).height(40.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                                Icon(league.kind.icon, null, Modifier.size(18.dp), Color.White)
                                Text(league.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            if (!isTv) part("takvim") { CalendarMatches(app, state.teams) }
            part("kaynak") { Small(tr("Maçlar TheSportsDB'den gelir, skor canlı değildir. Yayıncı bilgisi 2026-2027 sezonuna göredir."), Modifier.padding(horizontal = 16.dp)) }
        }
    }
}

/** Telefonun takvimindeki maçlar. */
@Composable
private fun CalendarMatches(app: OlcStreamApp, teams: List<SportsTeam>) {
    val phone = app.calendar
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(phone.isAllowed) }
    var isRefused by remember { mutableStateOf(false) }
    var visit by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { isAllowed = phone.isAllowed; visit++; onPauseOrDispose { } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { isAllowed = phone.isAllowed; isRefused = !isAllowed; visit++ }
    val matches by produceState(emptyList<PhoneCalendar.Entry>(), teams, isAllowed, visit) { value = if (isAllowed) phone.matches(teams) else emptyList() }
    Column {
        ShelfTitle(tr("Takvimindeki maçlar"))
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(MaterialTheme.colorScheme.surfaceContainer, MatchShape).padding(14.dp), Arrangement.spacedBy(12.dp)) {
            when {
                isAllowed && matches.isEmpty() -> Small(tr("Önümüzdeki iki ayda takviminde maç yok."))
                isAllowed -> for (match in matches.take(15)) Column {
                    Text(match.title, fontWeight = FontWeight.SemiBold)
                    val time = match.start?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern(" HH:mm")).orEmpty()
                    Small(listOf(match.day.format(DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)) + time, match.calendar).filter { it.isNotEmpty() }.joinToString(" · "))
                }
                !isRefused -> OutlinedButton({ ask.launch(PhoneCalendar.PERMISSIONS) }) { Text(tr("Telefonun takvimine izin ver")) }
                else -> OutlinedButton({ runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) } }) { Text(tr("Takvim iznini aç")) }
            }
        }
    }
}

private class Lists(val own: List<SportsMatch>, val playing: List<SportsMatch>, val today: List<SportsMatch>, val results: List<SportsMatch>, val later: List<SportsMatch>, val count: Int)

/** Maç kartı ve altında onu veren ya da verebilecek kanallar. */
@Composable
private fun Tile(app: OlcStreamApp, navigator: Navigator, state: SportsState, match: SportsMatch, width: Dp, isLive: Boolean = false, first: Boolean = false, card: @Composable () -> Unit) = Column(Modifier.width(width), Arrangement.spacedBy(5.dp)) {
    val open = { navigator.open(Page.Match(match)) }
    fun play(channel: MediaItem) = navigator.watch(channel)
    Box(Modifier.tap(MatchShape, first = first, onClick = open)) { card() }
    val certain = state.certain(match)
    when {
        match.state() == State.Finished || match.state() == State.Postponed -> if (match.broadcasters.isNotEmpty()) Small(tr("Yayıncı: {1}", match.broadcasters.joinToString { it.name }))
        certain.isNotEmpty() && isLive -> {
            val accounts by app.library.accounts.collectAsStateWithLifecycle()
            Text(tr("{1} kanal mevcut", certain.size), color = Found, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            for (channel in certain.take(2)) ChannelLine(channel, listOfNotNull(channel.shownName, accounts.firstOrNull { it.id == channel.account }?.name).joinToString(" · "), true) { play(channel) }
        }
        certain.isNotEmpty() -> ChannelLine(certain[0], if (certain.size > 1) "${certain[0].name}  +${certain.size - 1}" else certain[0].name, true) { play(certain[0]) }
        else -> {
            val likely = state.likely[match.leagueId].orEmpty().size
            if (likely > 0) Text(tr("{1} olası kanal", likely), color = Maybe, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            for (broadcaster in match.broadcasters) {
            val channel = state.first[broadcaster.name]
            val isDirect = channel != null && !broadcaster.hasManyChannels
            ChannelLine(channel, tr("Olası: {1}", broadcaster.name), isDirect) { if (isDirect) play(channel!!) else open() }
            }
        }
    }
}

@Composable
private fun ChannelLine(channel: MediaItem?, text: String, plays: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(LineShape, onClick = onClick).background(MaterialTheme.colorScheme.surfaceContainer, LineShape).height(38.dp).padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    if (channel != null) ChannelLogo(channel.artwork, channel.shownName, 24.dp) else Icon(Icons.Rounded.Tv, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Icon(if (plays) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (plays) tr("Kanalı aç") else tr("Olası kanallar"), Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
}

@Composable
private fun Pill(text: String, color: Color = Color.Black.copy(alpha = 0.35f)) =
    Text(text, Modifier.background(color, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp), Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)

@Composable
private fun ground(state: SportsState, match: SportsMatch) = remember(match.id, state.teams) { Brush.linearGradient(listOf(state.color(match.home.id) ?: match.kind.color, state.color(match.away.id) ?: Night)) }

@Composable
private fun Sides(match: SportsMatch, size: Int) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
    if (!match.hasSides) { Icon(match.kind.icon, null, Modifier.size(size.dp), Color.White); return@Row }
    Badge(match.home.badge, size)
    val score = match.score?.takeIf { match.state() != State.Waiting }
    Text(score ?: "VS", color = Color.White.copy(alpha = if (score == null) 0.75f else 1f), fontSize = if (score == null) 16.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    Badge(match.away.badge, size)
}

@Composable
private fun BigCard(state: SportsState, match: SportsMatch) = Column(Modifier.fillMaxWidth().background(ground(state, match), MatchShape).padding(10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (match.state() == State.Playing) Pill("CANLI", Live) else Pill(match.shortTime())
        Text(match.league, Modifier.weight(1f), Color.White, fontSize = 12.sp, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Sides(match, 56)
    Text(match.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private val Live = Color(0xFFD9382E)
private val Found = Color(0xFF34A853)
private val Maybe = Color(0xFFE8862E)

/** Bugünün maçları: dalın simgesi, saati ya da CANLI, adı ve ligi. */
@Composable
private fun TodayCard(match: SportsMatch) = Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MatchShape).padding(12.dp), Arrangement.spacedBy(4.dp)) {
    val text = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Icon(match.kind.icon, null, Modifier.size(22.dp), text)
        if (match.state() == State.Playing) Pill("CANLI", Live) else Pill(match.clockText())
    }
    Text(match.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = text)
    Text(if (match.round in 1..99) tr("{1} · {2}. hafta", match.league, match.round) else match.league, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SmallCard(state: SportsState, match: SportsMatch) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
    Column(Modifier.fillMaxWidth().height(104.dp).background(ground(state, match), SmallShape).padding(8.dp), Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Pill(match.shortTime()); if (match.state() == State.Finished) Pill("MS", Color(0xFF2E8B57)) }
        Sides(match, 38)
        Box(Modifier.height(2.dp))
    }
    Text(match.title, Modifier.padding(horizontal = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(match.league, Modifier.padding(start = 6.dp, end = 6.dp, bottom = 5.dp), fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TeamCircle(name: String, onClick: () -> Unit, first: Boolean = false, picture: @Composable () -> Unit) = Column(Modifier.width(88.dp).tap(SmallShape, first = first, onClick = onClick).padding(4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    Box(Modifier.size(70.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), Alignment.Center) { picture() }
    Text(name, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

/** Bir ligin, bir takımın ya da seçili liglerin bütün maçları. */
@Composable
fun MatchesScreen(app: OlcStreamApp, navigator: Navigator, page: Page.Matches) {
    val state by app.sports.state.collectAsStateWithLifecycle()
    var isLoading by remember { mutableStateOf(page.league != null) }
    LaunchedEffect(page.league) { page.league?.let { app.sports.load(it.id); isLoading = false } }
    val (next, over) = remember(state.matches, state.leagues, page) {
        val all = when { page.team != null -> state.matches.filter { it.hasTeam(page.team.id) }; page.league != null -> state.matches.filter { it.leagueId == page.league.id }; else -> state.others }
        all.filter { it.state() != State.Finished } to (if (page == Page.Matches()) emptyList() else all.filter { it.state() == State.Finished }.reversed())
    }
    SportsPageFrame(page.team?.name ?: page.league?.name ?: tr("Diğer maçlar"), navigator) {
        page.team?.let { team ->
            val isFavorite = state.isFavorite(team.id)
            item("takim") {
                FramedCard(onClick = { app.sports.toggle(team) }, first = true) {
                    Badge(team.badge, 46)
                    Text(if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"), Modifier.weight(1f))
                    Icon(if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        fun part(title: String, matches: List<SportsMatch>) {
            if (matches.isEmpty()) return
            item("b$title") { ListTitle(title) }
            items(matches, { it.id }) { match -> MatchRow(match, state.certain(match).firstOrNull()?.name ?: match.broadcasters.joinToString { it.name }.ifEmpty { null }?.let { tr("Olası: {1}", it) }) { navigator.open(Page.Match(match)) } }
        }
        part(tr("Sıradaki maçlar"), next)
        part(tr("Sonuçlar"), over)
        if (next.isEmpty() && over.isEmpty()) item("bos") { Small(if (isLoading) tr("Maçlar alınıyor") else tr("Maç bulunamadı.")) }
    }
}
