package com.olcayaksoy01.olcstream.ui
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.provider.Settings
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.OpeningFilm
import com.olcayaksoy01.olcstream.isSmall
import java.util.Calendar
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uygulama açılırken bir kez: televizyonun başındaki aile, pencerede o anki hava. Dokununca ya da bir tuşa basınca kapanır. */
@Composable
fun OpeningScene(app: OlcStreamApp, onEnd: () -> Unit) {
    val look by app.library.look.collectAsStateWithLifecycle()
    val recent by app.weather.recent.collectAsStateWithLifecycle()
    val weather = app.weather.state.collectAsStateWithLifecycle().value.weather
    val isStill = remember { Settings.Global.getFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var film by remember { mutableStateOf<OpeningFilm?>(null) }
    val focus = remember { FocusRequester() }
    var time by remember { mutableFloatStateOf(0f) }
    var shade by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        if (isStill) return@LaunchedEffect
        // Resimler arkada açılır ve ekran kartına önceden gönderilir, yoksa ilk çizildikleri karede sahne durur.
        val ready = withContext(Dispatchers.IO) { app.opening?.apply { poster.prepareToDraw(); scenes.forEach { it.prepareToDraw() } } }
        // Televizyonun görüntüsü başladıysa program ortasında değişmez.
        if (time < 1f) film = ready
    }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        app.weather.refresh()
        if (isStill) { onEnd(); return@LaunchedEffect }
        var last = withFrameNanos { it }
        val start = last
        var passed = 0f
        var turn = 0
        // Bir kare uzun sürerse sahne ileri atlamaz, kaldığı yerden sürer. Toplamda da çok uzamaz.
        val step = if (app.isSmall) 0.05f else 1 / 30f
        suspend fun next(): Float {
            val now = withFrameNanos { it }
            val length = (now - last) / 1e9f
            last = now
            passed += length.coerceAtMost(step)
            // Zayıf televizyonda saniyede 30 kare yeter.
            if (!app.isSmall || turn++ % 2 == 0) time = passed
            return length
        }
        while (passed < FamilyScene.SECONDS - FADE && last - start < 5_000_000_000L) next()
        // Alttaki sayfa kurulurken solma takılır, cihaz boşalana kadar sahne sürer.
        val end = last
        var calm = 0
        while (calm < 3 && last - end < 700_000_000L) calm = if (next() < step) calm + 1 else 0
        // Solarken sahne son karesinde durur, yalnızca saydamlık değişir.
        val leaving = last
        while (shade > 0f) shade = (1 - (withFrameNanos { it } - leaving) / 1e9f / FADE).coerceAtLeast(0f)
        onEnd()
    }
    if (isStill) return
    val icon = iconPictures[look.shownIcon] ?: iconPictures.getValue("mor")
    val pen = remember(icon, film) { ScreenPen(ContextCompat.getDrawable(app, icon), film?.let { listOf(it.poster) + it.scenes }.orEmpty()) }
    val scene = remember(weather, recent, icon, film) {
        val now = Calendar.getInstance()
        val sky = Sky.recent(recent?.first, System.currentTimeMillis() - (recent?.second ?: 0), now.get(Calendar.MONTH) + 1)
        val shows = Show.entries.drop(1)
        FamilyScene(
            sky, weather?.isDay ?: (now.get(Calendar.HOUR_OF_DAY) in 7..17), sky == Sky.Rain && recent?.first in 95..99,
            if (film != null) Show.NewFilm else shows[app.openingTurn.mod(shows.size)],
            film?.let { OpeningPictures(it.name, it.poster.ratio, it.scenes.map { scene -> scene.ratio }) }, pen.tint, app.isSmall)
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = shade }.background(Color(0xFF171A24)).focusRequester(focus)
            .onPreviewKeyEvent { onEnd(); true }.focusable().pointerInput(Unit) { detectTapGestures { onEnd() } }
            .drawBehind { drawIntoCanvas { pen.canvas = it.nativeCanvas; scene.draw(pen, size.width.toDouble(), size.height.toDouble(), time.toDouble()) } },
        Alignment.BottomEnd) {
        Text(tr("Atla"), Modifier.safeDrawingPadding().padding(20.dp).background(Color.White.copy(alpha = 0.14f), CircleShape).padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp)
    }
}

/** Ana sayfaya geçerken solma süresi, saniye. */
private const val FADE = 0.3f

private val Bitmap.ratio get() = width.toDouble() / height

/** Sahneyi ekrana çizer. Her karede yeni nesne kurulmasın diye boyalar ve renk geçişleri saklanır. */
private class ScreenPen(private val icon: Drawable?, private val pictures: List<Bitmap>) : Pen() {
    lateinit var canvas: Canvas
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val photo = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    // Harfler büyütülen tuvalde bozulmasın diye büyük ölçülüp küçültülür.
    private val letters = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val path = Path()
    private val area = RectF()
    private val fades = HashMap<List<Any>, Shader>()
    private val paragraphs = HashMap<String, StaticLayout>()

    /** Simgenin köşesine yakın rengi, televizyonun ilk zemini. */
    val tint: Int = icon?.let {
        val small = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        it.setBounds(0, 0, 16, 16); it.draw(Canvas(small))
        small.getPixel(3, 8).let { color -> if (color ushr 24 < 128) 0x7A2BE0 else ColorUtils.setAlphaComponent(color, 0) }
    } ?: 0x7A2BE0

    private fun color(color: Int, a: Double) = color and 0xFFFFFF or ((a * alpha).coerceIn(0.0, 1.0) * 255).roundToInt().shl(24)
    private fun at(x: Double, y: Double, width: Double, height: Double) = area.apply { set(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()) }
    private fun trace(points: DoubleArray) { path.rewind(); path.moveTo(points[0].toFloat(), points[1].toFloat()); for (index in 2 until points.size step 2) path.lineTo(points[index].toFloat(), points[index + 1].toFloat()) }

