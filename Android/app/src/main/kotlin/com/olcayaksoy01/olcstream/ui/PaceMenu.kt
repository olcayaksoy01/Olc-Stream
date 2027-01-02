package com.olcayaksoy01.olcstream.ui
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CardPace
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Recents
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.ui.isTelevision

/** Uzun bir listeden tek seçim. Kumanda seçili satırda başlar. */
@Composable
fun <T> PickDialog(title: String, all: List<T>, selected: T, name: (T) -> String, onClose: () -> Unit, extra: (@Composable () -> Unit)? = null, pick: (T) -> Unit) {
    val list = rememberLazyListState(maxOf(all.indexOf(selected) - 1, 0))
    AlertDialog(onClose, title = { Text(title) }, text = {
        // Pencere arkadaki sayfanın ve menünün kumanda yerini değiştirmez.
        CompositionLocalProvider(LocalPageFocus provides remember { PageFocus() }, LocalMenuFocus provides remember { MenuFocus() }) {
            LazyColumn(Modifier.heightIn(max = 420.dp), list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                extra?.let { item { it() } }
                items(all) { Option(name(it), it == selected, first = it == selected) { pick(it); onClose() } }
            }
        }
    }, confirmButton = { TextButton(onClose) { Text(tr("Kapat")) } })
}

/** Çok seçenekli ayar: satırda seçili olan yazar, seçenekler basınca açılır. */
@Composable
fun <T> PickRow(title: String, all: List<T>, selected: T, name: (T) -> String, pick: (T) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    FramedCard(onClick = { isOpen = true }) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp, maxLines = 2)
        Text(name(selected), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
    }
    if (isOpen) PickDialog(title, all, selected, name, { isOpen = false }, pick = pick)
}

/** Kartların geçiş süresi, her bölümün kendi seçimidir. */
@Composable
fun PaceButton(app: OlcStreamApp, section: CardSection) {
    val options by app.library.options.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    val pace = options.pace(section)
    BarButton(Icons.Rounded.Timer, tr("Geçiş süresi: {1}", section.title(pace)), tint = if (pace == CardPace.RANDOM) LocalContentColor.current else MaterialTheme.colorScheme.primary) { isOpen = true }
    if (isOpen) PickDialog(tr("Geçiş süresi"), section.choices, pace, section::title, { isOpen = false }, extra = {
        // Televizyonda küçük pencere ve kilit ekranı yoktur.
        if (!LocalContext.current.isTelevision()) Column {
            ListTitle(tr("Uygulamadan çıkınca"))
            SwitchRow(tr("Ses sürsün"), options.playsLocked) { on -> app.library.updateOptions { it.copy(playsLocked = on) } }
            if (section != CardSection.Radio) SwitchRow(tr("Küçük pencere açılsın"), options.window) { on -> app.library.updateOptions { it.copy(window = on) } }
            ListTitle(tr("Geçiş süresi"))
        }
    }) { value -> app.library.updateOptions { it.copy(cardPaces = it.cardPaces + (section.id to value)) } }
}

/** Açıkken kartlar ve kendiliğinden geçen radyolar karışık gelir. */
@Composable
fun ShuffleButton(app: OlcStreamApp, section: CardSection) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val isOn = options.isShuffled(section, isTv)
    BarButton(Icons.Rounded.Shuffle, tr("Karışık") + ": " + if (isOn) tr("Açık") else tr("Kapalı"), tint = if (isOn) MaterialTheme.colorScheme.primary else LocalContentColor.current) {
        app.library.updateOptions { it.copy(cardsShuffled = !isOn) }
    }
}

