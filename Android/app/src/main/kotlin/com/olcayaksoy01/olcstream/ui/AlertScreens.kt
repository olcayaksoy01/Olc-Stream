package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AlertSettings
import com.olcayaksoy01.olcstream.core.EpisodeDate
import com.olcayaksoy01.olcstream.core.Genre
import com.olcayaksoy01.olcstream.core.Lead
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.isAdultCategory
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.data.Names
import com.olcayaksoy01.olcstream.data.PhoneCalendar
import com.olcayaksoy01.olcstream.data.shownName
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay


/** Bildirim izni yoksa önce onu sorar. İzin verilirse `work` çalışır. */
@Composable
fun rememberAlertGate(app: OlcStreamApp): (() -> Unit) -> Unit {
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    var isDenied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) { app.notifier.update { it.copy(isOn = true) }; waiting?.invoke() } else isDenied = true
        waiting = null
    }
    if (isDenied) AlertDialog(
        { isDenied = false }, title = { Text(tr("Bildirimler kapalı")) }, text = { Text(tr("Bildirim izni cihazın ayarlarından açılır.")) },
        confirmButton = {
            TextButton({
                isDenied = false
                val intent = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { }
            }) { Text(tr("Ayarları aç")) }
        }, dismissButton = { TextButton({ isDenied = false }) { Text(tr("Vazgeç")) } })
    return { work ->
        if (app.notifier.isAllowed) { if (!app.notifier.settings.value.isOn) app.notifier.update { it.copy(isOn = true) }; work() }
        else if (Build.VERSION.SDK_INT >= 33) { waiting = work; ask.launch(Manifest.permission.POST_NOTIFICATIONS) } else isDenied = true
    }
}

@Composable
private fun LeadRow(chosen: Lead, change: (Lead) -> Unit) = PickRow(tr("Ne zaman"), Lead.entries, chosen, { it.title }, change)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlertSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val settings by app.notifier.settings.collectAsStateWithLifecycle()
    val wishes by app.extras.wishes.collectAsStateWithLifecycle()
    val gate = rememberAlertGate(app)
    fun change(change: (AlertSettings) -> AlertSettings) = app.notifier.update(change)
    SettingsPage(tr("Bildirimler"), navigator) {
        SwitchRow(tr("Bildirimler"), settings.isOn) { if (it) gate {} else change { old -> old.copy(isOn = false) } }
        Hint(if (LocalIsTv.current) tr("Televizyonların çoğu uygulama bildirimlerini göstermez, bu sayfa telefon içindir.") else tr("Listeler yaklaşık dört saatte bir arkada yenilenir. Ne zaman olacağına Android karar verir, pil tasarrufu açıkken gecikebilir."))
        if (!settings.isOn) return@SettingsPage
        ListTitle(tr("Yeni içerik"))
        SwitchRow(tr("Yeni eklenen filmler"), settings.films) { on -> change { it.copy(films = on) } }
        SwitchRow(tr("İzlediğim dizilerin yeni bölümleri"), settings.episodes) { on -> change { it.copy(episodes = on) } }
        Hint(tr("Sevdiğin türler ayrıca söylenir:"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (genre in Genre.entries) FilterChip(genre in settings.genres, { change { it.copy(genres = if (genre in it.genres) it.genres - genre else it.genres + genre) } }, { Text(genre.title) }, Modifier.tvFocus(ChipShape))
        }
        if (wishes.isNotEmpty()) ListTitle(tr("Beklediklerim"))
        for (wish in wishes) FramedCard(onClick = { app.extras.toggleWish(wish) }) { Text(wish.name, Modifier.weight(1f)); Text(tr("Kaldır"), color = MaterialTheme.colorScheme.primary) }
        ListTitle(tr("Hava"))
        SwitchRow(tr("Yağmur ve kar"), settings.rain) { on -> change { it.copy(rain = on) } }
        if (settings.rain) LeadRow(settings.rainLead) { lead -> change { it.copy(rainLead = lead) } }
        SwitchRow(tr("Fırtına, dolu, don ve sis uyarıları"), settings.warnings) { on -> change { it.copy(warnings = on) } }
        if (settings.warnings) LeadRow(settings.warningLead) { lead -> change { it.copy(warningLead = lead) } }
        ListTitle(tr("Maçlar"))
        SwitchRow(tr("Favori takımlarımın maçları"), settings.matches) { on -> change { it.copy(matches = on) } }
        Hint(tr("Başka bir maç için maçın sayfasındaki Hatırlat düğmesine bas."))
        LeadRow(settings.matchLead) { lead -> change { it.copy(matchLead = lead) } }
        ListTitle(tr("Programlar"))
        CountRow(tr("Takip ettiklerim"), settings.followed.size) { navigator.open(Page.Followed) }
    }
}

