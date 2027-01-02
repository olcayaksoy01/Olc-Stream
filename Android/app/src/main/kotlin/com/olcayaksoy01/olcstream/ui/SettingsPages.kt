package com.olcayaksoy01.olcstream.ui
import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.BuildConfig
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AccountStatus
import com.olcayaksoy01.olcstream.core.Addon
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.MANUAL_REFRESH
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** Ayarların girişi. Bölümler ve sıraları iPhone'dakiyle aynıdır, yalnızca Android'de olanlar yakın oldukları yere eklenir. */
@Composable
fun SettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val settings by app.library.settings.collectAsStateWithLifecycle()
    val profile by app.library.profile.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    val context = LocalContext.current
    fun open(page: Page): () -> Unit = { navigator.open(page) }
    var query by rememberSaveable { mutableStateOf("") }
    SettingsPage(tr("Ayarlar"), navigator) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Ayarlarda ara")) }, singleLine = true, shape = CardShape)
        if (query.isNotBlank()) {
            val found = remember(query) { foundSettings(query, isTv) }
            if (found.isEmpty()) Hint(tr("\"{1}\" için ayar bulunamadı.", query.trim()))
            for ((entry, topics) in found) FramedCard(onClick = open(entry.page)) {
                Column(Modifier.weight(1f)) {
                    Text(entry.title, fontSize = 16.sp)
                    if (topics.isNotEmpty()) Hint(topics.take(3).joinToString(", "))
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@SettingsPage
        }
        ListTitle(tr("Kaynaklar"))
        CountRow(tr("Hesaplar"), accounts.count { !it.isAddon }, first = true, onClick = open(Page.Accounts))
        CountRow(tr("Kategoriler"), null, onClick = open(Page.Categories))
        CountRow(tr("Profiller: {1}", profile.name), null, onClick = open(Page.Profiles))
        CountRow(tr("Çocuk modu"), null, onClick = open(Page.ChildSettings))
        CountRow(tr("Eklentiler"), accounts.count { it.isAddon }, onClick = open(Page.Addons))

        ListTitle(tr("İzleme"))
        CountRow(tr("Oynatıcı: {1}", settings.player.title), null, onClick = open(Page.Players))
        CountRow(tr("Oynatma ve Canlı TV"), null, onClick = open(Page.PlayerSettings))
        CountRow(tr("Saat ve hava durumu"), null, onClick = open(Page.WeatherSettings))
        CountRow(tr("Altyazı"), null, onClick = open(Page.Subtitles))
        CountRow(tr("Film bilgisi"), null, onClick = open(Page.TitleSettings))
        CountRow(tr("Listeler"), null, onClick = open(Page.Lists))
        CountRow("Trakt", null, onClick = open(Page.Trakt))

        ListTitle(tr("Kişiselleştirme"))
        CountRow(tr("Dil") + ": " + AppLanguage.current.title, null, onClick = open(Page.Language))
        CountRow(tr("Görünüm"), null, onClick = open(Page.Appearance))
        CountRow(tr("Ana sayfa"), null, onClick = open(Page.HomeRows))
        if (!isTv) CountRow(tr("Simge menüsü"), null, onClick = open(Page.IconMenuPage))
        CountRow(tr("Bildirimler"), null, onClick = open(Page.Alerts))
        CountRow(tr("Erişilebilirlik"), null, onClick = open(Page.Accessibility))
        // iPhone'da olmayanlar bölümün sonunda durur.
        if (isTv) CountRow(tr("Televizyon ve ekran koruyucu"), null, onClick = open(Page.Television))
        else CountRow(tr("Widget'lar"), null, onClick = open(Page.Widgets))

        ListTitle(tr("Uygulama"))
        CountRow(tr("Yedekle ve geri yükle"), null, onClick = open(Page.Backup))
        HistoryRows(app)
        var asks by remember { mutableStateOf(false) }
        CountRow(tr("İzleme geçmişini temizle"), null) { asks = true }
        CountRow(tr("Hakkında"), null, onClick = open(Page.About))
        var startsOver by remember { mutableStateOf(false) }
        CountRow(tr("Tüm ayarları sıfırla"), null) { startsOver = true }
        var resets by remember { mutableStateOf(false) }
        CountRow(tr("Her şeyi sıfırla"), null) { resets = true }
        if (asks) AlertDialog(
            { asks = false }, title = { Text(tr("Geçmiş temizlensin mi?")) }, text = { Text(tr("Kaldığın yerler, izlendi işaretleri ve son izlenen kanallar silinir. Favorilerin kalır.")) },
            confirmButton = { TextButton({ asks = false; app.library.clearHistory() }) { Text(tr("Temizle")) } }, dismissButton = { TextButton({ asks = false }) { Text(tr("Vazgeç")) } })
        if (startsOver) AlertDialog(
            { startsOver = false }, title = { Text(tr("Ayarlar ilk haline dönsün mü?")) },
            text = { Text(tr("Görünüm, oynatma, bildirim, dil ve öteki ayarlar ilk kurulduğu gibi olur. Hesapların, favorilerin, izlediklerin, profillerin, kilitlerin ve anahtarların kalır.")) },
            confirmButton = { TextButton({ startsOver = false; app.playback.stop(); app.radio.stop(); com.olcayaksoy01.olcstream.data.Reset.run(app); app.backup.restart() }) { Text(tr("Sıfırla")) } },
            dismissButton = { TextButton({ startsOver = false }) { Text(tr("Vazgeç")) } })
        if (resets) AlertDialog(
            { resets = false }, title = { Text(tr("Her şey silinsin mi?")) },
            text = { Text(tr("Hesapların, favorilerin, izlediklerin ve bütün ayarların bu cihazdan silinir, geri alınamaz. Kaydettiğin yedek dosyaları kalır. Uygulama kapanır, açınca boş gelir.")) },
            confirmButton = { TextButton({ (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData() }) { Text(tr("Her şeyi sil ve kapat"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ resets = false }) { Text(tr("Vazgeç")) } })
    }
}

/** Dil değişince uygulama yeniden açılır, hiçbir sayfada eski dilden yazı kalmaz. */
@Composable
private fun LanguageRow(language: AppLanguage, isSelected: Boolean, onClick: () -> Unit) = FramedCard(isSelected = isSelected, onClick = onClick, first = isSelected) {
    Text(language.title, Modifier.weight(1f), fontSize = 16.sp)
    if (isSelected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
}

@Composable
fun LanguageScreen(app: OlcStreamApp, navigator: Navigator) {
    val chosen = remember { com.olcayaksoy01.olcstream.data.LanguageStore.choice(app) }
    SettingsPage(tr("Dil"), navigator) {
        for (language in AppLanguage.entries) LanguageRow(language, language == chosen) {
            if (language != chosen) { com.olcayaksoy01.olcstream.data.LanguageStore.choose(app, language); app.playback.stop(); app.radio.stop(); app.backup.restart() }
        }
        Hint(tr("Seçince uygulama o dilde yeniden açılır. Kanal, film ve kategori adları hesabından geldiği gibi kalır."))
    }
}

/** IPTV hesapları ve medya sunucuları. Eklentiler kendi sayfasındadır. */
@Composable
fun AccountsScreen(app: OlcStreamApp, navigator: Navigator) {
    val all by app.library.accounts.collectAsStateWithLifecycle()
    val problems by app.library.problems.collectAsStateWithLifecycle()
    val options by app.library.options.collectAsStateWithLifecycle()
    val accounts = all.filter { !it.isAddon }
    SettingsPage(tr("Hesaplar"), navigator) {
        for (account in accounts) FramedCard(onClick = { navigator.open(Page.AccountInfo(account.id)) }, first = account === accounts.first()) {
            Column(Modifier.weight(1f)) {
                Text(account.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                val note = problems[account.id] ?: if (account.isHidden) tr("Gizli") else account.typeTitle
                Text(note, fontSize = 13.sp, color = if (account.id in problems) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                val status by produceState<AccountStatus?>(null, account.id) { if (account.isXtream) value = quietly { app.library.status(account) } }
                status?.let { found ->
                    val end = found.expiresAt?.let { SimpleDateFormat("dd.MM.yyyy", AppLanguage.locale).format(Date(it * 1000)) }
                    Hint(listOfNotNull(tr("Aktif"), end?.let { tr("Bitiş {1}", it) }, found.devices?.let { tr("Cihaz {1}", it) }, found.delay?.let { tr("{1} ms", it) }).joinToString(" · "))
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FramedCard(onClick = { navigator.open(Page.AddAccount()) }, first = accounts.isEmpty()) {
            Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
            Text(tr("Hesap ekle"), Modifier.weight(1f), fontSize = 16.sp)
        }
        if (accounts.size > 1) CountRow(tr("IPTV karşılaştırması"), null) { navigator.open(Page.Compare) }
        SwitchRow(tr("Hesap girişinde kategori sor"), options.asksCategories) { on -> app.library.updateOptions { it.copy(asksCategories = on) } }
        ListTitle(tr("Yenileme"))
        Choices(tr("Listeleri yenile"), listOf(0, 1, 2, 3, 4, 6, 8, 12, 24, MANUAL_REFRESH), options.refreshHours, { when (it) { 0 -> tr("Her açılışta"); 1 -> tr("Her saat"); 24 -> tr("Günde bir"); MANUAL_REFRESH -> tr("Elle"); else -> tr("{1} saatte bir", it) } }) { value -> app.library.updateOptions { it.copy(refreshHours = value) } }
        Choices(tr("Yayın akışını (EPG) yenile"), listOf(0, 3, 6, 12, 24), options.guideHours, { if (it == 0) tr("Günde bir") else tr("{1} saatte bir", it) }) { value -> app.library.updateOptions { it.copy(guideHours = value) } }
        if (all.isNotEmpty()) {
            val isRefreshing by app.library.isRefreshing.collectAsStateWithLifecycle()
            FramedCard(onClick = { app.library.refresh() }) {
                Column(Modifier.weight(1f)) {
                    Text(if (isRefreshing) tr("Listeler güncelleniyor") else tr("Şimdi güncelle"), fontSize = 16.sp)
                    app.library.lastRefresh.let { if (it > 0) Hint(tr("Son güncelleme: ") + SimpleDateFormat("d MMMM HH:mm", AppLanguage.locale).format(Date(it))) }
                }
                if (isRefreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        CountRow(tr("DNS sunucusu"), null) { navigator.open(Page.Connection) }
    }
}

@Composable
fun AddonsScreen(app: OlcStreamApp, navigator: Navigator) {
    val all by app.library.accounts.collectAsStateWithLifecycle()
    val problems by app.library.problems.collectAsStateWithLifecycle()
    val addons = all.filter { it.isAddon }
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var chosen by remember { mutableStateOf<String?>(null) }
    fun install() {
        if (isWorking || address.isBlank()) return
        isWorking = true; problem = null
        scope.launch {
            try { app.library.add(Addon.account(app.library.newId(), "", address.trim())); address = "" } catch (error: SourceException) { problem = error.message } finally { isWorking = false }
        }
    }
    SettingsPage(tr("Eklentiler"), navigator) {
        Hint(tr("Film, dizi, kanal ve yayın veren Stremio eklentileri. Eklentinin manifest.json adresini yapıştır."))
        Field(address, { address = it }, tr("Eklenti adresi"), KeyboardType.Uri, placeholder = "https://…/manifest.json") { install() }
        WorkButton(tr("Eklentiyi kur"), isWorking, address.isNotBlank()) { install() }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ListTitle(tr("Kurulu eklentiler"))
        if (addons.isEmpty()) Hint(tr("Henüz kurulu eklenti yok."))
        for (addon in addons) FramedCard(onClick = { chosen = addon.id }) {
            Column(Modifier.weight(1f)) {
                Text(addon.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(problems[addon.id] ?: if (addon.isHidden) tr("Kapalı") else tr("Açık"), fontSize = 13.sp, color = if (addon.id in problems) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(!addon.isHidden, null)
        }
    }
    var deletes by remember { mutableStateOf(false) }
    val addon = addons.firstOrNull { it.id == chosen } ?: return
    val place = addons.indexOf(addon)
    if (deletes) AlertDialog(
        { deletes = false }, title = { Text(tr("Eklenti silinsin mi?")) }, text = { Text(tr("{1} ve listeleri kaldırılır.", addon.name)) },
        confirmButton = { TextButton({ deletes = false; chosen = null; app.library.remove(addon) }) { Text(tr("Sil"), color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton({ deletes = false }) { Text(tr("Vazgeç")) } })
    else AlertDialog({ chosen = null }, title = { Text(addon.name) }, text = {
        Column {
            TextButton({ app.library.setHidden(addon, !addon.isHidden) }) { Text(if (addon.isHidden) tr("Aç") else tr("Kapat")) }
            TextButton({ app.library.move(addon, -1) }, enabled = place > 0) { Text(tr("Yukarı taşı")) }
            TextButton({ app.library.move(addon, 1) }, enabled = place < addons.lastIndex) { Text(tr("Aşağı taşı")) }
            TextButton({ chosen = null; navigator.open(Page.AccountInfo(addon.id)) }) { Text(tr("Bilgileri ve düzenle")) }
            TextButton({ deletes = true }) { Text(tr("Sil"), color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton({ chosen = null }) { Text(tr("Bitti")) } })
}

@Composable
fun SubtitlesScreen(app: OlcStreamApp, navigator: Navigator) = SettingsPage(tr("Altyazı"), navigator) { SubtitleStyleOptions(app) }

@Composable
fun AccessibilityScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    SettingsPage(tr("Erişilebilirlik"), navigator) {
        SwitchRow(tr("Ekran okuyucu (TalkBack) açıkken oynatıcı düğmelerini hep göster"), options.spokenControls) { on -> app.library.updateOptions { it.copy(spokenControls = on) } }
        Hint(tr("Kapalıyken düğmeler ekran okuyucuda da birkaç saniye sonra gizlenir."))
    }
}

@Composable
fun AboutScreen(navigator: Navigator) = SettingsPage(tr("Hakkında"), navigator) {
    val links = LocalUriHandler.current
    FramedCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Olc Stream ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Medium)
            Text(tr("Geliştiren: 01cay"), fontSize = 14.sp)
            Hint(tr("Uygulama hiçbir kanal, sunucu veya hesap içermez."))
        }
    }
    ListTitle(tr("Kaynaklar ve lisanslar"))
    // TMDB'nin istediği açıklama, sözcükleri değiştirilmez.
    Hint("This product uses the TMDB API but is not endorsed or certified by TMDB.")
    for ((title, address) in sources) CountRow(title, null) {
        // Televizyonda tarayıcı olmayabilir.
        try { links.openUri(address) } catch (_: IllegalArgumentException) { } catch (_: android.content.ActivityNotFoundException) { }
    }
}

private val sources = listOf(
    tr("Film bilgisi: TMDB") to "https://www.themoviedb.org/", tr("Radyo listesi: Radio Browser") to "https://www.radio-browser.info/",
    "Spor: TheSportsDB" to "https://www.thesportsdb.com/", "Harita: OpenStreetMap (ODbL)" to "https://www.openstreetmap.org/copyright",
    tr("Hava: Open-Meteo (CC BY 4.0)") to "https://open-meteo.com/", tr("Fırtınalar: GDACS") to "https://www.gdacs.org/", tr("Hava: MET Norway (CC BY 4.0)") to "https://www.met.no/en",
    tr("Hava: OpenWeather") to "https://openweathermap.org/", tr("Hava: WeatherAPI.com") to "https://www.weatherapi.com/", tr("Hava: Pirate Weather") to "https://pirateweather.net/",
    tr("Hava: Tomorrow.io") to "https://www.tomorrow.io/", tr("Hava: Visual Crossing") to "https://www.visualcrossing.com/", tr("Hava: Weatherbit") to "https://www.weatherbit.io/",
    tr("Hava ölçümleri: NOAA Aviation Weather Center") to "https://aviationweather.gov/", tr("Ay görüntüleri: NASA") to "https://science.nasa.gov/svs/",
    "ExoPlayer, AndroidX Media3 (Apache 2.0)" to "https://github.com/androidx/media", "libVLC (LGPL 2.1)" to "https://code.videolan.org/videolan/vlc-android",
    "mpv (GPL)" to "https://mpv.io/", "FFmpeg (GPL 3)" to "https://ffmpeg.org/",
)
