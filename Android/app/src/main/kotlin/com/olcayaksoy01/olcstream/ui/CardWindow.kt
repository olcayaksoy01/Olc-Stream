package com.olcayaksoy01.olcstream.ui

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.CardPace
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.shownName
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map

/** Kartların sırası küçük pencerede sürer: süre dolunca aynı pencerede sıradaki açılır. */
class CardWindow {
    /** [owner]: pencereyi açan kart sırası. */
    class Tour(val section: CardSection, val items: List<MediaItem>, start: Int, isHeld: Boolean, val owner: Any) {
        var index by mutableIntStateOf(start); private set
        /** Bu kartta kalınır, süre dolunca geçilmez. */
        var isHeld by mutableStateOf(isHeld)
        val item get() = items[index]
        fun move(step: Int) { index = (index + step + items.size) % items.size }
    }

    /** Ön izlemesi oynayan kart sırası. Uygulamadan çıkılınca pencereye o geçer. */
    var armed by mutableStateOf<Tour?>(null)
    /** Pencerede gezen sıra. */
    var active by mutableStateOf<Tour?>(null)
    /** Pencereyi açar. Cihazda küçük pencere yoksa boştur. */
    var open by mutableStateOf<((Tour) -> Unit)?>(null)
}

@Composable
fun CardWindowScreen(app: OlcStreamApp, tour: CardWindow.Tour) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val preview by app.preview.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isShown by remember(lifecycle) { lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) } }.collectAsStateWithLifecycle(true)
    val item = tour.item
    val state = preview?.takeIf { it.id == item.id }
    val hasSound = options.hasSound(tour.section)
    val pace = options.pace(tour.section)
    var misses by remember(tour) { mutableIntStateOf(0) }
    val isStuck = misses >= minOf(15, tour.items.size)
    LaunchedEffect(item.id, isShown, isStuck) { if (isShown && !isStuck) app.preview.show(item, hasSound) else app.preview.stop() }
    LaunchedEffect(item.id, state?.isPlaying, state?.hasFailed, tour.isHeld, isShown, isStuck, pace) {
        if (state?.isPlaying == true) misses = 0
        if (!isShown || isStuck || tour.items.size < 2) return@LaunchedEffect
        if (state?.hasEnded == true) { if (tour.isHeld) return@LaunchedEffect }
        else if (state?.isPlaying == true) { if (tour.isHeld) return@LaunchedEffect; delay((CardPace.wait(pace, item.kind == MediaKind.Live) ?: return@LaunchedEffect) * 1000L) }
        else { delay(if (state?.hasFailed == true) 1_000 else 12_000); misses++ }
        tour.move(1)
    }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        if (state?.isPlaying != true) AsyncImage(item.artwork, null, if (item.kind == MediaKind.Live) Modifier.fillMaxWidth(0.4f).fillMaxHeight(0.42f) else Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        val engine = state?.engine
        if (engine != null) AndroidView({ FrameLayout(it) }, Modifier.fillMaxSize().alpha(if (state.isPlaying) 1f else 0f), update = { frame -> if (frame.childCount == 0) engine.attach(frame) })
        if (isStuck) Text(tr("Bu yayınlar küçük pencerede oynamıyor. Biraz sonra yeniden deneyebilirsin."), Modifier.background(Color.Black).padding(8.dp), color = Color.White, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 14.sp)
        else if (state?.isPlaying != true) Text(item.shownName, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
