package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.content.Context
import com.olcayaksoy01.olcstream.core.GuideCountry
import com.olcayaksoy01.olcstream.core.GuideFile
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.SourceException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kullanıcının kendi yayın akışı adresleri (XMLTV). Hesabın akış vermediği kanallarda sırayla bakılır. */
class OwnGuide(context: Context, private val library: Library) {
    private val folder = context.filesDir
    private val cache = context.cacheDir
    // Adreste kullanıcı adı ve parola bulunabilir.
    private val vault = Vault(File(folder, "akislar"))
    private val mutableAddresses = MutableStateFlow<List<String>>(emptyList())
    val addresses: StateFlow<List<String>> = mutableAddresses
    /** Adresin verdiği kanal sayısı veya sorunu. */
    class Note(val text: String, val isProblem: Boolean)
    val notes = MutableStateFlow<Map<String, Note>>(emptyMap())
    private val guides = HashMap<String, GuideFile>()
    private val asked = HashSet<String>()
    private var work: Job? = null

    init { library.scope.launch { mutableAddresses.value = withContext(Dispatchers.IO) { vault.read() }?.lines()?.filter { it.isNotEmpty() }.orEmpty(); refreshIfStale() } }

    fun set(addresses: List<String>) {
        val old = mutableAddresses.value
        mutableAddresses.value = addresses
        val removed = old - addresses.toSet()
        guides.keys -= removed.toSet()
        asked -= removed.toSet()
        notes.update { it - removed.toSet() }
        library.scope.launch(Dispatchers.IO) { vault.write(addresses.joinToString("\n")); removed.forEach { file(it).delete() } }
        if (addresses.any { it !in old }) refreshIfStale()
    }

    fun set(country: GuideCountry, isOn: Boolean) = set(mutableAddresses.value.let { if (isOn) country.addedTo(it) else it - country.addresses.toSet() })

    private fun file(address: String) = File(cache, "akis-${address.hashCode()}")

    fun refreshIfStale(force: Boolean = false) {
        if (work?.isActive == true || mutableAddresses.value.isEmpty()) return
        val age = library.options.value.guideHours.let { if (it == 0) 24 else it } * 3_600_000L
        asked.clear()
        work = library.scope.launch {
            // İndirme sürerken eklenen adres de sırasını alır.
            while (true) {
                val address = mutableAddresses.value.firstOrNull { it !in asked } ?: break
                asked += address
                val file = file(address)
                val isStale = force || System.currentTimeMillis() - file.lastModified() > age
                if (!isStale && address in guides) continue
                val note = try {
                    val guide = withContext(Dispatchers.IO) {
                        if (isStale) download(address, file)
                        file.inputStream().use { GuideFile.read(it) }
                    }
                    // İndirilirken silinmiş olabilir.
                    if (address !in mutableAddresses.value) continue
                    guides[address] = guide
                    Note(tr("{1} kanal", guide.channels), false)
                } catch (error: SourceException) { Note(error.message.orEmpty(), true) } catch (_: IOException) { Note(tr("Yayın akışı okunamadı."), true) }
                if (address in mutableAddresses.value) notes.update { it + (address to note) }
            }
        }
    }

    private suspend fun download(address: String, file: File) {
        val part = File(cache, file.name + "-yeni")
        try {
            Http.fetch(address) { stream -> part.outputStream().use { GuideFile.copy(stream, it) } }
            part.renameTo(file)
        } finally { part.delete() }
    }

    fun programmes(channel: MediaItem): List<Programme> {
        val now = System.currentTimeMillis() / 1000
        return mutableAddresses.value.firstNotNullOfOrNull { guides[it]?.of(channel)?.ifEmpty { null } }.orEmpty().filter { it.end > now }.take(12)
    }
}
