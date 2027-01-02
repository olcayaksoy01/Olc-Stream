package com.olcayaksoy01.olcstream.core

import kotlin.random.Random

/*
 * Listeler bellekte tek tek nesne olarak durmaz. Yüz binlerce küçük nesneyi temizleyici her seferinde baştan sona gezer,
 * zayıf televizyonda ekran o sırada bir saniye durur. Kayıtlar birkaç büyük dizide baytlarıyla kalır, öğe istendikçe kurulur.
 */

private const val TIME = 0xFFFFFFFFFFFFL
private fun rating(stamp: Long): Double? = (stamp ushr 48).let { if (it in 1..100) it / 10.0 else null }

/** Büyüyen sayı dizisi. */
internal class Ints(capacity: Int = 16) {
    private var values = IntArray(maxOf(capacity, 4))
    var size = 0; private set

    fun add(value: Int) { if (size == values.size) values = values.copyOf(size * 2); values[size++] = value }
    operator fun get(index: Int) = values[index]
    fun toArray(): IntArray = values.copyOf(size)
}

/** Kayıtları `CatalogFile` düzeninde art arda yazar. */
class Packer(private val account: String, capacity: Int = 1 shl 16) {
    private var data = ByteArray(capacity)
    private var end = 0
    private var count = 0

    private fun room(size: Int) { if (data.size - end < size) data = data.copyOf(maxOf(data.size + data.size / 2, end + size)) }
    fun byte(value: Int) { room(1); data[end++] = value.toByte() }
    fun int(value: Int) { room(4); for (shift in 24 downTo 0 step 8) data[end++] = (value shr shift).toByte() }
    fun long(value: Long) { int((value ushr 32).toInt()); int(value.toInt()) }

    fun text(value: String?) {
        if (value == null) { int(-1); return }
        // Türkçe harfi olmayan metin için ara dizi kurulmaz.
        if (value.all { it.code < 128 }) { int(value.length); room(value.length); for (character in value) data[end++] = character.code.toByte(); return }
        val bytes = value.toByteArray()
        int(bytes.size); room(bytes.size)
        bytes.copyInto(data, end); end += bytes.size
    }

    fun add(item: MediaItem) {
        text(item.id.substringAfter('/')); byte(item.kind.ordinal); text(item.name); text(item.artwork)
        text(item.category); int(item.remoteId); text(item.extension); text(item.genre); long(stamp(item)); text(item.direct)
        count++
    }

    /** Puan, eklenme zamanının boş duran üst bitlerinde onda birler hâlinde durur. Önceki sürümlerin dosyalarında sıfırdır. */
    private fun stamp(item: MediaItem) = (item.addedAt and TIME) or ((item.rating?.takeIf { it > 0 }?.let { Math.round(minOf(it, 10.0) * 10) } ?: 0L) shl 48)

    fun bytes(): ByteArray = data.copyOf(end)
    fun packed(): Packed = Packed(account, if (data.size - end > data.size / 8) bytes() else data, 0, count)
}

/** Az çeşidi olan metinler (kategori, tür, uzantı). Her biri bir kez kurulur, kayıtlarda yalnızca sırası durur. */
private class Words(private val data: ByteArray) {
    val texts = ArrayList<String>()
    private var places = IntArray(0)
    private var slots = IntArray(64) { -1 }

    /** `at`: metnin uzunluğunun yazdığı yer. Metin yoksa -1. */
    fun code(at: Int): Int {
        val size = data.intAt(at)
        if (size < 0) return -1
        var slot = hash(at + 4, size) and (slots.size - 1)
        while (slots[slot] >= 0) { if (isSame(places[slots[slot]], at, size)) return slots[slot]; slot = (slot + 1) and (slots.size - 1) }
        val code = texts.size
        texts += data.textAt(at)!!
        if (code == places.size) places = places.copyOf(maxOf(32, code * 2))
        places[code] = at
        slots[slot] = code
        if (texts.size * 2 > slots.size) {
            slots = IntArray(slots.size * 2) { -1 }
            for (index in texts.indices) { var free = hash(places[index] + 4, data.intAt(places[index])) and (slots.size - 1); while (slots[free] >= 0) free = (free + 1) and (slots.size - 1); slots[free] = index }
        }
        return code
    }

