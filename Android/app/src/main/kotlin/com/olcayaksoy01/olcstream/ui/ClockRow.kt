package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.AppLanguage

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.ConnectionSpot
import com.olcayaksoy01.olcstream.core.PageSpot
import com.olcayaksoy01.olcstream.core.PlayerSpot
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.data.Look
import com.olcayaksoy01.olcstream.player.PlayState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Sekmelerin üst düğmelerinin altına konacak satır. Yeri orası değilse boştur. */
val LocalUnderBar = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

private val date = DateTimeFormatter.ofPattern("d MMM EEE", AppLanguage.locale)
private fun dateAndHour(look: Look, now: Long) = listOfNotNull(Instant.ofEpochSecond(now).atZone(ZoneId.systemDefault()).format(date).takeIf { look.date }, hour(now).takeIf { look.clock }).joinToString("  ")

/** Şehir, hava, tarih ve saat. Basınca hava sayfası açılır. */
@Composable
fun ClockRow(app: OlcStreamApp, navigator: Navigator, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val state by app.weather.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { while (true) { app.weather.refresh(); delay(5 * 60_000) } }
    val weather = state.weather?.takeIf { state.isOn }
    val time = dateAndHour(look, rememberSeconds())
    if (weather == null && time.isEmpty()) return
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().tap(CircleShape) { navigator.open(Page.Weather) }.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 16.dp, vertical = 9.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (weather != null) {
            Text("${weather.symbol}  ${listOfNotNull(state.city, state.temperatureText, weather.summary).joinToString(" · ")}", Modifier.weight(1f, fill = false), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            state.rainChance?.let { Text("☂ %$it", fontSize = 14.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (state.showsWarnings && !state.details?.warnings.isNullOrEmpty()) Text("⚠️", fontSize = 14.sp)
        }
        Text(time, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** Görüntünün üstünde, seçilen köşede duran saat ve hava. Düğmeler görünürken onların yanında durur. */
@Composable
fun BoxScope.PlacedClock(usual: Alignment = Alignment.TopEnd) {
    val place = when (LocalLook.current.playerSpot) {
        PlayerSpot.Automatic -> usual
        PlayerSpot.TopStart -> Alignment.TopStart
        PlayerSpot.Top -> Alignment.TopCenter
        PlayerSpot.TopEnd -> Alignment.TopEnd
        PlayerSpot.BottomStart -> Alignment.BottomStart
        PlayerSpot.Bottom -> Alignment.BottomCenter
        PlayerSpot.BottomEnd -> Alignment.BottomEnd
        PlayerSpot.Hidden -> return
    }
    ClockBadge(Modifier.align(place).padding(horizontal = if (LocalIsTv.current) 32.dp else 14.dp, vertical = if (LocalIsTv.current) 20.dp else 10.dp))
}

@Composable
fun ClockBadge(modifier: Modifier = Modifier) {
    val app = LocalContext.current.app
    val look = LocalLook.current
    val state by app.weather.state.collectAsStateWithLifecycle()
    if (look.playerSpot == PlayerSpot.Hidden) return
    val degree = state.temperatureText?.takeIf { look.playerWeather && state.isOn }?.let { listOfNotNull(state.weather?.symbol, it).joinToString(" ") }
    val text = listOfNotNull(degree, dateAndHour(look, rememberSeconds()).ifEmpty { null }).joinToString("  ")
    if (text.isEmpty()) return
    Text(text, modifier, Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 6f)))
}

/** Çalan hesabın kullanılan ve izin verilen bağlantısı. Yarım dakikada bir sorulur, sunucu bildirmezse çıkmaz. */
@Composable
fun BoxScope.ConnectionBadge(state: PlayState) {
    val look = LocalLook.current
    if (!look.connections) return
    val app = LocalContext.current.app
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val playing = state.sources.getOrNull(state.source)?.id
    val account = accounts.firstOrNull { playing != null && playing.startsWith(it.id) } ?: accounts.firstOrNull { it.id == state.item?.account }
    val text by produceState<String?>(null, account?.id) {
        value = null
        if (account?.isXtream == true) while (true) { quietly { app.library.status(account) }?.let { value = it.devices }; delay(30_000) }
    }
    val place = when (look.connectionSpot) { ConnectionSpot.TopStart -> Alignment.TopStart; ConnectionSpot.TopEnd -> Alignment.TopEnd; ConnectionSpot.BottomStart -> Alignment.BottomStart; ConnectionSpot.BottomEnd -> Alignment.BottomEnd }
    // Saat aynı köşedeyse onun yanında, bir satır içeride durur.
    val isShared = look.playerSpot.name == look.connectionSpot.name || (look.playerSpot == PlayerSpot.Automatic && look.connectionSpot == ConnectionSpot.TopEnd)
    text?.let { Text(
        "\u21C4 $it", Modifier.align(place).padding(horizontal = if (LocalIsTv.current) 32.dp else 14.dp, vertical = (if (LocalIsTv.current) 20.dp else 10.dp) + if (isShared) 26.dp else 0.dp), Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        maxLines = 1, style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 6f))) }
}

/** Saat, tarih ve havanın görünmesi ve yeri. */
@Composable
fun ClockChoices(app: OlcStreamApp) {
    val look by app.library.look.collectAsStateWithLifecycle()
    SwitchRow(tr("Saati göster"), look.clock) { on -> app.library.updateLook { it.copy(clock = on) } }
    SwitchRow(tr("Tarihi göster"), look.date) { on -> app.library.updateLook { it.copy(date = on) } }
    val weather by app.weather.state.collectAsStateWithLifecycle()
    SwitchRow(tr("Hava durumunu göster"), weather.isOn) { on -> app.weather.update { it.copy(isOn = on) } }
    SwitchRow(tr("İzlerken havayı göster"), look.playerWeather) { on -> app.library.updateLook { it.copy(playerWeather = on) } }
    Choices(tr("Sayfalardaki yeri"), PageSpot.entries, look.pageSpot, { it.title }) { spot -> app.library.updateLook { it.copy(pageSpot = spot) } }
    Choices(tr("İzlerken yeri"), PlayerSpot.entries, look.playerSpot, { it.title }) { spot -> app.library.updateLook { it.copy(playerSpot = spot) } }
    Hint(tr("İzlerken düğmeler görününce yazı onlara yer açar."))
    SwitchRow(tr("Bağlantı bilgisini göster"), look.connections) { on -> app.library.updateLook { it.copy(connections = on) } }
    if (look.connections) Choices(tr("Bağlantı bilgisi konumu"), ConnectionSpot.entries, look.connectionSpot, { it.title }) { spot -> app.library.updateLook { it.copy(connectionSpot = spot) } }
    Hint(tr("İzlerken hesabın kullanılan ve izin verilen bağlantı sayısı seçtiğin köşede durur, yarım dakikada bir yenilenir. Sunucu bildirmiyorsa görünmez."))
}
