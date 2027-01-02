package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.FilmSeries
import com.olcayaksoy01.olcstream.core.MediaKind

private val shape = RoundedCornerShape(12.dp)
fun seriesTitle(kind: MediaKind) = if (kind == MediaKind.Series) tr("Dizi serileri") else tr("Film serileri")

/** Film sayfasında aynı serinin filmleri, Dizi sayfasında aynı evrenin dizileri. */
@Composable
fun SeriesShelf(series: List<FilmSeries>, kind: MediaKind, navigator: Navigator, first: Boolean) {
    val row = rememberLazyListState()
    val shown = growing(minOf(series.size, 20), 1, row.firstVisibleItemIndex > 0)
    Column {
        ShelfTitle(seriesTitle(kind)) { navigator.open(Page.AllSeries(kind)) }
        LazyRow(state = row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(series.take(shown), key = { _, it -> it.id }) { index, it -> SeriesCard(it, Modifier.width(LocalLook.current.posters.width.dp), first && index == 0) { navigator.open(Page.Series(kind, it.id, it.title)) } }
        }
    }
}

@Composable
fun AllSeriesScreen(app: OlcStreamApp, navigator: Navigator, kind: MediaKind) {
    val catalog by app.library.catalog(kind).collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopBar(seriesTitle(kind), navigator::back)
        val grid = rememberLazyGridState()
        val shown = growing(catalog.series.size, 8, grid.firstVisibleItemIndex > 0, enough = 32, step = 2)
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), state = grid, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(catalog.series.subList(0, shown), key = { it.id }) { SeriesCard(it, first = it === catalog.series.first()) { navigator.open(Page.Series(kind, it.id, it.title)) } }
        }
    }
}

/** Serinin filmleri, izlenecek sırayla. */
@Composable
fun SeriesScreen(app: OlcStreamApp, navigator: Navigator, page: Page.Series) {
    val catalog by app.library.catalog(page.kind).collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopBar(page.title, navigator::back)
        PosterGrid(catalog.series.firstOrNull { it.id == page.id }?.films.orEmpty(), navigator::open)
    }
}

/** İlk filmin afişi, arkasında üst üste duran öteki filmler. */
@Composable
private fun SeriesCard(series: FilmSeries, modifier: Modifier = Modifier, first: Boolean = false, onClick: () -> Unit) {
    Column(modifier.tap(shape, first = first, onClick = onClick)) {
        Box {
            Box(Modifier.padding(horizontal = 8.dp).fillMaxWidth().aspectRatio(2 / 3f).background(MaterialTheme.colorScheme.outlineVariant, shape))
            Artwork(series.films.first().artwork, series.title, Modifier.padding(top = 6.dp).fillMaxWidth().aspectRatio(2 / 3f), showsName = true, shape = shape)
        }
        Text(series.title, Modifier.padding(start = 2.dp, top = 6.dp), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            "${series.films.size} ${if (series.films.first().kind == MediaKind.Series) tr("dizi") else tr("film")}", Modifier.padding(start = 2.dp, bottom = 4.dp), fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
