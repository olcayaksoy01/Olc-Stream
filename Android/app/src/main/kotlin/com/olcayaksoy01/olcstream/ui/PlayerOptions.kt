package com.olcayaksoy01.olcstream.ui
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.core.AccountRecord
import com.olcayaksoy01.olcstream.core.AppLanguage
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.GuideCountry
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.SecureDns
import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.data.Decoder
import com.olcayaksoy01.olcstream.data.Enhance
import com.olcayaksoy01.olcstream.data.LiveOpening
import com.olcayaksoy01.olcstream.data.OwnGuide
import com.olcayaksoy01.olcstream.data.PictureColor
import com.olcayaksoy01.olcstream.data.PlayOptions
import com.olcayaksoy01.olcstream.data.PlayerChoice
import com.olcayaksoy01.olcstream.data.Progress
import com.olcayaksoy01.olcstream.data.Stability
import com.olcayaksoy01.olcstream.data.Strength
import com.olcayaksoy01.olcstream.data.SubtitleStyle
import com.olcayaksoy01.olcstream.data.TextEdge
import com.olcayaksoy01.olcstream.data.TextFamily
import com.olcayaksoy01.olcstream.data.TextGround
import com.olcayaksoy01.olcstream.data.TextPlace
import com.olcayaksoy01.olcstream.data.TextSize
import com.olcayaksoy01.olcstream.data.TextTint
import com.olcayaksoy01.olcstream.data.TextWeight
import com.olcayaksoy01.olcstream.isSmall
import com.olcayaksoy01.olcstream.player.MpvEngine
import com.olcayaksoy01.olcstream.player.Outside
import com.olcayaksoy01.olcstream.player.PictureFit
import com.olcayaksoy01.olcstream.player.PlayState
import com.olcayaksoy01.olcstream.player.Playback
import com.olcayaksoy01.olcstream.player.languageName
import com.olcayaksoy01.olcstream.player.typeface
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Yana kayan seçenekler. Kumandayla da gezilir. */
@Composable
fun <T> Choices(title: String, all: List<T>, selected: T, name: (T) -> String, pick: (T) -> Unit) = Column {
    Text(title, Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(all) { FilterChip(it == selected, { pick(it) }, { Text(name(it), maxLines = 1) }, Modifier.tvFocus(ChipShape)) } }
}

