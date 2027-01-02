package com.olcayaksoy01.olcstream.ui

import com.olcayaksoy01.olcstream.core.tr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Sahnenin çizildiği kalem. Renkler 0xRRGGBB, `a` saydamlıktır. */
internal abstract class Pen {
    /** Sonraki çizimlerin hepsine çarpılır. */
    var alpha = 1.0
    abstract fun save()
    abstract fun restore()
    abstract fun move(x: Double, y: Double)
    abstract fun turn(radians: Double)
    abstract fun scale(by: Double)
    abstract fun clip(x: Double, y: Double, width: Double, height: Double, radius: Double)
    abstract fun box(x: Double, y: Double, width: Double, height: Double, radius: Double, color: Int, a: Double = 1.0)
    /** Ortası `x`, `y` olan oval. */
    abstract fun oval(x: Double, y: Double, radiusX: Double, radiusY: Double, color: Int, a: Double = 1.0)
    abstract fun ring(x: Double, y: Double, radiusX: Double, radiusY: Double, width: Double, color: Int)
    abstract fun line(width: Double, color: Int, a: Double, vararg points: Double)
    /** Başlangıç, denetim ve bitiş noktalarıyla eğri. */
    abstract fun curve(width: Double, color: Int, x0: Double, y0: Double, cx: Double, cy: Double, x: Double, y: Double)
    abstract fun shape(color: Int, a: Double, vararg points: Double)
    /** Yukarıdan aşağıya renk geçişi. */
    abstract fun fade(x: Double, y: Double, width: Double, height: Double, top: Double, bottom: Double, colors: IntArray, alphas: DoubleArray)
    abstract fun glow(x: Double, y: Double, radius: Double, color: Int, a: Double)
    /** `picture`: -1 simge, 0 afiş, sonrakiler filmin sahneleri. */
    abstract fun image(picture: Int, x: Double, y: Double, width: Double, height: Double)
    /** Dikeyde ortası `y`. */
    abstract fun text(text: String, size: Double, color: Int, x: Double, y: Double, isCentered: Boolean)
    abstract fun width(text: String, size: Double): Double
    /** Sığmayan sözcük alt satıra geçer. */
    abstract fun paragraph(text: String, size: Double, x: Double, y: Double, width: Double, lines: Int)
    /** Çizilen her şey en sonda geri alınır. */
    inline fun layer(draw: Pen.() -> Unit) { val old = alpha; save(); draw(); restore(); alpha = old }
}

internal enum class Sky {
    Clear, Cloudy, Rain, Snow, Leaves;

    companion object {
        /** Dünya Meteoroloji Örgütü'nün hava kodundan. */
        fun of(code: Int) = when (code) { in 0..2 -> Clear; in 51..67, in 80..82, 18, 19, in 95..99 -> Rain; 68, 69, in 71..77, in 83..86 -> Snow; else -> Cloudy }
        /** `code` `age` milisaniye önce öğrenildi. Üç saatten eski yağışın sürdüğü bilinmez, hiç bilinmeyen hava yağışsız çizilir. */
        fun recent(code: Int?, age: Long, month: Int): Sky {
            if (code == null) return when (month) { 12, 1, 2 -> Cloudy; in 3..8 -> Clear; else -> Leaves }
            val sky = of(code)
            return if (age > 3 * 3_600_000L && (sky == Rain || sky == Snow)) Cloudy else sky
        }
    }
}

/** Televizyonda hazır yeni film varsa o, yoksa her açılışta sıradaki çizim oynar. */
internal enum class Show { NewFilm, Match, Film, Dolphin, Space, Cartoon, Concert }

internal class OpeningPictures(val name: String, /** Afişin genişliğinin yüksekliğine oranı. */ val ratio: Double, /** Sahnelerin oranları. */ val scenes: List<Double>)

/**
 * Açılış sahnesi: televizyondaki simgeden geriye çekilince başındaki aile görünür, pencerelerde o anki hava vardır. iPhone'dakinin aynısıdır.
 * Çizim 400 birim genişliğe göre yapılır. Zayıf cihazda (`isLight`) küçük parçalar seyrekleşir.
 */
