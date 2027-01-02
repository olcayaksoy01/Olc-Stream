package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.content.ActivityNotFoundException
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Episode
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Season
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.data.SavedVideo
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.player.Screens
import com.olcayaksoy01.olcstream.player.Status
import com.olcayaksoy01.olcstream.player.picture
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Aynı anda 2 veya 4 kanal. Ekrana basınca sesi ona geçer, bir daha basınca kanalı değişir. */
@Composable
fun ScreensScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val screens = remember { Screens(app, app.library) }
    val active by screens.active.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf<Int?>(null) }
    val count = options.screens
    LifecycleStartEffect(Unit) {
        app.playback.stop()
        app.radio.stop()
        // Uygulamaya dönünce açık kanallar yeniden başlar.
        screens.cells.forEach { cell -> cell.state.value.channel?.let(cell::open) }
        onStopOrDispose { val channels = screens.cells.map { it.state.value.channel }; screens.close(); channels.forEachIndexed { index, channel -> screens.cells[index].keep(channel) } }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Çoklu ekran"), navigator::back) {
            for (number in listOf(2, 4)) FilterChip(count == number, {
                app.library.updateOptions { it.copy(screens = number) }
                if (number == 2) { screens.cells.drop(2).forEach { it.close() }; if (active > 1) screens.select(0) }
            }, { Text(tr("{1} kanal", number)) }, Modifier.padding(end = 8.dp).tvFocus(ChipShape))
        }
        val columns = if (count == 4 || LocalConfiguration.current.screenWidthDp >= 600) 2 else 1
        Column(Modifier.fillMaxSize(), Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            for (row in 0 until count / columns) Row(Modifier.weight(1f, fill = false), Arrangement.spacedBy(3.dp)) {
                for (column in 0 until columns) {
                    val index = row * columns + column
                    ScreenCell(screens.cells[index], index == active, Modifier.weight(1f).aspectRatio(16 / 9f), first = index == 0) { isSame -> if (isSame || screens.cells[index].state.value.channel == null) choosing = index else screens.select(index) }
                }
            }
        }
    }
    choosing?.let { index -> ChannelPicker(app, { choosing = null }, if (screens.cells[index].state.value.channel == null) null else ({ screens.cells[index].close(); choosing = null })) { screens.open(it, index); choosing = null } }
}

