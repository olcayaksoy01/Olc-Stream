package com.olcayaksoy01.olcstream.ui
import com.olcayaksoy01.olcstream.core.AppLanguage
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.SkipSpan
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.SubtitleStyle
import com.olcayaksoy01.olcstream.data.TextEdge
import com.olcayaksoy01.olcstream.data.shownName
import com.olcayaksoy01.olcstream.player.PictureFit
import com.olcayaksoy01.olcstream.player.PlayState
import com.olcayaksoy01.olcstream.player.Playback
import com.olcayaksoy01.olcstream.player.Status
import com.olcayaksoy01.olcstream.player.typeface
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Görüntünün durduğu yer. Oynatıcı kendi görünümünü içine koyar. */
@Composable
fun VideoSurface(playback: Playback, modifier: Modifier) {
    AndroidView(
        factory = { context -> FrameLayout(context).also { it.setBackgroundColor(android.graphics.Color.BLACK); playback.attach(it) } },
        modifier = modifier, onRelease = playback::detach)
}

internal fun clock(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    val (hours, minutes) = seconds / 3600 to seconds / 60 % 60
    return if (hours > 0) String.format(AppLanguage.locale, "%d:%02d:%02d", hours, minutes, seconds % 60) else String.format(AppLanguage.locale, "%d:%02d", minutes, seconds % 60)
}

/** Film ve bölümler hep tam ekran oynar. */
@Composable
fun FullPlayer(app: OlcStreamApp, openWindow: (() -> Unit)?, onClose: () -> Unit) {
    PlayerFrame(app.playback, Modifier.fillMaxSize(), isFull = true, openWindow = openWindow, onClose = onClose)
}

/**
 * Görüntü ve üstündeki düğmeler. Canlıda `onStep` öteki kanala geçer (-1 önceki, 1 sonraki).
 * `onResize` tam ekranla küçük hâl arasında geçirir.
 */
@Composable
fun PlayerFrame(
    playback: Playback, modifier: Modifier, isFull: Boolean, openWindow: (() -> Unit)?, onClose: () -> Unit,
    onResize: (() -> Unit)? = null, onStep: ((Int) -> Unit)? = null, programme: String? = null, programmes: List<Programme> = emptyList(),
    /** Görüntünün, başka parçaların kapladığı kenarları. Düğmeler ve yazılar kalan yerde durur. */ inset: PaddingValues = PaddingValues(0.dp),
    /** Küçük görüntüde düğmeler gizliyken alt kenarda durur. */ foot: (@Composable BoxScope.() -> Unit)? = null,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    // Oynatma düğmeleri ve süre çizgisi sağdan sola yazılan dillerde de soldan sağadır.
    PlayerBox(playback, modifier, isFull, openWindow, onClose, onResize, onStep, programme, programmes, inset, foot)
}

