package com.olcayaksoy01.olcstream.core

import kotlinx.serialization.Serializable

enum class MediaKind { Live, Movie, Series }

/**
 * Listede görünen tek bir kanal, film veya dizi. `id` hesabın kimliğiyle başlar, bütün hesaplarda tektir.
 * `direct` M3U listelerinden gelen öğelerde yayının adresi, `MediaServer` hesaplarında öğenin oradaki kimliğidir.
 */
@Serializable
data class MediaItem(
    val id: String,
    val account: String,
    val kind: MediaKind,
    val name: String,
    val artwork: String? = null,
    val category: String = UNCATEGORIZED,
    val remoteId: Int = 0,
    val extension: String? = null,
    val genre: String? = null,
    val addedAt: Long = 0,
    val direct: String? = null,
    /** Hesabın bildirdiği puan, 10 üzerinden. */
    val rating: Double? = null,
) {
    val quality: StreamQuality? get() = StreamQuality.of(name)

    override fun hashCode() = id.hashCode()
}

const val UNCATEGORIZED = "_diger"

data class Category(val id: String, val name: String)

/** Tek bir hesabın sunucudan gelen listesi. */
class RawCatalog(val categories: List<Category>, val items: List<MediaItem>) {
    internal val packed by lazy { Packed.of(items) }
}

data class Episode(val id: Int, val season: Int, val number: Int, val title: String, val extension: String, val duration: String?, val plot: String?,
    /** Bölümün Jellyfin, Plex, Stalker veya eklentideki kimliği. */
    val remote: String? = null)

data class Season(val number: Int, val episodes: List<Episode>)

data class Details(
    val plot: String? = null, val genre: String? = null, val releaseDate: String? = null, val duration: String? = null,
    val cast: String? = null, val director: String? = null, val seasons: List<Season> = emptyList(),
)

data class Programme(val title: String, val start: Long, val end: Long)
