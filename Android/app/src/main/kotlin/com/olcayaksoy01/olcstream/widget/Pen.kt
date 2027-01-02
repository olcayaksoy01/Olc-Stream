package com.olcayaksoy01.olcstream.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import kotlin.math.max
import kotlin.math.roundToInt

/** Widget'lar resim olarak çizilir. Bütün ölçüler dp'dir. */
class Pen(val width: Float, val height: Float, density: Float, val accent: Int, val isDark: Boolean) {
    // Android bir widget'ın resimlerini ekranın bir buçuk katıyla sınırlar.
    private val scale = minOf(density, kotlin.math.sqrt(900_000f / (width * height)))
    val bitmap: Bitmap = createBitmap(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
    val canvas = Canvas(bitmap).apply { scale(scale, scale) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    var ink = if (isDark) 0xFFF4F1F8.toInt() else 0xFF1B1A1F.toInt()
    val faint get() = alpha(ink, 0.68f)
    val isSmall get() = width < 200
    val isTall get() = height > 190

    fun alpha(color: Int, value: Float) = (color and 0xFFFFFF) or ((value * 255).toInt() shl 24)

    fun ground(top: Int = if (isDark) 0xFF25222C.toInt() else 0xFFFDFBFF.toInt(), bottom: Int = if (isDark) 0xFF17151C.toInt() else 0xFFEFEAF6.toInt(), ink: Int? = null) {
        if (ink != null) this.ink = ink
        paint.shader = LinearGradient(0f, 0f, 0f, height, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, width, height, 22f, 22f, paint)
        paint.shader = null
    }

    private fun textPaint(size: Float, isBold: Boolean, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (isBold) Typeface.create("sans-serif-medium", Typeface.BOLD) else Typeface.SANS_SERIF }
    fun measure(text: String, size: Float, isBold: Boolean = false) = textPaint(size, isBold, 0).measureText(text)

    /** Sığmayan yazı önce küçülür, sonra kısalır. `x` ortalıyken yazının ortası, sağa dayalıyken sağıdır. `y` yazının üstüdür. */
    fun line(text: String, x: Float, y: Float, size: Float, isBold: Boolean = false, color: Int = ink, width: Float = this.width - x - 12, align: Paint.Align = Paint.Align.LEFT): Float {
        val own = textPaint(size, isBold, color)
        while (own.measureText(text) > width && own.textSize > size * 0.75f) own.textSize -= 0.5f
        val shown = TextUtils.ellipsize(text, own, max(0f, width), TextUtils.TruncateAt.END).toString()
        own.textAlign = align
        canvas.drawText(shown, x, y - own.ascent() * 0.92f, own)
        return y + size * 1.28f
    }

    fun block(text: String, x: Float, y: Float, size: Float, width: Float, lines: Int, isBold: Boolean = false, color: Int = ink, centered: Boolean = false): Float {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint(size, isBold, color), max(1f, width).toInt()).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
            .setAlignment(if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL).build()
        canvas.save(); canvas.translate(x, y); layout.draw(canvas); canvas.restore()
        return y + layout.height
    }

    fun box(x: Float, y: Float, width: Float, height: Float, color: Int, radius: Float = 12f) { paint.color = color; canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint) }
    fun dot(x: Float, y: Float, radius: Float, color: Int) { paint.color = color; canvas.drawCircle(x, y, radius, paint) }

    fun curve(points: List<Pair<Float, Float>>, color: Int, thickness: Float = 2.5f, fillTo: Float? = null) {
        if (points.size < 2) return
        val path = Path().apply {
            moveTo(points[0].first, points[0].second)
            // Her noktada komşularının eğimiyle geçer, yoksa çizgi basamak basamak görünür.
            fun slope(index: Int): Float {
                val (a, b) = points[(index - 1).coerceAtLeast(0)] to points[(index + 1).coerceAtMost(points.size - 1)]
                return if (b.first > a.first) (b.second - a.second) / (b.first - a.first) else 0f
            }
            for (index in 1 until points.size) {
                val (a, b) = points[index - 1] to points[index]
                val third = (b.first - a.first) / 3
                cubicTo(a.first + third, a.second + slope(index - 1) * third, b.first - third, b.second - slope(index) * third, b.first, b.second)
            }
        }
        if (fillTo != null) { paint.color = alpha(color, 0.18f); canvas.drawPath(Path(path).apply { lineTo(points.last().first, fillTo); lineTo(points[0].first, fillTo); close() }, paint) }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = thickness; paint.strokeCap = Paint.Cap.ROUND; paint.color = color
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    /** Resim kutuyu doldurur, taşan kısmı kesilir. `fits` doğruysa bütünü görünür. */
    fun picture(image: Bitmap, x: Float, y: Float, width: Float, height: Float, radius: Float = 12f, fits: Boolean = false) {
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(x, y, x + width, y + height, radius, radius, Path.Direction.CW) })
        val ratio = if (fits) minOf(width / image.width, height / image.height) else maxOf(width / image.width, height / image.height)
        val (w, h) = image.width * ratio to image.height * ratio
        canvas.drawBitmap(image, Rect(0, 0, image.width, image.height), RectF(x + (width - w) / 2, y + (height - h) / 2, x + (width + w) / 2, y + (height + h) / 2), paint.apply { color = -1 })
        canvas.restore()
    }

    /** Afişin altına yazı okunsun diye koyulaşan gölge. */
    fun shade(x: Float, y: Float, width: Float, height: Float, radius: Float = 12f) {
        paint.shader = LinearGradient(0f, y, 0f, y + height, 0x00000000, 0xD9000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(x, y, x + width, y + height, radius, radius, paint)
        paint.shader = null
    }

    /** Ayın aydınlık yüzü. `elongation` 0 yeni ay, 180 dolunay. */
    fun moon(x: Float, y: Float, radius: Float, elongation: Double) {
        dot(x, y, radius, 0xFF3A3946.toInt())
        val terminator = kotlin.math.cos(Math.toRadians(elongation)).toFloat() * radius
        val isGrowing = elongation < 180
        val side = if (isGrowing) 1 else -1
        val path = Path().apply {
            arcTo(RectF(x - radius, y - radius, x + radius, y + radius), -90f, 180f * side, true)
            val inner = RectF(x - kotlin.math.abs(terminator), y - radius, x + kotlin.math.abs(terminator), y + radius)
            arcTo(inner, 90f, (if (terminator > 0) -180f else 180f) * side)
            close()
        }
        paint.color = 0xFFF3EFD9.toInt()
        canvas.drawPath(path, paint)
    }
}
