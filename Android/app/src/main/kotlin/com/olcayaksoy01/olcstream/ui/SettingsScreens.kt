package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.olcayaksoy01.olcstream.BuildConfig
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Account
import com.olcayaksoy01.olcstream.core.AccountStatus
import com.olcayaksoy01.olcstream.core.AccountType
import com.olcayaksoy01.olcstream.core.Addon
import com.olcayaksoy01.olcstream.core.AppBackup
import com.olcayaksoy01.olcstream.core.Jellyfin
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.PhoneBackup
import com.olcayaksoy01.olcstream.core.Plex
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.Stalker
import com.olcayaksoy01.olcstream.data.PhoneReceiver
import com.olcayaksoy01.olcstream.data.PlayerChoice
import com.olcayaksoy01.olcstream.data.ThemeMode
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsPage(title: String, navigator: Navigator, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(title, navigator::back)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Hint(text: String) = Text(text, Modifier.padding(horizontal = 4.dp), fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun SwitchRow(title: String, isOn: Boolean, change: (Boolean) -> Unit) = SwitchRow(title, isOn, false, change)

/** [first]: kumanda sayfaya bu satırdan girer. */
@Composable
fun SwitchRow(title: String, isOn: Boolean, first: Boolean, change: (Boolean) -> Unit) {
    FramedCard(onClick = { change(!isOn) }, first = first) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp)
        Switch(isOn, null)
    }
}

@Composable
fun Field(value: String, change: (String) -> Unit, label: String, type: KeyboardType = KeyboardType.Text, placeholder: String? = null, onDone: (() -> Unit)? = null) {
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(label) }, placeholder = placeholder?.let { { Text(it) } }, singleLine = true, shape = CardShape,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, type, if (onDone == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = doneActions(onDone))
}

/** Klavyedeki onay tuşu klavyeyi kapatır ve sayfanın düğmesine basılmış gibi çalışır. */
private fun doneActions(onDone: (() -> Unit)?) =
    if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { defaultKeyboardAction(ImeAction.Done); onDone() })

@Composable
fun PasswordField(value: String, change: (String) -> Unit, label: String, onDone: (() -> Unit)? = null) {
    var isVisible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(label) }, singleLine = true, shape = CardShape,
        visualTransformation = if (isVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, false, KeyboardType.Password, ImeAction.Done),
        keyboardActions = doneActions(onDone),
        trailingIcon = { BarButton(if (isVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (isVisible) tr("Gizle") else tr("Göster")) { isVisible = !isVisible } })
}

@Composable
fun WorkButton(title: String, isWorking: Boolean, isEnabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(52.dp).tvFocus(CircleShape), enabled = isEnabled && !isWorking) {
        if (isWorking) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text(title, fontSize = 16.sp)
    }
}

