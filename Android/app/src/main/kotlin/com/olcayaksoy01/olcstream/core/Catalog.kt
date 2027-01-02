package com.olcayaksoy01.olcstream.core

import java.io.File
import kotlinx.serialization.Serializable
import java.io.IOException
import java.util.BitSet

/** Bir bölümün (canlı, film, dizi) bütün hesaplardan birleşmiş, kategorilere ayrılmış ve aranabilir içeriği. */
class Catalog private constructor(
    /** Aynı adlı kategoriler birleşmiş hâlde, hesaplardaki sırayla. */
    val sections: List<Section>,
    /** Canlı kanalların ana kategorileri, ardından adı bunlara uymayanlar hesaptaki adıyla. */
    val liveSections: List<Section>,
    /** Film ve dizi türleri. Türü bilinmeyen içerik hiçbirinde yer almaz. */
    val genres: List<Section>,
    /** Son eklenenler, yeniden eskiye. */
    val newest: List<MediaItem>,
    /** Aynı serinin filmleri, aynı evrenin dizileri. */
    val series: List<FilmSeries>,
    /** Kategori adlarında geçen platformlar ve kategorileri. Binlerce adın ayıklanması uzun sürer, ekranda değil burada yapılır. */
    val platforms: Map<Platform, List<Section>>,
    private val pool: Pool,
    private val links: Links,
    /** Listede görünen bütün öğeler. */
    private val listed: IntArray,
) {
    class Section(val id: String, val title: String, val items: List<MediaItem>)

    val isEmpty get() = sections.isEmpty()
    /** Her yapım bir kez. */
    internal val everything get() = Picked(pool, listed)

    fun item(id: String): MediaItem? = pool.find(id).let { if (it >= 0) pool[it] else newest.firstOrNull { item -> item.id == id } }

    /** Aynı kanalın veya filmin bütün hesaplardaki karşılıkları, öğenin kendisi başta. Hiç boş olmaz. */
    fun variants(item: MediaItem): List<MediaItem> {
        val own = pool.find(item.id)
        return if (own < 0) listOf(item) else listOf(pool[own]) + links.group(own).filter { it != own }.map(pool::get)
    }

    /** Listede bu öğenin yerine görünen öğe. */
    fun listed(item: MediaItem): MediaItem = pool.find(item.id).let { if (it < 0) item else pool[links.best(it)] }

    /** Adı ve yılı uyan öğe. Adların özeti hazır olduğundan liste baştan ayıklanmaz. */
    internal fun titled(key: String, year: Int?): MediaItem? {
        if (links.keys.isEmpty()) return listed.firstOrNull { ProviderTitle.of(pool.name(it)).let { title -> title.name.titleKey == key && title.isNear(year) } }?.let(pool::get)
        val digest = key.digest()
        for (index in links.keys.indices) if (links.keys[index] == digest) { val own = links.years[index].toInt(); if (own == 0 || year == null || kotlin.math.abs(own - year) <= 1) return pool[links.best(index)] }
        return null
    }
    private fun ProviderTitle.isNear(other: Int?) = year.let { it == null || other == null || kotlin.math.abs(it - other) <= 1 }

    /** Listeler baştan kurulmadan yalnızca yeni eklenenler değişir. Aynı adlının ekranda duran hâli yerinde kalır. */
    fun withNewest(fresh: List<MediaItem>): Catalog {
        val all = (newest + fresh).distinctBy { it.id }.distinctBy { item -> ProviderTitle.of(item.name).let { it.name.titleKey to it.year } }.sortedByDescending { it.addedAt }.take(60)
        return if (all == newest) this else Catalog(sections, liveSections, genres, all, series, platforms, pool, links, listed)
    }

    /** Bütün kelimeleri içeren öğeler. Büyük harf ve aksan farkı gözetilmez. */
    fun search(query: String, limit: Int = 200): List<MediaItem> {
        val words = query.searchKey.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val name = Letters()
        val found = Ints()
        for (place in listed) { pool.name(place, name); if (words.all { name.hasKey(it) }) { found.add(place); if (found.size == limit) break } }
        return Picked(pool, found.toArray())
    }

    companion object {
        private val nothing = Pool.Builder().build(emptyList())
        val Empty = Catalog(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap(), nothing, Links.None, IntArray(0))

        /** Listeler okunurken ana sayfada görünecek kadarı. `isEmpty` doğrudur, öteki sayfalar listeyi bekler. */
        fun preview(front: Front) = Catalog(emptyList(), emptyList(), emptyList(), front.newest, emptyList(), front.platforms.associateWith { emptyList() }, nothing, Links.None, IntArray(0))

        fun merge(kind: MediaKind, sources: List<Pair<String, RawCatalog>>, hidesAdult: Boolean = false, only: Set<String>? = null, hidden: Set<String> = emptySet(), order: List<String> = emptyList()) =
            Gathered.of(kind, sources.asSequence(), hidesAdult, only, hidden, order).full()

        internal fun build(kind: MediaKind, names: Map<String, String>, pool: Pool, order: List<String>, isQuick: Boolean, notes: File? = null): Catalog {
            if (pool.isEmpty()) return Empty
            val isLive = kind == MediaKind.Live
            // Adları ayıklamak işin en uzun yeridir, bulunanlar saklanır.
            val links = if (isQuick) Links.None else Links.of(pool, names, notes, isLive)
            val all = IntArray(pool.size) { it }
            fun items(places: IntArray): List<MediaItem> = Picked(pool, places)
            Pace.rest(0)
            val titles = pool.categories.map { names[it]?.sharedCategoryName ?: "Diğer" }
            val sections = all.split(pool.categories.size) { pool.category(it) }.withIndex().filter { it.value.isNotEmpty() }.map { (code, places) -> Section(pool.categories[code], titles[code], items(links.once(places))) }
            Pace.rest(0)
            val places = order.withIndex().associate { it.value to it.index }
            fun arranged(list: List<Section>) = if (places.isEmpty()) list else list.sortedBy { places[it.id] ?: Int.MAX_VALUE }
            val own = arranged(sections)
            /** Türü ve ana kategorisi, grubun hesaptaki ilk üyesinden anlaşılır. */
            val first = links.firsts(all)
            Pace.rest(0)
            return Catalog(
                sections = own,
                liveSections = if (isLive) arranged(liveSections(pool, first, names).map { (id, title, list) -> Section(id, title, items(links.best(list))) }) else emptyList(),
                genres = if (isLive) emptyList() else arranged(genres(pool, first, names).map { (genre, list) -> Section(genre.name, genre.title, items(list)) }),
                newest = newest(pool, first),
                series = links.series.map { FilmSeries(it.id, it.title, items(it.places)) },
                platforms = if (isLive) emptyMap() else buildMap<Platform, MutableList<Section>> {
                    for (section in own) for (platform in Platform.all(section.title)) getOrPut(platform) { ArrayList() } += section
                },
                pool = pool,
                links = links,
                listed = links.once(all),
            )
        }

        internal fun newest(pool: Pool, places: IntArray = IntArray(pool.size) { it }): List<MediaItem> {
            val added = LongArray(places.size) { pool.addedAt(places[it]) }
            val dates = added.copyOf().also { it.sort() }
            val limit = maxOf(1L, if (dates.size > 60) dates[dates.size - 60] else 1L)
            return places.indices.filter { added[it] >= limit }.sortedByDescending { added[it] }.take(60).map { pool[places[it]] }
        }

        private fun liveSections(pool: Pool, items: IntArray, names: Map<String, String>): List<Triple<String, String, IntArray>> {
            val placed = pool.categories.map { id -> names[id]?.let { LiveGroup.candidates(it).singleOrNull() } }
            val keys = pool.categories.map { names[it]?.sharedCategoryKey ?: it }
            val shared = HashMap<LiveGroup, Ints>()
            val own = LinkedHashMap<String, Pair<String, Ints>>()
            for (item in items) {
                // Hesabın kategorisi türü anlatıyorsa kanal orada kalır. Kategorisi yoksa adına bakılır.
                val code = pool.category(item)
                val group = if (pool.categories[code] == UNCATEGORIZED) LiveGroup.ofChannel(pool.name(item)) else placed[code]
                if (group != null) shared.getOrPut(group) { Ints() }.add(item)
                else own.getOrPut(keys[code]) { (names[pool.categories[code]]?.sharedCategoryName ?: "Kanallar") to Ints() }.second.add(item)
            }
            return LiveGroup.entries.mapNotNull { group -> shared[group]?.let { Triple(group.name, group.title, it.toArray()) } } +
                own.map { (key, section) -> Triple("kategori:$key", section.first, section.second.toArray()) }
        }

        private fun genres(pool: Pool, items: IntArray, names: Map<String, String>): List<Pair<Genre, IntArray>> {
            val fromCategory = pool.categories.map { id -> names[id]?.let(Genre::all).orEmpty() }
            val written = pool.genres(Genre::all)
            val byGenre = java.util.EnumMap<Genre, Ints>(Genre::class.java)
            for (item in items) for (genre in written(item).orEmpty().ifEmpty { fromCategory[pool.category(item)] }) byGenre.getOrPut(genre) { Ints() }.add(item)
            return byGenre.map { (genre, list) -> genre to list.toArray() }
        }
    }
}