/** Adı yayın akışında geçince haber verilecek programlar ve takımlar. */
@Composable
fun FollowedScreen(app: OlcStreamApp, navigator: Navigator) {
    val settings by app.notifier.settings.collectAsStateWithLifecycle()
    val upcoming by app.notifier.upcoming.collectAsStateWithLifecycle()
    val isScanning by app.notifier.isScanning.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var isShort by remember { mutableStateOf(false) }
    val gate = rememberAlertGate(app)
    LaunchedEffect(Unit) { app.notifier.scan() }
    fun add() { isShort = name.trim().length < 2; if (!isShort) gate { if (app.notifier.follow(name)) name = "" else isShort = true } }
    SettingsPage(tr("Takip ettiklerim"), navigator) {
        Field(name, { name = it; isShort = false }, tr("Program, dizi veya takım adı"), placeholder = "Galatasaray", onDone = ::add)
        if (isShort) Text(tr("En az üç harf yaz."), color = MaterialTheme.colorScheme.error)
        Button(::add, Modifier.fillMaxWidth().tvFocus(CircleShape), enabled = name.isNotBlank()) { Text(tr("Takip et")) }
        for (entry in settings.followed) FramedCard(onClick = { app.notifier.unfollow(entry) }) { Text(entry, Modifier.weight(1f)); Text(tr("Kaldır"), color = MaterialTheme.colorScheme.primary) }
        Hint(tr("Favori, son izlenen, spor ve ulusal kanalların yayın akışında aranır. Başlamadan beş dakika önce haber verilir."))
        ListTitle(tr("Yaklaşan yayınlar"))
        if (isScanning) Row(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text(tr("Yayın akışına bakılıyor")) }
        for (found in upcoming) FramedCard(onClick = { navigator.open(found.channel) }) {
            ChannelLogo(found.channel.artwork, found.channel.shownName)
            Column(Modifier.weight(1f)) { Text(found.title, maxLines = 2); Hint("${dayName(found.start)} ${hour(found.start)} · ${found.channel.shownName}") }
        }
        if (!isScanning && upcoming.isEmpty()) Hint(if (settings.followed.isEmpty()) tr("Henüz bir şey takip etmiyorsun.") else tr("Yakında yayını görünmüyor."))
    }
}

private fun dayName(at: Long): String {
    val day = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (day) { LocalDate.now() -> tr("Bugün"); LocalDate.now().plusDays(1) -> tr("Yarın"); else -> day.format(DateTimeFormatter.ofPattern("d MMMM", AppLanguage.locale)) }
}

private class Airing(val series: MediaItem, val episode: EpisodeDate)