/** Eksi ve artıyla değişen sayı. */
@Composable
fun StepRow(title: String, text: String, value: Int, range: IntRange, step: Int = 1, pick: (Int) -> Unit) = Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(title, Modifier.weight(1f), fontSize = 16.sp)
    FilterChip(false, { pick((value - step).coerceIn(range)) }, { Text("−", fontSize = 18.sp) }, Modifier.tvFocus(ChipShape))
    Text(text, Modifier.padding(horizontal = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
    FilterChip(false, { pick((value + step).coerceIn(range)) }, { Text("+", fontSize = 18.sp) }, Modifier.tvFocus(ChipShape))
}

/** TalkBack gibi bir ekran okuyucu açık. */
val android.content.Context.isSpoken get() = (getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager)?.isTouchExplorationEnabled == true

private enum class OptionPage { Main, Subtitle, Style, Enhance, Cast }

val languages = listOf("" to tr("Yayının kendi seçimi"), "tr" to tr("Türkçe"), "en" to tr("İngilizce"), "de" to tr("Almanca"), "fr" to tr("Fransızca"), "es" to tr("İspanyolca"), "it" to tr("İtalyanca"), "ru" to tr("Rusça"), "ar" to tr("Arapça"))
private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private fun speedName(speed: Float) = if (speed == 1f) tr("Normal") else "${if (speed % 1 == 0f) speed.toInt().toString() else speed.toString().replace('.', ',')}x"

/** Oynatıcının bütün seçimleri. Sayfalar aynı pencerenin içinde açılır, geri tuşu ana sayfaya döner. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionsSheet(app: OlcStreamApp, state: PlayState, onClose: () -> Unit) {
    var page by remember { mutableStateOf(OptionPage.Main) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        BackHandler(page != OptionPage.Main) { page = if (page == OptionPage.Style) OptionPage.Subtitle else OptionPage.Main }
        val focus = remember(page) { PageFocus() }
        CompositionLocalProvider(LocalPageFocus provides focus) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (page != OptionPage.Main) FramedCard(onClick = { page = if (page == OptionPage.Style) OptionPage.Subtitle else OptionPage.Main }, first = true) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null); Text(tr("Geri")) }
                when (page) {
                    OptionPage.Main -> MainOptions(app, state, onClose) { page = it }
                    OptionPage.Subtitle -> SubtitleOptions(app, state) { page = OptionPage.Style }
                    OptionPage.Style -> SubtitleStyleOptions(app)
                    OptionPage.Enhance -> EnhanceOptions(app, state.engine)
                    OptionPage.Cast -> CastOptions(app, onClose)
                }
            }
        }
    }
}

@Composable
private fun MainOptions(app: OlcStreamApp, state: PlayState, onClose: () -> Unit, open: (OptionPage) -> Unit) {
    val playback = app.playback
    val captions by playback.captions.state.collectAsStateWithLifecycle()
    val speed by playback.speed.collectAsStateWithLifecycle()
    val sleep by playback.sleep.collectAsStateWithLifecycle()
    val options by app.library.options.collectAsStateWithLifecycle()
    // Listeler ancak yayın açılınca belli olur, sayfa açıkken de yenilenir.
    val (audio, text) = remember(state.tracks, state.status) { playback.audioTracks to playback.textTracks }
    val subtitle = captions.file ?: captions.selected?.let { languageName(it.language) ?: it.language } ?: text.firstOrNull { it.isSelected }?.label ?: tr("Kapalı")
    CountRow(tr("Altyazı: {1}", subtitle), null, first = true) { open(OptionPage.Subtitle) }
    CountRow("Olc Enhance: " + if (options.enhance.isOn) tr("Açık") else tr("Kapalı"), null) { open(OptionPage.Enhance) }
    if (!LocalIsTv.current) CountRow(tr("Televizyona gönder"), null) { open(OptionPage.Cast) }
    if (state.sources.size > 1) {
        ListTitle(tr("Yayının geldiği hesap"))
        state.sources.forEachIndexed { index, source -> Option(source.label.ifEmpty { tr("Yayın {1}", index + 1) }, index == state.source) { playback.chooseSource(index); onClose() } }
    }
    if (audio.size > 1) {
        ListTitle(tr("Ses"))
        for (track in audio) Option(track.label, track.isSelected) { playback.selectAudio(track.id) }
    }
    state.address?.let { address ->
        // MX Player, VLC, Just Player ve ötekiler: cihazda yüklü olan her oynatıcı.
        val others = remember { playback.outside.players(address) }
        if (others.isNotEmpty()) ListTitle(tr("Başka oynatıcıda aç"))
        for (other in others) CountRow(other.name, null) {
            // Filme kaldığı yerden devam edilir.
            val (position, duration) = playback.time.value
            val watching = state.item?.takeIf { !state.isLive && !state.isFree }?.let { Progress(it, position, duration, System.currentTimeMillis(), state.episode?.season, state.episode?.number, state.episode?.id) }
            playback.stop()
            playback.outside.open(other, address, state.item?.name, watching)
        }
    }
    Choices(tr("Görüntü oranı"), PictureFit.entries, state.fit, { it.title }, playback::setFit)
    if (!state.isLive) Choices(tr("Oynatma hızı"), speeds, speed, ::speedName, playback::setSpeed)
    Choices(tr("Uyku zamanlayıcısı"), listOfNotNull(null, 15, 30, 45, 60, 90, 0.takeIf { !state.isLive }).let { listOf<Int?>(null) + it }, sleep?.let { end -> if (end == Playback.END_OF_ITEM) 0 else ((end - System.currentTimeMillis()) / 60_000).toInt().let { left -> listOf(15, 30, 45, 60, 90).firstOrNull { left < it } } },
        { when (it) { null -> tr("Kapalı"); 0 -> tr("Bitince kapat"); else -> tr("{1} dk", it) } }, playback::sleepIn)
    Text(listOf(state.engine, state.resolution).filter { it.isNotEmpty() }.joinToString("  ·  "), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}

@Composable
private fun SubtitleOptions(app: OlcStreamApp, state: PlayState, openStyle: () -> Unit) {
    val playback = app.playback
    val captions by playback.captions.state.collectAsStateWithLifecycle()
    val own = remember(state.tracks, state.status) { playback.textTracks }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val data = try { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (_: IOException) { null }
        playback.captions.load(uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: tr("Kendi altyazım"), data ?: ByteArray(0))
    }
    CountRow(tr("Altyazı görünümü"), null) { openStyle() }
    if (captions.isOn) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        OutlinedButton({ playback.captions.setDelay(captions.delay - 500) }, Modifier.tvFocus(CircleShape)) { Text(tr("Öne al")) }
        Text(tr("%+.1f sn").format(captions.delay / 1000f), Modifier.weight(1f), textAlign = TextAlign.Center)
        OutlinedButton({ playback.captions.setDelay(captions.delay + 500) }, Modifier.tvFocus(CircleShape)) { Text(tr("Geciktir")) }
    }
    Option(tr("Kapalı"), !captions.isOn && own.none { it.isSelected }) { playback.captions.select(null); playback.selectText(null) }
    for (track in own) Option(track.label, track.isSelected && !captions.isOn) { playback.captions.select(null); playback.selectText(track.id) }
    if (!state.isLive) {
        captions.file?.let { Option(it, true) { } }
        CountRow(tr("Kendi altyazını yükle (SRT, VTT)"), null) { try { picker.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { } }
        for ((language, list) in captions.options.groupBy { it.language }) {
            ListTitle(languageName(language) ?: language)
            list.forEachIndexed { index, option -> Option(option.name.ifEmpty { tr("{1}. altyazı", index + 1) }, option == captions.selected) { playback.selectText(null); playback.captions.select(option) } }
        }
        if (captions.isLoading) Hint(tr("Altyazı alınıyor"))
        captions.message?.let { Hint(it) }
        Hint(tr("İnternetteki altyazılar OpenSubtitles'tan gelir."))
    }
}

@Composable
fun SubtitleStyleOptions(app: OlcStreamApp) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val style = options.subtitle
    fun set(change: SubtitleStyle.() -> SubtitleStyle) = app.library.updateOptions { it.copy(subtitle = it.subtitle.change()) }
    Box(Modifier.fillMaxWidth().height(96.dp).clip(CardShape).background(Color(0xFF3B5B6B)), Alignment.Center) {
        Text(tr("Altyazı böyle görünür"), Modifier.background(Color.Black.copy(alpha = style.ground.alpha), CardShape).padding(horizontal = 8.dp, vertical = 2.dp), color = Color(style.color.color), fontSize = (20 * style.factor).sp,
            fontFamily = remember(style) { FontFamily(style.typeface()) }, fontWeight = FontWeight(style.weight.value))
    }
    ListTitle(tr("Görünüm"))
    Choices(tr("Yazı rengi"), TextTint.entries, style.color, { it.title }) { set { copy(color = it) } }
    Choices(tr("Arka plan"), TextGround.entries, style.ground, { it.title }) { set { copy(ground = it) } }
    StepRow(tr("Yazı boyutu"), if (style.sizes == 0) tr("0 (normal)") else "${style.sizes}", style.sizes, SubtitleStyle.sizeSteps) { set { copy(sizeStep = it) } }
    Choices(tr("Yazı tipi"), TextFamily.entries, style.family, { it.title }) { set { copy(family = it) } }
    Choices(tr("Kalınlık"), TextWeight.entries, style.weight, { it.title }) { set { copy(weight = it) } }
    Choices(tr("Harf kenarı"), TextEdge.entries, style.edge, { it.title }) { set { copy(edge = it) } }
    StepRow(tr("Konum"), style.heights.let { if (it == 0) tr("0 (normal)") else if (it > 0) tr("{1} (yukarı)", it) else tr("{1} (aşağı)", it) }, style.heights, SubtitleStyle.heightSteps) { set { copy(heightStep = it) } }
    CountRow(tr("Görünümü sıfırla"), null) { set { SubtitleStyle(language = language, readsAloud = readsAloud) } }
    ListTitle(tr("Dil ve ses"))
    PickRow(tr("Kendiliğinden aç"), SubtitleStyle.languages.map { it.first }, style.language, { code -> SubtitleStyle.languages.first { it.first == code }.second }) { set { copy(language = it) } }
    SwitchRow(tr("Altyazıyı sesli oku"), style.readsAloud) { set { copy(readsAloud = it) } }
}

@Composable
fun EnhanceOptions(app: OlcStreamApp, engine: String? = null) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val plan = options.enhance
    fun set(change: Enhance.() -> Enhance) = app.library.updateOptions { it.copy(enhance = it.enhance.change()) }
    if (LocalContext.current.isSmall) Hint(tr("Bu cihazın ekran kartı zayıf, açıkken film takılabilir. Takılırsa kapat."))
    SwitchRow("Olc Enhance", plan.isOn) { set { copy(isOn = it) } }
    if (plan.isOn) {
        Choices(tr("Renk iyileştirme"), PictureColor.entries, plan.color, { it.title }) { set { copy(color = it) } }
        if (plan.color != PictureColor.Off) Choices(tr("Renk gücü"), Strength.entries, plan.colorStrength, { it.title }) { set { copy(colorStrength = it) } }
        SwitchRow(tr("Keskinlik artırma"), plan.sharpens) { set { copy(sharpens = it) } }
        if (plan.sharpens) Choices(tr("Keskinlik gücü"), Strength.entries, plan.sharpness, { it.title }) { set { copy(sharpness = it) } }
    }
    Hint(if (!engine.isNullOrEmpty() && engine != "ExoPlayer") tr("Bu yayın {1} ile açık, Olc Enhance yalnızca ExoPlayer'da çalışır.", engine) else tr("Görüntüyü ekran kartı işler, daha çok pil harcar. Yayın takılırsa kapat."))
}

/** Hangi oynatıcıyla açılacağı. */
@Composable
fun PlayersScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val settings by app.library.settings.collectAsStateWithLifecycle()
    fun set(change: PlayOptions.() -> PlayOptions) = app.library.updateOptions { it.change() }
    SettingsPage(tr("Oynatıcı"), navigator) {
        for (choice in PlayerChoice.entries) if (choice != PlayerChoice.Mpv || MpvEngine.isAvailable) Option(choice.title, settings.player == choice, first = choice == settings.player) { app.library.update { it.copy(player = choice) } }
        Hint(tr("Otomatik önce cihazın kendi oynatıcısını (ExoPlayer) dener, açamadığı yayını VLC ile açar. mpv en çok biçimi açar ve altyazıyı en iyi o gösterir. Android'in oynatıcısı en az belleği kullanır, kasan televizyonda onu dene."))
        val others = remember { app.playback.outside.players() }
        if (others.isNotEmpty()) {
            Choices(tr("Film ve dizileri şununla aç"), listOf(Outside.AUTOMATIC, "") + others.map { it.app }, options.outside.takeIf { chosen -> chosen.isEmpty() || others.any { it.app == chosen } } ?: Outside.AUTOMATIC, { id -> if (id == Outside.AUTOMATIC) tr("Otomatik") else others.firstOrNull { it.app == id }?.name ?: "Olc Stream" }) { set { copy(outside = it) } }
            Hint(tr("Otomatik önce Olc Stream'de açar, açamadığı filmi yüklü oynatıcıya verir. Canlı kanallar hep burada açılır, onları yayın açıkken Seçenekler'den başka oynatıcıya verebilirsin."))
        }
    }
}

