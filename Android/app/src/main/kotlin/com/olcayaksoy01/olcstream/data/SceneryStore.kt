package com.olcayaksoy01.olcstream.data

import android.content.Context
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.Scene
import com.olcayaksoy01.olcstream.core.ScenerySource
import com.olcayaksoy01.olcstream.core.lenientJson
import com.olcayaksoy01.olcstream.core.quietly
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** Ekran koruyucunun seçili kaynakları ve günün resimleri. */
class SceneryStore(context: Context) {
    private val preferences = context.getSharedPreferences("ekranKoruyucu", Context.MODE_PRIVATE)
    private val mutableKeys = MutableStateFlow(ScenerySource.entries.associateWith { preferences.getString("anahtar-$it", null).orEmpty() })
    /** Anahtar isteyen kaynakların anahtarları. */
    val keys: StateFlow<Map<ScenerySource, String>> = mutableKeys
    private val mutableSources = MutableStateFlow(ScenerySource.entries.filter { preferences.getBoolean(it.name, true) })
    val sources: StateFlow<List<ScenerySource>> = mutableSources

    fun set(source: ScenerySource, isOn: Boolean) {
        preferences.edit().putBoolean(source.name, isOn).apply()
        mutableSources.value = ScenerySource.entries.filter { if (it == source) isOn else it in mutableSources.value }
    }

    fun setKey(source: ScenerySource, key: String) {
        preferences.edit().putString("anahtar-$source", key.trim()).remove("gun-$source").apply()
        mutableKeys.value += source to key.trim()
    }

    /** Kumandayla uzun anahtar yazılmasın diye uygulamanın klasörüne konan dosya ("unsplash=…") okunur ve silinir. */
    fun takeKeys(folder: File?) {
        val file = File(folder ?: return, KEY_FILE)
        if (!file.isFile) return
        val lines = try { file.readLines() } catch (_: IOException) { return }
        for (line in lines) {
            val source = ScenerySource.entries.firstOrNull { it.keyPage != null && it.name.equals(line.substringBefore('=').trim(), true) } ?: continue
            line.substringAfter('=', "").trim().ifEmpty { null }?.let { setKey(source, it) }
        }
        file.delete()
    }

    /** Kaynak yanıt vermezse eldeki son resimleri kullanılır. */
    suspend fun scenes(): List<Scene> = coroutineScope {
        val day = System.currentTimeMillis() / 86_400_000
        sources.value.map { source -> async(Dispatchers.IO) {
            val saved = preferences.getString("resimler-$source", null)?.let { lenientJson.decodeFromString(ListSerializer(Scene.serializer()), it) }.orEmpty()
            if (saved.isNotEmpty() && preferences.getLong("gun-$source", 0) == day) return@async saved
            val new = quietly { source.scenes(Http, day, mutableKeys.value[source].orEmpty()) }.orEmpty()
            if (new.isNotEmpty()) preferences.edit().putLong("gun-$source", day).putString("resimler-$source", lenientJson.encodeToString(ListSerializer(Scene.serializer()), new)).apply()
            new.ifEmpty { saved }
        } }.awaitAll().flatten().shuffled()
    }

    companion object { const val KEY_FILE = "resim-anahtarlari.txt" }
}