    private fun hash(from: Int, size: Int) = data.hash(from, size).let { it xor (it ushr 15) }
    private fun isSame(one: Int, other: Int, size: Int): Boolean {
        if (data.intAt(one) != size) return false
        for (index in 4 until 4 + size) if (data[one + index] != data[other + index]) return false
        return true
    }
}

internal fun ByteArray.hash(from: Int, size: Int): Int { var hash = -0x7ee3623b; for (index in from until from + size) hash = (hash xor this[index].toInt()) * 0x01000193; return hash }

internal fun ByteArray.intAt(at: Int): Int =
    (this[at].toInt() shl 24) or ((this[at + 1].toInt() and 255) shl 16) or ((this[at + 2].toInt() and 255) shl 8) or (this[at + 3].toInt() and 255)

@Suppress("DEPRECATION", "PLATFORM_CLASS_MAPPED_TO_KOTLIN")
internal fun ByteArray.textAt(at: Int): String? {
    val size = intAt(at)
    if (size < 0) return null
    val from = at + 4
    for (index in from until from + size) if (this[index] < 0) return String(this, from, size, Charsets.UTF_8)
    // Türkçe harfi olmayan metinde çözücüye gerek yoktur.
    return java.lang.String(this, 0, from, size) as String
}

/** Bir hesabın bir listesi. `data` içinde `from`dan başlayarak `count` kayıt vardır. Bozuksa kurulurken `IndexOutOfBoundsException` verir. */
class Packed(val account: String, internal val data: ByteArray, internal val from: Int, count: Int) : AbstractList<MediaItem>(), RandomAccess {
    private val starts = IntArray(count)
    private val categoryCodes = IntArray(count)
    private val genreCodes = IntArray(count)
    private val extensionCodes = IntArray(count)
    internal val end: Int
    internal val categories: List<String>
    internal val genres: List<String>
    private val extensions: List<String>

    init {
        val (categories, genres, extensions) = List(3) { Words(data) }
        var at = from
        for (index in 0 until count) {
            Pace.rest(index)
            starts[index] = at
            at = after(after(after(at) + 1))
            categoryCodes[index] = categories.code(at)
            if (categoryCodes[index] < 0) throw IndexOutOfBoundsException("Bozuk liste")
            at = after(at) + 4
            extensionCodes[index] = extensions.code(at); at = after(at)
            genreCodes[index] = genres.code(at); at = after(after(at) + 8)
        }
        if (at > data.size) throw IndexOutOfBoundsException("Bozuk liste")
        end = at
        this.categories = categories.texts; this.genres = genres.texts; this.extensions = extensions.texts
    }

    /** `at` yerindeki metnin bittiği yer. */
    private fun after(at: Int): Int {
        val size = data.intAt(at)
        if (size > data.size - at - 4) throw IndexOutOfBoundsException("Bozuk liste")
        return at + 4 + maxOf(size, 0)
    }

    override val size get() = starts.size

    private fun nameAt(index: Int) = after(starts[index]) + 1
    internal fun categoryCode(index: Int) = categoryCodes[index]
    internal fun genreCode(index: Int) = genreCodes[index]
    internal fun name(index: Int): String = data.textAt(nameAt(index)).orEmpty()
    internal fun name(index: Int, into: Letters) { val at = nameAt(index); into.fill(data, at + 4, maxOf(data.intAt(at), 0)) }
    internal fun nameHash(index: Int): Int { val at = nameAt(index); return data.hash(at + 4, maxOf(data.intAt(at), 0)) }
    internal fun addedAt(index: Int): Long = stamp(index) and TIME
    internal fun rating(index: Int): Double? = rating(stamp(index))
    private fun stamp(index: Int): Long {
        val at = after(after(after(after(after(nameAt(index)))) + 4))
        return (data.intAt(at).toLong() shl 32) or (data.intAt(at + 4).toLong() and 0xFFFFFFFFL)
    }

    /** Kimliğin hesaptan sonraki kısmının özeti. */
    internal fun idHash(index: Int): Int { val at = starts[index]; return data.hash(at + 4, maxOf(data.intAt(at), 0)) }
    internal fun isSameId(one: Int, other: Int): Boolean = isId(one, data, starts[other] + 4, data.intAt(starts[other]))
    internal fun isId(index: Int, bytes: ByteArray, from: Int, size: Int): Boolean {
        val at = starts[index]
        if (data.intAt(at) != size) return false
        for (place in 0 until size) if (data[at + 4 + place] != bytes[from + place]) return false
        return true
    }

