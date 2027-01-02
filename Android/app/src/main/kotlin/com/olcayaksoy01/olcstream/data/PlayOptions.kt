package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr
import com.olcayaksoy01.olcstream.core.CardPace
import com.olcayaksoy01.olcstream.core.CardSection
import com.olcayaksoy01.olcstream.core.Recents
import com.olcayaksoy01.olcstream.player.Outside
import kotlinx.serialization.Serializable

enum class Stability(val title: String, val seconds: Int) { Low(tr("Düşük gecikme"), 1), Normal(tr("Normal"), 0), High(tr("Yüksek (10 sn)"), 10), Highest(tr("En yüksek (30 sn)"), 30) }
enum class Decoder(val title: String) { Automatic(tr("Otomatik (önerilen)")), Hardware(tr("Donanım")), Software(tr("Yazılım (VLC)")) }
/** Listeler kendiliğinden yenilenmez. */
const val MANUAL_REFRESH = -1

enum class LiveOpening(val id: String, val title: String) { Home("home", tr("Ana ekran")), LastCategory("lastCategory", tr("Son kategori")), FirstCategory("firstCategory", tr("İlk kategori")), LastChannel("lastChannel", tr("Son izlenen kanal")), Favorites("favorites", tr("Favoriler")) }

enum class PictureColor(val title: String, val contrast: Float, val saturation: Float) { Off(tr("Kapalı"), 0f, 0f), Natural(tr("Doğal"), 0.05f, 0.15f), Dynamic(tr("Dinamik"), 0.08f, 0.28f), Cinema(tr("Sinema"), 0.06f, -0.05f) }
enum class Strength(val title: String, val factor: Float) { Light(tr("Hafif"), 0.5f), Clear(tr("Belirgin"), 1f), Strong(tr("Güçlü"), 1.6f), Maximum(tr("Maksimum"), 2.2f) }

/** Olc Enhance. Görüntü ExoPlayer'dayken ekran kartında işlenir. */
@Serializable
data class Enhance(val isOn: Boolean = false, val color: PictureColor = PictureColor.Natural, val colorStrength: Strength = Strength.Clear, val sharpens: Boolean = true, val sharpness: Strength = Strength.Light)

enum class TextTint(val title: String, val color: Long) { White(tr("Beyaz"), 0xFFFFFFFF), Yellow(tr("Sarı"), 0xFFFFE34D), Green(tr("Yeşil"), 0xFF5DF08A), Cyan(tr("Camgöbeği"), 0xFF5DEBFF) }
enum class TextGround(val title: String, val alpha: Float) { Clear(tr("Yok"), 0f), Light(tr("Hafif"), 0.25f), Translucent(tr("Yarı saydam"), 0.5f), Dark(tr("Koyu"), 0.75f), Solid(tr("Siyah"), 1f) }
enum class TextSize(val title: String, val factor: Float) { Small(tr("Küçük"), 0.8f), Medium(tr("Orta"), 1f), Large(tr("Büyük"), 1.3f), Huge(tr("Çok büyük"), 1.65f) }
enum class TextWeight(val title: String, val value: Int) { Light(tr("İnce"), 300), Regular(tr("Normal"), 400), Semibold(tr("Kalın"), 600), Heavy(tr("Çok kalın"), 800) }
enum class TextFamily(val title: String) { Standard(tr("Standart")), Rounded(tr("Yuvarlak")), Serif(tr("Kitap")), Monospaced(tr("Daktilo")) }
enum class TextEdge(val title: String) { None(tr("Yok")), Shadow(tr("Gölge")), Outline(tr("Çerçeve")) }
enum class TextPlace(val title: String, val bottom: Int) { Low(tr("Altta"), 24), Middle(tr("Biraz yukarıda"), 56), High(tr("Yukarıda"), 96) }

@Serializable
data class SubtitleStyle(
    val color: TextTint = TextTint.White, val ground: TextGround = TextGround.Translucent, val size: TextSize = TextSize.Medium, val weight: TextWeight = TextWeight.Semibold,
    val family: TextFamily = TextFamily.Standard, val edge: TextEdge = TextEdge.Shadow, val place: TextPlace = TextPlace.Low,
    /** Film açılınca kendiliğinden gelecek dil: "tur", "eng" veya boş. */
    val language: String = "", val readsAloud: Boolean = false,
    /** Boyut ve yükseklik adım adım seçilir, seçilmediyse eski seçimden (`size`, `place`) bulunur. */ val sizeStep: Int? = null, val heightStep: Int? = null,
) {
    val sizes get() = sizeStep ?: when (size) { TextSize.Small -> -2; TextSize.Medium -> 0; TextSize.Large -> 4; TextSize.Huge -> 7 }
    val heights get() = heightStep ?: when (place) { TextPlace.Low -> 0; TextPlace.Middle -> 4; TextPlace.High -> 9 }
    val factor get() = 1 + sizes / 10f
    val bottom get() = 24 + 8 * heights

    companion object {
        val sizeSteps = -5..10
        val heightSteps = -3..20
        val languages = listOf("" to tr("Kapalı"), "tur" to tr("Türkçe"), "eng" to tr("İngilizce"), "ger" to tr("Almanca"), "spa" to tr("İspanyolca"), "por" to tr("Portekizce"), "rus" to tr("Rusça"), "bul" to tr("Bulgarca"), "ara" to tr("Arapça"), "fre" to tr("Fransızca"), "ita" to tr("İtalyanca"))
    }
}

