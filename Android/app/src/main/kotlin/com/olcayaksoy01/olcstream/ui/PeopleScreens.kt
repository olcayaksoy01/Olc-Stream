package com.olcayaksoy01.olcstream.ui
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.ActorWorks
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.HomeRow
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Platform
import com.olcayaksoy01.olcstream.core.TitleIndex
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.TitleShelf
import com.olcayaksoy01.olcstream.core.Trakt
import com.olcayaksoy01.olcstream.core.WebVideo
import com.olcayaksoy01.olcstream.core.WebVideoList
import com.olcayaksoy01.olcstream.core.allItems
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.IconMenu
import com.olcayaksoy01.olcstream.data.shownTitle
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Tanıtım sayfaları: oyuncular, film bilgileri, platformlar, istatistikler, Trakt ve ana sayfa düzeni. */

private val round = RoundedCornerShape(50)

@Composable
fun Rating(value: Double) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text("IMDb", Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0xFFF5C518)).padding(horizontal = 6.dp, vertical = 1.dp), Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Black)
    Text(String.format(AppLanguage.locale, "%.1f", value), fontWeight = FontWeight.Bold)
}

/** Film sayfasındaki oyuncular. Dokununca oyuncunun diğer yapımları açılır. */
@Composable
fun CastRow(app: OlcStreamApp, navigator: Navigator, names: List<String>) {
    LaunchedEffect(names) { app.extras.loadPhotos(names) }
    Column {
        ShelfTitle(tr("Oyuncular"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(names, key = { it }) { name ->
                Column(Modifier.width(88.dp).tap { navigator.open(Page.Actor(name)) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ActorPhoto(app, name, 72.dp)
                    Text(name, Modifier.padding(top = 4.dp), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ActorPhoto(app: OlcStreamApp, name: String, size: Dp) {
    val photos by app.extras.photos.collectAsStateWithLifecycle()
    Artwork(photos[name], name, Modifier.size(size).clip(CircleShape))
}

/** Oyuncunun film ve dizileri. Hesaplarda bulunanlar başta durur ve oradan açılır. */
@Composable
fun ActorScreen(app: OlcStreamApp, navigator: Navigator, name: String) {
    var found by remember(name) { mutableStateOf<List<TitleInfo>>(emptyList()) }
    var owned by remember(name) { mutableStateOf<List<MediaItem>>(emptyList()) }
    var others by remember(name) { mutableStateOf<List<TitleInfo>>(emptyList()) }
    var isLoading by remember(name) { mutableStateOf(true) }
    LaunchedEffect(name) {
        app.extras.loadPhotos(listOf(name))
    }
    LaunchedEffect(name) {
        val indexes = withContext(Dispatchers.Default) { listOf(MediaKind.Movie, MediaKind.Series).associateWith { TitleIndex(app.library.catalog(it).value) } }
        suspend fun show(titles: List<TitleInfo>) {
            found = titles
            withContext(Dispatchers.Default) {
                val matches = titles.map { it to indexes.getValue(it.kind).item(it) }
                owned = matches.mapNotNull { it.second }.distinctBy { it.id }
                others = matches.filter { it.second == null }.map { it.first }.distinctBy { it.kind to it.id }
            }
        }
        val listed = quietly { app.extras.titles.value.works(name) }.orEmpty()
        if (listed.isNotEmpty()) show(listed) else {
            // Tam liste gecikebilir, o gelene kadar bilinenler görünür.
            val works = ActorWorks()
            val all = async { quietly { works.all(name) }.orEmpty() }
            val first = quietly { works.popular(name) }.orEmpty()
            if (!all.isCompleted) show(first)
            val full = all.await()
            if (full.isNotEmpty()) show(if (full.size < 10) (full + first).distinctBy { it.id } else full) else show(first)
        }
        isLoading = false
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(name, navigator::back)
        LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fun wide(key: String, content: @Composable () -> Unit) = item(key, { GridItemSpan(maxLineSpan) }) { content() }
            wide("resim") { Box(Modifier.fillMaxWidth(), Alignment.Center) { ActorPhoto(app, name, 130.dp) } }
            if (owned.isNotEmpty()) wide("hesap") { ListTitle(tr("Hesaplarında")) }
            items(owned, key = { it.id }) { Poster(it, first = it.id == owned.first().id) { navigator.open(it) } }
            if (others.isNotEmpty()) wide("diger") { ListTitle(if (owned.isEmpty()) tr("Film ve dizileri") else tr("Diğer film ve dizileri")) }
            items(others, key = { it.kind.name + it.id }) { InfoCard(it, first = owned.isEmpty() && it === others.first()) { navigator.open(Page.Info(it)) } }
            if (isLoading) wide("bekle") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
            else if (found.isEmpty()) wide("yok") { Text(tr("Bu oyuncunun başka film veya dizisi bulunamadı."), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            wide("kaynak") { Hint(tr("Kaynak: TMDB, Vikiveri, Vikipedi, Wikimedia Commons")) }
        }
    }
}

@Composable
fun InfoCard(title: TitleInfo, modifier: Modifier = Modifier, first: Boolean = false, /** Listedeki sırası, afişin üstünde büyük yazar. */ number: Int? = null, onClick: () -> Unit) = Column(modifier.tap(RoundedCornerShape(12.dp), first = first, onClick = onClick)) {
    Box {
        Artwork(title.poster, title.name, Modifier.fillMaxWidth().aspectRatio(2 / 3f), showsName = true, shape = RoundedCornerShape(12.dp))
        number?.let { Text("$it", Modifier.padding(start = 10.dp), Color.White, fontSize = 44.sp, fontWeight = FontWeight.Black, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 12f))) }
    }
    Text(title.name, Modifier.padding(start = 2.dp, top = 6.dp), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
    Text(title.year?.toString().orEmpty(), Modifier.padding(start = 2.dp, bottom = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Ana sayfadaki tanıtım sırası. Ekrana gelince yüklenir. */
@Composable
fun InfoRow(app: OlcStreamApp, navigator: Navigator, shelf: TitleShelf, /** İlk on yapım sıra numarasıyla. */ isNumbered: Boolean = false) {
    val catalog by app.extras.titles.collectAsStateWithLifecycle()
    val list by produceState<List<TitleInfo>?>(null, shelf, catalog) { value = quietly { catalog.titles(shelf) }.orEmpty() }
    if (list?.isEmpty() == true) return
    Column {
        ShelfTitle(if (isNumbered) shelf.title else "${shelf.emoji} ${shelf.title}") { navigator.open(Page.InfoShelf(shelf)) }
        LazyRow(Modifier.heightIn(min = 220.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(list.orEmpty().let { if (isNumbered) it.take(10) else it }, key = { _, it -> it.id }) { place, it -> InfoCard(it, Modifier.width(LocalLook.current.posters.width.dp), number = if (isNumbered) place + 1 else null) { navigator.open(Page.Info(it)) } }
        }
    }
}

@Composable
fun InfoShelfScreen(app: OlcStreamApp, navigator: Navigator, shelf: TitleShelf) {
    val catalog = app.extras.titles.collectAsStateWithLifecycle().value
    var list by remember { mutableStateOf<List<TitleInfo>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var isDone by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    LaunchedEffect(Unit) {
        while (!isDone) {
            snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.size - 12 }.first { it }
            val more = quietly { catalog.titles(shelf, page++) }.orEmpty()
            val before = list.size
            list = (list + more).distinctBy { it.id }
            isDone = list.size == before
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(shelf.title, navigator::back)
        if (isDone && list.isEmpty()) Notice(Icons.Rounded.Movie, tr("Liste alınamadı"), tr("Bağlantını denetleyip yeniden aç."))
        LazyVerticalGrid(GridCells.Adaptive(104.dp), state = grid, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { InfoCard(it, first = it.id == list.first().id) { navigator.open(Page.Info(it)) } }
        }
    }
}

/** Tanıtım sıralarından açılan sayfa. İçerik kullanıcının hesaplarındaysa oradan izlenir. */
@Composable
fun InfoScreen(app: OlcStreamApp, navigator: Navigator, title: TitleInfo) {
    var info by remember(title) { mutableStateOf(title) }
    var plot by remember(title) { mutableStateOf<String?>(null) }
    var matches by remember(title) { mutableStateOf<List<MediaItem>?>(null) }
    val wishes by app.extras.wishes.collectAsStateWithLifecycle()
    val gate = rememberAlertGate(app)
    LaunchedEffect(title) {
        val titles = app.extras.titles.value
        quietly { titles.complete(title) }?.let { info = it }
        plot = titles.turkishPlot(info)
        matches = withContext(Dispatchers.Default) { val catalog = app.library.catalog(title.kind).value; TitleIndex(catalog).item(info)?.let(catalog::variants).orEmpty() }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(title.name, navigator::back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item("ozet") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Artwork(info.poster, info.name, Modifier.width(128.dp).aspectRatio(2 / 3f), showsName = true, shape = CardShape)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(info.name, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                        info.rating?.let { Rating(it) }
                        Text(listOfNotNull(info.year?.toString(), info.runtime).joinToString("  ·  "), fontSize = 14.sp)
                        info.genres?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            val found = matches
            if (found == null) item("ara") { Box(Modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() } }
            else if (found.isEmpty()) item("yok") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Hint(tr("Hesaplarında bu adla bulunamadı. Listelerde başka bir adla kayıtlı olabilir."))
                    val waits = wishes.any { it.name == info.name && it.kind == info.kind }
                    OutlinedButton({ if (waits) app.extras.toggleWish(info) else gate { app.extras.toggleWish(info) } }, Modifier.fillMaxWidth().tvFocus(round, first = true)) { Text(if (waits) tr("Gelince haber verilecek") else tr("Gelince haber ver")) }
                }
            }
            else items(found.take(8), key = { it.id }) { item ->
                Button({ navigator.open(item) }, Modifier.fillMaxWidth().tvFocus(round, first = item.id == found.first().id)) { Text((if (item.kind == MediaKind.Series) tr("Bölümler") else tr("İzle")) + (app.library.account(item.account)?.let { ": ${it.name}" } ?: ""), maxLines = 1) }
            }
            info.trailer?.let { trailer -> item("fragman") { OutlinedButton({ val video = WebVideo(trailer, tr("Fragman: {1}", info.name)); navigator.video = video to WebVideoList(tr("Fragman"), listOf(video)) }, Modifier.fillMaxWidth().tvFocus(round)) { Text(tr("Fragman")) } } }
            (plot ?: info.plot)?.let { item("konu") { Text(it, fontSize = 15.sp, lineHeight = 21.sp) } }
            if (info.directors.isNotEmpty()) item("yonetmen") { Hint(tr("Yönetmen: {1}", info.directors.joinToString())) }
            if (info.cast.isNotEmpty()) item("oyuncular") { Box(Modifier.bleed(16.dp)) { CastRow(app, navigator, info.cast.take(15)) } }
        }
    }
}

@Composable
fun PlatformScreen(app: OlcStreamApp, navigator: Navigator, platform: Platform) {
    var kind by rememberSaveable { mutableStateOf(MediaKind.Series) }
    val movies by app.library.catalog(MediaKind.Movie).collectAsStateWithLifecycle()
    val series by app.library.catalog(MediaKind.Series).collectAsStateWithLifecycle()
    val lists = remember(platform, movies, series) { mapOf(MediaKind.Series to series, MediaKind.Movie to movies).mapValues { (_, catalog) -> catalog.platforms[platform].orEmpty().allItems() } }
    val shown = lists.getValue(kind).ifEmpty { lists.values.firstOrNull { it.isNotEmpty() }.orEmpty() }
    Column(Modifier.fillMaxSize()) {
        TopBar(platform.title, navigator::back)
        if (lists.values.all { it.isNotEmpty() }) Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(kind == MediaKind.Series, { kind = MediaKind.Series }, { Text(tr("Diziler")) }, Modifier.tvFocus(ChipShape))
            FilterChip(kind == MediaKind.Movie, { kind = MediaKind.Movie }, { Text(tr("Filmler")) }, Modifier.tvFocus(ChipShape))
        }
        if (shown.isEmpty() && (movies.isEmpty || series.isEmpty)) EmptyLibrary(app, navigator, tr("içerik")) else PosterGrid(shown, navigator::open)
    }
}

/** "2 sa 5 dk" */
private fun length(seconds: Double): String { val minutes = Math.round(seconds / 60).toInt(); return if (minutes < 60) tr("{1} dk", minutes) else if (minutes % 60 == 0) tr("{1} sa", minutes / 60) else tr("{1} sa {2} dk", minutes / 60, minutes % 60) }

/** Bir ayın özeti. Bilgi cihazdan çıkmaz. */
@Composable
fun StatsScreen(app: OlcStreamApp, navigator: Navigator) {
    val stats by app.extras.stats.collectAsStateWithLifecycle()
    var isLast by rememberSaveable { mutableStateOf(false) }
    var asks by remember { mutableStateOf(false) }
    val month = remember(stats, isLast) { stats.month(YearMonth.now().minusMonths(if (isLast) 1 else 0)) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // Renk türe aittir, sıraya göre değişmez.
    val kinds = listOf(Triple(MediaKind.Live, tr("Canlı"), Color(if (isDark) 0xFF338CED else 0xFF257DE0)), Triple(MediaKind.Movie, tr("Film"), Color(if (isDark) 0xFFE76624 else 0xFFF47230)), Triple(MediaKind.Series, tr("Dizi"), Color(if (isDark) 0xFF00A888 else 0xFF00B894)))
    SettingsPage(tr("İzleme istatistiklerim"), navigator) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!isLast, { isLast = false }, { Text(tr("Bu ay")) }, Modifier.tvFocus(ChipShape, first = true))
            FilterChip(isLast, { isLast = true }, { Text(tr("Geçen ay")) }, Modifier.tvFocus(ChipShape))
        }
        if (month.total == 0.0) { Notice(Icons.Rounded.BarChart, tr("Henüz kayıt yok"), tr("Sen izledikçe burası dolar.")); return@SettingsPage }
        FramedCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Toplam {1}", length(month.total)), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.spacedBy(2.dp)) { for ((kind, _, color) in kinds) month.kinds[kind]?.takeIf { it > 0 }?.let { Box(Modifier.weight(it.toFloat()).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color)) } }
                for ((kind, name, color) in kinds) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                    Text(name, Modifier.weight(1f).padding(start = 8.dp))
                    Text(length(month.kinds[kind] ?: 0.0), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        for ((name, value) in listOf(tr("İzlenen gün") to "${month.watchedDays}", tr("Günlük ortalama") to length(month.average), tr("En uzun seri") to tr("{1} gün", month.longestStreak), tr("İzlenen yayın") to "${month.titles.size}")) FramedCard { Text(name, Modifier.weight(1f)); Text(value, fontWeight = FontWeight.Bold) }
        ListTitle(tr("En çok izlediklerin"))
        month.titles.take(5).forEachIndexed { index, title -> FramedCard { Text("${index + 1}", fontWeight = FontWeight.Bold); Text(title.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(length(title.seconds), color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        ListTitle(tr("Gün gün"))
        Bars(month.days.map { it.second }, kinds[0].third, { "${it + 1}" }, 7) { tr("{1}. gün: {2}", it + 1, length(month.days[it].second)) }
        ListTitle(tr("Saat saat"))
        Bars(month.hours, kinds[0].third, { "$it" }, 6) { tr("Saat {1}: {2}", it, length(month.hours[it])) }
        Hint(tr("Bu bilgiler yalnızca bu cihazda durur."))
        OutlinedButton({ asks = true }, Modifier.fillMaxWidth().tvFocus(round)) { Text(tr("Sıfırla")) }
    }
    if (asks) AlertDialog({ asks = false }, title = { Text(tr("Bütün istatistikler silinsin mi?")) }, confirmButton = { TextButton({ asks = false; app.extras.resetStats() }) { Text(tr("Sil")) } }, dismissButton = { TextButton({ asks = false }) { Text(tr("Vazgeç")) } })
}

@Composable
private fun Bars(values: List<Double>, color: Color, label: (Int) -> String, step: Int, note: (Int) -> String) {
    var chosen by remember(values.size) { mutableIntStateOf(-1) }
    val top = values.max().coerceAtLeast(1.0)
    FramedCard {
        Column {
            Text(if (chosen in values.indices) note(chosen) else tr("En çok {1}", length(values.max())), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().height(130.dp).padding(top = 8.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
                values.forEachIndexed { index, value ->
                    Box(Modifier.weight(1f).fillMaxHeight().pointerInput(values) { detectTapGestures { chosen = index } }, Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight((value / top).toFloat().coerceIn(0.005f, 1f)).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(color.copy(alpha = if (chosen < 0 || chosen == index) 1f else 0.4f)))
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) { for (index in values.indices step step) Text(label(index), Modifier.weight(minOf(step, values.size - index).toFloat()), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
fun TitleSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    var key by remember { mutableStateOf(app.extras.tmdbKey) }
    SettingsPage(tr("Film bilgileri"), navigator) {
        Hint(tr("Puan, fragman ve oyuncular anahtarsız gelir. Türkçe ad, konu ve afişler ile konu sıraları için kendi ücretsiz TMDB anahtarını ekleyebilirsin."))
        Field(key, { key = it }, tr("TMDB anahtarı"), onDone = { app.extras.setTmdbKey(key); navigator.back() })
        Button({ app.extras.setTmdbKey(key); navigator.back() }, Modifier.fillMaxWidth().tvFocus(round)) { Text(tr("Kaydet")) }
        Hint(tr("Anahtar: themoviedb.org'da üye ol, Ayarlar > API bölümünden \"API Key\" al."))
        Hint("This product uses the TMDB API but is not endorsed or certified by TMDB.")
    }
}

@Composable
fun TraktScreen(app: OlcStreamApp, navigator: Navigator) {
    val trakt = app.extras.trakt
    val tokens by trakt.tokens.collectAsStateWithLifecycle()
    val code by trakt.code.collectAsStateWithLifecycle()
    val problem by trakt.problem.collectAsStateWithLifecycle()
    val waiting by trakt.waiting.collectAsStateWithLifecycle()
    var id by remember { mutableStateOf(trakt.clientId) }
    var sends by remember { mutableStateOf(trakt.sends) }
    var takes by remember { mutableStateOf(trakt.takes) }
    val isTv = LocalIsTv.current
    val context = LocalContext.current
    fun browse(address: String) { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (_: ActivityNotFoundException) { } }
    SettingsPage("Trakt", navigator) {
        val shown = code
        if (tokens != null) {
            FramedCard { Text(tr("Bağlı"), Modifier.weight(1f), fontWeight = FontWeight.Medium); if (waiting.isNotEmpty()) Text(tr("{1} işaret bekliyor", waiting.size)) }
            SwitchRow(tr("İzlediklerimi Trakt'a gönder"), sends) { sends = it; trakt.sends = it }
            SwitchRow(tr("Trakt'ta izlenenleri işaretle"), takes) { takes = it; trakt.takes = it }
            Hint(tr("Bir film veya dizinin sayfasını açınca Trakt'ta izlenmiş olanlar burada da izlendi olur. IMDb kaydı bulunamayan içerik gönderilmez."))
            OutlinedButton(trakt::disconnect, Modifier.fillMaxWidth().tvFocus(round)) { Text(tr("Bağlantıyı kes")) }
        } else if (shown != null) {
            Text(shown.user, Modifier.fillMaxWidth().padding(12.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (isTv) QrCode(shown.page, Modifier.size(180.dp)) else Button({ browse(shown.page) }, Modifier.fillMaxWidth()) { Text(tr("Trakt sayfasını aç")) }
            Hint(tr("Açılan sayfada ({1}) Trakt hesabına gir ve bu kodu yaz. Onaylayınca bağlantı kendiliğinden tamamlanır.", shown.page))
            OutlinedButton(trakt::cancel, Modifier.fillMaxWidth().tvFocus(round, first = true)) { Text(tr("Vazgeç")) }
        } else {
            Field(id, { id = it }, "Client ID", onDone = { if (id.isNotBlank()) trakt.connect(id) })
            Button({ trakt.connect(id) }, Modifier.fillMaxWidth().tvFocus(round), enabled = id.isNotBlank()) { Text(tr("Trakt'a bağlan")) }
            ListTitle(tr("Client ID nasıl alınır?"))
            Hint(tr("1. developer.trakt.tv/apps sayfasını aç.\n2. GitHub hesabını bir kez bağla, sonra Create app'e dokun.\n3. Ada Olc Stream, Redirect URIs alanına {1} yaz.\n4. Çıkan Client ID'yi yukarıya yapıştır. Ücretsizdir ve bir kez yapılır.", Trakt.REDIRECT))
            if (!isTv) OutlinedButton({ browse("https://developer.trakt.tv/apps") }, Modifier.fillMaxWidth()) { Text(tr("Trakt geliştirici sayfasını aç")) }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Hint("Olc Stream uses Trakt but is not endorsed or certified by Trakt.")
    }
}

/** Ana sayfadaki satırları sıralama, gizleme ve kategori ekleme. */
@Composable
fun IconMenuScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    val chosen = IconMenu.of(look.iconMenu)
    var open by remember { mutableStateOf<IconMenu?>(null) }
    fun set(list: List<IconMenu>) = app.library.updateLook { it.copy(iconMenu = list.map { one -> one.id }) }
    SettingsPage(tr("Simge menüsü"), navigator) {
        ListTitle(tr("Menüdekiler"))
        for (entry in chosen) CountRow(entry.title, null) { open = entry }
        Hint(tr("Ana ekranda Olc Stream simgesine basılı tutunca listenin başındaki dört seçenek çıkar. Taşımak ya da çıkarmak için birine bas."))
        val others = IconMenu.entries - chosen.toSet()
        if (others.isNotEmpty()) ListTitle(tr("Eklenebilecekler"))
        for (entry in others) Option(entry.title, false) { set(chosen + entry) }
    }
    open?.let { entry ->
        val index = chosen.indexOf(entry)
        if (index < 0) return@let
        fun move(to: Int) { val list = (chosen - entry).toMutableList(); list.add(to.coerceIn(0, list.size), entry); set(list) }
        AlertDialog({ open = null }, title = { Text(entry.title) }, confirmButton = { TextButton({ open = null }) { Text(tr("Bitti")) } }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Option(tr("Yukarı al ({1}. sırada)", index + 1), false, first = true) { move(index - 1) }
                Option(tr("Aşağı al"), false) { move(index + 1) }
                Option(tr("Çıkar"), false) { open = null; set(chosen - entry) }
            }
        })
    }
}

@Composable
fun HomeRowsScreen(app: OlcStreamApp, navigator: Navigator) {
    val saved by app.extras.rows.collectAsStateWithLifecycle()
    val hidden by app.extras.hiddenRows.collectAsStateWithLifecycle()
    val rows = HomeRow.all(saved)
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<MediaKind?>(null) }
    fun name(row: String) = HomeRow.entries.firstOrNull { it.name == row }?.title
        ?: MediaKind.entries.firstOrNull { it.name == row.substringBefore(':') }?.let { kind -> app.library.catalog(kind).value.sections.firstOrNull { it.id == row.substringAfter(':') }?.title } ?: tr("Bulunamayan kategori")
    SettingsPage(tr("Ana sayfa"), navigator) {
        val isSimple by app.extras.isSimple.collectAsStateWithLifecycle()
        val limit by app.extras.accountLimit.collectAsStateWithLifecycle()
        SwitchRow(tr("Sade ana sayfa"), isSimple, true, app.extras::setSimple)
        if (isSimple) {
            val keepsFavorites by app.extras.simpleFavorites.collectAsStateWithLifecycle()
            SwitchRow(tr("Sade ana sayfada favorileri göster"), keepsFavorites, app.extras::setSimpleFavorites)
        }
        Hint(tr("Yalnızca bölüm kutuları, son izlediklerin ve açıksa favorilerin görünür. ") + if (LocalIsTv.current) tr("Menü kalkar, bölümlere kutulardan girilir, Geri tuşu geri getirir.")
            else tr("Alt çubuk kalkar, bölümlere kutulardan girilir, sol alttaki ev düğmesi geri getirir."))
        val showsCapsules by app.extras.showsCapsules.collectAsStateWithLifecycle()
        SwitchRow(tr("Hesap kapsülleri"), showsCapsules, app.extras::setCapsules)
        Hint(tr("Hesap kapsülleri ana sayfanın üstünde durur. Dokununca o hesabın içeriği listelerde görünür ya da gizlenir."))
        ListTitle(tr("Kutular ve sıra"))
        Hint(tr("Satıra dokununca ana sayfaya eklenir veya çıkar, sağındaki düğmeyle yeri değişir. İçeriği olmayan satır ana sayfada görünmez."))
        // Eklenen satır ve düğmesi ayrı ayrı seçilir, kumandada sağ tuşla düğmeye geçilir.
        for (row in rows) Row(verticalAlignment = Alignment.CenterVertically) {
            FramedCard(Modifier.weight(1f), onClick = { app.extras.toggleRow(row) }) {
                Column(Modifier.weight(1f)) { Text(name(row), fontSize = 16.sp); HomeRow.entries.firstOrNull { it.name == row }?.note?.let { Hint(it) } }
                Switch(row !in hidden, null)
            }
            BarButton(Icons.Rounded.SwapVert, tr("{1}: yerini değiştir", name(row))) { open = row }
        }
        val details by app.extras.detailLimit.collectAsStateWithLifecycle()
        if (HomeRow.AccountState.name !in hidden || HomeRow.AccountDetails.name !in hidden) ListTitle(tr("Gösterilecek hesap sayısı"))
        if (HomeRow.AccountState.name !in hidden) Choices(HomeRow.AccountState.title, (0..6).toList(), limit, { if (it == 0) tr("Hepsi") else "$it" }, app.extras::setAccountLimit)
        if (HomeRow.AccountDetails.name !in hidden) Choices(HomeRow.AccountDetails.title, (0..6).toList(), details, { if (it == 0) tr("Hepsi") else "$it" }, app.extras::setDetailLimit)
        ListTitle(tr("Ana sayfaya kategori ekle"))
        for ((kind, title) in listOf(MediaKind.Live to tr("Canlı"), MediaKind.Movie to tr("Film"), MediaKind.Series to tr("Dizi"))) CountRow(title, null) { adding = kind }
        OutlinedButton(app.extras::resetRows, Modifier.fillMaxWidth().tvFocus(round)) { Text(tr("İlk haline dön")) }
    }
    open?.let { row ->
        val index = rows.indexOf(row)
        fun move(by: Int) { val list = rows.toMutableList(); list.removeAt(index); list.add((index + by).coerceIn(0, list.size), row); app.extras.setRows(list) }
        AlertDialog({ open = null }, title = { Text(name(row)) }, confirmButton = { TextButton({ open = null }) { Text(tr("Bitti")) } }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Option(tr("Yukarı al ({1}. sırada)", index + 1), false, first = true) { move(-1) }
                Option(tr("Aşağı al"), false) { move(1) }
                if (':' in row) Option(tr("Ana sayfadan çıkar"), false) { app.extras.setRows(rows - row); open = null }
            }
        })
    }
    adding?.let { kind ->
        AlertDialog({ adding = null }, title = { Text(tr("Kategori seç")) }, confirmButton = { TextButton({ adding = null }) { Text(tr("Bitti")) } }, text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(app.library.catalog(kind).value.sections, key = { it.id }) { section ->
                    val row = "${kind.name}:${section.id}"
                    Option(section.shownTitle, row in rows) { app.extras.setRows(if (row in rows) rows - row else rows + row) }
                }
            }
        })
    }
}
