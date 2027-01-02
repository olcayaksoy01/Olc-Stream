package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CardPace
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.RadioCountry
import com.olcayaksoy01.olcstream.core.RadioDirectory
import com.olcayaksoy01.olcstream.core.RadioGenre
import com.olcayaksoy01.olcstream.core.RadioStation
import com.olcayaksoy01.olcstream.core.SongWatch
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.genres
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.player.RadioState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private enum class RadioPart(val title: String) { Countries(tr("Ülkeler")), Genres(tr("Türler")), Account(tr("IPTV")), Favorites(tr("Favoriler")) }

/** Radyo listesinin geldiği yer. */
sealed interface RadioSource {
    val title: String
    data class Country(val code: String) : RadioSource { override val title get() = RadioCountry.name(code) }
    data class Genre(val genre: RadioGenre) : RadioSource { override val title get() = genre.title }
    data class Account(val section: String, override val title: String) : RadioSource
}

/** Son açılan liste saklanır, geri gelince yeniden inmez. */
private object RadioShelf {
    var countries: List<RadioCountry>? = null
    val popular = HashMap<Boolean, List<RadioStation>>()
    var last: Pair<RadioSource, List<RadioStation>>? = null
}

private class Loaded<T>(val value: T?, val problem: String?, val retry: () -> Unit)

@Composable
private fun <T> loaded(key: Any?, saved: T?, load: suspend () -> T): Loaded<T> {
    var attempts by remember(key) { mutableIntStateOf(0) }
    var value by remember(key) { mutableStateOf(saved) }
    var problem by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, attempts) {
        if (value != null) return@LaunchedEffect
        problem = null
        try { value = load() } catch (error: SourceException) { problem = error.message }
    }
    return Loaded(value, problem) { attempts++ }
}

/** Hesaplardaki radyo kategorileri. */
private fun Catalog.radios() = sections.filter { LiveGroup.Radio in LiveGroup.candidates(it.title) && it.items.isNotEmpty() }

/** Yüzlerce kategori adına bakmak ekranı dondurur, bu yüzden arkada ve liste değişmedikçe bir kez yapılır. Bulunana kadar null. */
private var knownRadios: Pair<Catalog, List<Catalog.Section>>? = null

@Composable
private fun rememberRadios(live: Catalog): List<Catalog.Section>? =
    produceState(knownRadios?.takeIf { it.first === live }?.second, live) {
        if (knownRadios?.first !== live) knownRadios = live to withContext(Dispatchers.Default) { live.radios() }
        value = knownRadios?.second
    }.value