/** Yerleri, `code` değerine göre sıralarını bozmadan ayırır. */
private inline fun IntArray.split(count: Int, code: (Int) -> Int): List<IntArray> {
    val sizes = IntArray(count)
    for (place in this) sizes[code(place)]++
    val parts = List(count) { IntArray(sizes[it]) }
    sizes.fill(0)
    for (place in this) { val part = code(place); parts[part][sizes[part]++] = place }
    return parts
}

/** Bir bölümün ana sayfadaki yüzü. Küçük bir dosyada durur, açılışta hemen okunur. */
@Serializable
data class Front(val newest: List<MediaItem> = emptyList(), val platforms: Set<Platform> = emptySet())

/** Hesapların tek listede toplanmış, henüz birleştirilmemiş içeriği. */
class Gathered private constructor(private val kind: MediaKind, private val names: Map<String, String>, private val pool: Pool, private val order: List<String>) {
    /** Yalnızca kategoriler ve yeniler. Aynı adlıları birleştirmek ve serileri bulmak televizyonda uzun sürer, ekran onları beklemez. */
    fun quick(): Catalog = Catalog.build(kind, names, pool, order, isQuick = true)

    fun newest(): List<MediaItem> = Catalog.newest(pool)

    /** `notes` verilirse adlardan çıkarılanlar oraya yazılır, liste değişmedikçe sonraki açılışta yeniden çıkarılmaz. */
    fun full(notes: File? = null): Catalog = Catalog.build(kind, names, pool, order, isQuick = false, notes)