    override fun save() { canvas.save() }
    override fun restore() = canvas.restore()
    override fun move(x: Double, y: Double) = canvas.translate(x.toFloat(), y.toFloat())
    override fun turn(radians: Double) = canvas.rotate(Math.toDegrees(radians).toFloat())
    override fun scale(by: Double) = canvas.scale(by.toFloat(), by.toFloat())
    // Yuvarlak kesim zayıf ekran kartında pahalı, köşeler zaten çerçevenin içinde kalır.
    override fun clip(x: Double, y: Double, width: Double, height: Double, radius: Double) { canvas.clipRect(at(x, y, width, height)) }
    override fun box(x: Double, y: Double, width: Double, height: Double, radius: Double, color: Int, a: Double) {
        fill.color = color(color, a)
        if (radius == 0.0) canvas.drawRect(at(x, y, width, height), fill) else minOf(radius, width / 2, height / 2).toFloat().let { canvas.drawRoundRect(at(x, y, width, height), it, it, fill) }
    }
    override fun oval(x: Double, y: Double, radiusX: Double, radiusY: Double, color: Int, a: Double) { fill.color = color(color, a); canvas.drawOval(at(x - radiusX, y - radiusY, radiusX * 2, radiusY * 2), fill) }
    private fun pencil(width: Double, color: Int, a: Double) = stroke.apply { strokeWidth = width.toFloat(); this.color = color(color, a) }
    override fun ring(x: Double, y: Double, radiusX: Double, radiusY: Double, width: Double, color: Int) = canvas.drawOval(at(x - radiusX, y - radiusY, radiusX * 2, radiusY * 2), pencil(width, color, 1.0))
    override fun line(width: Double, color: Int, a: Double, vararg points: Double) {
        if (points.size == 4) canvas.drawLine(points[0].toFloat(), points[1].toFloat(), points[2].toFloat(), points[3].toFloat(), pencil(width, color, a)) else { trace(points); canvas.drawPath(path, pencil(width, color, a)) }
    }
    override fun curve(width: Double, color: Int, x0: Double, y0: Double, cx: Double, cy: Double, x: Double, y: Double) {
        path.rewind(); path.moveTo(x0.toFloat(), y0.toFloat()); path.quadTo(cx.toFloat(), cy.toFloat(), x.toFloat(), y.toFloat()); canvas.drawPath(path, pencil(width, color, 1.0))
    }
    override fun shape(color: Int, a: Double, vararg points: Double) { trace(points); path.close(); fill.color = color(color, a); canvas.drawPath(path, fill) }
    override fun fade(x: Double, y: Double, width: Double, height: Double, top: Double, bottom: Double, colors: IntArray, alphas: DoubleArray) {
        shade.shader = fades.getOrPut(listOf(top, bottom, colors.toList(), alphas.toList())) {
            LinearGradient(0f, top.toFloat(), 0f, bottom.toFloat(), IntArray(colors.size) { colors[it] and 0xFFFFFF or (alphas[it] * 255).roundToInt().shl(24) }, null, Shader.TileMode.CLAMP)
        }
        shade.alpha = (alpha * 255).roundToInt(); canvas.drawRect(at(x, y, width, height), shade)
    }
    override fun glow(x: Double, y: Double, radius: Double, color: Int, a: Double) {
        shade.shader = fades.getOrPut(listOf(x, y, radius, color)) { RadialGradient(x.toFloat(), y.toFloat(), radius.toFloat(), color or 0xFF000000.toInt(), color and 0xFFFFFF, Shader.TileMode.CLAMP) }
        shade.alpha = (a * alpha * 255).roundToInt(); canvas.drawCircle(x.toFloat(), y.toFloat(), radius.toFloat(), shade)
    }
    override fun image(picture: Int, x: Double, y: Double, width: Double, height: Double) {
        if (picture >= 0) { photo.alpha = (alpha * 255).roundToInt(); pictures.getOrNull(picture)?.let { canvas.drawBitmap(it, null, at(x, y, width, height), photo) }; return }
        // Simge tam sayı ölçü ister, kaymasın diye büyük çizilip küçültülür.
        icon?.run { canvas.save(); canvas.translate(x.toFloat(), y.toFloat()); canvas.scale((width / 432).toFloat(), (height / 432).toFloat()); setBounds(0, 0, 432, 432); alpha = (this@ScreenPen.alpha * 255).roundToInt(); draw(canvas); canvas.restore() }
    }
    override fun width(text: String, size: Double): Double { letters.textSize = size.toFloat(); return letters.measureText(text).toDouble() }
    override fun text(text: String, size: Double, color: Int, x: Double, y: Double, isCentered: Boolean) {
        letters.textSize = size.toFloat(); letters.color = color(color, 1.0)
        canvas.drawText(text, (if (isCentered) x - letters.measureText(text) / 2 else x).toFloat(), (y + size * 0.355).toFloat(), letters)
    }
    override fun paragraph(text: String, size: Double, x: Double, y: Double, width: Double, lines: Int) {
        val layout = paragraphs.getOrPut(text) {
            val paint = TextPaint(letters).apply { textSize = size.toFloat() * 8 }
            StaticLayout.Builder.obtain(text, 0, text.length, paint, (width * 8).toInt().coerceAtLeast(1)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
        }
        layout.paint.color = color(0xFFFFFF, 1.0)
        canvas.save(); canvas.translate(x.toFloat(), y.toFloat()); canvas.scale(0.125f, 0.125f); layout.draw(canvas); canvas.restore()
    }
}