/** Oynatıcının ayrıntılı ayarları. */
/** Tam ekrandaki kanal bilgisinin görünümü. */
enum class InfoBar(val title: String) { Simple(tr("Sade")), Flow(tr("Akış")), Corner(tr("Köşe")), Panel(tr("Panel")) }

@Serializable
data class PlayOptions(
    val stability: Stability = Stability.Normal, val decoder: Decoder = Decoder.Automatic, val deinterlaces: Boolean = false, val hlsFirst: Boolean = false,
    /** Film ve diziler yüklü bu uygulamayla açılır (paket adı), boşsa yalnızca burada. */ val outside: String = Outside.AUTOMATIC,
    /** Kanal açılırken biriktirilen saniye, 0 kararlılığa bırakır. */ val startBuffer: Int = 0,
    val skip: Int = 10, val hideAfter: Int = 4, val opening: LiveOpening = LiveOpening.Home, val lastSection: String? = null,
    /** Ekran kilitlenince veya uygulamadan çıkınca ses sürsün. */
    val playsLocked: Boolean = false, val window: Boolean = true, val landscape: Boolean = false, val levels: Boolean = true,
    /** Ses dili: "" yayının seçimi, "son" en son seçilen. */
    val audio: String = "tr", val liveAudio: String = "son", val lastAudio: String = "tr", /** Canlıda altyazı dili, boşsa kapalı. */ val liveText: String = "",
    val showsSkip: Boolean = true, val showsRecap: Boolean = true, val showsNext: Boolean = true, val pauseInfo: Boolean = true,
    val guideShift: Int = 0, /** 0: her açılışta, [MANUAL_REFRESH]: yalnızca elle. */ val refreshHours: Int = 0, val guideHours: Int = 12, /** Son izlenen kanallar bu kadar saat sonra silinir, 0 kapalı. */ val recentHours: Int = 48, val filmHours: Int = 0, val seriesHours: Int = 0,
    /** Sunuculara bildirilen oynatıcı adı, boşsa uygulamanınki. `agents`: hesaba özel. */
    val agent: String = "", val agents: Map<String, String> = emptyMap(),
    val dns: String = "", val customDns: String = "", /** En iyi ölçülen hesap önce denenir. */ val picksBest: Boolean = true,
    /** Kanal değişirken ilk bozuk kareler gösterilmez. */ val cleanOpening: Boolean = true, /** Ses sıfıra inince altyazı açılır. */ val mutedText: Boolean = false,
    /** Oynatma düğmeleri ortada değil, alttaki çubukta durur. */ val barButtons: Boolean = false, /** Yayın akışının rengi, boşsa menü rengi. */ val guideColor: String = "", val infoBar: InfoBar = InfoBar.Flow,
    val previews: Boolean = true, val previewSound: Boolean = false, val cameraSound: Boolean = false, /** Radyo sekmesine gelince son dinlenen çalar. */ val radioStarts: Boolean = true, /** Kartların geçiş süreleri, bölümün kimliğine göre. */ val cardPaces: Map<String, Int> = emptyMap(), /** Kartlar karışık gelir. Seçilmediyse yalnızca televizyonun radyosunda açıktır. */ val cardsShuffled: Boolean? = null, val songs: Boolean = true,
    /** Dizinin kimliği ve o dizide en son seçilen ses dili. */ val seriesAudio: Map<String, String> = emptyMap(),
    /** Ekran okuyucu açıkken oynatıcının düğmeleri gizlenmez. */ val spokenControls: Boolean = true, /** Hesap eklenince kategoriler sorulur. */ val asksCategories: Boolean = false,
    val screens: Int = 2, val enhance: Enhance = Enhance(), val subtitle: SubtitleStyle = SubtitleStyle(),
) {
    /** Açılışta biriktirilen yayın. Kararlılık ve başlangıç tamponu birbirine bağlıdır. */
    val waitSeconds get() = if (startBuffer > 0) startBuffer else stability.seconds

    fun with(stability: Stability) = copy(stability = stability, startBuffer = if (stability.seconds >= 10) stability.seconds else 0)

    fun withStart(seconds: Int) = copy(startBuffer = seconds, stability = when { seconds >= 20 -> Stability.Highest; seconds >= 10 -> Stability.High; seconds > 0 -> Stability.Normal; else -> Stability.Low })

    /** Kameraların sesi ayrıdır, film ya da kanal kartını susturmak onları etkilemez. */
    fun hasSound(section: CardSection) = if (section == CardSection.Camera) cameraSound else previewSound
    fun withSound(section: CardSection, isOn: Boolean) = if (section == CardSection.Camera) copy(cameraSound = isOn) else copy(previewSound = isOn)

    fun isShuffled(section: CardSection, isTv: Boolean) = cardsShuffled ?: (isTv && section == CardSection.Radio)

    fun pace(section: CardSection) = cardPaces[section.id] ?: CardPace.RANDOM

    fun audioLanguage(isLive: Boolean) = (if (isLive) liveAudio else audio).let { if (it == "son") lastAudio else it }

    /** iPhone yedeğindeki seçimler. Cihaza bağlı olanlar (çözücü, tampon, görüntü işleme) alınmaz. */
    fun restored(settings: Map<String, Any>): PlayOptions {
        fun text(key: String) = settings[key] as? String
        fun number(key: String) = (settings[key] as? Number)?.toInt()
        fun switch(key: String, old: Boolean) = when (val value = settings[key]) { is Boolean -> value; is Number -> value.toInt() != 0; else -> old }
        // iPhone'daki kimlikler küçük harfle başlar.
        fun <T : Enum<T>> pick(key: String, all: List<T>, old: T) = text(key)?.let { name -> all.firstOrNull { it.name.equals(name, ignoreCase = true) } } ?: old
        return copy(
            hlsFirst = text("yayinBicimi")?.let { it == "hls" } ?: hlsFirst, skip = number("atlamaSuresi")?.takeIf { it in skips } ?: skip, hideAfter = number("bilgiSuresi")?.coerceIn(2, 10) ?: hideAfter,
            opening = text("canliAcilis")?.let { id -> LiveOpening.entries.firstOrNull { it.id == id } } ?: opening,
            window = switch("kucukPencereKendiliginden", window), landscape = switch("yatayBaslat", landscape), levels = switch("kenarKaydirma", levels),
            audio = text("sesDili") ?: audio, liveAudio = text("canliSesDili") ?: liveAudio, showsSkip = switch("jenerikDugmesi", showsSkip), showsRecap = switch("oncekiBolumlerde", showsRecap),
            showsNext = switch("sonrakiBolumDugmesi", showsNext), infoBar = InfoBar.entries.firstOrNull { it.name.equals(text("bilgiCubugu"), true) } ?: infoBar, guideShift = number("yayinAkisiKaydirma")?.coerceIn(-12, 12) ?: guideShift,
            refreshHours = number("yenilemeSaati")?.takeIf { it >= MANUAL_REFRESH } ?: refreshHours, guideHours = number("yayinAkisiYenileme")?.takeIf { it >= 0 } ?: guideHours,
            recentHours = number("sonKanallarSaati")?.takeIf { it in Recents.hours } ?: recentHours, filmHours = number("sonFilmlerSaati")?.takeIf { it in Recents.hours } ?: filmHours,
            cardsShuffled = if ("kartlarKarisik" in settings) switch("kartlarKarisik", false) else cardsShuffled,
            cardPaces = cardPaces + CardPace.read(text("kartSureleri").orEmpty()),
            seriesHours = number("sonDizilerSaati")?.takeIf { it in Recents.hours } ?: seriesHours,
            cleanOpening = switch("temizAcilis", cleanOpening), mutedText = switch("sessizdeAltyazi", mutedText), previews = switch("filmOnIzleme", previews), previewSound = switch("onIzlemeSesi", previewSound), cameraSound = switch("kameraKartSesi", cameraSound), songs = switch("radyoSarkilari", songs),
            pauseInfo = switch("durduruncaBilgi", pauseInfo), spokenControls = switch("voiceOverDugmeleri", spokenControls), asksCategories = switch("kategoriSor", asksCategories),
            agent = text("ozelUserAgent") ?: agent, dns = text("dns") ?: dns, customDns = text("dnsOzelAdres") ?: customDns,
            enhance = enhance.copy(color = pick("iyilestirmeRenk", PictureColor.entries, enhance.color), colorStrength = pick("canliIyilestirmeGucu", Strength.entries, enhance.colorStrength),
                sharpens = switch("iyilestirmeKeskinlik", enhance.sharpens), sharpness = pick("iyilestirmeKeskinlikGucu", Strength.entries, enhance.sharpness)),
            subtitle = subtitle.copy(
                color = pick("altyaziRengi", TextTint.entries, subtitle.color), ground = pick("altyaziZemini", TextGround.entries, subtitle.ground), size = pick("altyaziBoyutu", TextSize.entries, subtitle.size),
                weight = pick("altyaziKalinligi", TextWeight.entries, subtitle.weight), family = pick("altyaziYazisi", TextFamily.entries, subtitle.family), edge = pick("altyaziKenari", TextEdge.entries, subtitle.edge),
                place = pick("altyaziKonumu", TextPlace.entries, subtitle.place), language = text("altyaziDili") ?: subtitle.language,
                sizeStep = number("altyaziBoyutAdimi")?.coerceIn(SubtitleStyle.sizeSteps) ?: subtitle.sizeStep, heightStep = number("altyaziKonumAdimi")?.coerceIn(SubtitleStyle.heightSteps) ?: subtitle.heightStep))
    }

    companion object {
        val skips = listOf(5, 10, 15, 30, 60)
        val startBuffers = listOf(0, 3, 5, 10, 20, 30)
    }
}