/** Ayarlar'daki oynatma sayfası. */
@Composable
fun PlayerSettingsScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    val settings by app.library.settings.collectAsStateWithLifecycle()
    fun set(change: PlayOptions.() -> PlayOptions) = app.library.updateOptions { it.change() }
    val isTv = LocalIsTv.current
    SettingsPage(tr("Oynatma ve Canlı TV"), navigator) {
        val look by app.library.look.collectAsStateWithLifecycle()
        var showsNews by remember { mutableStateOf(app.extras.showsNews) }
        SwitchRow(tr("Yeni içerik penceresi"), showsNews) { showsNews = it; app.extras.showsNews = it }
        SwitchRow(tr("Açılış animasyonu"), look.opensWithFilm) { on -> app.library.updateLook { it.copy(opensWithFilm = on) } }

        ListTitle(tr("Oynatıcı"))
        SwitchRow(tr("Oynatıcı düğmeleri alttaki çubukta dursun"), options.barButtons) { set { copy(barButtons = it) } }
        SwitchRow(tr("Jeneriği / özeti atla düğmesi"), options.showsSkip) { set { copy(showsSkip = it) } }
        SwitchRow(tr("Sonraki bölüm düğmesi"), options.showsNext) { set { copy(showsNext = it) } }
        SwitchRow(tr("Önceki bölümlerde"), options.showsRecap) { set { copy(showsRecap = it) } }
        SwitchRow(tr("Sessizde otomatik altyazı"), options.mutedText) { set { copy(mutedText = it) } }
        SwitchRow(tr("Sonraki bölümü otomatik aç"), settings.playsNext) { on -> app.library.update { it.copy(playsNext = on) } }

        ListTitle("Olc Enhance")
        EnhanceOptions(app)

        ListTitle(tr("Pencere ve kilit ekranı"))
        if (!isTv) SwitchRow(tr("Kendiliğinden küçük pencere"), options.window) { set { copy(window = it) } }
        SwitchRow(tr("Ekran kilitliyken ses sürsün"), options.playsLocked) { set { copy(playsLocked = it) } }
        SwitchRow(tr("Radyo öteki sekmelerde de çalsın"), look.radioEverywhere) { on -> app.library.updateLook { it.copy(radioEverywhere = on) } }

        ListTitle(tr("Düğmeler"))
        Choices(tr("Düğmelerin gizlenme süresi"), listOf(2, 3, 4, 6, 10), options.hideAfter, { tr("{1} sn", it) }) { set { copy(hideAfter = it) } }
        Choices(tr("Atlama süresi"), PlayOptions.skips, options.skip, { tr("{1} sn", it) }) { set { copy(skip = it) } }
        if (!isTv) {
            SwitchRow(tr("Oynatıcıyı yatay başlat"), options.landscape) { set { copy(landscape = it) } }
            SwitchRow(tr("Kaydırarak ses ve parlaklık"), options.levels) { set { copy(levels = it) } }
        }

        ListTitle(tr("Ses ve altyazı dili"))
        PickRow(tr("Film ve dizi ses dili"), languages, languages.firstOrNull { it.first == options.audio }, { it!!.second }) { set { copy(audio = it!!.first) } }
        PickRow(tr("Canlı TV ses dili"), listOf("son" to tr("Son seçtiğim")) + languages, (listOf("son" to tr("Son seçtiğim")) + languages).firstOrNull { it.first == options.liveAudio }, { it!!.second }) { set { copy(liveAudio = it!!.first) } }
        PickRow(tr("Canlı TV altyazı"), listOf("" to tr("Kapalı")) + languages.drop(1), (listOf("" to tr("Kapalı")) + languages.drop(1)).firstOrNull { it.first == options.liveText }, { it!!.second }) { set { copy(liveText = it!!.first) } }

        ListTitle(tr("Türler"))
        SwitchRow(tr("Türler menüsünü göster"), look.showsGenres) { on -> app.library.updateLook { it.copy(showsGenres = on) } }

        ListTitle(tr("Bilgi barı"))
        SwitchRow(tr("Film bilgi barını göster"), options.pauseInfo) { set { copy(pauseInfo = it) } }

        ListTitle(tr("Yayın akışı"))
        PickRow(tr("Yayın akışı saati"), (-12..12).toList(), options.guideShift, { if (it == 0) tr("Olduğu gibi") else tr("%+d saat").format(it) }) { set { copy(guideShift = it) } }
        CountRow(tr("Kendi yayın akışı adreslerim (EPG)"), null) { navigator.open(Page.OwnGuide) }

        ListTitle("User-Agent")
        var agent by remember { mutableStateOf(options.agent) }
        Field(agent, { text -> agent = text.filter { it in ' '..'~' }; app.library.updateOptions { it.copy(agent = agent.trim()) } }, tr("User-Agent (isteğe bağlı)"), placeholder = "OlcStream") { }
        Hint(tr("Hesabını verenler özel bir User-Agent istediyse buraya yaz. Yalnızca bir hesap için gerekiyorsa hesabın kendi sayfasına yaz."))

        ListTitle(tr("Canlı TV"))
        Choices(tr("Canlı TV açılışı"), LiveOpening.entries, options.opening, { it.title }) { set { copy(opening = it) } }
        SwitchRow(tr("Kanalı kendiliğinden başlat"), settings.startsChannel) { on -> app.library.update { it.copy(startsChannel = on) } }
        SwitchRow(tr("En iyi hesabı kendisi seçsin"), options.picksBest) { set { copy(picksBest = it) } }

        ListTitle(tr("Ön izleme"))
        SwitchRow(tr("Film ve Dizi'de ön izleme"), options.previews) { set { copy(previews = it) } }
        SwitchRow(tr("Radyoda çalan şarkılar"), options.songs) { set { copy(songs = it) } }
        SwitchRow(tr("Ön izlemelerin sesi"), options.previewSound) { set { copy(previewSound = it) } }
        SwitchRow(tr("Kamera kartlarının sesi"), options.cameraSound) { set { copy(cameraSound = it) } }
        SwitchRow(tr("Radyo sekmesine gelince çalsın"), options.radioStarts) { set { copy(radioStarts = it) } }
        Hint(tr("Kartların geçiş süresi her sayfanın kendi saat düğmesindedir."))

        ListTitle(tr("Tampon"))
        Choices(tr("Oynatma kararlılığı"), Stability.entries, options.stability, { it.title }) { set { with(it) } }
        Choices(tr("Başlangıç tamponu"), PlayOptions.startBuffers, options.startBuffer, { if (it == 0) tr("Yok (en hızlı)") else tr("{1} sn", it) }) { set { withStart(it) } }
        Hint(tr("Kanal açılırken seçtiğin saniye kadar yayın biriktirilir. Kanal daha geç açılır ama internet dalgalanınca daha az donar. İki ayar birbirine bağlıdır."))

        ListTitle(tr("Yayın"))
        SwitchRow(tr("Temiz kanal açılışı (Canlı TV)"), options.cleanOpening) { set { copy(cleanOpening = it) } }
        Choices(tr("Canlı yayın akış formatı"), listOf(false, true), options.hlsFirst, { if (it) "HLS (.m3u8)" else "MPEG-TS (.ts)" }) { set { copy(hlsFirst = it) } }
        Choices(tr("Video kod çözücü"), Decoder.entries, options.decoder, { it.title }) { set { copy(decoder = it) } }
        SwitchRow(tr("Deinterlace filtresi (VLC ile, çok işlem gücü ister)"), options.deinterlaces) { set { copy(deinterlaces = it) } }

        ListTitle(tr("Arayüz"))
        CountRow(tr("Canlı TV bilgi barı: {1}", options.infoBar.title), null) { navigator.open(Page.InfoBars) }
        Choices(tr("EPG vurgu rengi"), listOf<Tint?>(null) + Tint.entries, Tint.entries.firstOrNull { it.id == options.guideColor }, { it?.title ?: tr("Menü rengi") }) { set { copy(guideColor = it?.id.orEmpty()) } }
    }
}