@Composable
fun AddAccountScreen(app: OlcStreamApp, navigator: Navigator, editing: String?) {
    val old = remember { editing?.let(app.library::account) }
    var isPlaylist by rememberSaveable { mutableStateOf(old != null && old.playlist != null) }
    var type by rememberSaveable { mutableStateOf(old?.type) }
    var pin by remember { mutableStateOf<Plex.Companion.Pin?>(null) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var server by rememberSaveable { mutableStateOf(old?.server.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(old?.username.orEmpty()) }
    // Parola ekran kapanınca saklanan bilgiye yazılmaz.
    var password by remember { mutableStateOf(old?.password.orEmpty()) }
    var playlist by remember { mutableStateOf(old?.playlist.orEmpty()) }
    var isWorking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    /** İstenirse yeni hesabın kategorileri hemen gösterilir. */
    fun leave(hasCategories: Boolean) {
        navigator.back()
        if (hasCategories && editing == null && app.library.options.value.asksCategories) navigator.open(Page.Categories)
    }
    fun save() {
        isWorking = true
        problem = null
        scope.launch {
            try {
                val id = old?.id ?: app.library.newId()
                val title = name.trim().ifEmpty { tr("Hesap {1}", app.library.accounts.value.size + 1) }
                // Sağlayıcının verdiği liste bağlantısında hesap da yazar, film ve diziler de gelsin diye Xtream olarak eklenir.
                val typed = when (type) {
                    AccountType.Stalker -> Stalker.account(id, title, server, username)
                    AccountType.Media -> Jellyfin.signIn(id, title, server, username.trim(), password)
                    AccountType.Addon -> Addon.account(id, name.trim(), server)
                    AccountType.Plex, null -> null
                }
                if (typed != null) {
                    try { app.library.add(typed) } catch (error: SourceException) {
                        if (type != AccountType.Stalker || "://" in server) throw error
                        app.library.add(typed.copy(server = typed.server.replaceFirst("https://", "http://")))
                    }
                    leave(type == AccountType.Stalker)
                    return@launch
                }
                val account = if (isPlaylist) {
                    Account.fromPlaylistLink(id, title, playlist) ?: Account(id, title, playlist = playlist.trim())
                } else Account(id, title, Account.normalizedServer(server), username.trim(), password.trim())
                try {
                    app.library.add(account)
                } catch (error: SourceException) {
                    // Adres http:// yazılmadan girildiyse şifresiz bağlantı da denenir.
                    if (isPlaylist || "://" in server) throw error
                    app.library.add(account.copy(server = account.server.replaceFirst("https://", "http://")))
                }
                leave(true)
            } catch (error: SourceException) {
                problem = error.message
            } finally {
                isWorking = false
            }
        }
    }

    // Plex'e kendi sayfasında giriş yapılır, onaylanınca sunucular kendiliğinden eklenir.
    LaunchedEffect(type == AccountType.Plex) {
        if (type != AccountType.Plex) { pin = null; return@LaunchedEffect }
        try {
            val asked = Plex.pin()
            pin = asked
            while (true) {
                delay(3_000)
                val found = com.olcayaksoy01.olcstream.core.quietly { Plex.accounts(asked, app.library::newId) } ?: continue
                if (found.isEmpty()) { problem = tr("Plex hesabında sunucu bulunamadı."); break }
                isWorking = true
                for (account in found) try { app.library.add(account) } catch (error: SourceException) { problem = "${account.name}: ${error.message}" }
                isWorking = false
                if (problem == null) navigator.back()
                break
            }
        } catch (error: SourceException) { problem = error.message }
    }
    val isReady = if (type == AccountType.Plex) false else if (type == AccountType.Addon) server.isNotBlank() else if (type == AccountType.Stalker) server.isNotBlank() && username.isNotBlank()
        else if (type == AccountType.Media) server.isNotBlank() && username.isNotBlank() else if (isPlaylist) playlist.isNotBlank() else server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
    fun submit() { if (isReady && !isWorking) save() }

    SettingsPage(if (old == null) tr("Hesap ekle") else tr("Hesabı düzenle"), navigator) {
        if (old == null) @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!isPlaylist && type == null, { isPlaylist = false; type = null }, { Text("Xtream") }, Modifier.tvFocus(ChipShape, first = true))
            FilterChip(isPlaylist, { isPlaylist = true; type = null }, { Text(tr("M3U bağlantısı")) }, Modifier.tvFocus(ChipShape))
            for (each in AccountType.entries) FilterChip(type == each, { isPlaylist = false; type = each; problem = null }, { Text(each.title) }, Modifier.tvFocus(ChipShape))
        }
        if (type == AccountType.Plex) {
            val address = pin?.page
            val context = LocalContext.current
            if (address != null) {
                Hint(tr("Plex'in kendi sayfasında giriş yapıp onayla. Parolanı uygulama görmez, sunucuların kendiliğinden eklenir.") + if (LocalIsTv.current) tr(" Kodu telefonunun kamerasıyla okut.") else "")
                if (LocalIsTv.current) QrCode(address, Modifier.size(190.dp)) else OutlinedButton({ context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(address))) }, Modifier.fillMaxWidth()) { Text(tr("Plex sayfasını aç")) }
            } else if (problem == null) Hint(tr("Plex'e bağlanılıyor"))
            if (isWorking) Hint(tr("Kitaplıkların alınıyor"))
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            return@SettingsPage
        }
        Field(name, { name = it }, tr("Hesaba vereceğin ad"), placeholder = tr("Örneğin: Ev"))
        if (isPlaylist) {
            Field(playlist, { playlist = it }, tr("Liste bağlantısı"), KeyboardType.Uri, "http://sunucu.com/liste.m3u", ::submit)
        } else if (type == AccountType.Addon) {
            Field(server, { server = it }, tr("Eklenti adresi"), KeyboardType.Uri, "https://ornek.com/manifest.json", ::submit)
        } else if (type == AccountType.Stalker) {
            Field(server, { server = it }, tr("Portal adresi"), KeyboardType.Uri, "http://sunucu.com:8080/c")
            Field(username, { username = it }, tr("MAC adresi"), placeholder = "00:1A:79:12:34:56", onDone = ::submit)
        } else {
            Field(server, { server = it }, tr("Sunucu adresi"), KeyboardType.Uri, if (type == AccountType.Media) "192.168.1.10:8096" else "http://sunucu.com:8080")
            Field(username, { username = it }, tr("Kullanıcı adı"))
            PasswordField(password, { password = it }, tr("Parola"), ::submit)
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        WorkButton(tr("Kaydet"), isWorking, isReady, ::save)
        if (isWorking) Hint(tr("Hesap denetleniyor ve listeler alınıyor. Büyük hesaplarda bir dakikayı bulabilir."))
        Hint(tr("Bilgiler yalnızca bu cihazda, şifreli saklanır. Birden fazla hesap ekleyebilirsin, kategorileri birleşir."))
    }
}

