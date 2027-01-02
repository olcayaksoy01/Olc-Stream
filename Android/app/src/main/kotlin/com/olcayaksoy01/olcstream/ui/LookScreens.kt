package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.IconPace
import com.olcayaksoy01.olcstream.core.Palette
import com.olcayaksoy01.olcstream.core.ScenerySource
import com.olcayaksoy01.olcstream.data.AppIcon
import com.olcayaksoy01.olcstream.data.Look
import com.olcayaksoy01.olcstream.data.PosterSize
import com.olcayaksoy01.olcstream.data.TextScale
import com.olcayaksoy01.olcstream.data.TextStyle
import com.olcayaksoy01.olcstream.data.ThemeMode
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(app: OlcStreamApp, navigator: Navigator) {
    val settings by app.library.settings.collectAsStateWithLifecycle()
    val look by app.library.look.collectAsStateWithLifecycle()
    fun set(change: Look.() -> Look) = app.library.updateLook(change)
    SettingsPage(tr("Görünüm"), navigator) {
        Choices(tr("Tema"), Palette.themes, Palette.find(look.palette), { it.title }) { app.choose(it) }
        Hint(tr("Carbon gece moduna uyar. Açık dışındakiler hep koyudur."))
        CountRow(tr("Arka plan rengi") + (Palette.backgrounds.firstOrNull { it.id == look.palette }?.let { ": ${it.title}" } ?: ""), null) { navigator.open(Page.Backgrounds) }

        ListTitle(tr("Ekran"))
        Choices(tr("Arayüz"), listOf(false, true), look.isClassic, { if (it) tr("Klasik") else tr("Yeni") }) { isClassic ->
            // Ayarlar açık kalırsa değişen ana sayfa fark edilmiyor.
            if (isClassic != look.isClassic) { set { copy(isClassic = isClassic) }; navigator.open(Tab.Home) }
        }
        if (look.isClassic) Hint(tr("Canlı, Film ve Dizi iki sütun klasör olarak açılır. Ekran tasarımı Klasik'te kullanılmaz."))
        CountRow(tr("Ana sayfa tasarımı: {1}", look.home.title), null) { navigator.open(Page.HomeDesigns) }
        if (!look.isClassic) CountRow(tr("Ekran tasarımı: {1}", look.screen.title), null) { navigator.open(Page.ScreenDesigns) }
        CountRow(tr("Sekme çubuğu"), null) { navigator.open(Page.Tabs) }
        Choices(tr("Gece modu"), ThemeMode.entries, settings.theme, { it.title }) { mode -> app.library.update { it.copy(theme = mode) } }
        Choices(tr("Yazı stili"), TextStyle.entries, look.text, { it.title }) { set { copy(text = it) } }
        Choices(tr("Yazı boyutu"), TextScale.entries, look.scale, { it.title }) { set { copy(scale = it) } }
        Choices(tr("Afiş boyutu"), PosterSize.entries, look.posters, { it.title }) { set { copy(posters = it) } }
        Choices(tr("Dizi bölümleri"), listOf(false, true), look.episodesAcross, { if (it) tr("Yan yana") else tr("Alt alta") }) { set { copy(episodesAcross = it) } }

        CountRow(tr("Uygulama simgesi"), null) { navigator.open(Page.Icons) }
        ListTitle(tr("Menü rengi"))
        FilterChip(Tint.entries.none { it.id == settings.color }, { app.library.update { it.copy(color = "") } }, { Text(if (Palette.find(look.palette).accent == null) tr("Simge rengiyle aynı") else tr("Temayla aynı")) }, Modifier.tvFocus(ChipShape))
        val isDark = settings.isDark(look)
        FlowRow(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp)) {
            for (tint in Tint.entries) {
                val color = Color(if (isDark) tint.dark else tint.light)
                val isSelected = settings.color == tint.id
                Box(
                    Modifier.size(46.dp).clip(CircleShape).background(color).then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                        .tap(CircleShape) { app.library.update { it.copy(color = tint.id) } }, Alignment.Center) {
                    if (isSelected) Icon(Icons.Rounded.Check, tint.title, tint = if (isDark) Color.Black else Color.White)
                }
            }
        }
        if (!LocalIsTv.current) SwitchRow(tr("Televizyon görünümü (kumandayla kullanım)"), false) { on -> app.library.update { it.copy(isTv = on) } }
    }
}

