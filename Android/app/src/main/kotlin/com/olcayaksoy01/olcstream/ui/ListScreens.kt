package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SportsKind
import com.olcayaksoy01.olcstream.core.SportsLeague
import com.olcayaksoy01.olcstream.data.Names
import com.olcayaksoy01.olcstream.data.SportsState
import com.olcayaksoy01.olcstream.data.shownName

@Composable
fun ListsScreen(navigator: Navigator) = SettingsPage(tr("Listeler"), navigator) {
    ListTitle(tr("Düzenleme"))
    CountRow(tr("Favorileri sırala"), null, first = true) { navigator.open(Page.FavoriteOrder) }
    ListTitle(tr("Adlar"))
    SwitchRow(tr("Başlıkları sadeleştir"), Names.isPlain, Names::plain)
    Hint(tr("Kanal ve film adlarında TR:, |US|, 4K, FHD gibi etiketler yazmaz."))
    CountRow(tr("Silinecek kelimeler"), Names.words.size) { navigator.open(Page.HiddenWords) }
}

/** Favorilerin sırası her türde ayrıdır. */
@Composable
fun FavoriteOrderScreen(app: OlcStreamApp, navigator: Navigator) {
    val favorites by app.library.favorites.collectAsStateWithLifecycle()
    var moving by remember { mutableStateOf<MediaItem?>(null) }
    SettingsPage(tr("Favorileri sırala"), navigator) {
        if (favorites.isEmpty()) Hint(tr("Henüz favorin yok. Kanal, film ve dizilerde yıldıza dokununca buraya gelir."))
        else Hint(tr("Dokunup yerini değiştir veya favorilerden çıkar."))
        for ((kind, title) in listOf(MediaKind.Live to tr("Kanallar"), MediaKind.Movie to tr("Filmler"), MediaKind.Series to tr("Diziler"))) {
            val list = favorites.filter { it.kind == kind }.ifEmpty { null } ?: continue
            ListTitle(title)
            for ((index, item) in list.withIndex()) key(item.id) {
                FramedCard(onClick = { moving = item }, first = item.id == favorites.first().id) { Text("${index + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant); Text(item.shownName, Modifier.weight(1f)) }
            }
        }
    }
    moving?.let { item ->
        val list = favorites.filter { it.kind == item.kind }
        val index = list.indexOfFirst { it.id == item.id }
        if (index < 0) return@let
        fun move(to: Int) = app.library.arrangeFavorites(list.toMutableList().apply { removeAt(index); add(to.coerceIn(0, size), item) })
        AlertDialog({ moving = null }, title = { Text(item.shownName) }, confirmButton = { TextButton({ moving = null }) { Text(tr("Bitti")) } }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Option(tr("En üste al ({1}. sırada)", index + 1), false, first = true) { move(0) }
                Option(tr("Yukarı al"), false) { move(index - 1) }
                Option(tr("Aşağı al"), false) { move(index + 1) }
                Option(tr("Favorilerden çıkar"), false) { moving = null; app.library.toggleFavorite(item) }
            }
        })
    }
}

@Composable
fun LeaguesScreen(app: OlcStreamApp, navigator: Navigator) {
    val state by app.sports.state.collectAsStateWithLifecycle()
    SportsPageFrame(tr("Sporlar ve ligler"), navigator) { leagues(app, state) }
}

/** Gösterilen ligler. Spor dalının başlığındaki düğme o dalın bütün liglerini açıp kapatır. */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.leagues(app: OlcStreamApp, state: SportsState) {
    item("ligler") {
        Column {
            ListTitle(tr("Gösterilen ligler"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((name, list) in SportsLeague.presets) FilterChip(state.leagues.toSet() == list.toSet(), { app.sports.setLeagues(list) }, { Text(name) }, Modifier.tvFocus(ChipShape)) }
        }
    }
    for (kind in listOf(SportsKind.Football, SportsKind.Basketball, SportsKind.Tennis, SportsKind.Motor)) {
        val own = SportsLeague.all.filter { it.kind == kind }
        val ids = own.map { it.id }
        val count = ids.count(state.leagues::contains)
        item("dal$kind") {
            FramedCard(Modifier.padding(top = 10.dp), onClick = { app.sports.setLeagues(if (count > 0) state.leagues - ids.toSet() else state.leagues + ids) }) {
                Text(kind.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("$count / ${own.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Switch(count > 0, null)
            }
        }
        for ((group, leagues) in own.groupBy { it.group }) {
            if (group != kind.title) item("grup$group") { ListTitle(group) }
            items(leagues, { "l${it.id}" }) { league -> SwitchRow(league.name, league.id in state.leagues) { on -> app.sports.setLeagues(if (on) state.leagues + league.id else state.leagues - league.id) } }
        }
    }
}