    override fun get(index: Int): MediaItem = item(index, categories[categoryCodes[index]])

    internal fun item(index: Int, category: String): MediaItem {
        val id = starts[index]
        val kind = after(id)
        val name = kind + 1
        val artwork = after(name)
        val remote = after(after(artwork))
        val added = after(after(remote + 4))
        val stamp = (data.intAt(added).toLong() shl 32) or (data.intAt(added + 4).toLong() and 0xFFFFFFFFL)
        return MediaItem(
            id = "$account/${data.textAt(id)}", account = account, kind = MediaKind.entries[data[kind].toInt()], name = data.textAt(name).orEmpty(), artwork = data.textAt(artwork),
            category = category, remoteId = data.intAt(remote), extension = extensions.getOrNull(extensionCodes[index]), genre = genres.getOrNull(genreCodes[index]),
            addedAt = stamp and TIME, direct = data.textAt(added + 8), rating = rating(stamp),
        )
    }

    companion object {
        fun of(items: List<MediaItem>): Packed = items as? Packed ?: Packer(items.firstOrNull()?.account.orEmpty()).apply { items.forEach(::add) }.packed()
    }
}

/** Adların aranırken içine çözüldüğü tek tampon. Aramada her ad için ayrı metin kurulmaz. */
internal class Letters : CharSequence {
    private var text = CharArray(256)
    override var length = 0; private set

    fun fill(data: ByteArray, from: Int, size: Int) {
        if (text.size < size) text = CharArray(size * 2)
        var at = from
        val end = from + size
        var count = 0
        while (at < end) {
            val first = data[at].toInt()
            val more = when { first >= 0 -> 0; first and 0xE0 == 0xC0 -> 1; first and 0xF0 == 0xE0 -> 2; else -> 3 }
            if (at + more >= end && more > 0) break
            var code = when (more) { 0 -> first; 1 -> first and 0x1F; 2 -> first and 0x0F; else -> first and 0x07 }
            for (next in 1..more) code = (code shl 6) or (data[at + next].toInt() and 0x3F)
            if (code < 0x10000) text[count++] = code.toChar() else { text[count++] = Character.highSurrogate(code); text[count++] = Character.lowSurrogate(code) }
            at += more + 1
        }
        length = count
    }

