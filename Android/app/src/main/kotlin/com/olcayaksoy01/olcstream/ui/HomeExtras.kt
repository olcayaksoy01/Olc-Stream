package com.olcayaksoy01.olcstream.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Account
import com.olcayaksoy01.olcstream.core.AccountStatus
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.HomeRow
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.RadioStation
import com.olcayaksoy01.olcstream.core.SmartList
import com.olcayaksoy01.olcstream.core.TitleIndex
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.TitleShelf
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Progress
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ana sayfanın başlangıçta kapalı gelen satırları. İçeriği olmayan satır görünmez. */
@Composable
fun HomeExtra(app: OlcStreamApp, navigator: Navigator, row: HomeRow) {
    when (row) {
        HomeRow.Popular -> PopularShelf(app, navigator)
        HomeRow.MoviesOfToday -> InfoRow(app, navigator, TitleShelf.moviesOfToday, isNumbered = true)
        HomeRow.SeriesOfToday -> InfoRow(app, navigator, TitleShelf.seriesOfToday, isNumbered = true)
        HomeRow.Wishes -> {
            val wishes by app.extras.wishes.collectAsStateWithLifecycle()
            if (wishes.isNotEmpty()) Shelf(row.title) { items(wishes, key = { it.id }) { InfoCard(it, Modifier.width(LocalLook.current.posters.width.dp)) { navigator.open(Page.Info(it)) } } }
        }
        HomeRow.Reminders -> ReminderShelf(app, navigator)
        HomeRow.RecentRadio -> StationShelf(app, row.title, app.radio.recents.collectAsStateWithLifecycle().value)
        HomeRow.FavoriteRadio -> StationShelf(app, row.title, app.library.favoriteStations.collectAsStateWithLifecycle().value.filter { it.accountItem == null })
        HomeRow.AccountState -> AccountShelf(app, navigator)
        HomeRow.AccountDetails -> {
            val accounts = app.library.accounts.collectAsStateWithLifecycle().value.reporting(app.extras.detailLimit.collectAsStateWithLifecycle().value)
            if (accounts.isNotEmpty()) Shelf(row.title, { navigator.open(Page.Accounts) }) {
                items(accounts, key = { it.id }) { account ->
                    Column(Modifier.width(300.dp).background(MaterialTheme.colorScheme.surfaceContainer, CardShape).tap(CardShape) { navigator.open(Page.AccountInfo(account.id)) }.padding(18.dp), Arrangement.spacedBy(10.dp)) {
                        AccountRing(app, account, 76.dp)
                        accountStatus(app, account)?.getOrNull()?.expiresAt?.let {
                            Text(tr("Bitiş ") + SimpleDateFormat("d MMMM yyyy", AppLanguage.locale).format(Date(it * 1000)), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        HomeRow.NextEpisodes -> WatchedShelf(app, navigator, row.title, MediaKind.Series, 12) { entry ->
            if (entry.isFinished) tr("Sonraki bölüm") else entry.episode?.let { tr("{1}. sezon {2}. bölüm", entry.season, it) }
        }
        HomeRow.RecentMovies -> WatchedShelf(app, navigator, row.title, MediaKind.Movie, 12, hasMore = true) { null }
        HomeRow.RecentSeries -> WatchedShelf(app, navigator, row.title, MediaKind.Series, 12, hasMore = true) { null }
        else -> Unit
    }
}

/** Son izlenen film veya diziler, her biri bir kez. */
@Composable
private fun WatchedShelf(app: OlcStreamApp, navigator: Navigator, title: String, kind: MediaKind, count: Int, hasMore: Boolean = false, note: (Progress) -> String?) {
    val progress by app.library.progress.collectAsStateWithLifecycle()
    val list = remember(progress) { progress.filter { it.item.kind == kind }.sortedByDescending { it.watchedAt }.distinctBy { it.item.id }.take(count) }
    if (list.isNotEmpty()) Shelf(title, if (hasMore) { -> navigator.open(Page.Shelf(kind, ShelfKind.History, "", title)) } else null) {
        items(list, key = { it.item.id }) { entry -> Poster(entry.item, Modifier.width(LocalLook.current.posters.width.dp), entry.fraction, note(entry)) { navigator.open(entry.item) } }
    }
}

@Composable
private fun Shelf(title: String, onMore: (() -> Unit)? = null, content: LazyListScope.() -> Unit) = Column {
    ShelfTitle(title, onMore)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

private val sections = listOf(
    Tab.Live to 0xFF0A6FC2, Tab.Movie to 0xFFC0762B, Tab.Series to 0xFF8E2FB0, Tab.Sports to 0xFF2E9B45, Tab.Radio to 0xFFB8324F, Tab.Discover to 0xFF10909B)

/** Sade ana sayfadaki bölüm kutuları. */
@Composable
fun SectionButtons(navigator: Navigator) = Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
    for (pair in sections.chunked(if (LocalIsTv.current) 3 else 2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((tab, tint) in pair) {
            val color = Color(tint)
            Column(
                Modifier.weight(1f).height(100.dp).background(Brush.linearGradient(listOf(color, lerp(color, Color.Black, 0.3f))), CardShape).tap(CardShape) { navigator.open(tab) }.padding(14.dp),
                Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(tab.icon, null, Modifier.size(28.dp), Color.White)
                Text(tab.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Şu an çok izlenen film ve dizilerden hesaplarda bulunanlar, sırayla. Hesaplanana kadar `null`. */
@Composable
fun popularHere(app: OlcStreamApp): List<MediaItem>? {
    val titles by app.extras.titles.collectAsStateWithLifecycle()
    val movies by app.library.catalog(MediaKind.Movie).collectAsStateWithLifecycle()
    val series by app.library.catalog(MediaKind.Series).collectAsStateWithLifecycle()
    val popular by produceState<List<List<TitleInfo>>?>(null, titles) {
        value = TitleShelf.all(titles.hasKey, LocalDate.now().year).filter { it.content == TitleShelf.Content.Popular }.map { quietly { titles.titles(it) }.orEmpty() }
    }
    return produceState<List<MediaItem>?>(null, popular, movies, series) {
        val lists = popular ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val here = lists.zip(listOf(movies, series)) { list, catalog -> TitleIndex(catalog).let { index -> list.mapNotNull(index::item) } }
            (0 until (here.maxOfOrNull { it.size } ?: 0)).flatMap { place -> here.mapNotNull { it.getOrNull(place) } }.distinctBy { it.id }
        }
    }.value
}

@Composable
private fun PopularShelf(app: OlcStreamApp, navigator: Navigator) {
    PosterShelf(HomeRow.Popular.title, popularHere(app).orEmpty().take(20), { navigator.open(Page.Popular) }, onOpen = navigator::open)
}

@Composable
fun PopularScreen(app: OlcStreamApp, navigator: Navigator) {
    val list = popularHere(app)
    Column(Modifier.fillMaxSize()) {
        TopBar(HomeRow.Popular.title, navigator::back)
        when {
            list == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Box(Modifier.padding(16.dp)) { Hint(tr("Popüler yapımlardan hesaplarında bulunan yok.")) }
            else -> PosterGrid(list, navigator::open)
        }
    }
}

/** Bir akıllı listenin ilk yapımları. */
@Composable
fun SmartShelf(app: OlcStreamApp, navigator: Navigator, list: SmartList) {
    val catalog by app.library.catalog(list.kind).collectAsStateWithLifecycle()
    val items by produceState(emptyList<MediaItem>(), list, catalog) { value = withContext(Dispatchers.Default) { list.items(catalog).take(12) } }
    PosterShelf(list.name, items, { navigator.open(Page.Smart(list.id)) }, onOpen = navigator::open)
}

@Composable
private fun ReminderShelf(app: OlcStreamApp, navigator: Navigator) {
    val all by app.notifier.reminders.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis() / 1000
    val list = all.filter { it.id.startsWith("program-") && it.at > now }
    if (list.isEmpty()) return
    Shelf(HomeRow.Reminders.title) {
        items(list, key = { it.id }) { reminder ->
            Column(
                Modifier.width(210.dp).background(MaterialTheme.colorScheme.surfaceContainer, CardShape).tap(CardShape) { navigator.link = reminder.open }.padding(12.dp), Arrangement.spacedBy(4.dp)) {
                // Haber, yayından iki dakika önce verilir.
                Text(SimpleDateFormat("EEEE HH:mm", AppLanguage.locale).format(Date((reminder.at + 120) * 1000)), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                Text(reminder.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(reminder.text.removeSuffix(tr(" kanalında başlıyor.")), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Kaldır"), Modifier.tap(ChipShape) { app.notifier.forget(reminder) }.padding(vertical = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun StationShelf(app: OlcStreamApp, title: String, stations: List<RadioStation>) {
    if (stations.isEmpty()) return
    val playing by app.radio.state.collectAsStateWithLifecycle()
    Shelf(title) {
        items(stations, key = { it.id }) { station ->
            val isOn = playing.station?.id == station.id
            Column(Modifier.width(104.dp).tap { if (isOn) app.radio.stop() else app.radio.play(station, queue = stations) }.padding(6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                ChannelLogo(station.logo, station.name, 76.dp)
                Text(station.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (isOn) tr("Çalıyor") else "", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private val statuses = mutableMapOf<String, Pair<AccountStatus, Long>>()

/** Hesabın durumu, sorulana kadar `null`. Her kaydırışta yeniden sorulmasın diye yanıt on dakika saklanır. */
@Composable
fun accountStatus(app: OlcStreamApp, account: Account): Result<AccountStatus>? = produceState(statuses[account.id]?.let { Result.success(it.first) }, account.id) {
    val known = statuses[account.id]
    if (known != null && System.currentTimeMillis() - known.second < 600_000) { value = Result.success(known.first); return@produceState }
    val found = quietly { app.library.status(account) }
    if (found != null) statuses[account.id] = found to System.currentTimeMillis()
    value = if (found != null) Result.success(found) else Result.failure(IllegalStateException())
}.value

/** Kalan tam gün, süresi dolduysa eksi, süresizse `null`. */
val AccountStatus.daysLeft get() = expiresAt?.let { Math.floorDiv(it - System.currentTimeMillis() / 1000, 86_400L) }

fun statusText(result: Result<AccountStatus>?): String {
    if (result == null) return tr("Bakılıyor")
    val days = (result.getOrNull() ?: return tr("Yanıt vermiyor")).daysLeft
    return if (days == null) tr("Süresiz") else if (days < 0) tr("Süresi doldu") else tr("{1} gün kaldı", days)
}

/** `limit` sıfırsa bütün Xtream hesapları. */
fun List<Account>.reporting(limit: Int) = filter { it.isXtream && !it.isHidden }.let { if (limit == 0) it else it.take(limit) }

/** Hesapların bitiş tarihi ve izleyen cihaz sayısı. Yalnızca Xtream hesapları bunu bildirir. */
@Composable
private fun AccountShelf(app: OlcStreamApp, navigator: Navigator) {
    val all by app.library.accounts.collectAsStateWithLifecycle()
    val limit by app.extras.accountLimit.collectAsStateWithLifecycle()
    val accounts = all.reporting(limit)
    if (accounts.isEmpty()) return
    Shelf(HomeRow.AccountState.title, { navigator.open(Page.Accounts) }) {
        items(accounts, key = { it.id }) { account ->
            val result = accountStatus(app, account)
            val status = result?.getOrNull()
            val days = status?.daysLeft
            val isOver = days != null && days < 0
            val colors = MaterialTheme.colorScheme
            Column(Modifier.width(190.dp).background(colors.surfaceContainer, CardShape).tap(CardShape) { navigator.open(Page.AccountInfo(account.id)) }.padding(12.dp), Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(if (result == null) colors.outline else if (status == null || isOver) colors.error else Color(0xFF34C759), CircleShape))
                    Text(account.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    statusText(result),
                    fontSize = 14.sp, color = if (isOver || (result != null && status == null)) colors.error else if (days != null && days < 7) Color(0xFFFF9500) else colors.onSurface)
                Text(status?.expiresAt?.let { tr("Bitiş ") + SimpleDateFormat("d MMM yyyy", AppLanguage.locale).format(Date(it * 1000)) }.orEmpty(), fontSize = 12.sp, color = colors.onSurfaceVariant)
                Text(status?.devices?.let { tr("İzleyen cihaz {1}", it) }.orEmpty(), fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
        }
    }
}