@Composable
fun AccountScreen(app: OlcStreamApp, navigator: Navigator, id: String) {
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val problems by app.library.problems.collectAsStateWithLifecycle()
    val account = accounts.firstOrNull { it.id == id } ?: return
    var status by remember { mutableStateOf<AccountStatus?>(null) }
    var problem by remember { mutableStateOf(problems[id]) }
    var asks by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (account.isXtream) try { status = app.library.status(account); problem = null } catch (error: SourceException) { problem = error.message }
    }
    SettingsPage(account.name, navigator) {
        FramedCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(account.typeTitle, fontWeight = FontWeight.Medium)
                status?.let { found ->
                    Text(tr("Bitiş: ") + (found.expiresAt?.let { SimpleDateFormat("d MMMM yyyy", AppLanguage.locale).format(Date(it * 1000)) } ?: tr("bildirilmemiş")))
                    found.maxConnections?.let { Text(tr("Aynı anda {1} cihaz, şu an {2} açık", it, found.activeConnections ?: 0)) }
                    found.delay?.let { Text(tr("Yanıt süresi: {1} ms", it)) }
                }
                val counts = MediaKind.entries.associateWith { kind -> app.library.count(account, kind) }
                Hint(tr("{1} kanal, {2} film, {3} dizi", counts[MediaKind.Live], counts[MediaKind.Movie], counts[MediaKind.Series]))
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        val options by app.library.options.collectAsStateWithLifecycle()
        var agent by remember { mutableStateOf(options.agents[id].orEmpty()) }
        Field(agent, { text -> agent = text.filter { it in ' '..'~' }; app.library.updateOptions { it.copy(agents = if (agent.isBlank()) it.agents - id else it.agents + (id to agent.trim())) } }, tr("Bu hesaba özel oynatıcı adı (User-Agent)"), placeholder = tr("Boşsa ayarlardaki")) { }
        SwitchRow(tr("Listelerde göster"), !account.isHidden) { app.library.setHidden(account, !it) }
        if (accounts.size > 1) {
            if (account !== accounts.first()) CountRow(tr("Yukarı taşı"), null) { app.library.move(account, -1) }
            if (account !== accounts.last()) CountRow(tr("Aşağı taşı"), null) { app.library.move(account, 1) }
            Hint(tr("Aynı içerik birkaç hesapta varsa önce üstteki hesaptan açılır."))
        }
        if (account.type == null || account.type == AccountType.Stalker) CountRow(tr("Bilgilerini düzenle"), null) { navigator.open(Page.AddAccount(id)) }
        OutlinedButton({ asks = true }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Hesabı sil"), color = MaterialTheme.colorScheme.error) }
    }
    if (asks) AlertDialog(
        { asks = false }, title = { Text(tr("{1} silinsin mi?", account.name)) }, text = { Text(tr("Bu hesabın favorileri ve kaldığın yerler de silinir.")) },
        confirmButton = { TextButton({ asks = false; navigator.back(); app.library.remove(account) }) { Text(tr("Sil")) } },
        dismissButton = { TextButton({ asks = false }) { Text(tr("Vazgeç")) } })
}