@Composable
fun RadioScreen(app: OlcStreamApp, navigator: Navigator) {
    val favorites by app.library.favoriteStations.collectAsStateWithLifecycle()
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    val options by app.library.options.collectAsStateWithLifecycle()
    var part by rememberSaveable { mutableStateOf(if (favorites.isEmpty()) RadioPart.Countries else RadioPart.Favorites) }
    var query by rememberSaveable { mutableStateOf("") }
    val accounts = rememberRadios(live)
    // Kartlardaki radyolar: ülkelerde Türkiye'nin, türlerde dünyanın çok dinlenenleri, IPTV'de hesaptakiler.
    val isWorld = part == RadioPart.Genres
    val popular = loaded("cok-$isWorld", RadioShelf.popular[isWorld]) {
        RadioDirectory().run { if (isWorld) worldwide() else country("TR") }.take(40).also { RadioShelf.popular[isWorld] = it }
    }
    val cards = when (part) {
        RadioPart.Favorites -> favorites.ifEmpty { popular.value }
        RadioPart.Account -> remember(accounts) { accounts.orEmpty().flatMap { it.items }.distinctBy { it.id }.take(40).map(RadioStation::of) }
        else -> popular.value
    }
    RadioStarts(app, cards)
    Column(Modifier.fillMaxSize()) {
        // Kumanda yazı kutusuna gelince klavye açılır, düğmeler onun üstünde kalırsa onlara gidilemez.
        val isTv = LocalIsTv.current
        TopBar(tr("Radyo")) { if (!isTv) { DarkButton(app); SleepButton(app); ShuffleButton(app, CardSection.Radio); PaceButton(app, CardSection.Radio) } }
        RadioSearch(tr("Radyo ya da ülke ara"), query) { query = it }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isTv) item("sureler") { Row { SleepButton(app); ShuffleButton(app, CardSection.Radio); PaceButton(app, CardSection.Radio); DarkButton(app) } }
            items(RadioPart.entries) { FilterChip(it == part && query.isBlank(), { query = ""; part = it }, { Text(it.title) }, Modifier.tvFocus(ChipShape, first = it == part)) }
        }
        val countries = loaded("ulkeler", RadioShelf.countries) { RadioDirectory().countries().also { RadioShelf.countries = it } }
        if (query.isNotBlank()) {
            val words = query.trim()
            val found = loaded("ara:$words", null) { delay(400); RadioDirectory().named(words) }
            val places = countries.value.orEmpty().filter { words.searchKey in it.name.searchKey }
            StationRows(app, found.value, "ara:$words", found.problem, found.retry, empty = tr("Sonuç yok")) {
                items(places, key = { "ulke:${it.code}" }) { country -> CountRow(country.name, country.stations) { navigator.open(Page.Stations(RadioSource.Country(country.code))) } }
            }
            return@Column
        }
        when (part) {
            RadioPart.Favorites -> StationRows(app, favorites, "favoriler", empty = tr("Favori radyon yok"), hint = tr("Radyonun yanındaki yıldıza basınca buraya gelir."))
            RadioPart.Countries -> if (countries.problem != null) Notice(Icons.Rounded.Radio, tr("Ülkeler gelmedi"), countries.problem, button = tr("Yeniden dene"), onClick = countries.retry) else LazyColumn(contentPadding = RowPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item("kartlar") { StationCards(app, tr("Türkiye'de çok dinlenenler"), cards) }
                val all = countries.value
                if (all == null) item("bekle") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }
                else items(all, key = { it.code }) { country -> CountRow(country.name, country.stations) { navigator.open(Page.Stations(RadioSource.Country(country.code))) } }
            }
            RadioPart.Genres -> LazyColumn(contentPadding = RowPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item("kartlar") { StationCards(app, tr("Dünyada çok dinlenenler"), cards) }
                for ((title, genres) in listOf(tr("Dünya radyoları") to RadioGenre.general, tr("Ülke müzikleri") to RadioGenre.ofCountries)) {
                    item(title) { Text(title, Modifier.padding(start = 4.dp, top = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 18.sp) }
                    items(genres, key = { it.name }) { genre -> CountRow(genre.title, null) { navigator.open(Page.Stations(RadioSource.Genre(genre))) } }
                }
            }
            RadioPart.Account -> if (accounts == null) Unit else if (accounts.isEmpty()) Notice(Icons.Rounded.Radio, tr("IPTV radyosu yok"), tr("Hesaplarında radyo kategorisi bulunamadı.")) else LazyColumn(contentPadding = RowPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item("kartlar") { StationCards(app, tr("Hesaplarındaki radyolar"), cards) }
                items(accounts, key = { it.id }) { section -> CountRow(section.title, section.items.size) { navigator.open(Page.Stations(RadioSource.Account(section.id, section.title))) } }
            }
        }
    }
}

private val RowPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp)

