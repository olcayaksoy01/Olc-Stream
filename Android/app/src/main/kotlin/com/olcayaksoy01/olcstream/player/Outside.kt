package com.olcayaksoy01.olcstream.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.olcayaksoy01.olcstream.data.Library
import com.olcayaksoy01.olcstream.data.Progress
import kotlinx.serialization.json.Json

/** Cihazda yüklü öteki oynatıcılar: VLC, Just Player, MX Player ve benzerleri. Nerede kalındığını geri bildirirlerse o da saklanır. */
class Outside(private val context: Context, private val library: Library) {
    data class Player(val app: String, val activity: String, val name: String)

    /** Ekrandaki sayfanın sonucu bekleyen başlatıcısı. */
    var launcher: ((Intent) -> Unit)? = null
    private val saved = context.getSharedPreferences("disarida", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun players(address: String = "http://a/a.mp4"): List<Player> {
        val packages = context.packageManager
        return packages.queryIntentActivities(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(address), "video/*"), 0)
            
            // Android TV'deki "stubs" paketi hiçbir şey oynatmaz, yalnızca "uygulama yok" der.
            .filter { it.activityInfo.packageName != context.packageName && it.activityInfo.exported && "stub" !in it.activityInfo.packageName }.distinctBy { it.activityInfo.packageName }
            .map { Player(it.activityInfo.packageName, it.activityInfo.name, "${it.loadLabel(packages)}") }
            // Sıra telefondan telefona değişmesin: VLC, Just Player, sonra ötekiler.
            .sortedWith(compareBy({ order.indexOf(it.app).let { place -> if (place < 0) order.size else place } }, { it.name }))
    }

    /** `watching`: film veya bölüm, kaldığı yerle. Canlı yayında boştur. */
    fun open(player: Player, address: String, title: String?, watching: Progress?): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(address), "video/*").putExtra("title", title).putExtra("return_result", true)
        if (watching != null) { if (player.app == VLC) intent.putExtra("position", watching.position).putExtra("from_start", watching.position == 0L) else intent.putExtra("position", watching.position.toInt()) }
        // Uygulama o sırada bellekten atılırsa da sonuç boşa gitmesin.
        saved.edit().putString("acik", watching?.let { json.encodeToString(Progress.serializer(), it) }).apply()
        // VLC'nin genel girişi sonucu geri vermez, oynatıcı sayfası doğrudan açılır.
        val activities = if (player.app == VLC) listOf("org.videolan.vlc.gui.video.VideoPlayerActivity", player.activity) else listOf(player.activity)
        return activities.any { name ->
            try { intent.component = ComponentName(player.app, name); launcher?.invoke(intent) != null } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
        }
    }

    fun returned(result: Int, data: Intent?) {
        val opened = saved.getString("acik", null)?.let { try { json.decodeFromString(Progress.serializer(), it) } catch (_: IllegalArgumentException) { null } }
        saved.edit().remove("acik").apply()
        if (opened == null || data == null || result == Activity.RESULT_FIRST_USER) return
        @Suppress("DEPRECATION") fun number(vararg keys: String) = keys.firstNotNullOfOrNull { (data.extras?.get(it) as? Number)?.toLong() }
        val place = place(number("extra_position", "position"), number("extra_duration", "duration"), data.getStringExtra("end_by") == "playback_completion", opened.duration) ?: return
        library.watched(opened.copy(position = place.first, duration = place.second, watchedAt = System.currentTimeMillis()))
    }

    companion object {
        private const val VLC = "org.videolan.vlc"
        private val order = listOf(VLC, "com.brouken.player")
        /** Önce bu uygulama, açamazsa yüklü oynatıcı. */
        const val AUTOMATIC = "otomatik"

        /** Kalınan yer ve toplam süre. Oynatıcı süreyi bildirmediyse önceden bilinen kullanılır, yine yoksa saklanacak bir şey yoktur. */
        fun place(position: Long?, duration: Long?, isOver: Boolean, known: Long): Pair<Long, Long>? {
            val length = duration?.takeIf { it > 0 } ?: known.takeIf { it > 0 } ?: return null
            if (isOver) return length to length
            return position?.takeIf { it >= 10_000 }?.let { minOf(it, length) to length }
        }
    }
}