/** Favori ve izlenen dizilerin yeni bölümlerinin yayın günleri. */
@Composable
fun CalendarScreen(app: OlcStreamApp, navigator: Navigator) {
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selected by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val titles by app.extras.titles.collectAsStateWithLifecycle()
    val followed = remember { app.notifier.followedSeries() }
    val phone = app.calendar
    val isTv = LocalIsTv.current
    val context = LocalContext.current
    var isAllowed by remember { mutableStateOf(phone.isAllowed) }
    var isRefused by remember { mutableStateOf(false) }
    var adds by remember { mutableStateOf(phone.addsEpisodes) }
    var hasFailed by remember { mutableStateOf(false) }
    // Ayarlardan izin verilip ya da takvime kayıt eklenip dönülmüş olabilir.
    var visit by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) { isAllowed = phone.isAllowed; visit++; onPauseOrDispose { } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { isAllowed = phone.isAllowed; isRefused = !isAllowed; visit++ }
    /** Bütün dizilere bakılınca dolar: eksik kalan varsa takvimdeki eski kayıtlar silinmez. */
    var complete by remember { mutableStateOf<Boolean?>(null) }
    val airings by produceState<Map<String, List<Airing>>?>(null, titles) {
        val found = ArrayList<Airing>()
        var isWhole = followed.size <= 40
        // Hepsi bitmeden de bulunanlar görünür.
        for (series in followed.take(40)) {
            val list = titles.info(series)?.let { info -> quietly { titles.guide.episodeDates(info.id) } }
            if (list == null) { isWhole = false; continue }
            found += list.map { Airing(series, it) }
            value = found.groupBy { it.episode.day }
        }
        value = found.groupBy { it.episode.day }
        complete = isWhole
    }
    val shown = YearMonth.parse(month)
    val entries by produceState(emptyMap<LocalDate, List<PhoneCalendar.Entry>>(), month, isAllowed, visit) { value = if (isAllowed) phone.month(shown) else emptyMap() }
    LaunchedEffect(adds, isAllowed, complete) {
        if (!isAllowed) return@LaunchedEffect
        hasFailed = !if (!adds) phone.removeOwnCalendar() else complete?.let { isWhole ->
            phone.write(airings.orEmpty().values.flatten().mapNotNull { one -> runCatching { LocalDate.parse(one.episode.day) }.getOrNull()?.let { "${one.series.shownName} S${one.episode.season} B${one.episode.number}" to it } }, isWhole)
        } ?: true
    }
    fun move(by: Long) { val next = shown.plusMonths(by); month = next.toString(); selected = (if (next == YearMonth.now()) LocalDate.now() else next.atDay(1)).toString() }
    SettingsPage(tr("Takvim"), navigator) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BarButton(Icons.Rounded.ChevronLeft, tr("Önceki ay")) { move(-1) }
            Text(shown.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", AppLanguage.locale)).replaceFirstChar { it.titlecase(AppLanguage.locale) }, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            BarButton(Icons.Rounded.ChevronRight, tr("Sonraki ay")) { move(1) }
        }
        Row { for (day in if (AppLanguage.current == AppLanguage.Turkish) listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz") else AppLanguage.weekdays(java.time.format.TextStyle.SHORT)) Text(day, Modifier.weight(1f), fontSize = 12.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val blank = shown.atDay(1).dayOfWeek.value - 1
        for (week in 0 until (blank + shown.lengthOfMonth() + 6) / 7) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (place in 0 until 7) {
                val number = week * 7 + place - blank + 1
                if (number !in 1..shown.lengthOfMonth()) { Box(Modifier.weight(1f)); continue }
                val day = shown.atDay(number)
                val isChosen = day.toString() == selected
                Column(Modifier.weight(1f).tap(ChipShape, first = isChosen) { selected = day.toString() }.background(if (isChosen) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent, ChipShape).height(44.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text("$number", fontWeight = if (day == LocalDate.now()) FontWeight.Bold else null, color = if (day == LocalDate.now()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Row(Modifier.height(6.dp), Arrangement.spacedBy(3.dp)) {
                        if (airings?.get(day.toString()) != null) Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                        entries[day]?.firstOrNull()?.let { Box(Modifier.size(6.dp).background(Color(it.color or 0xFF000000.toInt()), CircleShape)) }
                    }
                }
            }
        }
        ListTitle(LocalDate.parse(selected).format(DateTimeFormatter.ofPattern("d MMMM EEEE", AppLanguage.locale)))
        val today = airings?.get(selected).orEmpty()
        for (airing in today) FramedCard(onClick = { navigator.open(airing.series) }) {
            Column { Text(ProviderTitle.of(airing.series.name).name); Hint(tr("{1}. sezon {2}. bölüm", airing.episode.season, airing.episode.number) + airing.episode.name?.let { " · $it" }.orEmpty()) }
        }
        val own = entries[LocalDate.parse(selected)].orEmpty()
        for (entry in own) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(Color(entry.color or 0xFF000000.toInt()), CircleShape))
            Column { Text(entry.title); Hint(listOf(entry.start?.atZone(ZoneId.systemDefault())?.format(DateTimeFormatter.ofPattern("HH:mm")) ?: tr("Bütün gün"), entry.calendar).filter { it.isNotEmpty() }.joinToString(" · ")) }
        }
        if (today.isEmpty() && own.isEmpty()) Hint(if (airings == null && followed.isNotEmpty()) tr("Bölümlerin tarihine bakılıyor") else if (isAllowed) tr("Bu gün kayıt yok.") else tr("Bu gün yeni bölüm yok."))
        if (!isTv) {
            if (isAllowed) SwitchRow(tr("Yeni bölümleri telefonun takvimine ekle"), adds) { adds = it; phone.addsEpisodes = it }
            else if (!isRefused) OutlinedButton({ ask.launch(PhoneCalendar.PERMISSIONS) }, Modifier.fillMaxWidth()) { Text(tr("Telefonun takvimine izin ver")) }
            else OutlinedButton({ runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) } }, Modifier.fillMaxWidth()) { Text(tr("Takvim iznini aç")) }
            Hint(if (hasFailed) tr("Takvime yazılamadı. Biraz sonra yeniden dene.") else if (isAllowed) tr("Bölümler ayrı bir Olc Stream takvimine yazılır ve bu sayfa açıldıkça yenilenir. Kapatınca o takvim silinir, öteki takvimlerine dokunulmaz.")
                else tr("İzin verirsen bütün takvimlerindeki kayıtlar da burada görünür. Kayıtların telefonundan çıkmaz."))
        }
        if (followed.isEmpty()) Hint(tr("Yeni bölümler, favorilere eklediğin ve izlediğin dizilerden gelir."))
    }
}

