package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.tv.TvContract
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Televizyonun ana ekranına içerik gönderir: yarım kalanlar, favori ve son izlenen kanallar, yeni eklenenler. */
class TvHome(private val app: OlcStreamApp) {
    data class Card(val item: MediaItem, val text: String, val progress: Progress? = null)

    private val lock = Mutex()
    private var sent: List<Any?>? = null
    private val hasHome by lazy { Build.VERSION.SDK_INT >= 26 && app.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }

    fun send(after: Long = 0) {
        if (!hasHome) return
        app.library.scope.launch(Dispatchers.IO) {
            delay(after)
            // Listeler okunmadan gönderilirse ana ekran boşalır. Film oynarken zayıf televizyon meşgul edilmez.
            if (!app.library.isReady.value || app.playback.state.value.isOn) return@launch
            lock.withLock {
                try { if (Build.VERSION.SDK_INT >= 26) write() }
                catch (error: SecurityException) { Log.w("OlcStream", "Ana ekrana içerik gönderilemedi", error) }
                catch (error: IllegalArgumentException) { Log.w("OlcStream", "Ana ekranın içerik yeri yok", error) }
            }
        }
    }

    /** Çocuk modunda hiçbir şey gösterilmez. Gizlenen ve kilitlenen kategoriler listede olmadığı için buraya da girmez. */
    private fun cards(): List<Card> {
        val library = app.library
        if (library.child.value.isOn || !library.look.value.fillsHome) return emptyList()
        fun MediaItem.isShown() = library.catalog(kind).value.item(id) != null
        val begun = library.progress.value.filter { !it.isFinished && it.item.isShown() }.take(8)
            .map { Card(it.item, if (it.episode != null) tr("Kaldığın yer: {1}. sezon {2}. bölüm", it.season ?: 1, it.episode) else tr("Kaldığın yerden devam et"), it) }
        val channels = (library.favorites.value.filter { it.kind == MediaKind.Live }.map { Card(it, tr("Favori kanal")) } + library.recentChannels.value.map { Card(it, tr("Son izlenen kanal")) }).filter { it.item.isShown() }.take(10)
        val films = library.catalog(MediaKind.Movie).value.newest.take(12).map { Card(it, tr("Yeni eklenen film")) }
        val series = library.catalog(MediaKind.Series).value.newest.take(8).map { Card(it, tr("Yeni eklenen dizi")) }
        return (begun + channels + films + series).distinctBy { it.item.id }
    }

    @RequiresApi(26)
    private fun write() {
        val cards = cards()
        val state = cards.map { listOf(it.item.id, it.item.name, it.text, it.progress?.position) }
        if (state == sent) return
        val resolver = app.contentResolver
        val channel = channel() ?: return
        // Uygulama yalnızca kendi satırlarını görür ve siler.
        resolver.delete(TvContract.PreviewPrograms.CONTENT_URI, null, null)
        resolver.delete(TvContract.WatchNextPrograms.CONTENT_URI, null, null)
        resolver.bulkInsert(TvContract.PreviewPrograms.CONTENT_URI, cards.mapIndexed { index, card ->
            values(card).apply { put(TvContract.PreviewPrograms.COLUMN_CHANNEL_ID, channel); put(TvContract.PreviewPrograms.COLUMN_WEIGHT, cards.size - index) }
        }.toTypedArray())
        resolver.bulkInsert(TvContract.WatchNextPrograms.CONTENT_URI, cards.mapNotNull { card ->
            val progress = card.progress ?: return@mapNotNull null
            values(card).apply {
                put(TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                put(TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, progress.watchedAt)
            }
        }.toTypedArray())
        sent = state
        Log.i("OlcStream", "Ana ekrana gönderilen içerik: ${cards.size}")
    }

    @RequiresApi(26)
    private fun values(card: Card) = ContentValues().apply {
        val item = card.item
        put(TvContract.PreviewPrograms.COLUMN_TYPE, when (item.kind) { MediaKind.Live -> TvContract.PreviewPrograms.TYPE_CHANNEL; MediaKind.Movie -> TvContract.PreviewPrograms.TYPE_MOVIE; MediaKind.Series -> TvContract.PreviewPrograms.TYPE_TV_SERIES })
        put(TvContract.PreviewPrograms.COLUMN_TITLE, item.name)
        put(TvContract.PreviewPrograms.COLUMN_SHORT_DESCRIPTION, card.text)
        put(TvContract.PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, item.id)
        put(TvContract.PreviewPrograms.COLUMN_INTENT_URI, intent("icerik:${item.id}"))
        // Resmi ana ekran kendisi indirir. İçinde anahtar taşıyan adres başka uygulamaya verilmez.
        item.artwork?.takeIf { it.startsWith("http") && !SECRET.containsMatchIn(it) }?.let { put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI, it) }
        put(TvContract.PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, if (item.kind == MediaKind.Live) TvContract.PreviewPrograms.ASPECT_RATIO_1_1 else TvContract.PreviewPrograms.ASPECT_RATIO_2_3)
        card.progress?.let {
            put(TvContract.PreviewPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, it.position.toInt())
            put(TvContract.PreviewPrograms.COLUMN_DURATION_MILLIS, it.duration.toInt())
        }
    }

    /** Uygulamanın tek satırı. İlk satır ana ekranda kendiliğinden görünür, ötekiler için kullanıcıya sorulur. */
    @RequiresApi(26)
    private fun channel(): Long? {
        val resolver = app.contentResolver
        resolver.query(TvContract.Channels.CONTENT_URI, arrayOf(TvContract.Channels._ID), null, null, null)?.use { if (it.moveToFirst()) return it.getLong(0) }
        val id = resolver.insert(TvContract.Channels.CONTENT_URI, ContentValues().apply {
            put(TvContract.Channels.COLUMN_TYPE, TvContract.Channels.TYPE_PREVIEW)
            put(TvContract.Channels.COLUMN_DISPLAY_NAME, "Olc Stream")
            put(TvContract.Channels.COLUMN_APP_LINK_INTENT_URI, intent("sekme:Home"))
        })?.let(ContentUris::parseId) ?: return null
        try {
            val logo = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
            ContextCompat.getDrawable(app, R.mipmap.simge)?.run { setBounds(0, 0, 160, 160); draw(Canvas(logo)) }
            resolver.openOutputStream(TvContract.buildChannelLogoUri(id))?.use { logo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (error: IOException) { Log.w("OlcStream", "Satırın simgesi yazılamadı", error) }
        TvContract.requestChannelBrowsable(app, id)
        return id
    }

    private fun intent(place: String) = Notifier.link(app, place).toUri(android.content.Intent.URI_INTENT_SCHEME)

    private companion object { val SECRET = Regex("token|api_?key|password|username|[?&](u|p|pass|user)=", RegexOption.IGNORE_CASE) }
}
