package com.olcayaksoy01.olcstream.ui
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.tr

/** Tek bir içeriğin türü. Sekmenin adı Türkçede aynı, öteki dillerde çoğuldur. */
fun kindOf(item: MediaItem) = if (AppLanguage.current == AppLanguage.Turkish) { if (item.kind == MediaKind.Movie) "Film" else "Dizi" }
    else if (item.kind == MediaKind.Movie) tr("Tek film") else tr("Tek dizi")

/** Açık sekmenin adına yeniden basılınca liste başa döner. */
@Composable
fun ReturnsToTop(navigator: Navigator, list: LazyListState) {
    val first = remember { navigator.topTaps }
    LaunchedEffect(navigator.topTaps) { if (navigator.topTaps != first) list.animateScrollToItem(0) }
    DisposableEffect(list) {
        val own = { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 }
        navigator.isAtTop = own
        onDispose { if (navigator.isAtTop === own) navigator.isAtTop = { true } }
    }
}

/** Yana kayan satır. Sayfa başa dönünce o da başa döner, o sırada ekranda olmayan satır görünürken döner. */
@Composable
fun returningRow(navigator: Navigator): LazyListState {
    val row = rememberLazyListState()
    val taps = navigator.topTaps
    var seen by rememberSaveable { mutableIntStateOf(taps) }
    LaunchedEffect(taps) { if (seen != taps) { seen = taps; row.scrollToItem(0) } }
    return row
}

/** Satırların arası. Listenin kendi aralığından farkı: içi boş çıkan satırın altında boşluk kalmaz. */
fun LazyListScope.spaced(gap: Dp, rows: LazyListScope.() -> Unit) = Spaced(this, gap).rows()

private class Spaced(private val list: LazyListScope, gap: Dp) : LazyListScope by list {
    private val row: @Composable (@Composable () -> Unit) -> Unit = { Row(gap, it) }

    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        val box = row
        list.item(key, contentType) { box { content() } }
    }

    override fun items(count: Int, key: ((index: Int) -> Any)?, contentType: (index: Int) -> Any?, itemContent: @Composable LazyItemScope.(index: Int) -> Unit) {
        val box = row
        list.items(count, key, contentType) { index -> box { itemContent(index) } }
    }
}

@Composable
private fun Row(gap: Dp, content: @Composable () -> Unit) = Layout(content) { parts, limits ->
    val placed = parts.map { it.measure(limits) }
    val height = placed.sumOf { it.height }
    layout(placed.maxOfOrNull { it.width } ?: 0, if (height > 1.dp.roundToPx()) height + gap.roundToPx() else height) {
        var y = 0
        for (part in placed) { part.placeRelative(0, y); y += part.height }
    }
}