    companion object {
        fun of(kind: MediaKind, sources: Sequence<Pair<String, RawCatalog>>, hidesAdult: Boolean = false, /** Çocuk modunda görünecek kategoriler. */ only: Set<String>? = null,
               hidden: Set<String> = emptySet(), /** Kullanıcının dizdiği kategoriler, kalanlar arkalarından gelir. */ order: List<String> = emptyList()): Gathered {
            val names = LinkedHashMap<String, String>()
            // Kategorisi olmayanlar en sondadır, yeri bütün hesaplar görülünce belli olur.
            val codes = LinkedHashMap<String, Int>()
            val pool = Pool.Builder()
            for ((account, raw) in sources) {
                val merged = HashMap<String, String>()
                val skipped = HashSet<String>()
                for (category in raw.categories) {
                    val id = category.name.categoryKey ?: "$account/${category.id}"
                    if ((hidesAdult && category.name.isAdultCategory) || id in hidden || (only != null && id !in only)) { skipped += category.id; continue }
                    merged[category.id] = id
                    names.putIfAbsent(id, category.name)
                }
                // Sunucu aynı içeriği birkaç kategoride verebilir, listede aynı kimlik iki kez olamaz. Kimlik hesapla başlar, hesaplar arasında yinelenmez.
                val own = raw.packed.categories.map { category ->
                    if (category in skipped || (only != null && category !in merged)) -1
                    else (merged[category] ?: UNCATEGORIZED).let { id -> codes.getOrPut(id) { codes.size } }
                }
                pool.add(raw.packed) { own[it] }
            }
            // Kategoriler hesaplardaki sırayla durur.
            val sorted = (names.keys + UNCATEGORIZED).filter { it in codes }
            val moved = IntArray(codes.size).also { for ((place, id) in sorted.withIndex()) it[codes.getValue(id)] = place }
            return Gathered(kind, names, pool.build(sorted, moved), order)
        }
    }
}

/**
 * Adlardan çıkarılanlar: aynı adlılar ve seriler. Zayıf televizyonda yüz binlerce adı ayıklamak yarım dakika sürer, sonuç diskte saklanır.
 * `keys` ve `years` film ve dizilerde adın özeti ve yılıdır, kanallarda boştur.
 */
internal class Links(private val starts: IntArray, private val members: IntArray, val series: List<Series>, val keys: LongArray, val years: ShortArray, size: Int) {
    class Series(val id: String, val title: String, val places: IntArray)

