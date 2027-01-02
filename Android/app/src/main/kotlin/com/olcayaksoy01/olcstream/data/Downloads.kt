package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import com.olcayaksoy01.olcstream.core.AccountType
import com.olcayaksoy01.olcstream.core.Episode
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.SourceException
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** İndirilen veya cihazdan eklenen video. `job` doluysa Android'in indirme yöneticisindeki sırasıdır. */
@Serializable
data class SavedVideo(val id: String, val title: String, val detail: String? = null, val artwork: String? = null, val address: String, val job: Long? = null)

/** Kullanıcının kendi sunucusundan (Jellyfin, Emby, Plex) indirdikleri ve cihazdaki videoları. */
class Downloads(private val context: Context, private val library: Library) {
    private val preferences = context.getSharedPreferences("indirilenler", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SavedVideo.serializer())
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val mutableVideos = MutableStateFlow(try { preferences.getString("liste", null)?.let { json.decodeFromString(serializer, it) } } catch (_: SerializationException) { null }.orEmpty())
    val videos: StateFlow<List<SavedVideo>> = mutableVideos

    private fun change(edit: (List<SavedVideo>) -> List<SavedVideo>) { mutableVideos.update(edit); preferences.edit().putString("liste", json.encodeToString(serializer, mutableVideos.value)).apply() }

    fun canDownload(item: MediaItem) = library.account(item.account)?.type.let { it == AccountType.Media || it == AccountType.Plex }
    private fun id(item: MediaItem, episode: Episode?) = item.id + (episode?.let { "/${it.season}x${it.number}" } ?: "")
    fun find(item: MediaItem, episode: Episode?) = mutableVideos.value.firstOrNull { it.id == id(item, episode) }

    suspend fun start(item: MediaItem, episode: Episode?) {
        if (find(item, episode) != null) return
        val url = library.server(item.account)?.streams(item, episode)?.firstOrNull() ?: throw SourceException(tr("Sunucu indirme adresi vermedi."))
        val extension = Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.takeIf { it.length in 2..4 } ?: "mp4"
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: throw SourceException(tr("Cihazın depolaması kullanılamıyor."))
        val file = File(folder, "${System.currentTimeMillis()}.$extension")
        val title = ProviderTitle.of(item.name).name
        val detail = episode?.let { tr("{1}. sezon {2}. bölüm", it.season, it.number) }
        val job = try {
            manager.enqueue(DownloadManager.Request(Uri.parse(url)).setTitle(listOfNotNull(title, detail).joinToString(", ")).setDestinationUri(Uri.fromFile(file))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED))
        } catch (_: IllegalArgumentException) { throw SourceException(tr("Android'in indirme yöneticisi kapalı.")) }
        change { it + SavedVideo(id(item, episode), title, detail, item.artwork, Uri.fromFile(file).toString(), job) }
    }

    fun add(uri: Uri, name: String) {
        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
        change { list -> list.filter { it.id != uri.toString() } + SavedVideo(uri.toString(), name, tr("Cihazdaki video"), address = uri.toString()) }
    }

    fun remove(video: SavedVideo) {
        if (video.job != null) { manager.remove(video.job); Uri.parse(video.address).path?.let { File(it).delete() } }
        change { list -> list.filter { it.id != video.id } }
    }

    /** 0-1 arası ilerleme, bittiyse 1, başarısızsa `null`. */
    suspend fun progress(): Map<String, Float?> = withContext(Dispatchers.IO) {
        mutableVideos.value.associate { video ->
            video.id to if (video.job == null) 1f else manager.query(DownloadManager.Query().setFilterById(video.job))?.use { row ->
                fun number(name: String) = row.getLong(row.getColumnIndexOrThrow(name))
                if (!row.moveToFirst()) 1f.takeIf { Uri.parse(video.address).path?.let { File(it).exists() } == true }
                else when (number(DownloadManager.COLUMN_STATUS).toInt()) {
                    DownloadManager.STATUS_SUCCESSFUL -> 1f
                    DownloadManager.STATUS_FAILED -> null
                    else -> number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).let { total -> if (total <= 0) 0f else (number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).toFloat() / total).coerceAtMost(0.99f) }
                }
            }
        }
    }
}
