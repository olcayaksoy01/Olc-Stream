package com.olcayaksoy01.olcstream.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.SkyTones
import com.olcayaksoy01.olcstream.core.clouds
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.isSmall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

private fun tone(code: Int) = Color(0xFF000000 or code.toLong())

/** Apple Hava Durumu'ndan ölçüldü: uzak bulut saniyede ekranın %1,5'i, yakın bulut %2,2'si kadar sola kayar. */
private const val FAR = 0.015f
private const val NEAR = 0.022f
/** Uzak katmanın yüksekliği, sayfanın payı. Alt kenarları dokunun içinde kendiliğinden erir. */
private const val CLOUD = 0.52f

/** Hava sayfasının zemini: havanın rengi, yıldızlar ve kayan bulutlar. Üstündekiler hep koyu görünümdedir. */
@Composable
fun WeatherSky(sky: String, content: @Composable () -> Unit) {
    val tones = remember(sky) { SkyTones.of(sky) }
    val isNight = sky.endsWith("gece")
    val card = tones.card?.let { tone(it).copy(alpha = 0.32f) } ?: if (isNight) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.18f)
    val scheme = MaterialTheme.colorScheme.let { old ->
        darkColorScheme(
            primary = old.primary, onPrimary = old.onPrimary, background = tone(tones.top), surface = tone(tones.top), surfaceContainer = card,
            outlineVariant = Color.White.copy(alpha = 0.1f), onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = Color.White.copy(alpha = 0.72f))
    }
    Box(Modifier.fillMaxSize()) {
        Sky(sky, tones, isNight)
        MaterialTheme(scheme, MaterialTheme.shapes, MaterialTheme.typography) { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) }
    }
}

@Composable
private fun Sky(sky: String, tones: SkyTones, isNight: Boolean) {
    val context = LocalContext.current
    val (far, near) = remember(sky) { clouds(sky) }
    val pictures by produceState<Pair<ImageBitmap?, ImageBitmap?>>(null to null, far > 0, near > 0) {
        fun read(name: String) = context.assets.open("hava/$name.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        value = withContext(Dispatchers.IO) { quietly { (if (far > 0) read("uzak") else null) to (if (near > 0) read("yakin") else null) } } ?: (null to null)
    }
    var seconds by remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    val isSmall = remember { context.isSmall }
    val isStill = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    // Hareketi azalt açıksa bulut durur.
    val moves = !isStill && (pictures.first != null || pictures.second != null)
    LaunchedEffect(moves, isSmall) {
        if (!moves) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                // Zayıf televizyonda saniyede on kare yeter, kumandaya basılırken bulut bekler.
                if (isSmall) { delay(100); while (Pace.isBusy(700_000_000L)) { delay(200); last = System.nanoTime() } }
                val now = withFrameNanos { it }
                seconds += ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
            }
        }
    }
    // Gündüz bulutu açık renklidir, üstündeki beyaz yazı okunsun.
    val veil = if (isNight) 1f else 0.6f
    val hasSun = sky == "hava-acik-gunduz" || sky == "hava-parcali-gunduz"
    val stars = remember { Random(7).let { dice -> List(70) { Triple(dice.nextFloat(), dice.nextFloat(), dice.nextFloat()) } } }
    val tint = when {
        tones.middle != null -> Color(0xFFD9B8C4)
        isNight -> if (far > 0.8f && "kapali" !in sky) Color(0xFF788CA0) else Color(0xFF9694BE)
        else -> if (far > 0.5f) Color(0xFFE1E8F0) else Color.White
    }
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        drawRect(
            if (tones.middle == null) Brush.verticalGradient(0.45f to tone(tones.top), 1f to tone(tones.bottom))
            else Brush.verticalGradient(0f to tone(tones.top), 0.5f to tone(tones.middle), 1f to tone(tones.bottom)))
        // Kapalı gecede bile bulutun altındaki açıklıkta soluk yıldızlar görünür.
        if (isNight) for ((x, y, light) in stars) drawCircle(Color.White.copy(alpha = (0.15f + light * 0.5f) * (1 - y) * if (far > 0.5f) 0.6f else 1f), (0.5f + light * 0.7f).dp.toPx(), Offset(x * size.width, y * size.height * 0.6f))
        if (hasSun) sun()
        pictures.first?.let { layer(it, far * veil, FAR * seconds + 0.3f, tint, CLOUD) }
        pictures.second?.let { layer(it, near * veil, NEAR * seconds, tint, CLOUD * 1.1f) }
    }
}

/** Sağ üstte yuvarlak güneş ve çevresine yayılan ışığı, iPhone'daki ölçülerle. Geniş ekranda güneş yüksekliğe göre küçülür. */
private fun DrawScope.sun() {
    val side = minOf(size.width, size.height * 0.75f)
    val center = Offset(size.width - side * 0.15f, side * 0.34f)
    fun light(width: Float, vararg steps: Pair<Float, Float>) {
        val colors = steps.map { (alpha, place) -> place to Color(0xFFFFF8E6).copy(alpha = alpha) }.toTypedArray()
        drawCircle(Brush.radialGradient(*colors, center = center, radius = width / 2), width / 2, center)
    }
    light(side * 1.7f, 0.5f to 0f, 0.22f to 0.3f, 0.07f to 0.65f, 0f to 1f)
    light(side * 0.44f, 1f to 0f, 1f to 0.3f, 0.55f to 0.42f, 0.2f to 0.68f, 0f to 1f)
}

/** Doku yatayda dikişsizdir, ekran dolana kadar yan yana çizilir. */
private fun DrawScope.layer(picture: ImageBitmap, strength: Float, moved: Float, tint: Color, share: Float) {
    val height = (size.height * share).roundToInt()
    // Geniş ekranda doku ekrandan dar kalırsa aynı bulut iki kez görünür.
    val width = maxOf(height * picture.width / picture.height, size.width.roundToInt())
    var x = -((moved * size.width) % width)
    while (x < size.width) {
        drawImage(picture, dstOffset = IntOffset(x.roundToInt(), 0), dstSize = IntSize(width, height), alpha = strength, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate), filterQuality = FilterQuality.Low)
        x += width
    }
}
