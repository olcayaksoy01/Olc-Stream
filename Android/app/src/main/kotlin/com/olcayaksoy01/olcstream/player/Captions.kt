package com.olcayaksoy01.olcstream.player

import com.olcayaksoy01.olcstream.core.tr

import android.content.Context
import android.speech.tts.TextToSpeech
import com.olcayaksoy01.olcstream.core.Cue
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.SubtitleDirectory
import com.olcayaksoy01.olcstream.core.SubtitleFile
import com.olcayaksoy01.olcstream.core.SubtitleOption
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.quietly
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CaptionState(
    val options: List<SubtitleOption> = emptyList(), val selected: SubtitleOption? = null, val cues: List<Cue> = emptyList(), /** Kullanıcının kendi dosyası. */ val file: String? = null,
    /** Artı değer yazıyı geciktirir, milisaniye. */ val delay: Long = 0, val isLoading: Boolean = false, val message: String? = null,
) {
    val isOn get() = cues.isNotEmpty()
    fun at(position: Long) = if (cues.isEmpty()) null else SubtitleFile.at(cues, position - delay)
}

/** Açık film veya bölümün internetten ya da dosyadan gelen altyazısı. */
class Captions(private val context: Context, private val scope: CoroutineScope, private val find: suspend (MediaItem) -> TitleInfo?, private val style: () -> com.olcayaksoy01.olcstream.data.SubtitleStyle) {
    private val mutableState = MutableStateFlow(CaptionState())
    val state: StateFlow<CaptionState> = mutableState
    private var work: Job? = null
    private var language: String? = null
    private val directory = SubtitleDirectory()

    /** Yeni içerik açılınca eskisinin yazıları kalkar, dil seçimi sonraki bölümde de geçerlidir. */
    fun open(item: MediaItem, season: Int?, episode: Int?) {
        work?.cancel()
        silence()
        mutableState.value = CaptionState()
        if (item.kind == MediaKind.Live) return
        val wanted = language ?: style().language.ifEmpty { null }
        mutableState.value = CaptionState(isLoading = true)
        work = scope.launch {
            val imdb = quietly { find(item) }?.id?.takeIf { it.startsWith("tt") }
            if (imdb == null) { mutableState.value = CaptionState(message = tr("Bu içeriğin hangi film veya dizi olduğu bulunamadı.")); return@launch }
            try {
                val found = directory.options(imdb, season, episode)
                mutableState.update { it.copy(options = found, isLoading = false, message = if (found.isEmpty()) tr("Altyazı bulunamadı.") else null) }
                found.firstOrNull { it.language == wanted }?.let { load(it) }
            } catch (error: SourceException) { mutableState.update { it.copy(isLoading = false, message = error.message) } }
        }
    }

    fun select(option: SubtitleOption?) {
        work?.cancel()
        silence()
        language = option?.language ?: ""
        mutableState.update { it.copy(selected = null, cues = emptyList(), file = null, delay = 0, message = null, isLoading = false) }
        if (option != null) work = scope.launch { load(option) }
    }

    private suspend fun load(option: SubtitleOption) {
        mutableState.update { it.copy(selected = option, isLoading = true) }
        try { directory.load(option).let { cues -> mutableState.update { it.copy(cues = cues, isLoading = false) } } } catch (error: SourceException) {
            mutableState.update { it.copy(selected = null, isLoading = false, message = tr("Altyazı indirilemedi. Başka birini dene.")) }
        }
    }

    fun load(name: String, data: ByteArray) {
        val cues = SubtitleFile.read(data)
        work?.cancel()
        mutableState.update { if (cues.isEmpty()) it.copy(message = tr("Bu dosya okunamadı. SRT veya VTT seç.")) else it.copy(selected = null, cues = cues, file = name, delay = 0, isLoading = false, message = null) }
    }

    fun setDelay(value: Long) = mutableState.update { it.copy(delay = value.coerceIn(-60_000, 60_000)) }

    private var voice: TextToSpeech? = null
    private var isReady = false
    private var spoken: String? = null

    /** Altyazıyı sesli okur. Ayar kapalıyken ses motoru hiç açılmaz. */
    fun read(text: String?) {
        if (text == spoken) return
        spoken = text
        if (text == null || !style().readsAloud) return
        val code = mutableState.value.selected?.language ?: "tur"
        val voice = voice ?: TextToSpeech(context) { status -> isReady = status == TextToSpeech.SUCCESS }.also { voice = it }
        if (!isReady) return
        voice.language = Locale.forLanguageTag(if (code == "eng") "en" else if (code == "tur") "tr" else code)
        voice.speak(text.replace('\n', ' '), TextToSpeech.QUEUE_FLUSH, null, "altyazi")
    }

    fun silence() { spoken = null; voice?.stop() }
}
