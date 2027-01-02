package com.olcayaksoy01.olcstream.widget
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Notifier
import com.olcayaksoy01.olcstream.ui.Tint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Basılınca açılacak yer ya da yapılacak iş. */
sealed interface Press {
    data class Open(val place: String) : Press
    data class Station(val id: String) : Press
    data object Toggle : Press
    /** Favorilerde önceki veya sonraki radyo. */
    data class Skip(val step: Int) : Press
    /** Widget'ın gösterdiği bölüm değişir, uygulama açılmaz. */
    data class Turn(val name: String, val value: Int) : Press
}

/** Çizilen resim ve basılabilen gözleri. Gözler `columns` sütunlu ızgaradır, üstte başlık varsa ızgara onun altında başlar. */
class Face(val pen: Pen, val press: Press, val cells: List<Press> = emptyList(), val columns: Int = 1, val hasTitle: Boolean = false)

abstract class Widget : AppWidgetProvider() {
    /** Çizilecek boy bellidir, bilgiler gerekirse internetten alınır. */
    abstract suspend fun draw(app: OlcStreamApp, pen: Pen): Face

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val waiting = goAsync()
        context.app.library.scope.launch {
            // Yayın alıcısı on saniyede bitmelidir, çizim geç kalırsa sonraki yenilemede gelir.
            try { withTimeoutOrNull(9_000) { for (id in ids) launch { show(context.app, manager, id) } } } finally { waiting.finish() }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))

    suspend fun show(app: OlcStreamApp, manager: AppWidgetManager, id: Int) {
        app.library.isReady.first { it }
        val options = manager.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 160
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 160
        val isDark = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val tint = Tint.of(app.library.settings.value.color, app.library.look.value.icon)
        val pen = Pen(width.toFloat(), height.toFloat(), app.resources.displayMetrics.density, (if (isDark) tint.dark else tint.light).toInt(), isDark)
        val isDrawn = "cizildi-$id" in turns(app).all
        // Yanıt gecikirse eski resim kalır. Yeni eklenen widget boş durmaz, nedeni yazılır ve ardından yeniden denenir.
        val face = withTimeoutOrNull(7_500) { withContext(Dispatchers.Default) { draw(app, pen) } } ?: run {
            if (isDrawn) return
            refreshSoon(app)
            Pen(pen.width, pen.height, app.resources.displayMetrics.density, pen.accent, isDark).empty("Olc Stream", tr("Sunucu zamanında yanıt vermedi."), "sekme:Home")
        }
        val views = RemoteViews(app.packageName, R.layout.widget)
        views.setImageViewBitmap(R.id.resim, face.pen.bitmap)
        views.setOnClickPendingIntent(R.id.resim, intent(app, face.press))
        views.setViewVisibility(R.id.baslik, if (face.hasTitle) View.VISIBLE else View.GONE)
        val rows = if (face.cells.isEmpty()) 0 else (face.cells.size + face.columns - 1) / face.columns
        ROWS.forEachIndexed { row, rowId ->
            views.setViewVisibility(rowId, if (row < rows) View.VISIBLE else View.GONE)
            if (row < rows) for (column in 0 until 4) {
                val cell = CELLS[row * 4 + column]
                views.setViewVisibility(cell, if (column < face.columns) View.VISIBLE else View.GONE)
                face.cells.getOrNull(row * face.columns + column)?.takeIf { column < face.columns }?.let { views.setOnClickPendingIntent(cell, intent(app, it)) }
            }
        }
        manager.updateAppWidget(id, views)
        if (!isDrawn) turns(app).edit().putBoolean("cizildi-$id", true).apply()
    }

    override fun onDeleted(context: Context, ids: IntArray) = turns(context).edit().apply { for (id in ids) remove("cizildi-$id") }.apply()

    private fun intent(context: Context, press: Press): PendingIntent {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun action(name: String, station: String? = null, step: Int = 0) = PendingIntent.getBroadcast(context, name.hashCode(), Intent(context, WidgetActions::class.java).setAction(name).putExtra("radyo", station).putExtra("adim", step), flags)
        return when (press) {
            is Press.Open -> PendingIntent.getActivity(context, press.place.hashCode(), Notifier.link(context, press.place), flags)
            is Press.Station -> action("radyo:${press.id}", press.id)
            Press.Toggle -> action("radyo")
            is Press.Skip -> action("radyo-adim:${press.step}", step = press.step)
            is Press.Turn -> PendingIntent.getBroadcast(context, press.hashCode(), Intent(context, WidgetActions::class.java).setAction("sec:${press.name}:${press.value}").putExtra("sec", press.name).putExtra("deger", press.value), flags)
        }
    }

    companion object {
        fun turns(context: Context) = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
        private val ROWS = listOf(R.id.sira0, R.id.sira1, R.id.sira2, R.id.sira3)
        private val CELLS = listOf(R.id.g0, R.id.g1, R.id.g2, R.id.g3, R.id.g4, R.id.g5, R.id.g6, R.id.g7, R.id.g8, R.id.g9, R.id.g10, R.id.g11, R.id.g12, R.id.g13, R.id.g14, R.id.g15)
        private var waiting: Job? = null

        /** Uygulamadaki bilgi değişince ana ekrandakiler de yenilenir. Ekranda olmayan widget çizilmez. */
        fun refresh(app: OlcStreamApp, vararg kinds: Widget = all) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            val shown = kinds.map { it to manager.getAppWidgetIds(ComponentName(app, it.javaClass)) }.filter { it.second.isNotEmpty() }.ifEmpty { return }
            app.library.scope.launch { for ((widget, ids) in shown) for (id in ids) widget.show(app, manager, id) }
        }

        /** Art arda gelen değişiklikler tek çizimde toplanır. */
        fun refreshSoon(app: OlcStreamApp) {
            if (waiting?.isActive == true) return
            waiting = app.library.scope.launch {
                // İzlerken konum on saniyede bir yazılır, widget'lar o sırada seyrek yenilenir.
                delay(if (app.playback.state.value.isOn) 60_000 else 5_000)
                refresh(app)
            }
        }

        suspend fun images(app: OlcStreamApp, urls: List<String?>, size: Int = 320): List<Bitmap?> = coroutineScope {
            urls.map { url ->
                async {
                    if (url == null) null else withTimeoutOrNull(5_000) { SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(url).size(size).allowHardware(false).build()).image?.toBitmap() }
                }
            }.awaitAll()
        }
    }
}
