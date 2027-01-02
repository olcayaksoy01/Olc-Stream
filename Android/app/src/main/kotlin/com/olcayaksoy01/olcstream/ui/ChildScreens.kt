package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.ChildTime
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.isAdultCategory
import com.olcayaksoy01.olcstream.core.isChildCategory
import com.olcayaksoy01.olcstream.data.shownTitle
import kotlinx.coroutines.delay

internal fun title(kind: MediaKind) = when (kind) { MediaKind.Live -> tr("Canlı"); MediaKind.Movie -> tr("Film"); MediaKind.Series -> tr("Dizi") }

/** Ayarlar > Çocuk modu: görünecek kategoriler ve başlatma düğmesi. */
@Composable
fun ChildSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val library = app.library
    val child by library.child.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(MediaKind.Live) }
    val catalog by library.catalog(kind).collectAsStateWithLifecycle()
    var asksCode by remember { mutableStateOf(false) }
    val all = remember(catalog) { catalog.sections.filter { !it.title.isAdultCategory } }
    val chosen = child.categories[kind].orEmpty()
    fun choose(ids: Set<String>) = library.updateChild { it.copy(categories = it.categories + (kind to ids)) }
    fun start() { app.radio.stop(); navigator.pages.clear(); library.updateChild { it.copy(isOn = true) } }

    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Çocuk modu"), navigator::back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("baslat") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ if (child.hasCode) start() else asksCode = true }, Modifier.fillMaxWidth().tvFocus(CardShape, first = true), enabled = child.categories.values.any { it.isNotEmpty() }) { Text(tr("Çocuk modunu başlat")) }
                    Text(
                        tr("Yalnızca aşağıda seçtiğin kategoriler görünür. Ayarlar, arama ve öteki sekmeler kapanır. Çıkmak için şifre gerekir."),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    StepRow(tr("Günlük süre sınırı"), ChildTime.name(child.minutes), child.minutes, 0..ChildTime.MOST, ChildTime.STEP) { limit -> library.updateChild { it.copy(minutes = limit) } }
                    Hint(tr("Uygulama çocuk modunda açık kaldıkça sayılır. Süre bitince yayın kapanır, ertesi gün baştan başlar."))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (choice in MediaKind.entries) FilterChip(kind == choice, { kind = choice }, { Text(title(choice)) }, Modifier.tvFocus(ChipShape))
                    }
                    OutlinedButton({ choose(chosen + all.filter { it.title.isChildCategory }.map { it.id }) }, Modifier.fillMaxWidth().tvFocus(CardShape)) { Text(tr("Adında çocuk geçenleri seç")) }
                }
            }
            item("sayi") { ListTitle(if (all.isEmpty()) tr("Bu bölümde kategori yok") else tr("{1} kategori seçili", chosen.size)) }
            items(all, key = { it.id }) { section ->
                FramedCard(onClick = { choose(if (section.id in chosen) chosen - section.id else chosen + section.id) }) {
                    Text(section.shownTitle, Modifier.weight(1f))
                    Switch(section.id in chosen, null)
                }
            }
        }
    }
    if (asksCode) CodeDialog(tr("Şifre belirle"), tr("Çocuk modundan bu şifreyle çıkılır."), tr("En az 4 rakam"), tr("Başlat"), { asksCode = false }) { code ->
        if (code.length < 4) false else { library.updateChild { it.withCode(code) }; start(); true }
    }
}

/** `accept` yanlış döndürürse pencere açık kalır. */
@Composable
fun CodeDialog(title: String, text: String, label: String, button: String, onClose: () -> Unit, forgot: (() -> Unit)? = null, accept: (String) -> Boolean) {
    var code by remember { mutableStateOf("") }
    var isWrong by remember { mutableStateOf(false) }
    AlertDialog(
        onClose, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text)
                OutlinedTextField(
                    code, { code = it.filter(Char::isDigit).take(12); isWrong = false }, Modifier.leavesWithArrows(), label = { Text(label) }, singleLine = true, isError = isWrong,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (isWrong) Text(if (code.length < 4) tr("En az 4 rakam yaz.") else tr("Şifre yanlış."), color = MaterialTheme.colorScheme.error)
                if (forgot != null) TextButton(forgot) { Text(tr("Şifremi unuttum")) }
            }
        },
        confirmButton = { TextButton({ if (!accept(code)) isWrong = true }) { Text(button) } },
        dismissButton = { TextButton(onClose) { Text(tr("Vazgeç")) } })
}