/** Sekmeye gelince radyo başlar. Kendiliğinden başlayan, seçilen süre dolunca sıradakine geçer; seçilen radyo çalmayı sürdürür. */
@Composable
private fun RadioStarts(app: OlcStreamApp, cards: List<RadioStation>?) {
    val playing by app.radio.state.collectAsStateWithLifecycle()
    val options by app.library.options.collectAsStateWithLifecycle()
    val isShuffled = options.isShuffled(CardSection.Radio, LocalIsTv.current)
    val ordered = remember(cards, isShuffled) { cards.orEmpty().let { if (isShuffled) it.shuffled() else it } }
    val queue by rememberUpdatedState(ordered)
    LaunchedEffect(Unit) {
        // Hızla geçilen sekmede ve başka bir ses varken radyo açılmaz.
        delay(900)
        fun isQuiet() = app.radio.state.value.station == null && !app.playback.state.value.isOn && !(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
        if (!app.library.options.value.radioStarts || !isQuiet()) return@LaunchedEffect
        val station = app.radio.last ?: snapshotFlow { queue.firstOrNull() }.filterNotNull().first()
        if (isQuiet()) app.radio.play(station, isAutomatic = true, queue = queue)
    }
    LaunchedEffect(ordered, playing.station?.id) { app.radio.offer(ordered) }
    val pace = options.pace(CardSection.Radio)
    LaunchedEffect(playing.station?.id, pace) {
        val station = app.radio.state.value.station ?: return@LaunchedEffect
        if (!app.radio.isAutomatic || pace == CardPace.OFF) return@LaunchedEffect
        val limit = CardPace.wait(pace, isEndless = false)
        val watch = SongWatch()
        var heard = 0
        var silent = 0
        while (true) {
            delay(1_000)
            val state = app.radio.state.value
            if (!app.radio.isAutomatic) return@LaunchedEffect
            if (state.isPlaying) { heard++; silent = 0 } else silent++
            // Açılmayan radyoda sekiz saniyeden çok beklenmez.
            if (state.hasFailed || silent >= (if (heard == 0) 8 else 60)) break
            if (state.isPlaying && (if (limit != null) heard >= limit else watch.isOver(state.song, heard))) break
        }
        val list = queue
        if (list.size > 1) app.radio.play(list[(list.indexOfFirst { it.id == station.id } + 1) % list.size], isAutomatic = true, queue = list)
    }
    DisposableEffect(Unit) { onDispose { if (app.radio.isAutomatic) app.radio.stop() } }
}

/** Yazı kutusu ağırdır ve kumanda üstüne gelince klavye açılır. Televizyonda yerinde sade bir düğme durur, basınca kutuya dönüşür. */
@Composable
private fun RadioSearch(hint: String, query: String, onChange: (String) -> Unit) {
    val isTv = LocalIsTv.current
    // Saklanmaz, yoksa sekmeye dönünce klavye kendiliğinden açılır.
    var isTyping by remember { mutableStateOf(false) }
    val box = remember { FocusRequester() }
    if (isTv && !isTyping && query.isEmpty()) Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).tap(CardShape) { isTyping = true }.border(1.dp, MaterialTheme.colorScheme.outline, CardShape).height(56.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
        Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else OutlinedTextField(
        query, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(box).leavesWithArrows(), placeholder = { Text(hint) }, singleLine = true, shape = CardShape,
        trailingIcon = { if (query.isNotEmpty()) BarButton(Icons.Rounded.Clear, tr("Temizle")) { onChange("") } })
    if (isTv && isTyping) LaunchedEffect(Unit) { box.requestFocus() }
}

/** Bir ülkenin, türün ya da hesaptaki kategorinin radyoları. */
@Composable
fun StationsScreen(app: OlcStreamApp, navigator: Navigator, source: RadioSource) {
    val live by app.library.catalog(MediaKind.Live).collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf<RadioGenre?>(null) }
    val own = (source as? RadioSource.Account)?.let { rememberRadios(live).let { all -> remember(all) { all?.firstOrNull { section -> section.id == it.section }?.items.orEmpty().map(RadioStation::of) } } }
    val list = loaded(source, RadioShelf.last?.takeIf { it.first == source }?.second) {
        when (source) {
            is RadioSource.Country -> RadioDirectory().country(source.code)
            is RadioSource.Genre -> RadioDirectory().genre(source.genre)
            is RadioSource.Account -> emptyList()
        }.also { RadioShelf.last = source to it }
    }
    val stations = own ?: list.value
    // En az üç radyosu olan türler.
    val byGenre by produceState(emptyMap<RadioGenre, List<RadioStation>>(), stations) {
        if (source is RadioSource.Country && stations != null) value = withContext(Dispatchers.Default) {
            val groups = HashMap<RadioGenre, MutableList<RadioStation>>()
            for (station in stations) for (one in station.genres) groups.getOrPut(one) { ArrayList() } += station
            groups.filterValues { it.size >= 3 }
        }
    }
    val shown = remember(stations, byGenre, genre, query) {
        (genre?.let { byGenre[it] } ?: stations)?.let { all -> if (query.isBlank()) all else query.trim().searchKey.let { words -> all.filter { words in it.name.searchKey } } }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(source.title, navigator::back)
        RadioSearch(tr("Radyo ara"), query) { query = it }
        if (byGenre.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item("tumu") { FilterChip(genre == null, { genre = null }, { Text(tr("Tümü")) }, Modifier.tvFocus(ChipShape)) }
            items(RadioGenre.entries.filter { it in byGenre }) { FilterChip(it == genre, { genre = it }, { Text(it.title) }, Modifier.tvFocus(ChipShape)) }
        }
        StationRows(app, shown, source to genre, list.problem, list.retry, empty = if (source is RadioSource.Genre && query.isBlank()) tr("Bu türde radyo bulunamadı") else tr("Sonuç yok"), showsCountry = source is RadioSource.Genre)
    }
}