internal class FamilyScene(
    private val sky: Sky, private val isDay: Boolean, private val isStormy: Boolean, private val show: Show, private val film: OpeningPictures?, /** Seçili simgenin rengi. */ private val tint: Int, private val isLight: Boolean = false,
) {
    companion object {
        const val SECONDS = 3.4
        private const val SKIN = 0xE8B58F
        private const val WHITE = 0xFFFFFF
        /** Topun ağlara gittiği, öteki yayınlarda en heyecanlı an. Çocuklar da o an kollarını kaldırır. */
        private const val GOAL = 1.95
        private val SHIRTS = intArrayOf(0xE25B5B, 0xF2C14E, 0xE9EDF5, 0x5BA4E2)
        private val LIGHTS = intArrayOf(0xFF5CA8, 0x5BD0FF, 0xFFE15A, 0x9C7BFF)
        private val LEAVES = intArrayOf(0xE08A2E, 0xC9552B, 0xE6B13C)
    }

    private var time = 0.0
    private val step = if (isLight) 2 else 1
    private fun ease(progress: Double) = 1 - (1 - progress.coerceIn(0.0, 1.0)).pow(3)
    /** 0 iken yalnızca televizyonun ekranı, 1 iken bütün oda görünür. */
    private val back get() = ((time - 0.5) / 1.4).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    private val zoom get() = 9.0.pow(1 - back)
    /** Şimşeğin parlaklığı. Göz yormasın diye tek sefer çakar. */
    private val lightning get() = if (!isStormy || time <= 1.6) 0.0 else max(0.0, 1 - (time - 1.6) / 0.6)
    /** Pencereden giren ışık. Hava açıkken gündüz güneş, gece daha hafif ay ışığı girer. */
    private val sunlight get() = if (sky == Sky.Clear) ease((time - 0.9) / 1.3) * (if (isDay) 1.0 else 0.5) else 0.0

    fun draw(pen: Pen, width: Double, height: Double, at: Double) = pen.layer {
        time = at
        // Yazı dahil sahnenin yüksekliği 600 birim.
        val scale = min(width / 400, height / 600)
        // Televizyonun ortası (200, 154) ekranın ortasından sahnedeki yerine kayar.
        move(width / 2, height / 2 - 146 * scale * back); scale(scale * zoom); move(-200.0, -154.0)
        // Geniş ekranda oda yanlara doğru büyür, pencereler de çoğalır.
        val side = width / scale / 2
        val windows = if (side > 330) listOf(-132.0, 18.0, 318.0, 468.0) else listOf(18.0, 318.0)
        room(windows)
    }

    private fun Pen.room(windows: List<Double>) {
        val light = 0.88 + 0.12 * sin(time * 9)
        for (x in windows) window(x, hasSun = x > 200)
        glow(200.0, 170.0, 230.0, 0x8A6AFF, 0.42 * light)
        television()
        box(-1000.0, 262.0, 2400.0, 1400.0, 0.0, 0x232733)
        oval(200.0, 330.0, 190.0, 34.0, ((70 + 30 * light).toInt() shl 16) or ((60 + 30 * light).toInt() shl 8) or (84 + 40 * light).toInt())
        if (sunlight > 0) for (x in windows) sunOnFloor(x)
        plant()
        details()
        cat()
        val cheer = ease((time - GOAL) / 0.35)
        person(92.0, 352.0, 1.12, 0x2B211D, 0x3F7D6B, 0.0)
        person(308.0, 354.0, 1.05, 0x6B3F26, 0xB5475F, 1.6, hairIsLong = true)
        person(166.0, 380.0, 0.8, 0x3A2A20, 0xE0A13A, 3.0, cheer)
        person(236.0, 380.0, 0.8, 0x5A3521, 0x7B62C9, 4.4, cheer, hasTails = true)
        if (sunlight > 0) for (x in windows) sunbeam(x)
        box(24.0, 404.0, 352.0, 110.0, 26.0, 0x8A4B3C)
        box(34.0, 414.0, 163.0, 70.0, 16.0, 0x9D5848)
        box(203.0, 414.0, 163.0, 70.0, 16.0, 0x9D5848)
        box(4.0, 424.0, 46.0, 96.0, 20.0, 0x7A4134)
        box(350.0, 424.0, 46.0, 96.0, 20.0, 0x7A4134)
        if (lightning > 0) box(-1000.0, -1000.0, 2400.0, 3000.0, 0.0, 0xBFD0FF, 0.14 * lightning)
        val shown = ((time - 1.8) / 0.4).coerceIn(0.0, 1.0)
        if (shown > 0) layer { alpha *= shown; name() }
    }

    /** "Olc" sözcüğünün c harfi mor kutu içinde beyaz ay yıldızdır. */
    private fun Pen.name() {
        val before = width("Ol", 38.0)
        var x = 200 - (before + 33 + width(" Stream", 38.0)) / 2
        text("Ol", 38.0, WHITE, x, 565.0, false)
        x += before + 2.5
        // Kutunun üstü ve altı S harfininkiyle aynı hizadadır.
        box(x, 551.0, 28.0, 28.0, 6.7, 0x9744F0)
        val (middleX, middleY) = x + 14.0 to 565.0
        oval(middleX, middleY, 10.4, 10.4, WHITE)
        oval(middleX + 3.5, middleY, 8.4, 8.4, 0x9744F0)
        shape(WHITE, 1.0, *DoubleArray(20) { index ->
            val corner = index / 2
            val angle = -PI / 2 + corner * PI / 5
            val distance = if (corner % 2 == 0) 5.2 else 1.99
            if (index % 2 == 0) middleX + 4.6 + distance * cos(angle) else middleY + distance * sin(angle)
        })
        text(" Stream", 38.0, WHITE, x + 30.5, 565.0, false)
    }

    private fun Pen.window(x: Double, hasSun: Boolean) {
        val isGrey = sky == Sky.Rain || sky == Sky.Cloudy
        box(x - 4, 56.0, 72.0, 124.0, 8.0, 0x3B3F4C)
        layer {
            clip(x, 60.0, 64.0, 116.0, 5.0)
            box(x, 60.0, 64.0, 116.0, 0.0, if (isDay) (if (isGrey) 0x7F90A8 else 0x8CC8F2) else 0x1B2A4A)
            if (!isDay && !isGrey) stars(x)
            if (isGrey) {
                // Bulutlar yavaşça kayar.
                val left = x + 5 * sin(time * 0.5 + x)
                val cloud = if (isDay) 0xC3CCD9 else 0x5B6680
                oval(left + 8, 70.0, 16.0, 11.0, cloud); oval(left + 28, 66.0, 20.0, 14.0, cloud); oval(left + 52, 71.0, 17.0, 12.0, cloud)
            } else if (hasSun) oval(x + 44, 82.0, if (isDay) 13.0 else 10.0, if (isDay) 13.0 else 10.0, if (isDay) 0xFFD75E else 0xF3ECD0)
            val (near, far) = when { sky == Sky.Snow -> 0xDFE8F5 to 0xCFDCEE; sky == Sky.Leaves -> 0x8A6A3A to 0xA5793C; isDay -> 0x5F9B57 to 0x4F8A4B; else -> 0x24473F to 0x1D3B36 }
            oval(x + 20, 184.0, 46.0, 20.0, near)
            oval(x + 58, 186.0, 40.0, 16.0, far)
            // Gece tepelerin üstünde ev ışıkları yanar.
            if (!isDay) for (index in 0 until 6) box(x + 5 + index * 10, 168.0 + index * 5 % 7, 1.8, 1.8, 0.4, 0xFFD27A, 0.7 + 0.3 * sin(time * 2 + index))
            if (sky == Sky.Cloudy && isDay) bird(x)
            if (sky == Sky.Snow && !hasSun) snowman(x + 46)
            falling(x)
            if (sky == Sky.Rain) for (index in 0 until 8 step step) {
                // Camdan aşağı süzülen damlalar.
                val y = 60 + (index * 53 % 116 + time * (9 + index % 4 * 6)) % 116
                val left = x + 4 + index * 19 % 57
                box(left - 0.5, y - 11, 1.0, 11.0, 0.5, WHITE, 0.22)
                oval(left, y, 1.7, 2.3, 0xDDEEFF, 0.85)
            }
            // Camın köşelerindeki buz.
            if (sky == Sky.Snow) for (left in listOf(x, x + 64)) for (top in listOf(60.0, 176.0)) { oval(left, top, 17.0, 13.0, WHITE, 0.25); oval(left, top, 12.0, 9.0, WHITE, 0.3) }
            if (lightning > 0) box(x, 60.0, 64.0, 116.0, 0.0, 0xE6EEFF, 0.75 * lightning)
        }
        box(x + 30.5, 60.0, 3.0, 116.0, 0.0, 0x3B3F4C)
        box(x, 116.0, 64.0, 3.0, 0.0, 0x3B3F4C)
        box(x - 7, 178.0, 78.0, 7.0, 3.0, 0x4A4F5E)
        if (sky == Sky.Snow) {
            // Pervazda biriken kar.
            val snow = if (isDay) 0xF4F8FF else 0xC9D6EC
            box(x - 5, 174.5, 74.0, 5.0, 2.5, snow); oval(x + 14, 175.5, 13.0, 4.0, snow); oval(x + 48, 175.5, 16.0, 5.0, snow)
        }
    }

    private fun Pen.stars(x: Double) {
        for (index in 0 until 11) {
            val size = 0.6 + 0.35 * (index % 3)
            oval(x + 4 + index * 23 % 58, 65.0 + index * 31 % 80, size, size, WHITE, 0.45 + 0.55 * abs(sin(time * 1.8 + index * 1.3)))
        }
        // Soldaki pencereden bir yıldız kayar.
        val fall = (time - 2) / 0.5
        if (x == 18.0 && fall > 0 && fall < 1) line(1.4, WHITE, 0.9 * (1 - fall), x + 56 - 44 * fall, 68 + 30 * fall, x + 70 - 44 * fall, 58.5 + 30 * fall)
    }

    private fun Pen.bird(x: Double) {
        val left = x - 8 + time * 26 % 84
        val flap = 3 * sin(time * 12)
        curve(1.3, 0x3A4356, left - 5, 102 - flap, left - 2, 99 - flap, left, 103.0)
        curve(1.3, 0x3A4356, left, 103.0, left + 2, 99 - flap, left + 5, 102 - flap)
    }

    private fun Pen.snowman(x: Double) {
        val body = if (isDay) WHITE else 0xD6E0F2
        val coal = 0x20242E
        oval(x, 163.0, 9.5, 9.0, body); oval(x, 149.0, 6.5, 6.5, body)
        box(x - 6, 154.0, 12.0, 2.6, 1.2, 0xE23B3B)
        oval(x - 2.2, 148.0, 0.8, 0.8, coal); oval(x + 2.2, 148.0, 0.8, 0.8, coal)
        box(x, 149.6, 5.0, 1.4, 0.7, 0xFF9A3C)
        box(x - 6, 142.0, 12.0, 1.6, 0.6, coal); box(x - 4, 136.0, 8.0, 6.5, 1.0, coal)
    }

    private fun Pen.falling(x: Double) {
        val count = when (sky) { Sky.Snow -> 22; Sky.Rain -> 26; Sky.Leaves -> 9; else -> 0 }
        for (index in 0 until count step step) {
            val speed = when (sky) { Sky.Rain -> 170 + index % 5 * 20; Sky.Snow -> 26 + index % 5 * 7; else -> 22 + index % 4 * 6 }
            val y = 57 + ((index * 73 % 97) / 97.0 * 122 + time * speed) % 122
            val left = x + index * 37 % 64
            when (sky) {
                Sky.Rain -> box(left, y, 1.3, 9.0, 0.6, 0xBEDCFF, 0.75)
                Sky.Snow -> (1.2 + index % 3 * 0.5).let { oval(left + 4 * sin(time * 1.6 + index), y, it, it, WHITE, 0.9) }
                else -> oval(left + 7 * sin(time * 1.3 + index), y, 3.4, 2 * abs(cos(time * 2 + index)) + 0.6, LEAVES[index % 3])
            }
        }
    }

    /** Havaya göre odadaki küçük ayrıntılar: yağmurda şemsiye ve çizme, karda sıcak içecek, sonbaharda içeri giren yaprak. */
    private fun Pen.details() {
        when (sky) {
            Sky.Rain -> {
                box(59.0, 254.0, 2.0, 13.0, 1.0, 0x2B2E38)
                shape(0xE2574C, 1.0, 60.0, 206.0, 51.0, 254.0, 69.0, 254.0)
                box(59.0, 200.0, 2.0, 10.0, 1.0, 0xC98A5A)
                oval(60.0, 268.0, 15.0, 3.0, 0x9CC7F0, 0.35)
                for (left in listOf(22.0, 36.0)) { box(left, 248.0, 9.0, 18.0, 2.5, 0xF2C14E); box(left, 260.0, 14.0, 7.0, 3.0, 0xF2C14E) }
            }
            Sky.Snow -> for ((index, left) in listOf(112.0, 278.0).withIndex()) {
                box(left, 221.0, 11.0, 11.0, 2.5, if (index == 0) 0xE2574C else 0x5BA4E2)
                for (puff in 0 until 3) {
                    val rise = (time * 0.7 + puff / 3.0) % 1
                    oval(left + 5.5 + 2.5 * sin(time * 3 + puff * 2), 218 - 16 * rise, 2 + 2 * rise, 2 + 2 * rise, WHITE, 0.32 * (1 - rise))
                }
            }
            Sky.Leaves -> {
                val fall = ((time - 1) / 1.6).coerceIn(0.0, 1.0)
                layer { move(330 - 66 * fall + 12 * sin(fall * 9), 150 + 178 * fall); turn(5 * fall); oval(0.0, 0.0, 6.0, 3.2, 0xE08A2E) }
            }
            else -> {}
        }
    }

    /** Pencerenin dört camından yere eğik düşen ışık. */
    private fun Pen.sunOnFloor(x: Double) {
        fun across(part: Double, down: Double) = x - 14 - 38 * down + (64 + 8 * down) * part
        val parts = listOf(0.0 to 0.46, 0.54 to 1.0)
        for ((left, right) in parts) for ((top, bottom) in parts)
            shape(if (isDay) 0xFFC766 else 0x9DB8FF, 0.36 * sunlight, across(left, top), 272 + 64 * top, across(right, top), 272 + 64 * top, across(right, bottom), 272 + 64 * bottom, across(left, bottom), 272 + 64 * bottom)
    }

    /** Pencereden inen ışık huzmesi ve içinde uçuşan tozlar. */
    private fun Pen.sunbeam(x: Double) {
        val warm = if (isDay) 0xFFD98A else 0xAFC6FF
        // Kenarı yumuşasın diye iç içe iki kat.
        for (inset in listOf(0.0, 5.0)) shape(warm, 0.07 * sunlight, x + inset, 60.0, x + 64 - inset, 60.0, x + 64 - inset, 176.0, x + 20 - inset, 336.0, x - 52 + inset, 336.0)
        for (index in 0 until 9 step step) {
            val down = ((index * 41 % 97) / 97.0 + time * 0.03) % 1
            oval(x - 52 * down + 64 * (0.15 + 0.7 * (index * 29 % 31) / 31) + 3 * sin(time * 1.1 + index), 70 + 250 * down, 1.1, 1.1, warm, (0.5 + 0.5 * sin(time * 2 + index * 1.7)) * 0.75 * sunlight)
        }
    }

    private fun Pen.television() {
        box(96.0, 90.0, 208.0, 128.0, 10.0, 0x050608)
        layer {
            clip(103.0, 97.0, 194.0, 114.0, 6.0)
            val on = ease((time - 1.05) / 0.35)
            if (on < 1) {
                box(103.0, 97.0, 194.0, 114.0, 0.0, tint)
                fade(103.0, 97.0, 194.0, 114.0, 97.0, 211.0, intArrayOf(0, 0), doubleArrayOf(0.35, 0.8))
            }
            if (on > 0) layer {
                alpha *= on
                when (show) { Show.NewFilm -> film?.let { newFilm(it) }; Show.Match -> match(); Show.Film -> road(); Show.Dolphin -> dolphin(); Show.Space -> space(); Show.Cartoon -> cartoon(); Show.Concert -> concert() }
            }
            // Yakındayken simge ekranı kaplamasın diye odadan daha yavaş küçülür.
            if (on < 1) layer {
                alpha *= 1 - on
                val side = 96 * zoom.pow(-0.66)
                image(-1, 200 - side / 2, 154 - side / 2, side, side)
            }
        }
        box(80.0, 232.0, 240.0, 16.0, 5.0, 0x4B3A30)
        box(100.0, 248.0, 10.0, 14.0, 2.0, 0x3A2D25); box(290.0, 248.0, 10.0, 14.0, 2.0, 0x3A2D25)
        box(170.0, 218.0, 60.0, 14.0, 3.0, 0x0B0C10)
    }

    private fun Pen.ground(vararg colors: Int, bottom: Double = 211.0) = fade(103.0, 97.0, 194.0, 114.0, 97.0, bottom, colors, DoubleArray(colors.size) { 1.0 })

    /** Yeni eklenen film: arkada sahneleri akar, yoksa afişin karartılmış hâli büyür. Önde afişi ve adı. */
    private fun Pen.newFilm(film: OpeningPictures) {
        ground(0x14121A, 0x0A0910)
        if (film.scenes.isEmpty()) layer {
            alpha *= 0.4
            val width = 206 + 14 * max(0.0, time - 1)
            image(0, 200 - width / 2, 154 - width / film.ratio * 0.4, width, width / film.ratio)
        } else {
            val length = 2.4 / film.scenes.size
            for ((index, ratio) in film.scenes.withIndex()) {
                val age = time - 1 - index * length
                if (age <= 0 && index > 0 || age >= length + 0.3) continue
                layer {
                    if (index > 0) alpha *= min(1.0, age / 0.25)
                    // Resim ekranı doldurur, taşan yanları kesilir.
                    val height = max(114.0, 194 / ratio) * (1.02 + 0.05 * max(0.0, age))
                    image(index + 1, 200 - height * ratio / 2 + (if (index % 2 == 0) 3 else -3) * max(0.0, age), 154 - height / 2, height * ratio, height)
                }
            }
            fade(103.0, 97.0, 194.0, 114.0, 130.0, 211.0, intArrayOf(0, 0), doubleArrayOf(0.0, 0.8))
        }
        val slide = ease((time - 1.3) / 0.5)
        layer {
            alpha *= slide
            val height = if (film.scenes.isEmpty()) 98.0 else 64.0
            val width = min(82.0, height * film.ratio)
            layer { clip(111 - 24 * (1 - slide), 204 - height, width, height, 4.0); image(0, 111 - 24 * (1 - slide), 204 - height, width, height) }
            val left = 120 + width
            val label = if (film.scenes.isEmpty()) 118.0 else 158.0
            box(left, label, 52.0, 13.0, 6.5, 0xE23B3B)
            text(tr("YENİ FİLM"), 8.0, WHITE, left + 26, label + 6.5, true)
            paragraph(film.name, 12.0, left, label + 17, 291 - left, if (film.scenes.isEmpty()) 4 else 2)
        }
    }

    /** Oyuncu vurur, kaleci yetişemez, gol olur. */
    private fun Pen.match() {
        val kick = GOAL - 0.45
        val isGoal = time >= GOAL
        box(103.0, 97.0, 194.0, 36.0, 0.0, 0x26304D)
        for (index in 0 until 60) {
            val row = index / 20
            oval(108 + index % 20 * 9.7 + row * 3, 108 + row * 9 - (if (isGoal) 2.4 * abs(sin(time * 11 + index)) else 0.5 * sin(time * 3 + index)), 3.0, 3.4, SHIRTS[index * 7 % 4], 0.85)
        }
        box(103.0, 131.0, 194.0, 7.0, 0.0, 0xF0F2F7)
        for (index in 0 until 7) box(103.0 + index * 28, 138.0, 28.0, 74.0, 0.0, if (index % 2 == 0) 0x3E9B4F else 0x48AA5A)
        for (index in 0..6) {
            line(0.6, WHITE, 0.45, 250.0 + index * 6, 122.0, 250.0 + index * 6, 170.0)
            line(0.6, WHITE, 0.45, 250.0, 122.0 + index * 8, 286.0, 122.0 + index * 8)
        }
        line(2.2, WHITE, 1.0, 250.0, 170.0, 250.0, 122.0, 286.0, 122.0, 286.0, 170.0)
        player(122 + 24 * ((time - 1.05) / (kick - 1.05)).coerceIn(0.0, 1.0), 190.0, 0xE23B3B, 0.0, if (time < kick) sin(time * 22) else 0.9)
        val dive = ease((time - kick - 0.12) / 0.4)
        player(262 - 8 * dive, 170 - 4 * dive, 0xF2C14E, -1.1 * dive, 0.3)
        val flight = ((time - kick) / 0.45).coerceIn(0.0, 1.0)
        val (ballX, ballY) = 158 + 120 * flight to 189 - 56 * flight - 14 * sin(flight * PI) + 32 * ease((time - GOAL) / 0.4)
        oval(ballX, ballY, 4.0, 4.0, WHITE); oval(ballX, ballY, 1.5, 1.5, 0x20242E)
        if (isGoal) layer {
            move(186.0, 158.0); turn(-5 * PI / 180); scale(0.5 + 0.5 * ease((time - GOAL) / 0.25) + 0.05 * sin(time * 9))
            layer { alpha *= 0.55; text("GOL!", 40.0, 0, 1.5, 2.5, true) }
            text("GOL!", 40.0, 0xFFE15A, 0.0, 0.0, true)
        }
    }

    /** Gün batımında giden araba yıkık köprünün üstünden atlar. */
    private fun Pen.road() {
        ground(0x3B2C6E, 0xE0607A, 0xFFB45E, bottom = 180.0)
        oval(232.0, 160.0, 21.0, 21.0, 0xFFE3A0)
        // Uzaktaki binalar yavaş, yakındaki yol hızlı kayar.
        for (index in 0 until 14) {
            val height = 18.0 + index * 37 % 30
            val x = 60 + (index * 20 - time * 14 + 280) % 280
            box(x, 180 - height, 16.0, height, 0.0, 0x4A2F63); box(x + 4, 186 - height, 3.0, 3.0, 0.0, 0xFFD98A, 0.8)
        }
        val gap = 200 - (time - GOAL) * 150
        box(-200.0, 180.0, gap + 200, 40.0, 0.0, 0x241A33); box(gap + 62, 180.0, 500.0, 40.0, 0.0, 0x241A33)
        for (index in 0 until 16) { box(gap - 24 - index * 24, 187.0, 10.0, 1.8, 0.0, 0xFFD98A, 0.8); box(gap + 72 + index * 24, 187.0, 10.0, 1.8, 0.0, 0xFFD98A, 0.8) }
        val jump = ((time - GOAL + 0.2) / 0.85).coerceIn(0.0, 1.0)
        layer {
            move(180.0, 180 - 26 * sin(jump * PI) + if (jump == 0.0) 0.5 * sin(time * 40) else 0.0); turn(-0.24 * sin(jump * 2 * PI))
            box(-24.0, -14.0, 48.0, 10.0, 4.0, 0xE23B3B); box(-13.0, -22.0, 26.0, 11.0, 5.0, 0xC92F2F)
            box(-10.0, -20.0, 9.0, 7.0, 2.0, 0xBFE3FF); box(1.0, -20.0, 9.0, 7.0, 2.0, 0xBFE3FF); box(21.0, -12.0, 4.0, 3.0, 1.0, 0xFFF1B8)
            for (x in listOf(-14.0, 14.0)) { oval(x, -4.0, 5.0, 5.0, 0x14121A); oval(x, -4.0, 2.0, 2.0, 0xC9CDD6) }
        }
        box(103.0, 97.0, 194.0, 12.0, 0.0, 0); box(103.0, 199.0, 194.0, 12.0, 0.0, 0)
    }

    /** Denizden bir yunus sıçrar. */
    private fun Pen.dolphin() {
        ground(0x6CC3F2, 0xCDEFFC)
        oval(262.0, 118.0, 10.0, 10.0, 0xFFE27A)
        wave(172.0, 3.0, 2.0, 0x3E9FCF)
        val leap = ((time - GOAL + 0.4) / 1.1).coerceIn(0.0, 1.0)
        if (leap > 0 && leap < 1) layer {
            val skin = 0x4C6A8C
            move(145 + 110 * leap, 192 - 66 * sin(leap * PI)); turn(-0.95 * cos(leap * PI))
            oval(0.0, 0.0, 21.0, 7.5, skin); oval(2.0, 3.0, 14.0, 4.0, 0xD5E3EF); oval(22.0, 1.5, 7.0, 2.4, skin)
            shape(skin, 1.0, -3.0, -6.0, -9.0, -15.0, 6.0, -6.0); shape(skin, 1.0, -17.0, 0.0, -31.0, -8.0, -26.0, 0.0, -31.0, 8.0)
            oval(14.0, -2.0, 1.1, 1.1, 0x14121A)
        }
        wave(184.0, 4.0, 3.0, 0x2A83B8); wave(197.0, 3.0, 4.0, 0x1C6A9C)
    }

    private fun Pen.wave(y: Double, height: Double, speed: Double, color: Int) = shape(color, 1.0, 100.0, 214.0, *DoubleArray(82) { index -> val x = 100.0 + index / 2 * 5; if (index % 2 == 0) x else y + height * sin(x * 0.09 + time * speed) }, 300.0, 214.0)

    /** Roket halkalı gezegenin önünden geçer. */
    private fun Pen.space() {
        ground(0x0B0D26, 0x2A1B55)
        for (index in 0 until 34) { val size = 0.6 + 0.4 * (index % 3); oval(100 + (index * 67 % 200 - time * (6 + index % 3 * 6) + 400) % 200, 100.0 + index * 43 % 108, size, size, WHITE, 0.85) }
        oval(248.0, 134.0, 22.0, 22.0, 0xE58A5A); oval(242.0, 128.0, 13.0, 10.0, 0xF3AE7C)
        layer { move(248.0, 134.0); turn(-0.35); ring(0.0, 0.0, 36.0, 7.0, 2.4, 0xFFE1B0) }
        val boost = max(0.0, time - GOAL)
        layer {
            move(140 + 22 * (time - 1) + 150 * boost * boost, 178 - 9 * (time - 1) - 60 * boost * boost); turn(-0.38)
            val flame = (if (boost > 0) 26 else 13) + 4 * sin(time * 45)
            oval(-20 - flame / 2, 0.0, flame / 2 + 3, 5.0, 0xFF8A3C); oval(-19 - flame / 4, 0.0, flame / 4 + 2, 3.0, 0xFFE27A)
            for (side in listOf(-1.0, 1.0)) shape(0xE23B3B, 1.0, -8.0, 6 * side, -22.0, 14 * side, -18.0, 4 * side)
            oval(0.0, 0.0, 22.0, 8.0, 0xF0F2F7); oval(17.0, 0.0, 6.0, 4.4, 0xE23B3B); oval(5.0, 0.0, 3.6, 3.6, 0x5BA4E2)
        }
    }

    /** Fareyi kovalayan kedi muz kabuğuna basıp takla atar. */
    private fun Pen.cartoon() {
        ground(0xFFE9A8, 0xFFD27A)
        for (index in 0 until 5) {
            val x = 60 + (index * 56 - time * 60 + 560) % 280
            box(x, 116.0, 26.0, 30.0, 3.0, 0xE59A6B); box(x + 3, 119.0, 20.0, 24.0, 2.0, if (index % 2 == 0) 0x8CC8F2 else 0x9ED39A)
        }
        box(100.0, 188.0, 200.0, 26.0, 0.0, 0xA8653F)
        val hop = 3 * abs(sin(time * 14))
        val mouse = 234 + 60 * max(0.0, time - GOAL)
        oval(mouse, 181 - hop, 9.0, 6.5, 0x8D93A6); oval(mouse + 9, 177 - hop, 5.0, 4.6, 0x8D93A6); oval(mouse + 6, 171 - hop, 3.6, 3.6, 0xF2B6C0)
        oval(mouse + 11, 176 - hop, 0.9, 0.9, 0x14121A); box(mouse + 14, 175 - hop, 8.0, 6.0, 1.0, 0xFFC93C)
        val tumble = ((time - GOAL) / 0.6).coerceIn(0.0, 1.0)
        oval(182 - 60 * max(0.0, time - 1.7), 187.0, 7.0, 2.0, 0xFFE04A)
        layer {
            val fur = 0x4E566E
            move(160 + 22 * tumble, 172 - if (tumble > 0) 34 * sin(tumble * PI) else 1.4 * hop); turn(-2 * PI * tumble)
            for ((index, x) in listOf(-13.0, -6.0, 6.0, 13.0).withIndex()) oval(x + 5 * sin(time * 20 + index * 1.6), 13.0, 3.0, 5.0, fur)
            oval(0.0, 4.0, 20.0, 10.0, fur); oval(20.0, -7.0, 10.0, 9.0, fur)
            for (x in listOf(14.0, 24.0)) shape(fur, 1.0, x - 3.5, -12.0, x, -23.0, x + 4.5, -12.0)
            for (x in listOf(18.0, 25.0)) { oval(x, -9.0, 3.0, 3.6, WHITE); oval(x + 1, -9.0, 1.3, 1.8, 0x14121A) }
        }
    }

    /** Sahne ışıkları gezinir, nakaratta konfeti yağar. */
    private fun Pen.concert() {
        ground(0x1A0F33, 0x4A1F6B)
        for ((index, light) in LIGHTS.withIndex()) { val x = 124.0 + index * 50; val sway = 34 * sin(time * 2.2 + index * 1.5); shape(light, 0.3, x, 97.0, x + sway + 18, 190.0, x + sway - 18, 190.0) }
        box(130.0, 178.0, 140.0, 10.0, 2.0, 0x0E0A1C)
        player(200.0, 178.0, 0xFFE15A, 0.12 * sin(time * 8), 0.7); player(158.0, 178.0, 0x5BD0FF, 0.08 * sin(time * 8 + 1), 0.6); player(242.0, 178.0, 0xFF5CA8, 0.08 * sin(time * 8 + 2), 0.6)
        if (time > GOAL) for (index in 0 until 36) box(106 + index * 47 % 188 + 4 * sin(time * 5 + index), 92 + (time - GOAL) * (60 + index % 4 * 18) - index % 5 * 7, 3.0, 4.0, 0.6, LIGHTS[index % 4])
        for (index in 0 until 17) { val x = 106 + index * 11.8; val bounce = 3 * abs(sin(time * 8 + index * 0.7)); oval(x, 206 - bounce, 6.0, 7.0, 0x0A0714); box(x + 4, 190 - bounce, 2.6, 16.0, 1.3, 0x0A0714) }
    }

    /** Televizyondaki küçük oyuncu. `y` ayağının yeridir. */
    private fun Pen.player(x: Double, y: Double, shirt: Int, lean: Double, stride: Double) = layer {
        move(x, y); turn(lean)
        for (side in listOf(-1.0, 1.0)) { line(3.0, SKIN, 1.0, 0.0, -13.0, 6 * stride * side, 0.0); line(2.6, shirt, 1.0, 0.0, -24.0, 7 * side, if (lean == 0.0) -18.0 else -32.0) }
        box(-4.5, -27.0, 9.0, 13.0, 3.0, shirt); box(-4.5, -16.0, 9.0, 5.0, 1.5, WHITE)
        oval(0.0, -31.0, 4.0, 4.4, SKIN); oval(0.0, -33.0, 4.0, 2.6, 0x2B211D)
    }

    private fun Pen.plant() {
        for ((angle, length) in listOf(-0.7 to 34.0, -0.35 to 46.0, 0.0 to 52.0, 0.35 to 46.0, 0.7 to 34.0)) layer { move(352.0, 250.0); turn(angle); oval(0.0, -length / 2, 5.5, length / 2, if (angle == 0.0) 0x4FA06C else 0x3C8459) }
        box(338.0, 246.0, 28.0, 30.0, 6.0, 0xC98A5A)
    }

    private fun Pen.cat() = layer {
        move(200.0, 312.0)
        curve(6.0, 0xE9964A, 12.0, 14.0, 34.0, 16.0, 32 + 5 * sin(time * 4), -6.0)
        oval(0.0, 4.0, 16.0, 18.0, 0xF0A45C); oval(0.0, -17.0, 11.5, 10.5, 0xF0A45C)
        if (sky == Sky.Snow) box(-9.0, -9.0, 18.0, 5.0, 2.5, 0xE2574C)
        for (side in listOf(-1.0, 1.0)) shape(0xE08A3C, 1.0, 3 * side, -25.0, 10 * side, -34.0, 11.5 * side, -19.0)
        for (y in listOf(-6.0, 1.0, 8.0)) box(-7.0, y, 14.0, 2.6, 1.3, 0xD47C30)
    }

    /** Arkadan görünen kişi. `arms` 0 iken kollar inik, 1 iken havadadır. */
    private fun Pen.person(x: Double, y: Double, scale: Double, hair: Int, shirt: Int, phase: Double, arms: Double = 0.0, hairIsLong: Boolean = false, hasTails: Boolean = false) = layer {
        move(x, y + sin(time * 3 + phase) * 1.6); scale(scale)
        if (arms > 0) for (side in listOf(-1.0, 1.0)) { line(13.0, shirt, 1.0, 24 * side, 34.0, 36 * side, 34 - 48 * arms); oval(37 * side, 30 - 52 * arms, 7.0, 7.0, SKIN) }
        box(-34.0, 24.0, 68.0, 90.0, 26.0, shirt); box(-8.0, 12.0, 16.0, 20.0, 6.0, 0xD9A27C)
        oval(-22.0, 0.0, 5.0, 7.0, SKIN); oval(22.0, 0.0, 5.0, 7.0, SKIN); oval(0.0, -2.0, 22.0, 25.0, hair)
        if (hairIsLong) box(-23.0, -6.0, 46.0, 46.0, 18.0, hair)
        if (hasTails) for (side in listOf(-1.0, 1.0)) { oval(24 * side, 8.0, 8.0, 13.0, hair); oval(20 * side, -2.0, 4.0, 4.0, 0xFF6B8A) }
    }
}