/** Çocuk modu açıkken uygulamanın tamamı: yalnızca seçilen kategoriler. */
@Composable
fun ChildHome(app: OlcStreamApp, navigator: Navigator) {
    val library = app.library
    val catalogs = MediaKind.entries.associateWith { library.catalog(it).collectAsStateWithLifecycle().value }
    val context = LocalContext.current
    var asks by remember { mutableStateOf(false) }
    var isForgotten by remember { mutableStateOf(false) }
    fun leave() { app.playback.stop(); navigator.pages.clear(); library.updateChild { it.copy(isOn = false) } }
    val owner = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) leave() }
    BackHandler { asks = true }
    val time by library.childTime.collectAsStateWithLifecycle()
    val child by library.child.collectAsStateWithLifecycle()
    val isOver = time.isOver(child.minutes, java.time.LocalDate.now().toString())
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Çocuk modu")) { BarButton(Icons.Rounded.Lock, tr("Çocuk modundan çık")) { asks = true } }
        val sections = catalogs.flatMap { (kind, catalog) -> catalog.sections.map { kind to it } }
        if (isOver) Notice(Icons.Rounded.Bedtime, tr("Bugünkü süre bitti"), tr("Yarın yeniden izleyebilirsin."), Modifier.fillMaxSize(), tr("Çocuk modundan çık")) { asks = true }
        else if (sections.isEmpty()) Notice(Icons.Rounded.ChildCare, tr("Burada içerik yok"), tr("Seçilen kategoriler boş ya da listeler henüz alınmadı."), Modifier.fillMaxSize())
        else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(sections, key = { (kind, section) -> kind.name + section.id }) { (kind, section) ->
                val first = section === sections.first().second
                val more = { navigator.open(Page.Shelf(kind, ShelfKind.Category, section.id, section.shownTitle)) }
                if (kind == MediaKind.Live) ChannelShelf(section.shownTitle, section.items.take(20), first, more) { app.playback.playChannel(it) }
                else PosterShelf(section.shownTitle, section.items, more, first, navigator::open)
            }
        }
    }
    if (asks) CodeDialog(
        tr("Şifreyi gir"), tr("Çocuk modundan çıkmak için."), tr("Şifre"), tr("Çık"), { asks = false },
        forgot = {
            // Şifre unutulduysa cihazın kendi kilidiyle çıkılır.
            @Suppress("DEPRECATION")
            val intent = (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).createConfirmDeviceCredentialIntent(tr("Çocuk modu"), tr("Çocuk modundan çıkmak için"))
            if (intent != null) owner.launch(intent) else isForgotten = true
        }) { code -> library.child.value.opens(code).also { if (it) leave() } }
    if (isForgotten) AlertDialog(
        { isForgotten = false }, title = { Text(tr("Cihazın kilidi yok")) },
        text = { Text(tr("Bu cihazda ekran kilidi bulunmadığı için şifresiz çıkılamaz. Cihazın ayarlarından Olc Stream'in verilerini silersen hesaplarını yeniden eklemen gerekir.")) },
        confirmButton = { TextButton({ isForgotten = false }) { Text(tr("Tamam")) } })
}

/** Çocuk modu ekrandayken süreyi sayar, bitince açık olanı kapatır. */
@Composable
fun ChildClock(app: OlcStreamApp, navigator: Navigator) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            // Ekran açık kalmış olabilir, yeni gün hemen görülsün.
            app.library.addChildTime(0)
            while (true) {
                delay(10_000)
                app.library.addChildTime(10)
                if (app.library.childTime.value.isOver(app.library.child.value.minutes, java.time.LocalDate.now().toString())) {
                    if (app.playback.state.value.isOn) app.playback.stop()
                    navigator.isFull = false
                    navigator.pages.clear()
                }
            }
        }
    }
}