/** Çok dinlenen radyolar, yana kayan kartlar. */
@Composable
private fun StationCards(app: OlcStreamApp, title: String, stations: List<RadioStation>?) {
    if (stations.isNullOrEmpty()) return
    val playing by app.radio.state.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(start = 4.dp), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
            items(stations, key = { it.id }) { station ->
                val isOn = playing.station?.id == station.id
                Column(
                    Modifier.width(132.dp).tap(CardShape) { app.radio.play(station, queue = stations) }.background(if (isOn) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer, CardShape).padding(10.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    ChannelLogo(station.logo, station.name, 64.dp)
                    Text(station.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (isOn) playing.song ?: tr("Çalıyor") else if (station.accountItem != null) tr("IPTV") else RadioCountry.name(station.country), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StationRows(
    app: OlcStreamApp, shown: List<RadioStation>?, key: Any, problem: String? = null, retry: () -> Unit = {}, empty: String, hint: String? = null, showsCountry: Boolean = true, above: LazyListScope.() -> Unit = {},
) {
    val favorites by app.library.favoriteStations.collectAsStateWithLifecycle()
    val channels by app.library.favorites.collectAsStateWithLifecycle()
    val playing by app.radio.state.collectAsStateWithLifecycle()
    val songs by app.songs.songs.collectAsStateWithLifecycle()
    val options by app.library.options.collectAsStateWithLifecycle()
    val isTv = LocalIsTv.current
    fun item(station: RadioStation) = station.accountItem?.let { app.library.catalog(MediaKind.Live).value.item(it) }
    fun toggle(station: RadioStation) { if (station.accountItem == null) app.library.toggleFavorite(station) else item(station)?.let(app.library::toggleFavorite) }
    when {
        problem != null -> Notice(Icons.Rounded.Radio, tr("Radyolar gelmedi"), problem, button = tr("Yeniden dene"), onClick = retry)
        shown == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        else -> {
            val place = rememberLazyListState()
            val count = growing(shown.size, 2, isReturning = place.firstVisibleItemIndex > 0, key = key)
            LazyColumn(state = place, contentPadding = RowPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                above()
                if (shown.isEmpty()) item("bos") { Notice(Icons.Rounded.Radio, empty, hint) }
                items(shown.subList(0, count), key = { it.id }) { station ->
                    val isFavorite = station.accountItem?.let { id -> channels.any { it.id == id } } ?: favorites.any { it.id == station.id }
                    if (options.songs) LaunchedEffect(station.id) { if (isTv) delay(1_500); app.songs.follow(station) }
                    val play = { item(station)?.let(app.library::watched); app.radio.play(station, queue = shown) }
                    FramedCard(isSelected = playing.station?.id == station.id, onLongClick = { toggle(station) }, onClick = play) {
                        ChannelLogo(station.logo, station.name)
                        Column(Modifier.weight(1f)) {
                            Text(station.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val song = (if (playing.station?.id == station.id) playing.song else null) ?: songs[station.id]?.takeIf { options.songs }
                            val line = song ?: if (showsCountry && station.country.isNotEmpty()) RadioCountry.name(station.country) else null
                            if (line != null) Text(line, fontSize = 13.sp, color = if (song != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (isTv) { if (isFavorite) Icon(Icons.Rounded.Star, tr("Favori"), tint = MaterialTheme.colorScheme.primary) }
                        else BarButton(
                            if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (isFavorite) tr("Favorilerden çıkar") else tr("Favorilere ekle"),
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { toggle(station) }
                    }
                }
            }
        }
    }
}

/** Çalan radyo bütün sekmelerin altında durur. */
@Composable
fun RadioBar(app: OlcStreamApp, state: RadioState, endsAtBottom: Boolean) {
    val station = state.station ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.fillMaxWidth().then(if (endsAtBottom) Modifier.navigationBarsPadding() else Modifier).padding(horizontal = 12.dp, vertical = 6.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            ChannelLogo(station.logo, station.name, 40.dp)
            Column(Modifier.weight(1f)) {
                Text(station.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (state.hasFailed) tr("Bu radyo şu an açılmıyor") else state.song ?: if (state.isLoading) tr("Bağlanıyor") else if (state.isPlaying) tr("Çalıyor") else tr("Durdu"),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (app.radio.canSkip) BarButton(Icons.Rounded.SkipPrevious, tr("Önceki radyo")) { app.radio.skip(-1) }
            if (state.isLoading) Busy()
            else BarButton(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) tr("Durdur") else tr("Çal"), onClick = app.radio::toggle)
            if (app.radio.canSkip) BarButton(Icons.Rounded.SkipNext, tr("Sonraki radyo")) { app.radio.skip(1) }
            if (LocalIsTv.current) DarkButton(app)
            BarButton(Icons.Rounded.Close, tr("Radyoyu kapat"), onClick = app.radio::stop)
        }
    }
}