    /** Öğenin grubu, tekse -1. Her grubun ilk üyesi listede görünendir. */
    private val groups = IntArray(size) { -1 }.also { for (group in 0 until starts.size - 1) for (at in starts[group] until starts[group + 1]) it[members[at]] = group }

    private fun groupOf(place: Int) = if (place < groups.size) groups[place] else -1
    fun group(place: Int): IntArray = groupOf(place).let { if (it < 0) IntArray(0) else members.copyOfRange(starts[it], starts[it + 1]) }
    fun best(place: Int): Int = groupOf(place).let { if (it < 0) place else members[starts[it]] }
    fun best(places: IntArray) = if (groups.isEmpty()) places else IntArray(places.size) { best(places[it]) }

    /** Aynı kanal veya film listede bir kez ve grubun en iyi üyesiyle görünür: birinci hesapta SD olan kanalın öteki hesaptaki hâli. */
    fun once(places: IntArray) = pick(places, ::best)
    /** Grupların yalnızca ilk rastlanan üyeleri. */
    fun firsts(places: IntArray) = pick(places) { it }

    private inline fun pick(places: IntArray, use: (Int) -> Int): IntArray {
        if (groups.isEmpty()) return places
        val seen = BitSet(starts.size)
        val found = Ints(places.size)
        for (place in places) { val group = groupOf(place); if (group < 0) found.add(place) else if (!seen[group]) { seen.set(group); found.add(use(place)) } }
        return found.toArray()
    }

    companion object {
        /** Ad ayıklama kuralları değişince artırılır, eski sonuçlar atılır. */
        private const val VERSION = 2L
        val None = Links(IntArray(1), IntArray(0), emptyList(), LongArray(0), ShortArray(0), 0)

        fun of(pool: Pool, names: Map<String, String>, file: File?, isLive: Boolean): Links {
            if (file == null) return make(pool, names, isLive)
            val categories = pool.categories.map { it.hashCode() * 31 + names[it].hashCode() }
            var stamp = VERSION
            for (index in pool.indices) { Pace.rest(index); stamp = (stamp * 1_000_003 + pool.nameHash(index)) * 31 + categories[pool.category(index)]; stamp = stamp * 31 + pool.account(index).hashCode() }
            return read(file, stamp, pool.size) ?: make(pool, names, isLive).also { it.write(file, stamp) }
        }

        private fun read(file: File, stamp: Long, size: Int): Links? = try {
            val data = java.nio.ByteBuffer.wrap(file.readBytes())
            fun ints() = IntArray(data.int).also { data.asIntBuffer().get(it); data.position(data.position() + it.size * 4) }
            fun text() = ByteArray(data.int).also { data.get(it) }.decodeToString()
            if (data.long != stamp) null else {
                val starts = ints(); val members = ints()
                val keys = LongArray(data.int).also { data.asLongBuffer().get(it); data.position(data.position() + it.size * 8) }
                val years = ShortArray(keys.size).also { data.asShortBuffer().get(it); data.position(data.position() + it.size * 2) }
                Links(starts, members, List(data.int) { Series(text(), text(), ints()) }, keys, years, size)
            }
        } catch (_: IOException) { null } catch (_: RuntimeException) { null }

        private fun make(pool: Pool, names: Map<String, String>, isLive: Boolean): Links {
            val starts = Ints().apply { add(0) }
            val members = Ints()
            fun group(list: List<Int>) { for (place in list) members.add(place); starts.add(members.size) }
            if (isLive) {
                channelDigests(pool, names).groups { group -> val (low, good) = group.partition { StreamQuality.of(pool.name(it)) == StreamQuality.Standard }; group(good + low) }
                return Links(starts.toArray(), members.toArray(), emptyList(), LongArray(0), ShortArray(0), pool.size)
            }
            val years = ShortArray(pool.size)
            val sets = LongArray(pool.size)
            val keys = LongArray(pool.size) { index ->
                Pace.rest(index)
                val item = pool[index]
                val title = ProviderTitle.of(item.name)
                years[index] = (title.year ?: 0).toShort()
                sets[index] = FilmSeries.key(item, title).let { if (it.isEmpty()) 0 else it.digest() }
                title.name.titleKey.let { if (it.isEmpty()) 0 else it.digest() }
            }
            sameTitles(keys, years, ::group)
            val links = Links(starts.toArray(), members.toArray(), emptyList(), keys, years, pool.size)
            val series = ArrayList<FilmSeries>()
            val places = java.util.IdentityHashMap<FilmSeries, IntArray>()
            sets.groups { group ->
                val own = links.once(group)
                val items = own.map(pool::get)
                for (found in FilmSeries.all(items)) { series += found; places[found] = IntArray(found.films.size) { at -> own[items.indexOfFirst { it === found.films[at] }] } }
            }
            return Links(starts.toArray(), members.toArray(), series.sortedWith(FilmSeries.order).map { Series(it.id, it.title, places.getValue(it)) }, keys, years, pool.size)
        }

        /** Aynı adı taşıyan kanallar. Adında SD yazanlar sona kalır, 4K olanlar başa gelmez: her telefonda akıcı oynamaz. */
        private fun channelDigests(pool: Pool, names: Map<String, String>): LongArray {
            val countries = pool.categories.map { names[it]?.countryPrefix.orEmpty() }
            val isFilm = pool.categories.map { id -> names[id]?.let { LiveGroup.candidates(it) == listOf(LiveGroup.Movies) } == true }
            return LongArray(pool.size) { index ->
                Pace.rest(index)
                val name = pool.name(index)
                val key = name.channelKey ?: return@LongArray 0
                val code = pool.category(index)
                "${countries[code]}|${if (isFilm[code] && LiveGroup.isMadeByProvider(name)) pool.account(index) else ""}|$key".digest()
            }
        }

        /** Hesaplardaki aynı film ve diziler. Yıllar bir yıldan fazla ayrıysa aynı adlı başka yapımlardır. */
        private fun sameTitles(keys: LongArray, years: ShortArray, use: (List<Int>) -> Unit) = keys.groups { entries ->
            val (dated, undated) = entries.partition { years[it] > 0 }
            val groups = ArrayList<MutableList<Int>>()
            var last = -10
            for (index in dated.sortedBy { years[it] }) {
                val year = years[index].toInt()
                if (groups.isNotEmpty() && year - last <= 1) groups.last() += index else groups += mutableListOf(index)
                last = year
            }
            // Yılı yazmayan, ancak tek bir yapım varsa onunla birleşir.
            if (groups.size == 1) groups[0] += undated else if (undated.isNotEmpty()) groups += undated.toMutableList()
            for (group in groups) if (group.size > 1) use(group)
        }
    }