/** Seçilen süre dolunca radyo ve açık yayın kapanır. */
@Composable
fun SleepButton(app: OlcStreamApp) {
    val end by app.playback.sleep.collectAsStateWithLifecycle()
    var isOpen by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    val clock = end?.takeIf { it > 0 }?.let { hour(it / 1000) }
    BarButton(Icons.Rounded.Bedtime, tr("Uyku zamanlayıcısı: {1}", clock ?: tr("Kapalı")), tint = if (clock == null) LocalContentColor.current else MaterialTheme.colorScheme.primary) { isOpen = true }
    if (isOpen) PickDialog(
        if (clock == null) tr("Uyku zamanlayıcısı") else tr("Saat {1} olunca kapanacak", clock), listOf<Int?>(null) + CardPace.sleeps, chosen.takeIf { clock != null },
        { if (it == null) tr("Kapalı") else CardPace.title(it * 60) }, { isOpen = false }) { chosen = it; app.playback.sleepIn(it) }
}

/** Radyo çalarken ekranı simsiyah yapar, radyo sürer. Bir tuş veya dokunuş geri getirir. */
@Composable
fun DarkButton(app: OlcStreamApp) {
    val radio by app.radio.state.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? MainActivity ?: return
    if (radio.station != null) BarButton(Icons.Rounded.BrightnessLow, tr("Ekranı karart")) { activity.rest(isDark = true) }
}

/** İzlenenlerin ne kadar sonra silineceği, `kinds` için birer satır. */
@Composable
fun HistoryChoices(app: OlcStreamApp, kinds: List<MediaKind>) {
    val options by app.library.options.collectAsStateWithLifecycle()
    fun set(change: PlayOptions.() -> PlayOptions) { app.library.updateOptions { it.change() }; app.library.expireRecents() }
    for (kind in kinds) when (kind) {
        MediaKind.Live -> Choices(tr("Son izlenen kanalları sil"), Recents.hours, options.recentHours, Recents::title) { set { copy(recentHours = it) } }
        MediaKind.Movie -> Choices(tr("Son izlenen filmleri sil"), Recents.hours, options.filmHours, Recents::title) { set { copy(filmHours = it) } }
        MediaKind.Series -> Choices(tr("Son izlenen dizileri sil"), Recents.hours, options.seriesHours, Recents::title) { set { copy(seriesHours = it) } }
    }
}

/** Silme süreleri Ayarlar'da birer satırdır, seçenekler pencerede açılır. */
@Composable
fun HistoryRows(app: OlcStreamApp) {
    val options by app.library.options.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<MediaKind?>(null) }
    fun title(kind: MediaKind) = when (kind) { MediaKind.Live -> tr("Son izlenen kanalları sil"); MediaKind.Movie -> tr("Son izlenen filmleri sil"); MediaKind.Series -> tr("Son izlenen dizileri sil") }
    fun hours(kind: MediaKind) = when (kind) { MediaKind.Live -> options.recentHours; MediaKind.Movie -> options.filmHours; MediaKind.Series -> options.seriesHours }
    for (kind in MediaKind.entries) CountRow("${title(kind)}: ${Recents.title(hours(kind))}", null) { open = kind }
    open?.let { kind ->
        PickDialog(title(kind), Recents.hours, hours(kind), Recents::title, { open = null }) { value ->
            app.library.updateOptions { when (kind) { MediaKind.Live -> it.copy(recentHours = value); MediaKind.Movie -> it.copy(filmHours = value); MediaKind.Series -> it.copy(seriesHours = value) } }
            app.library.expireRecents()
        }
    }
}

/** Silme süresini izlenenlerin yanından açar. */
@Composable
fun HistoryButton(app: OlcStreamApp, kinds: List<MediaKind>) {
    var isOpen by remember { mutableStateOf(false) }
    BarButton(Icons.Rounded.AutoDelete, tr("Silme süresi")) { isOpen = true }
    if (isOpen) AlertDialog({ isOpen = false }, title = { Text(tr("Silme süresi")) }, text = {
        CompositionLocalProvider(LocalPageFocus provides remember { PageFocus() }, LocalMenuFocus provides remember { MenuFocus() }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                HistoryChoices(app, kinds)
                if (kinds != listOf(MediaKind.Live)) Hint(tr("Silinen film veya dizide kaldığın yer de gider."))
            }
        }
    }, confirmButton = { TextButton({ isOpen = false }) { Text(tr("Kapat")) } })
}