    override fun get(index: Int) = text[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = String(text, startIndex, endIndex - startIndex)
    override fun toString() = String(text, 0, length)
}

/** Bütün hesapların görünen öğeleri, sırayla. `places` öğenin kendi listesindeki yeri, `bounds` her listenin burada bittiği yerdir. */
internal class Pool private constructor(
    private val packs: List<Packed>, private val bounds: IntArray, private val places: IntArray, private val codes: IntArray,
    /** Birleşmiş kategoriler. */
    val categories: List<String>, private val tables: List<IntArray>,
) : AbstractList<MediaItem>(), RandomAccess {
    private class Kept(val index: Int, val item: MediaItem)
    /** Ekrandaki öğeler her çizimde baştan kurulmasın. */
    private val kept = arrayOfNulls<Kept>(512)

    override val size get() = places.size

    private fun pack(index: Int): Int { var pack = 0; while (index >= bounds[pack]) pack++; return pack }

    fun account(index: Int) = packs[pack(index)].account
    fun category(index: Int) = codes[index]
    fun name(index: Int) = packs[pack(index)].name(places[index])
    fun name(index: Int, into: Letters) = packs[pack(index)].name(places[index], into)
    fun nameHash(index: Int) = packs[pack(index)].nameHash(places[index])
    fun addedAt(index: Int) = packs[pack(index)].addedAt(places[index])
    fun rating(index: Int) = packs[pack(index)].rating(places[index])

    /** Öğelerin türlerinin yazılışı. Aynı yazılış bir kez ayıklanır. */
    fun <T> genres(read: (String) -> T): (Int) -> T? {
        val made = packs.map { pack -> pack.genres.map(read) }
        return { index -> pack(index).let { pack -> made[pack].getOrNull(packs[pack].genreCode(places[index])) } }
    }

    override fun get(index: Int): MediaItem {
        if (index !in places.indices) throw IndexOutOfBoundsException("$index")
        kept[index and 511]?.let { if (it.index == index) return it.item }
        return packs[pack(index)].item(places[index], categories[codes[index]]).also { kept[index and 511] = Kept(index, it) }
    }

    /** Kimliği verilen öğenin yeri, yoksa -1. */
    fun find(id: String): Int {
        for ((number, pack) in packs.withIndex()) {
            val start = pack.account.length
            if (id.length <= start || id[start] != '/' || !id.startsWith(pack.account)) continue
            val own = id.substring(start + 1).toByteArray()
            val table = tables[number]
            var slot = spread(own.hash(0, own.size)) and (table.size - 1)
            while (table[slot] >= 0) { if (pack.isId(places[table[slot]], own, 0, own.size)) return table[slot]; slot = (slot + 1) and (table.size - 1) }
        }
        return -1
    }

    class Builder {
        private val packs = ArrayList<Packed>()
        private val bounds = Ints()
        private val places = Ints(1 shl 10)
        private val codes = Ints(1 shl 10)
        private val tables = ArrayList<IntArray>()

        /** `category` öğenin birleşmiş kategorisini verir, -1 ise öğe alınmaz. Aynı kimlik listede bir kez durur. */
        fun add(pack: Packed, category: (Int) -> Int) {
            val table = IntArray(Integer.highestOneBit(maxOf(pack.size, 1)) * 4) { -1 }
            val own = Ints(pack.size)
            val first = places.size
            for (index in pack.indices) {
                Pace.rest(index)
                val code = category(pack.categoryCode(index))
                if (code < 0) continue
                var slot = spread(pack.idHash(index)) and (table.size - 1)
                var isKnown = false
                while (table[slot] >= 0) { if (pack.isSameId(own[table[slot] - first], index)) { isKnown = true; break }; slot = (slot + 1) and (table.size - 1) }
                if (isKnown) continue
                table[slot] = places.size
                own.add(index); places.add(index); codes.add(code)
            }
            packs += pack; tables += table; bounds.add(places.size)
        }

        /** `moved` verilen kategori sıralarının son hâlidir. */
        fun build(categories: List<String>, moved: IntArray = IntArray(0)) = Pool(packs, bounds.toArray(), places.toArray(), IntArray(codes.size) { moved[codes[it]] }, categories, tables)
    }

    private companion object { fun spread(hash: Int) = (hash * -0x61c88647).let { it xor (it ushr 16) } }
}

/** Havuzdan seçilmiş öğeler. Yalnızca yerleri tutulur. */
internal class Picked(val pool: Pool, val places: IntArray) : AbstractList<MediaItem>(), RandomAccess {
    override val size get() = places.size
    override fun get(index: Int) = pool[places[index]]
}

/** Öğenin listedeki sırası, yoksa -1. On binlerce öğelik listede öğeler kurulmadan bakılır. */
fun List<MediaItem>.placeOf(id: String?): Int = when {
    id == null -> -1
    this is Picked -> pool.find(id).let { if (it < 0) -1 else places.indexOf(it) }
    else -> indexOfFirst { it.id == id }
}

fun List<MediaItem>.has(id: String?) = placeOf(id) >= 0

fun List<MediaItem>.without(ids: Collection<String>): List<MediaItem> = when {
    ids.isEmpty() -> this
    this is Picked -> java.util.BitSet().let { out -> for (id in ids) pool.find(id).let { if (it >= 0) out.set(it) }; Picked(pool, places.filter { !out[it] }.toIntArray()) }
    else -> ids.toHashSet().let { set -> filter { it.id !in set } }
}

fun List<MediaItem>.mixed(random: Random = Random): List<MediaItem> = if (this is Picked) Picked(pool, places.copyOf().also { it.shuffle(random) }) else shuffled(random)

/** Listeye verilen tarihten sonra eklenenler. */
fun List<MediaItem>.addedAfter(date: Long): List<MediaItem> = if (this is Picked) Picked(pool, places.filter { pool.addedAt(it) > date }.toIntArray()) else filter { it.addedAt > date }

/** Kategorilerin bütün öğeleri, her biri bir kez. */
fun List<Catalog.Section>.allItems(): List<MediaItem> {
    val pool = (firstOrNull()?.items as? Picked)?.pool
    if (pool == null || any { (it.items as? Picked)?.pool !== pool }) return flatMap { it.items }.distinctBy { it.id }
    val seen = java.util.BitSet(pool.size)
    val found = Ints(1 shl 10)
    for (section in this) for (place in (section.items as Picked).places) if (!seen[place]) { seen.set(place); found.add(place) }
    return Picked(pool, found.toArray())
}
