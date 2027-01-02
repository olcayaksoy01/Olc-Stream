package com.olcayaksoy01.olcstream.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.CloudBackupName
import com.olcayaksoy01.olcstream.core.PCloudClient
import com.olcayaksoy01.olcstream.core.PCloudException
import com.olcayaksoy01.olcstream.core.PCloudFile
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.CloudBackup
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.launch

/** pCloud hesabına bağlanma, otomatik yedek ve oradan geri yükleme. */
@Composable
fun CloudScreen(app: OlcStreamApp, navigator: Navigator) {
    val cloud = app.cloud
    val state by cloud.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<PCloudFile?>(null) }
    var opening by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var leaves by remember { mutableStateOf(false) }
    val isTv = LocalIsTv.current
    // Televizyonda tarayıcı yoktur, girişi telefon yapar. Tarayıcısı olmayan telefonda da kod çıkar.
    var showsCode by remember { mutableStateOf(isTv) }

    // Sayfadan çıkılsa da iş yarıda kalmaz.
    fun run(work: suspend () -> Unit) {
        message = null
        isWorking = true
        app.library.scope.launch {
            try { work() } catch (error: PCloudException) { message = error.text } catch (_: IOException) { message = CloudBackup.OFFLINE } finally { isWorking = false }
        }
    }
    LaunchedEffect(state.isConnected) {
        if (state.isConnected) try { cloud.refresh() } catch (error: PCloudException) { message = error.text } catch (_: IOException) { message = CloudBackup.OFFLINE }
    }
    SettingsPage("pCloud", navigator) {
        if (!state.isReady) return@SettingsPage
        if (!state.isConnected) {
            Hint(tr("pCloud'un kendi sayfası açılır, girişi orada yaparsın. Parolan bu uygulamaya gelmez. Yedekler pCloud'da Olc Stream klasörüne konur, başka dosyalarına dokunulmaz."))
            if (showsCode) {
                val request = remember { (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "") }
                LaunchedEffect(request) { cloud.waitElsewhere(request) }
                FramedCard {
                    QrCode(PCloudClient.pageElsewhere(request), Modifier.size(190.dp))
                    Text(tr("Telefonunun kamerasını koda tut. pCloud'un sayfası telefonda açılır, orada girip izin ver. Burası kendiliğinden bağlanır."), Modifier.weight(1f))
                }
            } else OutlinedButton({
                try { context.startActivity(Intent(Intent.ACTION_VIEW, cloud.page().toUri())) } catch (_: ActivityNotFoundException) { showsCode = true }
            }, Modifier.fillMaxWidth().tvFocus(CircleShape, first = true)) { Text(tr("pCloud'a bağlan")) }
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            return@SettingsPage
        }
        FramedCard {
            Column(Modifier.weight(1f)) { Text(tr("Hesap"), fontWeight = FontWeight.Medium); Hint(state.email ?: "pCloud") }
            TextButton({ leaves = true }, Modifier.tvFocus(CircleShape)) { Text(tr("Bağlantıyı kes")) }
        }
        if (state.isAutomatic) {
            ListTitle(tr("Otomatik yedek açık"))
            if (state.savedAt > 0) Hint(tr("Son yedek") + ": " + text(Date(state.savedAt)))
            state.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            WorkButton(tr("Şimdi yedekle"), isWorking, true) { run { cloud.backUpNow(); message = tr("Yedek kaydedildi.") } }
            OutlinedButton({ run { cloud.turnOff() } }, Modifier.fillMaxWidth().tvFocus(CircleShape), enabled = !isWorking) { Text(tr("Otomatik yedeği kapat")) }
            Hint(tr("Bir şey değiştikçe, uygulamadan çıkınca yedek kendiliğinden yenilenir. Her güne bir dosya tutulur, son {1} yedek kalır.", CloudBackupName.KEPT))
        } else {
            ListTitle(tr("Otomatik yedek"))
            PasswordField(password, { password = it }, tr("Parola (en az 8 karakter)"))
            PasswordField(again, { again = it }, tr("Parola yeniden"))
            if (password.length >= 8 && again.isNotEmpty() && password != again) Hint(tr("İki kutuya aynı parolayı yaz."))
            WorkButton(tr("Otomatik yedeği aç"), isWorking, password.length >= 8 && password == again) {
                val new = password
                run { cloud.turnOn(new); password = ""; again = ""; message = tr("Yedek kaydedildi, bundan sonra kendiliğinden yenilenecek.") }
            }
            Hint(tr("Yedek bu parolayla şifrelenir, pCloud içindekileri göremez. Parolayı unutursan yedek açılamaz."))
        }
        message?.let { Text(it) }
        ListTitle(tr("Yedekten dön"))
        if (state.files.isEmpty()) Hint(tr("Henüz yedek yok."))
        for (file in state.files) FramedCard(onClick = { chosen = if (chosen == file) null else file; opening = "" }) {
            Column(Modifier.weight(1f)) {
                Text(file.modified?.let { text(Date.from(it)) } ?: file.name, fontWeight = FontWeight.Medium)
                Hint(file.name.removeSuffix(CloudBackupName.END))
            }
            if (chosen == file) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
        chosen?.let { file ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordField(opening, { opening = it }, tr("Yedeğin parolası"))
                WorkButton(tr("Geri yükle"), isWorking, opening.isNotEmpty()) {
                    val key = opening
                    run { message = app.restoreBackup(cloud.download(file), key); opening = "" }
                }
            }
        }
        Hint(tr("iPhone yedeği buradakilere eklenir. Android yedeği ise buradaki hesap ve ayarların yerine geçer, ardından uygulama yeniden açılır."))
    }
    if (leaves) AlertDialog(
        { leaves = false }, title = { Text(tr("pCloud bağlantısı kesilsin mi?")) }, text = { Text(tr("Otomatik yedek kapanır. pCloud'daki yedeklerin kalır.")) },
        confirmButton = { TextButton({ leaves = false; chosen = null; run { cloud.disconnect() } }) { Text(tr("Bağlantıyı kes")) } }, dismissButton = { TextButton({ leaves = false }) { Text(tr("Vazgeç")) } })
}

private fun text(date: Date) = SimpleDateFormat("d MMMM HH:mm", AppLanguage.locale).format(date)