/** iPhone'daki yedek dosyasını alır. Dosya bu cihazdan seçilir ya da telefonun tarayıcısından Wi-Fi ile gönderilir. */
/** Yedeği açıp yerine koyar, kullanıcıya yazılacak sonucu verir. Android yedeğinde uygulama yeniden başlar. */
suspend fun OlcStreamApp.restoreBackup(file: ByteArray, password: String): String? {
    return try {
        if (AppBackup.isBackup(file)) {
            val own = withContext(Dispatchers.Default) { AppBackup.open(file, password) }
            backup.restore(own)
            backup.restart()
        }
        val backup = withContext(Dispatchers.Default) { PhoneBackup.open(file, password) }
        val added = library.restore(backup).also { weather.restore(backup.settings); sports.restore(backup.settings); extras.restore(backup.settings); radio.restore(backup.settings); notifier.restore(backup.settings) }
                        listOfNotNull(
            tr("Yedek yüklendi."), if (added > 0) tr("{1} hesap eklendi.", added) else tr("Hesapların zaten ekliydi."),
            if (backup.skipped > 0) tr("{1} hesabın türü burada henüz açılmıyor.", backup.skipped) else null).joinToString(" ")
            } catch (error: SourceException) {
        error.message
            } catch (_: IOException) {
        tr("Yedek cihaza yazılamadı.")
    }
}

@Composable
fun ImportScreen(app: OlcStreamApp, navigator: Navigator) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isTv = LocalIsTv.current
    var data by remember { mutableStateOf<ByteArray?>(null) }
    var password by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var receiver by remember { mutableStateOf<PhoneReceiver?>(null) }
    // Televizyonda dosya seçmek zordur, adres hemen görünür. Telefonda ancak istenince açılır.
    var listens by remember { mutableStateOf(isTv) }
    DisposableEffect(listens) {
        val opened = if (listens) try { PhoneReceiver { file -> scope.launch { data = file; message = null } } } catch (_: IOException) { null } else null
        receiver = opened
        onDispose { opened?.close(); receiver = null }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            message = null
            data = withContext(Dispatchers.IO) { try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: IOException) { null } }
            if (data == null) message = tr("Dosya açılamadı.")
        }
    }
    fun load() {
        val file = data ?: return
        isWorking = true
        message = null
        // Sayfadan çıkılsa da yarıda kalmaz.
        app.library.scope.launch {
            try {
                message = app.restoreBackup(file, password)
                password = ""
            } finally {
                isWorking = false
            }
        }
    }
    SettingsPage(tr("Yedeği yükle"), navigator) {
        Hint(tr("iPhone yedeği buradakilere eklenir. Android yedeği ise buradaki hesap ve ayarların yerine geçer, ardından uygulama yeniden açılır."))
        Hint(tr("iPhone'daki Olc Stream'de Ayarlar'dan yedek dosyası oluştur. Hesapların, favorilerin, kaldığın yerler ve kanal sıran alınır."))
        val address = receiver?.address
        if (data == null && listens) FramedCard {
            if (address == null) Text(tr("Bu cihaz Wi-Fi'ye bağlı değil."))
            else {
                QrCode(address, Modifier.size(150.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("iPhone'unun kamerasını koda tut ya da Safari'de bu adresi aç, sonra yedek dosyanı seç:"))
                    Text(address, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Hint(tr("İki cihaz aynı Wi-Fi'de olmalı. Dosya şifreli gider, adres bu sayfa kapanınca geçersiz olur."))
                }
            }
        }
        if (!listens) OutlinedButton({ listens = true }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Başka telefondan Wi-Fi ile gönder")) }
        OutlinedButton({
            // Televizyonların çoğunda dosya seçme ekranı yoktur.
            try { picker.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { message = tr("Bu cihazda dosya seçme ekranı yok. Dosyayı yukarıdaki adresten gönder."); listens = true }
        }, Modifier.fillMaxWidth().tvFocus(CircleShape, first = true)) { Text(if (data == null) tr("Bu cihazdaki dosyayı seç") else tr("Yedek alındı, değiştir")) }
        if (data != null) {
            PasswordField(password, { password = it }, tr("Yedeğin parolası")) { if (password.isNotEmpty() && !isWorking) load() }
            WorkButton(tr("Yedeği yükle"), isWorking, password.isNotEmpty(), ::load)
            if (isWorking) Hint(tr("Yedek açılıyor ve listeler alınıyor. Birkaç dakika sürebilir."))
        }
        message?.let { Text(it) }
    }
}

@Composable
fun QrCode(text: String, modifier: Modifier) {
    val matrix = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2)) }
    Canvas(modifier.background(Color.White)) {
        val cell = size.width / matrix.width
        for (x in 0 until matrix.width) for (y in 0 until matrix.height) {
            if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
