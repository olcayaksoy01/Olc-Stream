package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Kanal, film ve dizilerde tek arama. */
@Composable
fun SearchScreen(app: OlcStreamApp, navigator: Navigator) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Map<MediaKind, List<MediaItem>>?>(null) }
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(200)
        results = withContext(Dispatchers.Default) { MediaKind.entries.associateWith { app.library.catalog(it).value.search(query, 40) } }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Ara"), navigator::back)
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).leavesWithArrows(), placeholder = { Text(tr("Kanal, film veya dizi")) }, singleLine = true,
            shape = CardShape, trailingIcon = { if (query.isNotEmpty()) BarButton(Icons.Rounded.Clear, tr("Temizle")) { query = "" } })
        val found = results ?: return@Column
        if (found.values.all { it.isEmpty() }) { Notice(Icons.Rounded.Search, tr("Sonuç yok"), tr("“{1}” hesaplarında bulunamadı.", query)); return@Column }
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("film") { PosterShelf(tr("Filmler"), found[MediaKind.Movie].orEmpty(), onOpen = navigator::open) }
            item("dizi") { PosterShelf(tr("Diziler"), found[MediaKind.Series].orEmpty(), onOpen = navigator::open) }
            val channels = found[MediaKind.Live].orEmpty()
            if (channels.isNotEmpty()) item("kanal") { ShelfTitle(tr("Kanallar")) }
            items(channels, key = { it.id }) { channel ->
                Column(Modifier.padding(horizontal = 12.dp)) { ChannelRow(app, channel, false, favorites.any { it.id == channel.id }) { navigator.open(channel) } }
            }
        }
    }
}
