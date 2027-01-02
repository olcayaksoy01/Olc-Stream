package com.olcayaksoy01.olcstream.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.isAdultCategory
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Açılış sahnesindeki televizyonda görünen, hesaplara yeni eklenmiş film. Afişi ve sahneleri önceden inip saklanır, açılışı bekletmez. */
class OpeningFilm(val name: String, val poster: Bitmap, /** Filmden durağan kareler. Bulunamadıysa boştur. */ val scenes: List<Bitmap>) {
    /** Resimleri inmiş, açılışta gösterilmeye hazır film. */
    @Serializable
    private data class Ready(val name: String, val folder: String, val sceneCount: Int, val isShown: Boolean = false)
    @Serializable
    private data class Saved(val ready: List<Ready> = emptyList(), /** Açılışta görünmüş filmler, en son görünen sonda. */ val shown: List<String> = emptyList())

    companion object {
        /** Uygulama art arda açılıp kapatılsa da her açılışta başka film çıksın diye önden hazırlananlar. */
        private const val COUNT = 6
        private val json = Json { ignoreUnknownKeys = true }
        private fun home(context: Context) = File(context.cacheDir, "acilis-filmleri")
        private fun poster(context: Context, film: Ready) = File(File(home(context), film.folder), "afis.jpg")
        private fun scene(context: Context, film: Ready, index: Int) = File(File(home(context), film.folder), "sahne$index.jpg")
        private fun saved(context: Context) = context.getSharedPreferences("acilis", Context.MODE_PRIVATE)
        @Synchronized private fun read(context: Context): Saved = saved(context).getString("filmler", null)?.let { runCatching { json.decodeFromString(Saved.serializer(), it) }.getOrNull() } ?: Saved()
        @Synchronized private fun change(context: Context, with: (Saved) -> Saved) = saved(context).edit().putString("filmler", json.encodeToString(Saved.serializer(), with(read(context)))).apply()

        /** Sıradaki film. Yenisi hazırlanamadıysa en eski görünen yeniden gelir. */
        fun takeNext(context: Context): OpeningFilm? {
            // Sistem yer açmak için resimleri silmiş olabilir.
            val films = read(context).ready.filter { poster(context, it).exists() }
            val film = films.firstOrNull { !it.isShown } ?: films.firstOrNull() ?: return null
            val picture = BitmapFactory.decodeFile(poster(context, film).path) ?: return null
            change(context) { old -> Saved(films - film + film.copy(isShown = true), (old.shown - film.name + film.name).takeLast(200)) }
            return OpeningFilm(ProviderTitle.of(film.name).name, picture, (0 until film.sceneCount).mapNotNull { BitmapFactory.decodeFile(scene(context, film, it).path) })
        }

        /** Sonraki açılışlar için, henüz görünmemiş en yeni filmleri saklar. Hepsi göründüyse en eski görünenden yeniden başlar. */
        suspend fun prepareNext(app: OlcStreamApp) = withContext(Dispatchers.IO) {
            app.opening
            val catalog = app.library.catalog(MediaKind.Movie).first { it.sections.isNotEmpty() && it.newest.isNotEmpty() }
            val adult = catalog.sections.filter { it.title.isAdultCategory }.mapTo(HashSet()) { it.id }
            val films = catalog.newest.filter { it.artwork != null && it.category !in adult }
            val names = films.mapTo(HashSet()) { it.name }
            // Bu arada gizlenen ya da listeden kalkan film de çıkarılır.
            change(app) { old -> old.copy(ready = old.ready.filter { it.name in names }) }
            val shown = read(app).shown
            val order = shown.withIndex().associate { it.value to it.index }
            val queue = films.filter { it.name !in order } + films.filter { it.name in order }.sortedBy { order[it.name] }
            val next = ArrayList<Ready>()
            for (film in queue.take(COUNT * 2)) {
                if (next.size >= COUNT) break
                val known = read(app).ready.firstOrNull { it.name == film.name }
                // Yeni film gelmediyse ekranda duran film hemen yeniden sıraya girmez.
                if (known != null) { if (!known.isShown) next += known; continue }
                // Kumandaya basılırken ya da bir şey izlenirken inmez.
                while (Pace.isBusy(3_000_000_000L) || app.library.isWatching()) delay(2_000)
                next += download(app, film) ?: continue
                // Uygulama yarıda kapatılırsa inenler kaybolmaz.
                change(app) { it.copy(ready = arranged(it.ready, next)) }
            }
            change(app) { it.copy(ready = arranged(it.ready, next)) }
            val kept = read(app).ready.mapTo(HashSet()) { it.folder }
            home(app).listFiles().orEmpty().filter { it.name !in kept }.forEach { it.deleteRecursively() }
        }

        /** Önce sıradakiler, sonra henüz bakılmayan hazırlar, en sonda görünenlerin yenileri. */
        private fun arranged(ready: List<Ready>, next: List<Ready>): List<Ready> {
            val names = next.mapTo(HashSet()) { it.name }
            val (seen, waiting) = ready.filter { it.name !in names }.partition { it.isShown }
            return next + waiting.take(maxOf(0, COUNT - next.size)) + seen.takeLast(COUNT)
        }

        private suspend fun download(app: OlcStreamApp, film: MediaItem): Ready? {
            val poster = picture(app, film.artwork ?: return null, 320, 480) ?: return null
            val titles = app.extras.titles.value
            val scenes = titles.info(film)?.let { titles.scenes(it) }.orEmpty().take(3).mapNotNull { picture(app, it, 780, 440) }
            val new = Ready(film.name, UUID.randomUUID().toString(), scenes.size)
            return runCatching {
                poster(app, new).parentFile!!.mkdirs()
                write(poster, poster(app, new)); scenes.forEachIndexed { index, scene -> write(scene, scene(app, new, index)) }
                new
            }.getOrNull()
        }

        private fun write(picture: Bitmap, file: File) = file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        private suspend fun picture(app: OlcStreamApp, address: String, width: Int, height: Int): Bitmap? =
            (SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(address).size(width, height).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()
    }
}
