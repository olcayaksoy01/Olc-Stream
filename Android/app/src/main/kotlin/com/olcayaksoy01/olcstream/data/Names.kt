package com.olcayaksoy01.olcstream.data

import android.content.SharedPreferences
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SmartList
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.fromPhoneLists
import com.olcayaksoy01.olcstream.core.removingWords
import com.olcayaksoy01.olcstream.core.withoutTags
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Kullanıcının kanal ve kategorilere verdiği adlar, film ve dizi adlarından gizlediği sözler, elle seçtiği yapım eşleşmeleri ve akıllı
 * listeleri. Yalnızca görünen adlar değişir: kategorinin yeri ve kanalın yayın akışı asıl adından bulunur.
 */
object Names {
    @Serializable data class Match(val id: String, val poster: String? = null)

    private lateinit var preferences: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }
    private val texts = MapSerializer(String.serializer(), String.serializer())
    private val cleaned = LruCache<String, String>(1_000)

    var channels by mutableStateOf(emptyMap<String, String>()); private set
    /** Anahtar bölümün kimliği. */
    var categories by mutableStateOf(emptyMap<String, String>()); private set
    var words by mutableStateOf(emptyList<String>()); private set
    /** Adların başındaki ülke, sonundaki kalite etiketi yazılmaz. */
    var isPlain by mutableStateOf(false); private set
    var matches by mutableStateOf(emptyMap<String, Match>()); private set
    var lists by mutableStateOf(emptyList<SmartList>()); private set

    fun open(preferences: SharedPreferences) {
        this.preferences = preferences
        channels = read("kanalAdlari", texts) ?: emptyMap()
        categories = read("kategoriAdlari", texts) ?: emptyMap()
        words = read("silinecekKelimeler", ListSerializer(String.serializer())) ?: emptyList()
        isPlain = preferences.getBoolean("sadeBasliklar", false)
        matches = read("eslesmeler", MapSerializer(String.serializer(), Match.serializer())) ?: emptyMap()
        lists = read("akilliListeler", ListSerializer(SmartList.serializer())) ?: emptyList()
    }

    private fun <T> read(key: String, type: KSerializer<T>): T? = try { preferences.getString(key, null)?.let { json.decodeFromString(type, it) } } catch (_: SerializationException) { null }
    private fun <T> write(key: String, type: KSerializer<T>, value: T) = preferences.edit().putString(key, json.encodeToString(type, value)).apply()

    fun of(item: MediaItem): String {
        val (words, isLive) = words to (item.kind == MediaKind.Live)
        if (isLive) channels[item.name]?.let { return it }
        if (!isPlain && (isLive || words.isEmpty())) return item.name
        val key = if (isLive) "kanal|${item.name}" else item.name
        return cleaned[key] ?: (if (isLive) item.name else item.name.removingWords(words)).let { if (isPlain) it.withoutTags() else it }.also { cleaned.put(key, it) }
    }

    private fun renamed(old: Map<String, String>, keys: List<String>, name: String, own: String) = if (name.isBlank() || name.trim() == own) old - keys.toSet() else old + keys.associateWith { name.trim() }
    /** Listede tek satırda birleşen öteki hesapların kanalları da aynı adı alır. Boş ad, asıl adı geri getirir. */
    fun rename(items: List<MediaItem>, name: String) { channels = renamed(channels, items.map { it.name }, name, items[0].name); write("kanalAdlari", texts, channels) }
    fun rename(category: String, own: String, name: String) { categories = renamed(categories, listOf(category), name, own); write("kategoriAdlari", texts, categories) }
    fun hide(new: List<String>) { words = new.map { it.trim() }.filter { it.isNotEmpty() }.distinct(); cleaned.evictAll(); write("silinecekKelimeler", ListSerializer(String.serializer()), words) }

    fun plain(isOn: Boolean) { isPlain = isOn; cleaned.evictAll(); preferences.edit().putBoolean("sadeBasliklar", isOn).apply() }

    private fun key(item: MediaItem) = "${item.kind.name.lowercase()}|${item.name}"
    fun match(item: MediaItem): Match? = if (matches.isEmpty()) null else matches[key(item)]
    fun match(items: List<MediaItem>, title: TitleInfo?) {
        matches = if (title == null) matches - items.map(::key).toSet() else matches + items.associate { key(it) to Match(title.id, title.poster) }
        write("eslesmeler", MapSerializer(String.serializer(), Match.serializer()), matches)
    }

    fun save(list: SmartList) = keep(if (lists.any { it.id == list.id }) lists.map { if (it.id == list.id) list else it } else lists + list)
    fun delete(list: SmartList) = keep(lists.filter { it.id != list.id })
    private fun keep(new: List<SmartList>) { lists = new; write("akilliListeler", ListSerializer(SmartList.serializer()), new) }

    /** iPhone yedeğindekiler buradakilere eklenir. `category` kategorinin buradaki kimliğini verir. */
    fun restore(settings: Map<String, Any>, category: (String) -> String) {
        fun map(key: String) = (settings[key] as? Map<*, *>).orEmpty().entries.mapNotNull { (from, to) -> (from as? String)?.let { name -> (to as? String)?.let { name to it } } }.toMap()
        channels = map("kanalAdlari") + channels; write("kanalAdlari", texts, channels)
        categories = map("kategoriAdlari").mapKeys { category(it.key) } + categories; write("kategoriAdlari", texts, categories)
        (settings["silinecekKelimeler"] as? List<*>)?.filterIsInstance<String>()?.let { hide(words + it) }
        (settings["sadeBasliklar"] as? Boolean)?.let(::plain)
        (settings["eslesmeler"] as? ByteArray)?.let { data -> try { json.decodeFromString(MapSerializer(String.serializer(), Match.serializer()), data.decodeToString()) } catch (_: SerializationException) { null } }?.let {
            matches = it + matches; write("eslesmeler", MapSerializer(String.serializer(), Match.serializer()), matches)
        }
        (settings["akilliListeler"] as? ByteArray)?.let { data -> keep((lists + fromPhoneLists(data.decodeToString())).distinctBy { it.id }) }
    }
}

/** Ekranda yazan ad. */
val MediaItem.shownName: String get() = Names.of(this)
/** Eşleşmesi elle seçilen yapımda onun afişi. */
val MediaItem.shownArtwork: String? get() = (if (kind == MediaKind.Live) null else Names.match(this)?.poster) ?: artwork
val Catalog.Section.shownTitle: String get() = Names.categories[id] ?: title