/** DNS sunucusu. */
@Composable
fun ConnectionScreen(app: OlcStreamApp, navigator: Navigator) {
    val options by app.library.options.collectAsStateWithLifecycle()
    var address by remember { mutableStateOf(options.customDns) }
    SettingsPage(tr("DNS sunucusu"), navigator) {
        val dns = SecureDns.of(options.dns)
        for (choice in SecureDns.entries) Option(choice.title, dns == choice, first = dns == choice) { app.library.updateOptions { it.copy(dns = choice.id) } }
        if (dns == SecureDns.Custom) Field(address, { address = it; if (SecureDns.address(it) != null) app.library.updateOptions { old -> old.copy(customDns = it) } }, tr("DoH adresi"), KeyboardType.Uri, "https://ornek.com/dns-query") { }
        Hint(tr("Sunucu adı bulunamayan hesaplarda başka bir DNS dene. VLC ile açılan yayınlar cihazın DNS'ini kullanır."))
    }
}

@Composable
fun OwnGuideScreen(app: OlcStreamApp, navigator: Navigator) {
    val addresses by app.library.guide.addresses.collectAsStateWithLifecycle()
    val notes by app.library.guide.notes.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    fun add() {
        val address = text.trim()
        // Klavyede "Bitti" boş alanda da gelir.
        if (address.isEmpty()) { problem = null; return }
        problem = if (address.toHttpUrlOrNull() == null) tr("Adres http veya https ile başlamalı.") else if (address in addresses) tr("Bu adres zaten ekli.") else null
        if (problem == null) { app.library.guide.set(addresses + address); text = "" }
    }
    SettingsPage(tr("Yayın akışı adresleri"), navigator) {
        CountRow(tr("Ülke seç"), null) { navigator.open(Page.GuideCountries) }
        Hint(tr("Hesabın yayın akışı vermediği kanallarda bu adreslere (XMLTV) sırayla bakılır."))
        addresses.forEachIndexed { index, address ->
            FramedCard {
                Column(Modifier.weight(1f)) {
                    val url = address.toHttpUrlOrNull()
                    Text(GuideCountry.of(address)?.let { "${it.symbol} ${it.name}" } ?: url?.host ?: tr("Adres"), fontWeight = FontWeight.Medium)
                    url?.pathSegments?.lastOrNull()?.takeIf { it.isNotEmpty() }?.let { Hint(it) }
                    GuideNote(notes[address])
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (index > 0) OutlinedButton({ app.library.guide.set(addresses.toMutableList().apply { add(index - 1, removeAt(index)) }) }, Modifier.tvFocus(CircleShape)) { Text(tr("Yukarı al")) }
                OutlinedButton({ app.library.guide.set(addresses - address) }, Modifier.tvFocus(CircleShape)) { Text(tr("Kaldır")) }
            }
        }
        Field(text, { text = it; problem = null }, tr("Yayın akışı adresi"), KeyboardType.Uri, "https://ornek.com/epg.xml.gz", ::add)
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(::add, Modifier.fillMaxWidth().tvFocus(CircleShape), enabled = text.isNotBlank()) { Text(tr("Ekle")) }
        if (addresses.isNotEmpty()) OutlinedButton({ app.library.guide.refreshIfStale(force = true) }, Modifier.fillMaxWidth().tvFocus(CircleShape)) { Text(tr("Şimdi yenile")) }
    }
}

@Composable
private fun GuideNote(note: OwnGuide.Note?) =
    if (note?.isProblem == true) Text(note.text, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.error) else Hint(note?.text ?: tr("İndiriliyor"))

/** Hazır yayın akışları: ülkenin anahtarı açılınca adresi kendiliğinden eklenir. */
@Composable
fun GuideCountriesScreen(app: OlcStreamApp, navigator: Navigator) {
    val guide = app.library.guide
    val addresses by guide.addresses.collectAsStateWithLifecycle()
    val notes by guide.notes.collectAsStateWithLifecycle()
    val others = remember(AppLanguage.current) { GuideCountry.sortedOthers() }
    SettingsPage(tr("Ülke seç"), navigator) {
        @Composable
        fun row(country: GuideCountry, first: Boolean = false) {
            val isOn = country.isIn(addresses)
            FramedCard(onClick = { guide.set(country, !isOn) }, first = first) {
                Text(country.symbol, fontSize = 20.sp)
                Column(Modifier.weight(1f)) {
                    Text(country.name, fontSize = 16.sp)
                    if (isOn) country.addresses.mapNotNull { notes[it] }.let { known -> GuideNote(known.firstOrNull { !it.isProblem } ?: known.firstOrNull()) }
                }
                Switch(isOn, null)
            }
        }
        GuideCountry.turkish.forEachIndexed { index, country -> row(country, first = index == 0) }
        Spacer(Modifier.height(8.dp))
        others.forEach { row(it) }
        Hint(tr("Yalnızca izlediğin ülkeleri aç, her ülke yenilemeyi biraz uzatır. Akışlar herkese açık epgshare01.online sitesinden gelir."))
    }
}

/** Hesapların izlerken ölçülen hızı, görüntüsü ve takılmaları, en iyisi başta. */
@Composable
fun CompareScreen(app: OlcStreamApp, navigator: Navigator) {
    val accounts by app.library.accounts.collectAsStateWithLifecycle()
    val records by app.library.records.collectAsStateWithLifecycle()
    val ranked = remember(accounts, records) { AccountRecord.ranked(accounts.filter { app.library.count(it, MediaKind.Live) > 0 }) { records[it.id] ?: AccountRecord() } }
    val measured = ranked.count { records[it.id]?.isMeasured == true }
    SettingsPage(tr("IPTV karşılaştırması"), navigator) {
        ranked.forEachIndexed { index, account ->
            val record = records[account.id] ?: AccountRecord()
            FramedCard(isSelected = measured > 1 && index == 0) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(account.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        if (measured > 1 && index == 0) Text(tr("En iyisi"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) else if (!record.isMeasured) Hint(tr("Ölçülüyor"))
                    }
                    Row {
                        for ((title, value) in listOf(tr("Açılış") to record.seconds?.let { tr("{1} sn", String.format(AppLanguage.locale, "%.1f", it)) }, tr("Görüntü") to record.picture, tr("Takılma") to record.stalls.takeIf { record.opened > 0 }?.toString(), tr("Açılmayan") to record.failures.takeIf { record.opened + record.failures > 0 }?.toString()))
                            Column(Modifier.weight(1f)) { Hint(title); Text(value ?: "–", Modifier.padding(horizontal = 4.dp), fontWeight = FontWeight.Medium) }
                    }
                }
            }
        }
        Hint(tr("Kanal izledikçe ölçülür, her hesaptan en az {1} kanal açılınca karşılaştırılır. Az takılan önde gelir, sonra hızlı açılan, sonra görüntüsü iyi olan.", AccountRecord.ENOUGH))
        OutlinedButton(app.library::clearRecords, Modifier.fillMaxWidth().tvFocus(CircleShape, first = true)) { Text(tr("Ölçümleri sıfırla")) }
    }
}
