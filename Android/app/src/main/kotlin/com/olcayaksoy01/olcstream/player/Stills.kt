package com.olcayaksoy01.olcstream.player

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import com.olcayaksoy01.olcstream.core.OffAir
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Az önce "yayın kapalı" duyurusu gösteren hesaplar, on dakika en sona kalır. */
object OffAirSources {
    private val seen = HashMap<String, Long>()
    private fun now() = android.os.SystemClock.elapsedRealtime()
    fun isKnown(id: String) = seen[id]?.let { now() - it < 10 * 60_000 } == true
    fun mark(id: String) { seen[id] = now() }
    fun forget(ids: Collection<String>) { seen -= ids.toSet() }
}

/** Duran duyuru gösteren kanalları görüntüden tanır ve bir süre aklında tutar. */
class Stills(context: Context) {
    private val seen = HashMap<String, Long>()
    private var inARow = 0

    private fun now() = android.os.SystemClock.elapsedRealtime()

    /** Son on dakikada duran görüntü verdi. Kullanıcı ona yeniden girerse orada kalınır. */
    fun isKnown(id: String) = seen[id]?.let { now() - it < 10 * 60_000 } == true

    /** Geçilmeli mi. Bütün liste duruyorsa kanal kanal dolaşılmaz. */
    fun found(id: String): Boolean {
        seen[id] = now()
        return ++inARow <= 5
    }

    /**
     * Görüntü duruyorsa doğru. Gidilecek başka kanalsa beş saniye beklenir. Aynı kanal başka hesapta da varsa (`hasOther`) iki saniye yeter,
     * aynı duyuru daha önce görüldüyse hiç beklenmez. Takılan yayın duyuru sanılmasın diye iki saniye yalnızca yeni kareler çizilirken yeter.
     */
    suspend fun watch(playback: Playback, hasOther: Boolean) = watch(hasOther, playback::picture) { playback.frames }

    suspend fun watch(hasOther: Boolean, picture: () -> View?, frames: () -> Int?): Boolean {
        repeat(2) {
            delay(400)
            val first = look(picture()) ?: return@repeat
            if (hasOther && isNotice(first)) return true
            val start = frames()
            val isQuick = hasOther && start != null && !OffAir.isFlat(first)
            var looks = 0
            var isStill = true
            while (looks < 5 && !(isQuick && looks >= 2 && (frames() ?: 0) - start!! >= 10)) {
                delay(900)
                val next = look(picture())
                if (next == null) { isStill = false; break }
                if (hasOther && isNotice(next)) return true
                if (!OffAir.isSame(first, next)) { isStill = false; break }
                looks++
            }
            if (isStill) { remember(first); return true }
        }
        inARow = 0
        return false
    }

    /** Görülen duyurular. Bir satıcı bütün kapalı kanallarında aynı resmi gösterir. */
    private val preferences = context.getSharedPreferences("duyurular", Context.MODE_PRIVATE)
    private val notices = preferences.getString("resimler", null).orEmpty().split('\n').filter { it.isNotEmpty() }
        .mapTo(ArrayList()) { text -> Base64.decode(text, Base64.NO_WRAP).let { bytes -> IntArray(bytes.size) { bytes[it].toInt() and 255 } } }

    private fun isNotice(picture: IntArray) = !OffAir.isFlat(picture) && notices.any { OffAir.isSame(it, picture) }

    private fun remember(picture: IntArray) {
        if (OffAir.isFlat(picture) || isNotice(picture)) return
        notices += picture
        while (notices.size > 12) notices.removeAt(0)
        preferences.edit().putString("resimler", notices.joinToString("\n") { one -> Base64.encodeToString(ByteArray(one.size) { one[it].toByte() }, Base64.NO_WRAP) }).apply()
    }

    private suspend fun look(view: View?): IntArray? {
        if (view == null) return null
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val isTaken = when (view) {
            is TextureView -> view.isAvailable.also { if (it) view.getBitmap(bitmap) }
            is SurfaceView -> view.holder.surface.isValid && suspendCancellableCoroutine { answer ->
                try { PixelCopy.request(view, bitmap, { if (answer.isActive) answer.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper())) }
                catch (_: IllegalArgumentException) { answer.resume(false) }
            }
            else -> false
        }
        if (!isTaken) return null
        return withContext(Dispatchers.Default) {
            OffAir.gray(IntArray(WIDTH * HEIGHT).also { bitmap.getPixels(it, 0, WIDTH, 0, 0, WIDTH, HEIGHT) }, WIDTH, HEIGHT)
        }
    }

    private companion object { const val WIDTH = 128; const val HEIGHT = 72 }
}

/** Oynatıcının görüntüyü çizdiği parça. Altyazı gibi üstteki küçük parçalar sayılmaz. */
internal fun View.picture(): View? = when (this) {
    is SurfaceView, is TextureView -> this
    is ViewGroup -> (0 until childCount).mapNotNull { getChildAt(it).takeIf { child -> child.visibility == View.VISIBLE }?.picture() }.maxByOrNull { it.width * it.height }
    else -> null
}