/** Yalnızca televizyonda olan ayarlar: ana ekran, iPhone'dan yayın ve ekran koruyucu. */
@Composable
fun TelevisionScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    SettingsPage(tr("Televizyon ve ekran koruyucu"), navigator) {
        SwitchRow(tr("Televizyonun ana ekranına içerik gönder"), look.fillsHome) { on -> app.library.updateLook { it.copy(fillsHome = on) }; app.tvHome.send() }
        SwitchRow(tr("iPhone'dan yayın al (Televizyona gönder)"), look.receives) { on -> app.library.updateLook { it.copy(receives = on) }; if (on) app.receiver.start() else app.receiver.close() }
        SwitchRow(tr("Televizyon görünümü (kumandayla kullanım)"), LocalIsTv.current) { on -> app.library.update { it.copy(isTv = on) } }
        val sources by app.scenery.sources.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val activity = LocalActivity.current as? MainActivity
        ListTitle(tr("Ekran koruyucu"))
        if (activity != null) CountRow(tr("Ekran koruyucuyu şimdi aç"), null) { activity.rest() }
        SwitchRow(tr("Uygulama açıkken 5 dakika boşta kalınca çıksın"), look.rests) { on -> app.library.updateLook { it.copy(rests = on) } }
        ListTitle(tr("Ekran koruyucunun resimleri"))
        for (source in ScenerySource.entries) SwitchRow(source.title, source in sources) { app.scenery.set(source, it) }
        CountRow(tr("Resim anahtarları"), null) { navigator.open(Page.SceneryKeys) }
        // Televizyonların bir kısmında bu ayar sayfası hiç yoktur, satır boşa basılmasın diye gizlenir.
        val settings = remember { Intent(Settings.ACTION_DREAM_SETTINGS).takeIf { it.resolveActivity(context.packageManager) != null } }
        if (settings != null) CountRow(tr("Televizyonun ekran koruyucusunu seç"), null) { try { context.startActivity(settings) } catch (_: ActivityNotFoundException) { } catch (_: SecurityException) { } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconsScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    fun set(change: Look.() -> Look) = app.library.updateLook(change)
    SettingsPage(tr("Uygulama simgesi"), navigator) {
        Hint(tr("Simge, uygulamadan çıkınca ana ekranda değişir. Ana ekrana ayrıca koyduğun kısayolu yeniden eklemen gerekebilir."))
        SwitchRow(tr("Simge kendiliğinden değişsin"), look.shufflesIcon) { set { copy(shufflesIcon = it) } }
        if (look.shufflesIcon) Choices(tr("Simge değişimi"), IconPace.Mode.entries, look.iconMode, { it.title }) { set { copy(iconsInOrder = it == IconPace.Mode.InOrder) } }
        if (look.shufflesIcon) Choices(tr("Süre"), IconPace.hours, look.iconHours, IconPace::title) { set { copy(iconHours = it) } }
        if (look.shufflesIcon) for (group in AppIcon.Group.entries) SwitchRow("    " + group.title, group.id !in look.skippedIcons) { set { copy(skippedIcons = if (it) skippedIcons - group.id else skippedIcons + group.id) } }
        for (group in AppIcon.Group.entries) {
            ListTitle(group.title)
            if (group == AppIcon.Group.Colors) SwitchRow(tr("Her zaman koyu"), look.iconAlwaysDark) { set { copy(iconAlwaysDark = it) } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((id, name) in group.icons) {
                    val picture = iconPictures[if (look.iconAlwaysDark && group == AppIcon.Group.Colors) id + "_koyu" else id] ?: continue
                    Column(Modifier.width(84.dp).tap { set { copy(icon = id) } }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(picture), name, Modifier.size(64.dp).then(if (look.icon == id) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier).padding(4.dp))
                        Text(name, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center, maxLines = 2, color = if (look.icon == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/** Ana ekran widget'ları. Android 8'den beri uygulama içinden eklenebilir. */
@Composable
fun WidgetsScreen(app: OlcStreamApp, navigator: Navigator) {
    val manager = remember { AppWidgetManager.getInstance(app) }
    val mine = remember { manager?.installedProviders.orEmpty().filter { it.provider.packageName == app.packageName } }
    val canPin = Build.VERSION.SDK_INT >= 26 && manager?.isRequestPinAppWidgetSupported == true
    SettingsPage(tr("Widget'lar"), navigator) {
        Hint(if (canPin) tr("Dokununca ana ekranına eklenir, sonra basılı tutup boyunu değiştirebilirsin.") else tr("Ana ekranda boş bir yere basılı tut, Widget'lar'dan Olc Stream'i seç."))
        for (info in mine) {
            val text = if (Build.VERSION.SDK_INT >= 31) info.loadDescription(app)?.toString() else null
            FramedCard(onClick = { if (canPin && Build.VERSION.SDK_INT >= 26) manager.requestPinAppWidget(info.provider, null, null) }, first = info === mine.first()) {
                Column(Modifier.weight(1f)) {
                    Text(info.loadLabel(app.packageManager), fontWeight = FontWeight.Medium)
                    if (text != null) Hint(text)
                }
                if (canPin) Icon(Icons.Rounded.Add, tr("Ekle"), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun BackupScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.backup.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var updates by rememberSaveable { mutableStateOf(true) }
    var isWorking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isWorking = true
        app.library.scope.launch {
            val name = withContext(Dispatchers.IO) { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } ?: tr("Yedek dosyası")
            message = try { app.backup.save(uri, name, password, updates); password = ""; again = ""; tr("Yedek kaydedildi: {1}", name) } catch (_: IOException) { tr("Yedek buraya yazılamadı. Başka bir yer seç.") }
            isWorking = false
        }
    }
    val cloud by app.cloud.state.collectAsStateWithLifecycle()
    SettingsPage(tr("Yedekle ve geri yükle"), navigator) {
        CountRow("pCloud: " + if (!cloud.isConnected) tr("Bağlı değil") else if (cloud.isAutomatic) tr("Otomatik") else tr("Bağlı"), null, first = true) { navigator.open(Page.Cloud) }
        Hint(tr("Yedeğin kendi pCloud hesabına gider, başka telefonda da oradan geri yüklenir."))
        ListTitle(tr("Yedek al"))
        Hint(tr("Hesapların, favorilerin, kaldığın yerler ve ayarların tek bir şifreli dosyaya yazılır. Dosyayı başka bir Android telefonda veya televizyonda \"Yedeği yükle\" ile açabilirsin. iPhone bu dosyayı açamaz."))
        state.file?.let { file ->
            FramedCard {
                Column(Modifier.weight(1f)) {
                    Text(tr("Otomatik yedek açık"), fontWeight = FontWeight.Medium)
                    Hint("$file  ·  " + if (state.hasFailed) tr("Son güncelleme yazılamadı") else SimpleDateFormat("d MMMM HH:mm", AppLanguage.locale).format(Date(state.savedAt)))
                }
                TextButton(app.backup::turnOff, Modifier.tvFocus(CircleShape)) { Text(tr("Kapat")) }
            }
        }
        PasswordField(password, { password = it }, tr("Parola (en az 8 karakter)"))
        PasswordField(again, { again = it }, tr("Parola yeniden"))
        Hint(tr("Parolayı unutursan yedek açılamaz."))
        SwitchRow(tr("Otomatik güncel tut"), updates) { updates = it }
        WorkButton(tr("Yedek dosyası oluştur"), isWorking, password.length >= 8 && password == again) {
            try { picker.launch("Olc Stream ${java.time.LocalDate.now()}.olcyedek") } catch (_: ActivityNotFoundException) { message = tr("Bu cihazda dosya kaydetme ekranı yok.") }
        }
        message?.let { Text(it) }
        ListTitle(tr("Geri yükle"))
        CountRow(tr("Yedeği yükle (iPhone veya Android)"), null) { navigator.open(Page.Import) }
    }
}

@Composable
fun SceneryKeysScreen(app: OlcStreamApp, navigator: Navigator) {
    val keys by app.scenery.keys.collectAsStateWithLifecycle()
    SettingsPage(tr("Resim anahtarları"), navigator) {
        Hint(tr("Bu kaynaklar ücretsizdir ama kendi üyeliğinden aldığın anahtarı ister. Anahtarı olmayan kaynak atlanır."))
        for (source in ScenerySource.entries.filter { it.keyPage != null }) {
            var key by remember(source, keys[source]) { mutableStateOf(keys[source].orEmpty()) }
            Field(key, { key = it }, source.title.substringBefore(','), onDone = { app.scenery.setKey(source, key) })
            Hint(tr("Anahtar: {1}", source.keyPage))
            Button({ app.scenery.setKey(source, key) }, Modifier.tvFocus(ChipShape), enabled = key.trim() != keys[source].orEmpty()) { Text(tr("Kaydet")) }
        }
    }
}

/** Kendi vurgusu olan tema seçilince menü rengi de ona uyar. */
private fun OlcStreamApp.choose(palette: Palette) {
    library.updateLook { it.copy(palette = palette.id) }
    if (palette.accent != null) library.update { it.copy(color = "") }
}

@Composable
fun BackgroundScreen(app: OlcStreamApp, navigator: Navigator) {
    val look by app.library.look.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Arka plan rengi"), navigator::back)
        LazyVerticalGrid(
            if (LocalIsTv.current) GridCells.Adaptive(150.dp) else GridCells.Fixed(3), Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Hint(tr("Renge bas, hemen uygulanır. Vurgu rengi de ona göre değişir.")) }
            itemsIndexed(Palette.backgrounds) { index, palette ->
                val isChosen = palette.id == look.palette
                val accent = Color(palette.accent ?: 0xFFFFFFFF)
                Column(Modifier.tap(shape, first = index == 0) { app.choose(palette) }.semantics { selected = isChosen }.padding(3.dp), Arrangement.spacedBy(7.dp), Alignment.CenterHorizontally) {
                    Column(
                        Modifier.fillMaxWidth().aspectRatio(0.95f).background(Color(palette.background!!), shape).border(if (isChosen) 3.dp else 1.dp, if (isChosen) accent else colors.outline, shape).padding(13.dp),
                        Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(40.dp, 9.dp).background(accent, CircleShape))
                        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { repeat(2) { Box(Modifier.weight(1f).fillMaxSize().background(Color(palette.card), RoundedCornerShape(7.dp))) } }
                    }
                    Text(palette.title, fontSize = 13.sp, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { if (look.palette.isNotEmpty()) CountRow(tr("Varsayılana dön"), null) { app.choose(Palette.standard) } }
        }
    }
}