@Composable
private fun ScreenCell(cell: Screens.Cell, isActive: Boolean, modifier: Modifier, first: Boolean, onTap: (Boolean) -> Unit) {
    val state by cell.state.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.clip(shape).background(Color(0xFF1E1E1E)).then(if (isActive && state.channel != null) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier), Alignment.Center) {
        val engine = state.engine
        if (engine != null) key(engine) {
            val stills = (LocalContext.current.applicationContext as OlcStreamApp).stills
            var container by remember { mutableStateOf<FrameLayout?>(null) }
            AndroidView({ context -> FrameLayout(context).also { container = it; engine.attach(it) } }, Modifier.fillMaxSize(), onRelease = { engine.detach() })
            LaunchedEffect(state.status == Status.Playing) { if (state.status == Status.Playing) cell.leaveNotice(stills) { container?.picture() } }
        }
        when {
            state.channel == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Rounded.AddCircle, null, tint = Color.White); Text(tr("Kanal seç"), color = Color.White) }
            state.status == Status.Loading -> CircularProgressIndicator(color = Color.White)
            state.status == Status.Failed -> Text(tr("Kanal açılamadı"), color = Color.White)
        }
        state.channel?.let { channel ->
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(if (isActive) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (isActive) tr("Sesi açık") else tr("Sesi kapalı"), Modifier.size(16.dp), tint = Color.White)
                Text(channel.shownName, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize().tap(shape, first = first) { onTap(isActive) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelPicker(app: OlcStreamApp, onClose: () -> Unit, remove: (() -> Unit)?, pick: (MediaItem) -> Unit) {
    val catalog by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val recents by app.library.recentChannels.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val shown = remember(catalog, query, favorites, recents) { if (query.isBlank()) (favorites.filter { it.kind == MediaKind.Live } + recents + catalog.liveSections.asSequence().flatMap { it.items }.take(200)).distinctBy { it.id } else catalog.search(query).take(200) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val focus = remember { PageFocus() }
        CompositionLocalProvider(LocalPageFocus provides focus) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Field(query, { query = it }, tr("Kanal ara")) { }
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (remove != null) item("kapat") { FramedCard(onClick = remove) { Text(tr("Bu ekranı kapat")) } }
                    items(shown, key = { it.id }) { channel -> FramedCard(onClick = { pick(channel) }, first = channel.id == shown.first().id) { ChannelLogo(channel.artwork, channel.shownName); Text(channel.shownName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
                }
            }
        }
    }
}

/** İndirilenler ve cihazdan eklenen videolar. */
@Composable
fun SavedScreen(app: OlcStreamApp, navigator: Navigator) {
    val videos by app.downloads.videos.collectAsStateWithLifecycle()
    var progress by remember { mutableStateOf<Map<String, Float?>>(emptyMap()) }
    var removing by remember { mutableStateOf<SavedVideo?>(null) }
    LaunchedEffect(videos) { while (true) { progress = app.downloads.progress(); delay(1_500) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) app.downloads.add(uri, uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: tr("Video")) }
    SettingsPage(tr("Videolarım"), navigator) {
        for (video in videos) {
            val done = progress[video.id]
            FramedCard(onLongClick = { removing = video }, onClick = { if (done == 1f) app.playback.playFree(video.title, video.address, isLive = false) else removing = video }, first = video === videos.first()) {
                Artwork(video.artwork, video.title, Modifier.width(54.dp).aspectRatio(2 / 3f), shape = CardShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(video.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Hint(listOfNotNull(video.detail, if (video.id in progress && done == null) tr("İndirilemedi") else if (done != null && done < 1f) tr("İndiriliyor, %{1}", (done * 100).toInt()) else null).joinToString("  ·  "))
                    if (done != null && done < 1f) LinearProgressIndicator({ done }, Modifier.fillMaxWidth(), drawStopIndicator = {})
                }
            }
        }
        HistoryChoices(app, MediaKind.entries)
        CountRow(tr("Cihazdan video ekle"), null, first = videos.isEmpty()) { try { picker.launch(arrayOf("video/*")) } catch (_: ActivityNotFoundException) { } }
        Hint(tr("Kendi Jellyfin, Emby veya Plex sunucundaki film ve bölümleri sayfalarındaki İndir düğmesiyle indirebilirsin. Silmek için videoya basılı tut."))
    }
    removing?.let { video ->
        AlertDialog({ removing = null }, title = { Text(tr("{1} silinsin mi?", video.title)) }, confirmButton = { TextButton({ app.downloads.remove(video); removing = null }) { Text(tr("Sil")) } }, dismissButton = { TextButton({ removing = null }) { Text(tr("Vazgeç")) } })
    }
}

/** Film için tek düğme, dizide sezonun bölümlerini seçtirir. */
@Composable
fun DownloadButton(app: OlcStreamApp, navigator: Navigator, item: MediaItem, season: Season?) {
    val videos by app.downloads.videos.collectAsStateWithLifecycle()
    var problem by remember { mutableStateOf<String?>(null) }
    var chooses by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun start(episode: Episode?) = scope.launch { problem = try { app.downloads.start(item, episode); null } catch (error: SourceException) { error.message } }
    val isSeries = item.kind == MediaKind.Series
    if (isSeries && season == null) return
    val isSaved = remember(videos) { !isSeries && app.downloads.find(item, null) != null }
    OutlinedButton({ if (isSaved) navigator.open(Page.Saved) else if (isSeries) chooses = true else start(null) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(if (isSaved) tr("Videolarım'da") else if (isSeries) tr("Bölüm indir") else tr("İndir")) }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (chooses && season != null) AlertDialog({ chooses = false }, title = { Text(tr("{1}. sezon", season.number)) }, confirmButton = { TextButton({ chooses = false; navigator.open(Page.Saved) }) { Text(tr("Videolarım")) } }, text = {
        LazyColumn { items(season.episodes, key = { it.id }) { episode ->
            val has = remember(videos) { app.downloads.find(item, episode) != null }
            TextButton({ start(episode) }, enabled = !has) { Text("${episode.number}. ${episode.title}" + if (has) tr("  (indirildi)") else "") }
        } }
    })
}

@Composable
fun CastOptions(app: OlcStreamApp, onClose: () -> Unit) {
    val cast = app.playback.cast
    val targets by cast.targets.collectAsStateWithLifecycle()
    val target by app.playback.target.collectAsStateWithLifecycle()
    DisposableEffect(Unit) { cast.search(); onDispose { if (app.playback.target.value == null) cast.stop() } }
    Option(tr("Bu cihazda"), target == null) { app.playback.sendTo(null); onClose() }
    for (item in targets) Option(item.displayName ?: item.name, item.name == target?.name) { app.playback.sendTo(item); onClose() }
    if (targets.isEmpty()) Row(Modifier.padding(8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Text(tr("Televizyon aranıyor")) }
    Hint(tr("Chromecast'i olan televizyonlar görünür. Telefon ve televizyon aynı Wi-Fi'de olmalı."))
}