@Composable
private fun PlayerBox(
    playback: Playback, modifier: Modifier, isFull: Boolean, openWindow: (() -> Unit)?, onClose: () -> Unit, onResize: (() -> Unit)?, onStep: ((Int) -> Unit)?,
    programme: String?, programmes: List<Programme>, inset: PaddingValues, foot: (@Composable BoxScope.() -> Unit)?,
) {
    val state by playback.state.collectAsStateWithLifecycle()
    val app = LocalContext.current.app
    val options by app.library.options.collectAsStateWithLifecycle()
    val skip = options.skip * 1000L
    /** Oran değişince adı ortada kısa süre görünür. */
    var ratioShows by remember { mutableStateOf(0) }
    var level by remember { mutableStateOf<Pair<ImageVector, Float>?>(null) }
    val activity = LocalActivity.current
    val audio = remember { app.getSystemService(AudioManager::class.java) }
    LandscapeStart(isFull && options.landscape && !state.isLive)
    LaunchedEffect(level) { if (level != null) { delay(900); level = null } }
    var showsControls by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    var showsOptions by remember { mutableStateOf(false) }
    val step by rememberUpdatedState(onStep)
    val current by rememberUpdatedState(state)
    val focus = remember { FocusRequester() }
    val pauseFocus = remember { FocusRequester() }
    val isTv = LocalIsTv.current
    // Kumanda düğmelerin arasında geziyor. Değilken oklar kanal değiştirir ve sarar.
    var isInControls by remember { mutableStateOf(false) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(showsControls, touches, state.status, showsOptions) {
        if (showsControls && state.status == Status.Playing && !showsOptions && !(options.spokenControls && context.isSpoken)) { delay(if (isInControls) 8_000 else options.hideAfter * 1000L); showsControls = false; isInControls = false }
    }
    // Kanal değişince adı bir süre görünür.
    LaunchedEffect(state.item?.id, isFull) { showsControls = true }
    LaunchedEffect(isFull) { isInControls = false }
    LaunchedEffect(isFull, isInControls, showsOptions) {
        if (isFull && !showsOptions) runCatching { (if (isInControls) pauseFocus else focus).requestFocus() }
    }
    BackHandler(isFull && isInControls) { isInControls = false; showsControls = false }

    fun enterControls() { showsControls = true; isInControls = true }

    Box(
        modifier.background(Color.Black)
            .onPreviewKeyEvent { event ->
                touches++
                // Geri tuşu düğmeleri kapatır. Burada karşılanmazsa Compose yalnızca odağı düğmeden çıkarır.
                if (isFull && isInControls && event.key == Key.Back) {
                    if (event.type == KeyEventType.KeyUp) { isInControls = false; showsControls = false }
                    return@onPreviewKeyEvent true
                }
                if (!isFull || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { playback.togglePause(); showsControls = true; return@onPreviewKeyEvent true }
                    Key.ChannelUp, Key.MediaNext -> step?.let { it(1); return@onPreviewKeyEvent true }
                    Key.ChannelDown, Key.MediaPrevious -> step?.let { it(-1); return@onPreviewKeyEvent true }
                    Key.MediaFastForward, Key.MediaRewind -> if (!current.isLive) {
                        playback.skip(if (event.key == Key.MediaRewind) -maxOf(30_000, skip) else maxOf(30_000, skip))
                        showsControls = true
                        return@onPreviewKeyEvent true
                    }
                    Key.Menu, Key.Info -> { showsOptions = true; return@onPreviewKeyEvent true }
                }
                if (isInControls) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionUp -> step?.invoke(-1) ?: enterControls()
                    Key.DirectionDown -> step?.invoke(1) ?: enterControls()
                    Key.DirectionLeft, Key.DirectionRight -> if (current.isLive) enterControls() else {
                        playback.skip(if (event.key == Key.DirectionLeft) -skip else skip)
                        showsControls = true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        // Jenerik sürerken orta tuş onu atlar.
                        val span = playback.time.value.first.let { at -> current.skips.shown(options).firstOrNull { at in it.start until it.end - 1_000 } }
                        if (current.status == Status.Failed) playback.retry() else if (span != null) playback.seek(span.end) else enterControls()
                    }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(focus).focusable(isFull),
        contentAlignment = Alignment.Center) {
        VideoSurface(playback, Modifier.fillMaxSize())
        // Dokunmalar görüntünün üstündeki bu katmanda karşılanır.
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTwoFingers { opens -> playback.setFit(opens?.let(current.fit::zoomed) ?: current.fit.next); ratioShows++ } }
                .pointerInput(Unit) {
                    detectTapGestures(
                        // iPhone'daki gibi: çift dokunmak oranı değiştirir.
                        onDoubleTap = { playback.setFit(current.fit.next); ratioShows++ },
                        onTap = { showsControls = !showsControls })
                }
                .then(if (isFull && onStep != null) Modifier.pointerInput(Unit) {
                    var distance = 0f
                    detectVerticalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragEnd = { if (abs(distance) > 80.dp.toPx()) step?.invoke(if (distance < 0) 1 else -1) },
                    ) { _, amount -> distance += amount }
                } else if (isFull && !isTv && options.levels) Modifier.pointerInput(Unit) {
                    // Filmde yukarı aşağı parlaklığı, sağa sola sesi değiştirir.
                    var isVolume: Boolean? = null
                    var value = 0f
                    detectDragGestures(onDragStart = { isVolume = null }) { _, amount ->
                        if (isVolume == null) {
                            isVolume = abs(amount.x) > abs(amount.y)
                            value = if (isVolume == true) audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                else activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f
                        }
                        value = (value + if (isVolume == true) amount.x / size.width else -amount.y / size.height).coerceIn(0f, 1f)
                        if (isVolume == true) audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0)
                        else activity?.window?.let { window -> window.attributes = window.attributes.also { it.screenBrightness = value.coerceAtLeast(0.01f) } }
                        level = (if (isVolume == true) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.BrightnessMedium) to value
                    }
                } else Modifier))
        // Yeni kanalın ilk kareleri bozuk gelebilir, görüntü oturana kadar örtülür.
        var isCovered by remember { mutableStateOf(false) }
        LaunchedEffect(state.item?.id, state.hasStarted) { if (!state.hasStarted) isCovered = true else { delay(450); isCovered = false } }
        if (options.cleanOpening && state.isLive && isCovered && state.status != Status.Failed) Box(Modifier.fillMaxSize().background(Color.Black))
        CaptionText(playback, options.subtitle, isFull)
        state.recap?.takeIf { isFull }?.let { recap ->
            LaunchedEffect(recap.id, state.hasStarted) { if (state.hasStarted) { delay(12_000); playback.closeRecap() } }
            Column(Modifier.align(Alignment.TopStart).padding(start = 32.dp, top = 84.dp).widthIn(max = 420.dp).clip(CardShape).background(Color.Black.copy(alpha = 0.7f)).clickable(onClick = playback::closeRecap).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Önceki bölümlerde"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(recap.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(recap.plot.orEmpty(), color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
        if (ratioShows > 0) {
            LaunchedEffect(ratioShows) { delay(1_200); ratioShows = 0 }
            Row(Modifier.align(Alignment.Center).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Icons.Rounded.AspectRatio, null, tint = Color.White)
                Text(state.fit.title, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
        level?.let { (icon, value) ->
            Row(Modifier.align(Alignment.TopCenter).padding(top = 24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(icon, null, tint = Color.White)
                LinearProgressIndicator({ value }, Modifier.width(140.dp), drawStopIndicator = {})
            }
        }
        if (isFull && options.pauseInfo && state.status == Status.Paused && !isInControls) PauseInfo(app, state, programme, Modifier.align(Alignment.CenterStart))
        val target by playback.target.collectAsStateWithLifecycle()
        target?.let { Text(tr("{1} üzerinde oynuyor", it.displayName ?: it.name), Modifier.padding(top = 120.dp), color = Color.White) }
        if (state.status == Status.Loading) {
            CircularProgressIndicator(Modifier.padding(inset), color = Color.White)
            (if (state.isOffline) tr("İnternet yok") else state.slow)?.let { Text(if (state.sources.size > 1 && !state.isOffline) tr("{1}\nSeçeneklerden başka sürümünü deneyebilirsin.", it) else it, Modifier.padding(top = 110.dp), color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center) }
        }
        if (state.status == Status.Failed) Column(
            Modifier.padding(inset).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(state.message.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Button(playback::retry, Modifier.tvFocus(CircleShape)) { Text(tr("Yeniden dene")) }
        }
        if (isFull && !state.isLive) SkipButton(playback, state, options, Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = 84.dp))
        if (isFull && !showsControls && state.status != Status.Failed) { PlacedClock(); ConnectionBadge(state) }
        if (!isFull && foot != null && (isTv || !showsControls) && state.status != Status.Failed) foot()
        // Televizyonda küçük görüntünün üstünde düğme durmaz, açık kanala bir daha basınca tam ekran olur.
        AnimatedVisibility((showsControls || state.status == Status.Failed) && (isFull || !isTv), Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Controls(playback, state, options.skip, isFull, programme, programmes, openWindow, onClose, onResize, onStep, pauseFocus, { showsOptions = true }, inset) { touches++ }
        }
    }
    if (showsOptions) OptionsSheet(app, state) { showsOptions = false; playback.applyOptions() }
}

@Composable
private fun Controls(
    playback: Playback, state: PlayState, skip: Int, isFull: Boolean, programme: String?, programmes: List<Programme>, openWindow: (() -> Unit)?, onClose: () -> Unit,
    onResize: (() -> Unit)?, onStep: ((Int) -> Unit)?, pauseFocus: FocusRequester, openOptions: () -> Unit, inset: PaddingValues, touch: () -> Unit,
) {
    val shade = Color.Black.copy(alpha = 0.65f)
    val app = LocalContext.current.app
    val buttons: @Composable (Boolean) -> Unit = buttons@{ isLarge ->
            if (state.status == Status.Failed) return@buttons
            // Küçük hâlde alttaki liste yeter, kanal düğmeleri yalnızca tam ekranda durur.
            if (isFull && onStep != null) PlayerButton(Icons.Rounded.SkipPrevious, tr("Önceki kanal"), large = isLarge) { touch(); onStep(-1) }
            if (!state.isLive) PlayerButton(when (skip) { 5 -> Icons.Rounded.Replay5; 10 -> Icons.Rounded.Replay10; 30 -> Icons.Rounded.Replay30; else -> Icons.Rounded.FastRewind }, tr("{1} saniye geri", skip), large = isLarge) { touch(); playback.skip(skip * -1000L) }
            // Yüklenirken simgesi görünmez ama yeri durur, yoksa kumanda boşta kalır.
            val isLoading = state.status == Status.Loading
            PlayerButton(
                if (state.status == Status.Paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                if (state.status == Status.Paused) tr("Oynat") else tr("Duraklat"), large = isLarge,
                Modifier.focusRequester(pauseFocus).alpha(if (isLoading) 0f else 1f)) { touch(); if (!isLoading) playback.togglePause() }
            if (!state.isLive) PlayerButton(when (skip) { 5 -> Icons.Rounded.Forward5; 10 -> Icons.Rounded.Forward10; 30 -> Icons.Rounded.Forward30; else -> Icons.Rounded.FastForward }, tr("{1} saniye ileri", skip), large = isLarge) { touch(); playback.skip(skip * 1000L) }
            if (isFull && onStep != null) PlayerButton(Icons.Rounded.SkipNext, tr("Sonraki kanal"), large = isLarge) { touch(); onStep(1) }
            if (!state.isLive && playback.nextEpisode != null) PlayerButton(Icons.Rounded.SkipNext, tr("Sonraki bölüm"), large = isLarge, onClick = playback::playNextEpisode)
    }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade, 0.35f to Color.Transparent, 0.65f to Color.Transparent, 1f to shade))
            .then(if (isFull) Modifier.windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = if (LocalIsTv.current) 32.dp else 12.dp, vertical = if (LocalIsTv.current) 20.dp else 8.dp) else Modifier.padding(inset).padding(4.dp)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isFull) PlayerButton(Icons.AutoMirrored.Rounded.ArrowBack, tr("Kapat")) { if (onResize != null) onResize() else onClose() }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (isFull) {
                    val name = state.item?.shownName.orEmpty()
                    Text(
                        if (state.isLive) name else remember(name) { ProviderTitle.of(name).name }, color = Color.White, fontSize = 18.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val detail = state.subtitle ?: programme.takeIf { !state.isLive || programmes.isEmpty() }
                    if (detail != null) Text(detail, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (isFull) ClockBadge(Modifier.padding(horizontal = 8.dp))
            if (openWindow != null && state.status != Status.Failed) PlayerButton(Icons.Rounded.PictureInPictureAlt, tr("Küçük pencere"), openWindow)
            PlayerButton(Icons.Rounded.AspectRatio, tr("Görüntü oranı: {1}", state.fit.title)) {
                touch()
                playback.setFit(state.fit.next)
            }
            PlayerButton(Icons.Rounded.Tune, tr("Seçenekler"), openOptions)
        }
        val isInBar = app.library.options.collectAsStateWithLifecycle().value.barButtons && isFull
        if (isInBar) Box(Modifier.weight(1f)) else Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { buttons(true) }
        if (isInBar) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { buttons(false) }
        if (isFull && state.isLive && !state.isFree) state.item?.let { ChannelBar(app, it, programmes, app.library.options.collectAsStateWithLifecycle().value.infoBar) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.isLive) {
                val facts = listOfNotNull(
                    state.sources.getOrNull(state.source)?.label?.ifEmpty { null }, state.resolution.ifEmpty { null }, state.engine.ifEmpty { null },
                    state.fit.title.takeIf { state.fit != PictureFit.Fit })
                Text(
                    facts.joinToString("  ·  "), Modifier.weight(1f).padding(horizontal = 8.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            } else {
                TimeLine(playback, Modifier.weight(1f), touch)
            }
            if (onResize != null) PlayerButton(if (isFull) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (isFull) tr("Küçült") else tr("Tam ekran"), onClick = onResize)
        }
    }
}

private fun List<SkipSpan>.shown(options: PlayOptions) = filter { if (it.title == tr("Özeti atla")) options.showsRecap else options.showsSkip }

/** Jellyfin ve Plex'in bildirdiği jenerik ve özetin üstünde, bölümün son yarım dakikasında da sonraki bölüm için çıkar. */
@Composable
private fun SkipButton(playback: Playback, state: PlayState, options: PlayOptions, modifier: Modifier) {
    val (position, duration) = playback.time.collectAsStateWithLifecycle().value
    val span = state.skips.shown(options).firstOrNull { position in it.start until it.end - 1_000 }
    if (span != null) Button({ playback.seek(span.end) }, modifier.tvFocus(CircleShape)) { Text(span.title) }
    else if (options.showsNext && duration > 300_000 && duration - position < 30_000 && playback.nextEpisode != null) Button(playback::playNextEpisode, modifier.tvFocus(CircleShape)) { Text(tr("Sonraki bölüm")) }
}

/** İnternetten veya dosyadan gelen altyazı. Videonun kendi altyazısını oynatıcı çizer. */
@Composable
private fun BoxScope.CaptionText(playback: Playback, style: SubtitleStyle, isFull: Boolean) {
    val captions by playback.captions.state.collectAsStateWithLifecycle()
    if (!captions.isOn) return
    val (position, _) = playback.time.collectAsStateWithLifecycle().value
    val state by playback.state.collectAsStateWithLifecycle()
    // Oynatıcı konumu yarım saniyede bir bildirilir, yazı aradaki zamanı kendisi sayar.
    var now by remember { mutableLongStateOf(position) }
    LaunchedEffect(position, state.status) {
        val start = withFrameMillis { it }
        now = position
        while (state.status == Status.Playing) { delay(60); now = position + ((withFrameMillis { it } - start) * playback.speed.value).toLong().coerceAtMost(1_500) }
    }
    val text = captions.at(now)
    LaunchedEffect(text) { playback.captions.read(text) }
    if (text == null) return
    val size = (if (LocalIsTv.current) 26 else if (isFull) 20 else 13) * style.factor
    val face = remember(style) { FontFamily(style.typeface()) }
    val base = TextStyle(color = Color(style.color.color), fontSize = size.sp, lineHeight = (size * 1.25f).sp, fontFamily = face, fontWeight = FontWeight(style.weight.value), textAlign = TextAlign.Center)
    Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).padding(bottom = style.bottom.dp)) {
        if (style.edge == TextEdge.Outline) Text(text, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = base.copy(color = Color.Black, drawStyle = Stroke(width = size / 3, join = StrokeJoin.Round)))
        Text(text, Modifier.background(Color.Black.copy(alpha = style.ground.alpha), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            style = if (style.edge == TextEdge.Shadow) base.copy(shadow = Shadow(Color.Black, Offset(2f, 2f), 6f)) else base)
    }
}

/** Durdurunca filmin konusu, canlıda yayının adı. */
@Composable
private fun PauseInfo(app: OlcStreamApp, state: PlayState, programme: String?, modifier: Modifier) {
    val item = state.item ?: return
    val info by produceState<TitleInfo?>(null, item.id) { value = if (state.isLive || state.isFree) null else quietly { app.extras.titles.value.info(item) } }
    Column(modifier.fillMaxWidth(0.42f).padding(start = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(info?.name ?: if (state.isLive) item.shownName else ProviderTitle.of(item.shownName).name, color = Color.White, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        listOfNotNull(info?.year?.toString(), info?.rating?.let { "IMDb %.1f".format(it) }, info?.genres, state.subtitle, programme).joinToString("  ·  ").let { if (it.isNotEmpty()) Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp) }
        info?.plot?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 5, overflow = TextOverflow.Ellipsis) }
    }
}

/** Film telefon dikken de yatay açılır, kapanınca telefon yine kendi yönüne döner. */
@Composable
private fun LandscapeStart(isOn: Boolean) {
    val activity = LocalActivity.current
    DisposableEffect(isOn) {
        if (isOn) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (isOn) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
}

@Composable
private fun TimeLine(playback: Playback, modifier: Modifier, touch: () -> Unit) {
    val time by playback.time.collectAsStateWithLifecycle()
    val (position, duration) = time
    var dragged by remember { mutableFloatStateOf(-1f) }
    val shown = if (dragged >= 0) (dragged * duration).toLong() else position
    Row(modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(clock(shown), color = Color.White, fontSize = 13.sp)
        Slider(
            value = if (dragged >= 0) dragged else if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { dragged = it; touch() }, onValueChangeFinished = { playback.seek((dragged * duration).toLong()); dragged = -1f },
            modifier = Modifier.weight(1f), enabled = duration > 0)
        Text(if (duration > 0) "-" + clock(duration - shown) else "", color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun PlayerButton(icon: ImageVector, label: String, onClick: () -> Unit) = PlayerButton(icon, label, large = false, onClick = onClick)

@Composable
private fun PlayerButton(icon: ImageVector, label: String, large: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(if (large) 60.dp else 46.dp).clip(CircleShape).then(if (large) Modifier.background(Color.Black.copy(alpha = 0.35f)) else Modifier)
            .playerFocus().tap(CircleShape, onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(if (large) 38.dp else 26.dp), tint = Color.White)
    }
}

/** Görüntünün üstünde kumandanın durduğu düğme beyaz zeminle belli olur. */
private fun Modifier.playerFocus() = composed {
    var isFocused by remember { mutableStateOf(false) }
    onFocusChanged { isFocused = it.hasFocus }.then(if (isFocused && LocalIsTv.current) Modifier.background(Color.White.copy(alpha = 0.3f), CircleShape).border(3.dp, Color.White, CircleShape) else Modifier)
}

@Composable
fun Option(title: String, isSelected: Boolean, first: Boolean = false, onClick: () -> Unit) {
    FramedCard(isSelected = isSelected, onClick = onClick, first = first) {
        Text(title, Modifier.weight(1f))
        if (isSelected) Icon(Icons.Rounded.Check, tr("Seçili"), tint = MaterialTheme.colorScheme.primary)
    }
}

/** İki parmakla dokunmak (boş) ya da parmakları açıp kapatmak. Tek parmağın hareketlerine karışmaz. */
private suspend fun PointerInputScope.detectTwoFingers(done: (opens: Boolean?) -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var first = 0f
    var last = 0f
    var began = 0L
    var ended = 0L
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val down = event.changes.filter { it.pressed }
        if (down.size == 2) {
            last = (down[0].position - down[1].position).getDistance()
            if (first == 0f) { first = last; began = down[0].uptimeMillis }
        }
        ended = event.changes[0].uptimeMillis
        // İkinci parmak değdikten sonra ses ve parlaklık oynamaz, tek dokunuş sayılmaz.
        if (first > 0) event.changes.forEach { it.consume() }
    } while (down.isNotEmpty())
    if (first <= 0) return@awaitEachGesture
    // Küçük oynamalar sayılmaz.
    when { last / first > 1.1f -> done(true); last / first < 0.9f -> done(false); ended - began < 400 -> done(null) }
}
