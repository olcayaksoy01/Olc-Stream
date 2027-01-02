package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.Reminder
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.data.shownTitle

/** "TV rehberi": bir kategorinin kanalları ve yanlarında şimdiki ile sıradaki programlar. */
@Composable
fun GuideScreen(app: OlcStreamApp, navigator: Navigator) {
    val catalog by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val order by app.library.order.collectAsStateWithLifecycle()
    val sections = remember(catalog, favorites) {
        val own = favorites.filter { it.kind == MediaKind.Live }
        (if (own.isEmpty()) emptyList() else listOf(Catalog.Section("favoriler", tr("Favoriler"), own))) + catalog.liveSections.filter { it.id != LiveGroup.Radio.name }
    }
    var chosen by rememberSaveable { mutableStateOf(navigator.liveSection) }
    val section = sections.firstOrNull { it.id == chosen } ?: sections.firstOrNull()
    val now = rememberSeconds()
    val reminders by app.notifier.reminders.collectAsStateWithLifecycle()
    val gate = rememberAlertGate(app)
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("TV rehberi"), navigator::back)
        if (section == null) { EmptyLibrary(app, navigator, "kanal"); return@Column }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sections, key = { it.id }) { FilterChip(it.id == section.id, { chosen = it.id }, { Text(it.shownTitle, maxLines = 1) }, Modifier.tvFocus(ChipShape)) }
        }
        val channels = remember(section, order) { order.arranged(section) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(channels, key = { it.id }) { channel -> GuideRow(app, channel, now, channel.id == channels.first().id, reminders, gate) { navigator.open(channel) } }
        }
    }
}

@Composable
private fun GuideRow(app: OlcStreamApp, channel: MediaItem, now: Long, first: Boolean, reminders: List<Reminder>, gate: (() -> Unit) -> Unit, onOpen: () -> Unit) {
    // Yalnızca ekrana gelen kanallar sorulur, sunucu yorulmaz. Yanıt gelene kadar `null`.
    val programmes by produceState<List<Programme>?>(null, channel.id) { value = app.library.programmes(channel).sortedBy { it.start } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FramedCard(Modifier.padding(horizontal = 16.dp), onClick = onOpen, first = first) {
            ChannelLogo(channel.artwork, channel.shownName, 36.dp)
            Text(channel.shownName, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val left = programmes.orEmpty().filter { it.end > now }
        // Yayın akışı sonradan gelince liste kaymasın diye boyu sabittir.
        Box(Modifier.height(76.dp), Alignment.CenterStart) {
            if (left.isEmpty()) Text(
                if (programmes == null) tr("Yükleniyor") else tr("Yayın akışı yok"), Modifier.padding(horizontal = 20.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(left) { programme -> ProgrammeCell(programme, now, app.notifier.reminds(reminders, channel, programme), if (programme.start > now) ({ gate { app.notifier.toggle(channel, programme) } }) else onOpen) }
            }
        }
    }
}

@Composable
private fun ProgrammeCell(programme: Programme, now: Long, isReminded: Boolean, onOpen: () -> Unit) {
    val isOn = programme.start <= now
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.tap(shape, onClick = onOpen).background(MaterialTheme.colorScheme.surfaceContainer, shape).width(190.dp).height(72.dp).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("${hour(programme.start)} - ${hour(programme.end)}" + if (isReminded) "  🔔" else "", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(programme.title, fontSize = 14.sp, fontWeight = if (isOn) FontWeight.SemiBold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (isOn) LinearProgressIndicator(
            { ((now - programme.start).toFloat() / (programme.end - programme.start).coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {})
    }
}
