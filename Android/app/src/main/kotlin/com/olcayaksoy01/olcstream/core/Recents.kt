package com.olcayaksoy01.olcstream.core

/** Son izlenenler seçilen süre dolunca kendiliğinden silinir. Süre her birinin son izlendiği andan başlar. */
object Recents {
    /** Saat olarak seçenekler, iPhone'dakiyle aynı. En çok iki gün. */
    val hours = listOf(OFF, 1, 3, 6, 12, 24, 48)
    const val OFF = 0
    fun title(hours: Int) = if (hours == OFF) tr("Kapalı") else if (hours < 24) tr("{1} saat sonra", hours) else tr("{1} gün sonra", hours / 24)

    /** Süresi dolmamış kanallar ve zamanları. Zamanı bilinmeyen ve şu an izlenen kanal `now` anında izlenmiş sayılır. */
    fun kept(channels: List<MediaItem>, times: Map<String, Long>, hours: Int, now: Long, playing: String? = null): Pair<List<MediaItem>, Map<String, Long>> {
        val known = channels.associate { it.id to if (it.id == playing) now else times[it.id] ?: now }
        val left = known.filterValues { hours == OFF || now - it < hours * 3_600_000L }
        return channels.filter { it.id in left } to left
    }

    /** Süresi dolan film veya dizilerin kimlikleri. `seen`: kimlik ve izlenme zamanı, dizinin her bölümü için ayrı. Bir bölümü yeni izlenen dizi kalır. */
    fun expired(seen: List<Pair<String, Long>>, hours: Int, now: Long): Set<String> =
        if (hours == OFF) emptySet() else seen.groupBy({ it.first }, { it.second }).filterValues { times -> times.all { now - it >= hours * 3_600_000L } }.keys
}
