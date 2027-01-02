package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.data.shownName

/** "Kendi sıram": kategorinin başına gelecek kanallar. Kumandayla da kullanılsın diye sürüklemek yerine menüyle taşınır. */
@Composable
fun ArrangeScreen(app: OlcStreamApp, navigator: Navigator, sectionId: String) {
    val catalog by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val order by app.library.order.collectAsStateWithLifecycle()
    val channels = catalog.liveSections.firstOrNull { it.id == sectionId }?.items.orEmpty()
    val chosen = remember(order, channels) { order.chosen(channels) }
    var query by remember { mutableStateOf("") }
    val others = remember(chosen, channels, query) {
        val ids = chosen.mapTo(HashSet()) { it.id }
        val key = query.searchKey
        channels.filter { it.id !in ids && key in it.name.searchKey }
    }
    var moving by remember { mutableStateOf<MediaItem?>(null) }
    fun save(list: List<MediaItem>, removed: String? = null) = app.library.arrange { it.arranging(list.map(MediaItem::id), removed) }

    Column(Modifier.fillMaxSize()) {
        val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
        var copied by remember(chosen) { mutableStateOf(false) }
        TopBar(tr("Kendi sıram"), navigator::back) {
            if (chosen.isNotEmpty() && !LocalIsTv.current) TextButton({
                clipboard.setPrimaryClip(ClipData.newPlainText(tr("Kendi sıram"), chosen.withIndex().joinToString("\n") { "${it.index + 1}. ${it.value.shownName}" }))
                copied = true
            }) { Text(if (copied) tr("Kopyalandı") else tr("Listeyi kopyala")) }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("ust") { ListTitle(tr("En üstte")) }
            if (chosen.isEmpty()) item("bos") { Text(tr("Aşağıdan seçtiğin kanallar buraya gelir."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(chosen, key = { _, item -> "secili" + item.id }) { index, channel ->
                Row(app, channel, "${index + 1}", index == 0) { moving = channel }
            }
            item("hepsi") { ListTitle(tr("Bütün kanallar")) }
            item("ara") { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().leavesWithArrows(), label = { Text(tr("Kanal ara")) }, singleLine = true, shape = CardShape) }
            items(others, key = { it.id }) { channel ->
                Row(app, channel, null, chosen.isEmpty() && channel.id == others.first().id) { save(chosen + channel) }
            }
        }
    }
    moving?.let { channel ->
        val index = chosen.indexOfFirst { it.id == channel.id }
        fun move(to: Int) { save(chosen.toMutableList().apply { add(to, removeAt(index)) }) }
        AlertDialog(
            { moving = null }, title = { Text(channel.shownName) },
            text = {
                Column {
                    // Pencere açık kalır, kanal istenen yere kadar üst üste basarak taşınır.
                    TextButton({ move(index - 1) }, enabled = index > 0) { Text(tr("Yukarı taşı")) }
                    TextButton({ move(index + 1) }, enabled = index in 0 until chosen.lastIndex) { Text(tr("Aşağı taşı")) }
                    TextButton({ move(0) }, enabled = index > 0) { Text(tr("En başa al")) }
                    TextButton({ moving = null; save(chosen.filter { it.id != channel.id }, channel.id) }) { Text(tr("Çıkar"), color = MaterialTheme.colorScheme.error) }
                    if (index >= 0) Text(tr("Şu an {1}. sırada", index + 1), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton({ moving = null }) { Text(tr("Bitti")) } })
    }
}

@Composable
private fun Row(app: OlcStreamApp, channel: MediaItem, place: String?, first: Boolean, onClick: () -> Unit) {
    FramedCard(onClick = onClick, first = first) {
        if (place != null) Text(place, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(channel.shownName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.library.account(channel.account)?.name.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Icon(if (place == null) Icons.Rounded.AddCircle else Icons.Rounded.SwapVert, if (place == null) tr("Başa al") else tr("Taşı"), tint = MaterialTheme.colorScheme.primary)
    }
}