/** Hesapların kategorilerini gizleme, kilitleme ve sıralama. Kumandayla da kullanılsın diye her şey satırın penceresindedir. */
@Composable
fun CategoriesScreen(app: OlcStreamApp, navigator: Navigator) {
    val library = app.library
    val rules by library.rules.collectAsStateWithLifecycle()
    val isUnlocked by library.isUnlocked.collectAsStateWithLifecycle()
    val isReady by library.isReady.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(MediaKind.Live) }
    /** Canlı'nın üstündeki ana kategorilerin sırası ayrı dizilir. */
    var ordersGroups by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    var locking by remember { mutableStateOf<String?>(null) }
    var asks by remember { mutableStateOf(false) }
    val live by library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val isGroups = ordersGroups
    val grouped by library.catalog(kind).collectAsStateWithLifecycle()
    val order = rules.order[kind].orEmpty()
    val all = remember(kind, isGroups, live, grouped, order, isReady) {
        val places = order.withIndex().associate { it.value to it.index }
        (if (isGroups) (if (kind == MediaKind.Live) live.liveSections else grouped.genres).map { it.id to it.title } else library.categories(kind)).sortedBy { places[it.first] ?: Int.MAX_VALUE }
    }
    val (hidden, locked) = rules.hidden[kind].orEmpty() to rules.locked[kind].orEmpty()
    fun hide(ids: Set<String>) = library.updateRules { it.copy(hidden = it.hidden + (kind to ids)) }
    fun move(id: String, to: (Int) -> Int) {
        val ids = all.map { it.first }.toMutableList()
        val from = ids.indexOf(id)
        ids.removeAt(from)
        ids.add(to(from).coerceIn(0, ids.size), id)
        // Öteki listenin sırası korunur.
        library.updateRules { it.copy(order = it.order + (kind to ids + it.order[kind].orEmpty().filter { old -> old !in ids })) }
    }
    if (rules.hasLocks && !isUnlocked) {
        Column(Modifier.fillMaxSize()) { TopBar(tr("Kategoriler"), navigator::back); Notice(Icons.Rounded.Lock, tr("Kategoriler kilitli"), tr("Değiştirmek için şifreni gir."), Modifier.fillMaxSize(), tr("Şifreyi gir")) { asks = true } }
        if (asks) UnlockDialog(app) { asks = false }
        return
    }
    val settings by library.settings.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Kategoriler"), navigator::back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("ust") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MediaKind.entries) { FilterChip(kind == it && !isGroups, { kind = it; ordersGroups = false }, { Text(title(it)) }, Modifier.tvFocus(ChipShape, first = it == kind)) }
                        items(MediaKind.entries, key = { "sira-$it" }) { FilterChip(kind == it && isGroups, { kind = it; ordersGroups = true }, { Text(when (it) { MediaKind.Live -> tr("Canlı'nın sırası"); MediaKind.Movie -> tr("Film türleri"); MediaKind.Series -> tr("Dizi türleri") }) }, Modifier.tvFocus(ChipShape)) }
                    }
                    if (!isGroups) {
                        OutlinedButton({ hide(hidden + all.filter { LiveGroup.candidates(it.second) == listOf(LiveGroup.Abroad) }.map { it.first }) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Yabancı ülkeleri gizle")) }
                        OutlinedButton({ hide(hidden + all.filter { it.second.isAdultCategory }.map { it.first }) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Yetişkin kategorilerini gizle")) }
                        if (hidden.isNotEmpty()) OutlinedButton({ hide(emptySet()) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Hepsini göster")) }
                        if (rules.hasLocks) {
                            OutlinedButton({ library.setUnlocked(false) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Şimdi kilitle")) }
                            TextButton({ library.updateRules { it.copy(locked = emptyMap(), code = "", salt = "") } }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Bütün kilitleri ve şifreyi kaldır"), color = MaterialTheme.colorScheme.error) }
                        }
                        SwitchRow(tr("Yetişkin kategorilerini gizle"), settings.hidesAdult) { on -> library.update { it.copy(hidesAdult = on) } }
                        Hint(tr("Gizlenen kategori hiçbir yerde görünmez. Kilitlenen, şifre girilene kadar gizlenir. Değiştirmek için kategoriye bas."))
                    } else Hint(if (kind == MediaKind.Live) tr("Canlı'nın üstünde yana kayan kategorilerin sırası. Taşımak için birine bas.") else tr("Türlerin sırası. Taşımak için birine bas."))
                    Field(query, { query = it }, tr("Kategori ara"))
                    ListTitle(if (all.isEmpty()) tr("Bu bölümde kategori yok") else tr("{1} kategori", all.size) + if (isGroups) "" else tr(", {1} gizli", hidden.size))
                }
            }
            items(all.filter { query.isBlank() || query.searchKey in it.second.searchKey }, key = { it.first }) { (id, name) ->
                FramedCard(onClick = { chosen = id }) {
                    Text(Names.categories[id] ?: name, Modifier.weight(1f).alpha(if (id in hidden && !isGroups) 0.45f else 1f))
                    if (id in locked) Icon(Icons.Rounded.Lock, tr("Kilitli"), tint = MaterialTheme.colorScheme.primary)
                    if (id in hidden && !isGroups) Icon(Icons.Rounded.VisibilityOff, tr("Gizli"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    chosen?.let { id ->
        val place = all.indexOfFirst { it.first == id }
        if (place < 0) return@let
        AlertDialog({ chosen = null }, title = { Text(Names.categories[id] ?: all[place].second) }, text = {
            Column {
                if (!isGroups) {
                    TextButton({ hide(if (id in hidden) hidden - id else hidden + id) }) { Text(if (id in hidden) tr("Göster") else tr("Gizle")) }
                    TextButton({
                        chosen = null
                        if (id in locked || rules.hasCode) { library.setUnlocked(true); library.updateRules { it.copy(locked = it.toggled(it.locked, kind, id)) } } else locking = id
                    }) { Text(if (id in locked) tr("Kilidi kaldır") else tr("Kilitle")) }
                }
                // Ortak kategorilerin adı sabittir.
                if (!isGroups || id.startsWith("kategori:")) TextButton({ chosen = null; renaming = id }) { Text(tr("Yeniden adlandır")) }
                TextButton({ move(id) { it - 1 } }, enabled = place > 0) { Text(tr("Yukarı taşı")) }
                TextButton({ move(id) { it + 1 } }, enabled = place < all.lastIndex) { Text(tr("Aşağı taşı")) }
                TextButton({ move(id) { 0 } }, enabled = place > 0) { Text(tr("En başa al")) }
                Hint(tr("Şu an {1}. sırada", place + 1))
            }
        }, confirmButton = { TextButton({ chosen = null }) { Text(tr("Bitti")) } })
    }
    renaming?.let { id ->
        val own = all.firstOrNull { it.first == id }?.second ?: return@let
        RenameDialog(Names.categories[id] ?: own, { renaming = null }) { Names.rename(id, own, it) }
    }
    locking?.let { id ->
        CodeDialog(tr("Kategori şifresi belirle"), tr("Kilitli kategoriler bu şifreyle açılır."), tr("En az 4 rakam"), tr("Kaydet"), { locking = null }) { code ->
            if (code.length < 4) false else { library.setUnlocked(true); library.updateRules { it.withCode(code).copy(locked = it.toggled(it.locked, kind, id)) }; locking = null; true }
        }
    }
}

/** Kilitli kategorileri açar. Şifre unutulduysa kilit, cihazın kendi kilidiyle kaldırılır. */
@Composable
fun UnlockDialog(app: OlcStreamApp, onClose: () -> Unit) {
    val context = LocalContext.current
    var hasNoLock by remember { mutableStateOf(false) }
    val owner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) { app.library.updateRules { old -> old.copy(locked = emptyMap(), code = "", salt = "") }; onClose() } }
    if (hasNoLock) AlertDialog(onClose, title = { Text(tr("Cihazın kilidi yok")) }, text = { Text(tr("Bu cihazda ekran kilidi bulunmadığı için şifre kaldırılamaz.")) }, confirmButton = { TextButton(onClose) { Text(tr("Tamam")) } })
    else CodeDialog(tr("Kategori şifresi"), tr("Kilitli kategorileri açmak için."), tr("Şifre"), tr("Aç"), onClose, forgot = {
        @Suppress("DEPRECATION")
        val intent = (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).createConfirmDeviceCredentialIntent(tr("Kategori kilidi"), tr("Kilitleri kaldırmak için"))
        if (intent != null) owner.launch(intent) else hasNoLock = true
    }) { code -> app.library.rules.value.opens(code).also { if (it) { app.library.setUnlocked(true); onClose() } } }
}

/** Alttaki sekmelerin hangileri görünsün, hangi sırayla. Ana sayfa hep kalır. */
@Composable
fun TabsScreen(app: OlcStreamApp, navigator: Navigator) {
    val tabs by app.extras.tabs.collectAsStateWithLifecycle()
    val shown = Tab.shown(tabs)
    fun save(list: List<Tab>) = app.extras.setTabs(list.map { it.name })
    var moving by remember { mutableStateOf<Tab?>(null) }
    SettingsPage(tr("Sekmeler"), navigator) {
        Hint(tr("En çok {1} sekme seçilir. Sırasını değiştirmek veya çıkarmak için sekmeye bas.", Tab.MOST))
        for (tab in shown) FramedCard(onClick = { moving = tab }, first = tab == shown.first()) { Icon(tab.icon, null); Text(tab.title, Modifier.weight(1f)); Icon(Icons.Rounded.SwapVert, tr("Taşı"), tint = MaterialTheme.colorScheme.primary) }
        ListTitle(tr("Eklenebilecekler"))
        for (tab in Tab.entries - shown.toSet()) FramedCard(onClick = { if (shown.size < Tab.MOST) save(shown + tab) }) { Icon(tab.icon, null); Text(tab.title, Modifier.weight(1f)); Icon(Icons.Rounded.AddCircle, tr("Ekle"), tint = MaterialTheme.colorScheme.primary) }
        if (shown.size >= Tab.MOST) Hint(tr("Yeni sekme için önce birini çıkar."))
    }
    moving?.let { tab ->
        val place = shown.indexOf(tab)
        fun move(to: Int) = save(shown.toMutableList().apply { removeAt(place); add(to, tab) })
        AlertDialog({ moving = null }, title = { Text(tab.title) }, text = {
            Column {
                TextButton({ move(place - 1) }, enabled = place > 0) { Text(tr("Öne al")) }
                TextButton({ move(place + 1) }, enabled = place in 0 until shown.lastIndex) { Text(tr("Arkaya al")) }
                if (tab != Tab.Home && shown.size > 2) TextButton({ moving = null; save(shown - tab) }) { Text(tr("Çıkar"), color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = { TextButton({ moving = null }) { Text(tr("Bitti")) } })
    }
}

/** Uygulama açılınca, son bakıştan sonra hesaplara eklenen film ve dizileri gösterir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewContentSheet(app: OlcStreamApp, navigator: Navigator) {
    val news by app.extras.news.collectAsStateWithLifecycle()
    val found = news ?: return
    val close = { app.extras.closeNews() }
    if (LocalIsTv.current) {
        // Pencere kumandanın tuşlarını yutardı. Yeniler zaten ana sayfada durduğu için kısa bir bildirim yeter.
        LaunchedEffect(found) { delay(8_000); close() }
        Box(Modifier.fillMaxSize().padding(top = 20.dp), Alignment.TopCenter) {
            Surface(shape = CardShape, color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 8.dp) {
                Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(tr("{1} yeni içerik eklendi", found.films + found.series), fontWeight = FontWeight.Bold)
                    Text(found.items.take(3).joinToString("  ·  ") { ProviderTitle.of(it.name).name }, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        return
    }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val focus = remember { PageFocus() }
        CompositionLocalProvider(LocalPageFocus provides focus) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Text(tr("{1} yeni içerik eklendi", found.films + found.series), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Hint(listOfNotNull(tr("{1} film", found.films).takeIf { found.films > 0 }, tr("{1} dizi", found.series).takeIf { found.series > 0 }).joinToString())
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(found.items, key = { it.id }) { item -> Poster(item, Modifier.width(128.dp), first = item.id == found.items.first().id) { close(); navigator.open(item) } }
                }
                TextButton(close, Modifier.tvFocus(CircleShape)) { Text(tr("Kapat")) }
            }
        }
    }
}