    private fun write(file: File, stamp: Long) {
        try {
            java.io.DataOutputStream(file.outputStream().buffered(1 shl 16)).use { out ->
                fun ints(list: IntArray) { out.writeInt(list.size); list.forEach(out::writeInt) }
                fun text(value: String) { val bytes = value.toByteArray(); out.writeInt(bytes.size); out.write(bytes) }
                out.writeLong(stamp); ints(starts); ints(members)
                out.writeInt(keys.size); keys.forEach(out::writeLong); years.forEach { out.writeShort(it.toInt()) }
                out.writeInt(series.size); for (one in series) { text(one.id); text(one.title); ints(one.places) }
            }
        } catch (_: IOException) { file.delete() }
    }
}

/** Metnin 64 bitlik özeti. Yüz binlerce anahtarı saklamak yerine özetleri karşılaştırılır. */
internal fun String.digest(): Long { var hash = -0x340d631b7bdddcdbL; for (character in this) hash = (hash xor character.code.toLong()) * 0x100000001b3L; return hash }

/** Özeti aynı olanların yerleri, her kümenin içinde küçükten büyüğe. 0 sayılmaz, tek kalanlar verilmez. */
internal inline fun LongArray.groups(use: (IntArray) -> Unit) {
    val slots = IntArray(Integer.highestOneBit(maxOf(size, 1)) * 4) { -1 }
    val next = IntArray(size) { -1 }
    val last = IntArray(size) { it }
    val counts = IntArray(size)
    for (place in indices) {
        val value = this[place]
        if (value == 0L) continue
        var slot = (value xor (value ushr 32)).toInt() and (slots.size - 1)
        while (slots[slot] >= 0 && this[slots[slot]] != value) slot = (slot + 1) and (slots.size - 1)
        val head = slots[slot]
        if (head < 0) { slots[slot] = place; counts[place] = 1 } else { next[last[head]] = place; last[head] = place; counts[head]++ }
    }
    for (head in indices) if (counts[head] > 1) { var place = head; use(IntArray(counts[head]) { place.also { place = next[it] } }) }
}
