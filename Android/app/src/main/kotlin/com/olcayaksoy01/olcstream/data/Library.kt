package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import com.olcayaksoy01.olcstream.core.Account
import com.olcayaksoy01.olcstream.core.AccountRecord
import com.olcayaksoy01.olcstream.core.AccountStatus
import com.olcayaksoy01.olcstream.core.Catalog
import com.olcayaksoy01.olcstream.core.CatalogFile
import com.olcayaksoy01.olcstream.core.Category
import com.olcayaksoy01.olcstream.core.ChildTime
import com.olcayaksoy01.olcstream.core.ChosenDns
import com.olcayaksoy01.olcstream.core.ConnectionSpot
import com.olcayaksoy01.olcstream.core.Details
import com.olcayaksoy01.olcstream.core.FilmFeed
import com.olcayaksoy01.olcstream.core.Front
import com.olcayaksoy01.olcstream.core.Gathered
import com.olcayaksoy01.olcstream.core.HomeDesign
import com.olcayaksoy01.olcstream.core.Http
import com.olcayaksoy01.olcstream.core.IconPace
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.M3u
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.MediaServer
import com.olcayaksoy01.olcstream.core.Pace
import com.olcayaksoy01.olcstream.core.PageSpot
import com.olcayaksoy01.olcstream.core.Palette
import com.olcayaksoy01.olcstream.core.PhoneBackup
import com.olcayaksoy01.olcstream.core.PlayerSpot
import com.olcayaksoy01.olcstream.core.Profile
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.Quiet
import com.olcayaksoy01.olcstream.core.QuietKey
import com.olcayaksoy01.olcstream.core.RadioStation
import com.olcayaksoy01.olcstream.core.RawCatalog
import com.olcayaksoy01.olcstream.core.Recents
import com.olcayaksoy01.olcstream.core.ScreenDesign
import com.olcayaksoy01.olcstream.core.SecureDns
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.Xtream
import com.olcayaksoy01.olcstream.core.categoryKey
import com.olcayaksoy01.olcstream.core.mixed
import com.olcayaksoy01.olcstream.core.placeOf
import com.olcayaksoy01.olcstream.core.unhurried
import com.olcayaksoy01.olcstream.core.without
import com.olcayaksoy01.olcstream.isSmall
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

/** Yarım kalan film veya bölüm. Dizide `item` dizinin kendisidir. */
@Serializable
data class Progress(
    val item: MediaItem, val position: Long, val duration: Long, val watchedAt: Long,
    val season: Int? = null, val episode: Int? = null, val episodeId: Int? = null,
) {
    val fraction get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    /** Jenerikte bırakılan bitmiş sayılır. */
    val isFinished get() = duration > 0 && position > duration * 0.95
}

@Serializable
private data class Mark(val key: String, val at: Long)
fun markKey(item: MediaItem, season: Int?, episode: Int?) = if (episode == null) item.id else "${item.id}#${season}x$episode"

enum class PlayerChoice(val title: String) { Automatic(tr("Otomatik")), Exo("ExoPlayer"), Vlc("VLC"), Mpv("mpv"), System(tr("Android'in oynatıcısı")) }
enum class ThemeMode(val title: String, val phone: String) { System(tr("Cihazdaki gibi"), "telefon"), Night(tr("23:00-06:00 arası koyu"), "gece"), Light(tr("Açık"), "acik"), Dark(tr("Koyu"), "koyu") }
enum class TextStyle(val title: String, val phone: String) { Standard(tr("Standart"), "standart"), Rounded(tr("Yuvarlak"), "yuvarlak"), Serif(tr("Klasik"), "klasik"), Mono(tr("Daktilo"), "daktilo") }
enum class TextScale(val title: String, val phone: String, val factor: Float) { Small(tr("Küçük"), "kucuk", 0.88f), Medium(tr("Orta"), "orta", 1f), Large(tr("Büyük"), "buyuk", 1.16f) }
enum class PosterSize(val title: String, val phone: String, val width: Int) { Small(tr("Küçük"), "kucuk", 108), Medium(tr("Normal"), "orta", 136), Large(tr("Büyük"), "buyuk", 172) }

/** Görünüm ayarlarının sonradan eklenenleri. Simge adları `iconPictures` içindekilerdir. */
@Serializable
data class Look(
    val text: TextStyle = TextStyle.Standard, val scale: TextScale = TextScale.Medium, val posters: PosterSize = PosterSize.Medium, val episodesAcross: Boolean = false,
    val icon: String = "mor", val iconAlwaysDark: Boolean = false, val shufflesIcon: Boolean = false, val skippedIcons: Set<String> = emptySet(), val iconDay: Long = 0,
    /** `shufflesIcon` açıkken: rastgele yerine sayfadaki sırayla, kaç saatte bir ve en son ne zaman. */
    /** Simgeye basılı tutunca çıkanlar, boşsa ilk hâli. */ val iconMenu: List<String>? = null,
    val iconsInOrder: Boolean = false, val iconHours: Int = 24, val iconChangedAt: Long = 0,
    /** Televizyonda: iPhone'daki "Televizyona gönder" listesinde görünür. */ val receives: Boolean = true,
    /** Televizyonun ana ekranına içerik gönderilir. */ val fillsHome: Boolean = true,
    /** Televizyonda uygulama açıkken beş dakika tuşa basılmazsa ekran koruyucu çıkar. */ val rests: Boolean = true,
    val opensWithFilm: Boolean = true, val showsGenres: Boolean = true, val clock: Boolean = true, val playerWeather: Boolean = true, val date: Boolean = true, val pageSpot: PageSpot = PageSpot.Hidden, val playerSpot: PlayerSpot = PlayerSpot.Automatic, val radioEverywhere: Boolean = true,
    val home: HomeDesign = HomeDesign.Standard, /** Tema ya da arka plan renginin kimliği, boşsa uygulamanın kendi renkleri. */ val palette: String = "",
    /** Canlı, Film ve Dizi ekranları. */ val screen: ScreenDesign = ScreenDesign.Standard,
    /** Arayüz: Canlı, Film ve Dizi iki sütun klasör, ana sayfanın menüsü sol üstte. */ val isClassic: Boolean = false,
    /** İzlerken hesabın "1 / 2" bağlantı bilgisi. */ val connections: Boolean = false, val connectionSpot: ConnectionSpot = ConnectionSpot.TopStart,
) {
    /** Seçilen simgenin kendisi, "her zaman koyu" açıksa koyu hâli. */
    val shownIcon get() = if (iconAlwaysDark && !icon.startsWith("tema_")) icon + "_koyu" else icon

    /** Klasik arayüzde ekran tasarımı geçersizdir. */
    val shownScreen get() = if (isClassic) ScreenDesign.Standard else screen

    val iconMode get() = if (iconsInOrder) IconPace.Mode.InOrder else IconPace.Mode.Random

    fun restored(settings: Map<String, Any>): Look {
        fun text(key: String) = (settings[key] as? String)?.ifEmpty { null }
        fun switch(key: String, old: Boolean) = when (val value = settings[key]) { is Boolean -> value; is Number -> value.toInt() != 0; else -> old }
        return copy(
            text = TextStyle.entries.firstOrNull { it.phone == text("yaziStili") } ?: this.text, scale = TextScale.entries.firstOrNull { it.phone == text("yaziBoyutu") } ?: scale,
            posters = PosterSize.entries.firstOrNull { it.phone == text("afisBoyutu") } ?: posters, episodesAcross = text("bolumDuzeni")?.let { it == "yatay" } ?: episodesAcross,
            icon = text("simgeTemasi")?.let { "tema_$it" } ?: text("simgeRengi") ?: icon, iconAlwaysDark = switch("simgeHepKoyu", iconAlwaysDark), shufflesIcon = switch("simgeHerGun", shufflesIcon),
            skippedIcons = text("simgeKarisikDisi")?.split(',')?.toSet() ?: skippedIcons, opensWithFilm = switch("acilisAnimasyonu", opensWithFilm),
            connections = switch("baglantiBilgisi", connections), connectionSpot = ConnectionSpot.entries.firstOrNull { it.phone == text("baglantiYeri") } ?: connectionSpot,
            isClassic = text("arayuz")?.let { it == "klasik" } ?: isClassic,
            clock = switch("yayindaSaat", clock), date = switch("saatYanindaTarih", date),
            pageSpot = PageSpot.entries.firstOrNull { it.phone == text("havaSayfaYeri") } ?: pageSpot, playerSpot = PlayerSpot.entries.firstOrNull { it.phone == text("havaYayinYeri") } ?: playerSpot, radioEverywhere = switch("radyoHerSekmede", radioEverywhere),
            palette = (settings["tema"] as? String)?.let { Palette.find(it).id } ?: palette,
            home = HomeDesign.entries.firstOrNull { it.phone == text("anaSayfaTasarimi") } ?: home,
            screen = ScreenDesign.entries.firstOrNull { it.phone == text("ekranTasarimi") } ?: screen,
            iconMenu = (settings["simgeMenusu"] as? List<*>)?.filterIsInstance<String>() ?: iconMenu,
            iconHours = (settings["simgeSuresi"] as? Number)?.toInt()?.takeIf { it in IconPace.hours } ?: iconHours,
            iconsInOrder = text("simgeDegisimi")?.let { it == IconPace.Mode.InOrder.phone } ?: iconsInOrder)
    }
}

data class Settings(
    val player: PlayerChoice = PlayerChoice.Automatic, val theme: ThemeMode = ThemeMode.System, val color: String = "mor",
    val hidesAdult: Boolean = false, val startsChannel: Boolean = true, val playsNext: Boolean = true,
    /** `null`: cihazın televizyon olup olmadığına bakılır. */
    val isTv: Boolean? = null,
)

enum class OrderMode(val title: String) { Own(tr("Kendi sıram")), Accounts(tr("İPTV sırası")), Mixed(tr("Karışık")) }

/** Canlı'daki kategorilerde kanalların sırası. `first`: başa alınan kanallar, kullanıcının sırasıyla. Her kategori içinden kendininkileri alır. */
@Serializable
data class ChannelOrder(val modes: Map<String, OrderMode> = emptyMap(), val first: List<String> = emptyList(), @Transient val seed: Long = Random.nextLong()) {
    /** Seçim yapılmadıysa kullanıcının dizdiği sıra, o da yoksa hesapların sırası. */
    fun mode(section: Catalog.Section): OrderMode {
        val mode = modes[section.id] ?: OrderMode.Own
        return if (mode == OrderMode.Own && chosen(section.items).isEmpty()) OrderMode.Accounts else mode
    }

    /** Başa alınanlardan listede bulunanlar. Silinen hesabın kanalı atlanır. */
    fun chosen(channels: List<MediaItem>): List<MediaItem> {
        if (first.isEmpty()) return emptyList()
        return first.map(channels::placeOf).filter { it >= 0 }.map(channels::get)
    }

    fun arranged(section: Catalog.Section): List<MediaItem> = when (mode(section)) {
        OrderMode.Accounts -> section.items
        OrderMode.Mixed -> section.items.mixed(Random(seed))
        OrderMode.Own -> chosen(section.items).let { chosen -> if (chosen.isEmpty()) section.items else chosen + section.items.without(chosen.map { it.id }) }
    }

    /** Karışık her seçildiğinde yeni bir sıra gelir. Kullanıcının dizdiği sıra öteki seçimlerde de saklı kalır. */
    fun using(mode: OrderMode, section: Catalog.Section) = copy(modes = modes + (section.id to mode), seed = Random.nextLong())

    /** Bir kategorinin başa alınanlarını yeniden dizer, ötekilerinkine dokunmaz. */
    fun arranging(ids: List<String>, removed: String? = null) = copy(first = first.filter { it !in ids && it != removed } + ids)
}

/** Çocuk modunda görünecek kategoriler ve çıkış şifresinin özeti. */
@Serializable
data class ChildMode(val isOn: Boolean = false, val categories: Map<MediaKind, Set<String>> = emptyMap(), val salt: String = "", val code: String = "", /** Günlük sınır, dakika. 0 kapalı. */ val minutes: Int = 0) {
    val hasCode get() = code.isNotEmpty()
    fun opens(text: String) = hasCode && hash(text, salt) == code
    fun withCode(text: String) = UUID.randomUUID().toString().let { copy(salt = it, code = hash(text, it)) }

    private fun hash(text: String, salt: String) = "$salt$text".encodeUtf8().sha256().hex()
}

/** Gizlenen, şifreyle kilitlenen ve sıralanan kategoriler. */
@Serializable
data class CategoryRules(
    val hidden: Map<MediaKind, Set<String>> = emptyMap(), val locked: Map<MediaKind, Set<String>> = emptyMap(), val order: Map<MediaKind, List<String>> = emptyMap(),
    val salt: String = "", val code: String = "",
) {
    val hasCode get() = code.isNotEmpty()
    val hasLocks get() = hasCode && locked.values.any { it.isNotEmpty() }
    fun opens(text: String) = hasCode && hash(text, salt) == code
    fun withCode(text: String) = UUID.randomUUID().toString().let { copy(salt = it, code = hash(text, it)) }
    private fun hash(text: String, salt: String) = "$salt$text".encodeUtf8().sha256().hex()
    fun toggled(set: Map<MediaKind, Set<String>>, kind: MediaKind, id: String) = set[kind].orEmpty().let { set + (kind to if (id in it) it - id else it + id) }
}

/** Hesaplar, listeler, favoriler ve geçmiş. Uygulama boyunca tektir. */
class Library private constructor(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val folder: File = context.filesDir
    private val vault = Vault(File(folder, "hesaplar"))
    private val preferences: SharedPreferences = context.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    init { Names.open(preferences) }

    private val mutableAccounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = mutableAccounts

    private val catalogs = MediaKind.entries.associateWith { MutableStateFlow(Catalog.Empty) }
    fun catalog(kind: MediaKind): StateFlow<Catalog> = catalogs.getValue(kind)

    /** Saklanan listeler okunana kadar doğru değildir, o sırada "hesap ekle" ekranı görünmesin diye bakılır. */
    val isReady = MutableStateFlow(false)
    val isRefreshing = MutableStateFlow(false)
    /** Hesabın adı ve son yenilemede alınan hata. */
    val problems = MutableStateFlow<Map<String, String>>(emptyMap())

    private val mutableProfiles = MutableStateFlow(Profile.complete(stored("profiller", ListSerializer(Profile.serializer())).orEmpty()))
    val profiles: StateFlow<List<Profile>> = mutableProfiles
    private val mutableProfile = MutableStateFlow(preferences.getString("acikProfil", null).let { id -> mutableProfiles.value.firstOrNull { it.id == id } ?: mutableProfiles.value.first { it.isMain } })
    /** Açık profil. */
    val profile: StateFlow<Profile> = mutableProfile
    private val mutableFavorites = MutableStateFlow<List<MediaItem>>(emptyList())
    val favorites: StateFlow<List<MediaItem>> = mutableFavorites
    private val mutableRecents = MutableStateFlow<List<MediaItem>>(emptyList())
    val recentChannels: StateFlow<List<MediaItem>> = mutableRecents
    @Volatile private var recentTimes = emptyMap<String, Long>()
    /** Şu an oynayan kanal, izlenirken listeden silinmez. */
    var playingChannel: () -> String? = { null }
    private val mutableProgress = MutableStateFlow<List<Progress>>(emptyList())
    val progress: StateFlow<List<Progress>> = mutableProgress
    private val mutableMarks = MutableStateFlow<Map<String, Long>>(emptyMap())
    /** İzlenmiş film ve bölümler, zamanlarıyla. Anahtar `markKey`. */
    val marks: StateFlow<Map<String, Long>> = mutableMarks
    private val mutableStations = MutableStateFlow<List<RadioStation>>(emptyList())
    val favoriteStations: StateFlow<List<RadioStation>> = mutableStations
    private val mutableSettings = MutableStateFlow(readSettings())
    val settings: StateFlow<Settings> = mutableSettings

    private val mutableOptions = MutableStateFlow((stored("oynatma", PlayOptions.serializer()) ?: PlayOptions()).also(::useConnection))
    val options: StateFlow<PlayOptions> = mutableOptions
    private val mutableLook = MutableStateFlow(stored("gorunumEk", Look.serializer()) ?: Look())
    val look: StateFlow<Look> = mutableLook
    fun updateLook(change: (Look) -> Look) {
        mutableLook.update(change)
        preferences.edit().putString("gorunumEk", json.encodeToString(Look.serializer(), mutableLook.value)).apply()
    }
    fun updateOptions(change: (PlayOptions) -> PlayOptions) {
        val old = mutableOptions.value
        val new = change(old).also { mutableOptions.value = it }
        if (old == new) return
        if (old.dns != new.dns || old.customDns != new.customDns || old.agent != new.agent) useConnection(new)
        preferences.edit().putString("oynatma", json.encodeToString(PlayOptions.serializer(), new)).apply()
    }
    private fun useConnection(options: PlayOptions) {
        Http.agent = options.agent.ifBlank { Http.USER_AGENT }
        ChosenDns.chosen = SecureDns.of(options.dns).resolver(options.customDns)
    }

    /** Hesapların izlerken ölçülen hızı ve sorunları. */
    private val mutableRecords = MutableStateFlow(stored("olcumler", MapSerializer(String.serializer(), AccountRecord.serializer())).orEmpty())
    val records: StateFlow<Map<String, AccountRecord>> = mutableRecords
    fun record(account: String, change: (AccountRecord) -> AccountRecord) { mutableRecords.update { it + (account to change(it[account] ?: AccountRecord())) }; saveRecords() }
    fun clearRecords() { mutableRecords.value = emptyMap(); saveRecords() }
    private fun saveRecords() = preferences.edit().putString("olcumler", json.encodeToString(MapSerializer(String.serializer(), AccountRecord.serializer()), mutableRecords.value)).apply()
    /** Aynı kanalın hesaplardaki karşılıkları, en iyi ölçülen başta. Yeterince ölçülmeden sıra değişmez. */
    fun ranked(variants: List<MediaItem>): List<MediaItem> {
        val records = mutableRecords.value
        return if (variants.count { records[it.account]?.isMeasured == true } < 2) variants else AccountRecord.ranked(variants) { records[it.account] ?: AccountRecord() }
    }

    val guide = OwnGuide(context, this)

    private val mutableOrder = MutableStateFlow(stored("kanalSirasi", ChannelOrder.serializer()) ?: ChannelOrder())
    val order: StateFlow<ChannelOrder> = mutableOrder
    private val mutableChild = MutableStateFlow(stored("cocukModu", ChildMode.serializer()) ?: ChildMode())
    val child: StateFlow<ChildMode> = mutableChild
    private val mutableRules = MutableStateFlow(stored("kategoriler", CategoryRules.serializer()) ?: CategoryRules())
    val rules: StateFlow<CategoryRules> = mutableRules
    /** Kilitli kategoriler şifreyle açıldı. Uygulama kapanınca yeniden kilitlenir. */
    private val mutableUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = mutableUnlocked
    fun setUnlocked(isOn: Boolean) { mutableUnlocked.value = isOn; scope.launch { rebuild() } }
    fun updateRules(change: (CategoryRules) -> CategoryRules) {
        mutableRules.update(change)
        preferences.edit().putString("kategoriler", json.encodeToString(CategoryRules.serializer(), mutableRules.value)).apply()
        scope.launch { rebuild() }
    }
    /** Gizliler de içinde, hesaplardaki bütün kategoriler. */
    fun categories(kind: MediaKind): List<Pair<String, String>> =
        mutableAccounts.value.filter { !it.isHidden }.flatMap { account -> held[account.id to kind]?.categories.orEmpty().map { (it.name.categoryKey ?: "${account.id}/${it.id}") to it.name } }.distinctBy { it.first }

    /** Hesabın diskteki listesinin özeti. Listenin kendisi bellekte ikinci kez durmaz, gerektikçe diskten okunur. */
    private class Held(val categories: List<Category>, val count: Int)
    private val held = ConcurrentHashMap<Pair<String, MediaKind>, Held>()
    /** Belleği az televizyonda listeler birer birer okunur ve kurulur, yoksa sistem uygulamayı kapatır. */
    private val isSmall = context.isSmall
    private val gate = Semaphore(if (isSmall) 1 else MediaKind.entries.size)
    private val downloads = Semaphore(if (isSmall) 1 else 8)
    private val rebuilding = Mutex()
    private var refreshing: Job? = null
    private val historyLock = Mutex()
    /** Diske son yazılan listeler, dosya adıyla. */
    private val written = HashMap<String, List<*>>()

    init {
        if (isSmall) Pace.folder = context.cacheDir
        // 1.0.21.17 ve öncesinin özetleri.
        for (kind in MediaKind.entries) File(folder, "ozet-${kind.name}").delete()
        readHistory()
        scope.launch { while (true) { delay(1); expireRecents(); delay(5 * 60_000) } }
        mutableStations.value = readList("radyolar", RadioStation.serializer())
        scope.launch {
            withContext(Dispatchers.IO) {
                // Yüz binlerce kaydın okunması zayıf televizyonda uzun sürer, ana sayfa son hâliyle hemen açılır.
                for ((kind, flow) in catalogs) if (kind != MediaKind.Live) front(kind).takeIf { it.exists() }?.let { decode(it.readText(), Front.serializer()) }?.let { flow.value = Catalog.preview(it) }
                val stored = vault.read()?.let { decode(it, ListSerializer(Account.serializer())) }.orEmpty()
                mutableAccounts.value = stored
            }
            // Ana sayfa son hâliyle çizilirken zayıf işlemci listelerle bölünmez.
            if (isSmall && catalogs.any { (kind, flow) -> kind != MediaKind.Live && flow.value.newest.isNotEmpty() }) delay(4_000)
            // Okunan bölüm ötekileri beklemeden görünür, aynı adlılar ve seriler ardından birleşir.
            rebuilding.withLock {
                withContext(Dispatchers.IO) {
                    val gathered = if (isSmall) MediaKind.entries.sortedBy { it != MediaKind.Live }.mapNotNull { kind ->
                        unhurried(true, Pace.OPENING) {
                            val list = gather(kind)
                            // Adların özeti saklıysa liste tek seferde tam kurulur, aynı iş iki kez yapılmaz.
                            if (notes(kind).exists()) { show(kind, list); null } else { catalogs.getValue(kind).value = list.quick(); kind to list }
                        }
                    } else coroutineScope {
                        // Açılışta eski listeler yoktur, üçü birden okunabilir.
                        MediaKind.entries.map { kind -> async { kind to gather(kind).also { catalogs.getValue(kind).value = it.quick() } } }.awaitAll()
                    }
                    isReady.value = true
                    coroutineScope { for ((kind, list) in gathered) launch { gate.withPermit { unhurried(true, Pace.OPENING) { show(kind, list) } } } }
                }
            }
            Log.i("OlcStream", "Saklanan listeler hazır")
            isOpening = false
            calm()
            refreshIfStale()
        }
    }

    // region Profiller

    /** Açık profilin favorileri ve izledikleri. */
    private fun readHistory() {
        val profile = mutableProfile.value
        mutableFavorites.value = readList(profile.file("favoriler"), MediaItem.serializer())
        mutableRecents.value = readList(profile.file("sonKanallar"), MediaItem.serializer())
        recentTimes = readList(profile.file("sonKanalZamanlari"), Mark.serializer()).associate { it.key to it.at }
        mutableProgress.value = readList(profile.file("ilerleme"), Progress.serializer())
        mutableMarks.value = readList(profile.file("izlenenler"), Mark.serializer()).associate { it.key to it.at }
    }

    /** Favorileri ve izlenenleri seçilen kişininkilerle değiştirir. */
    suspend fun openProfile(id: String) = withContext(Dispatchers.IO) {
        historyLock.withLock {
            val new = mutableProfiles.value.firstOrNull { it.id == id } ?: return@withLock
            if (new.id == mutableProfile.value.id) return@withLock
            writeHistory()
            mutableProfile.value = new
            preferences.edit().putString("acikProfil", id).apply()
            readHistory()
            // Bu arada kaldırılan hesapların kayıtları açılmaz.
            val known = mutableAccounts.value.map { it.id }.toSet()
            if (isReady.value) {
                mutableFavorites.update { list -> list.filter { it.account in known } }
                mutableRecents.update { list -> list.filter { it.account in known } }
                mutableProgress.update { list -> list.filter { it.item.account in known } }
            }
        }
        expireRecents()
    }

    fun save(profile: Profile) {
        mutableProfiles.update { list -> if (list.any { it.id == profile.id }) list.map { if (it.id == profile.id) profile else it } else list + profile }
        if (mutableProfile.value.id == profile.id) mutableProfile.value = profile
        preferences.edit().putString("profiller", json.encodeToString(ListSerializer(Profile.serializer()), mutableProfiles.value)).apply()
    }

    /** Favorileri ve izledikleriyle birlikte siler. */
    fun delete(profile: Profile) = scope.launch {
        if (profile.isMain) return@launch
        if (mutableProfile.value.id == profile.id) openProfile(Profile.MAIN)
        mutableProfiles.update { list -> list.filter { it.id != profile.id } }
        preferences.edit().putString("profiller", json.encodeToString(ListSerializer(Profile.serializer()), mutableProfiles.value)).apply()
        withContext(Dispatchers.IO) { historyLock.withLock { for (name in listOf("favoriler", "sonKanallar", "sonKanalZamanlari", "ilerleme", "izlenenler")) { written.remove(profile.file(name)); File(folder, profile.file(name) + ".json").delete() } } }
    }

    var asksProfile: Boolean
        get() = preferences.getBoolean("profilSor", false)
        set(value) = preferences.edit().putBoolean("profilSor", value).apply()
    /** "Açılışta profil sor" açıkken bu açılışta henüz seçilmedi. */
    val isChoosingProfile = MutableStateFlow(asksProfile && mutableProfiles.value.size > 1)

    // endregion

    /** Ekranda yayın var mı. */
    var isWatching: () -> Boolean = { false }

    /** Zayıf televizyonda liste indirmek oynayan filmi dondurur, izleme bitene kadar beklenir. */
    private suspend fun calm() { while (isSmall && isWatching()) delay(20_000) }

    // region Hesaplar

    fun newId(): String = UUID.randomUUID().toString()

    /** Hesabı denetler, listelerini alır ve kaydeder. Hesap açılmazsa hiçbir şey kaydedilmez. */
    suspend fun add(account: Account) {
        val isKnown = mutableAccounts.value.any {
            it.id != account.id && it.server == account.server && it.username == account.username && it.playlist == account.playlist
        }
        if (isKnown) throw SourceException(tr("Bu hesap zaten ekli."))
        if (account.isXtream) Xtream(account).authenticate() else MediaServer.open(account)?.check()
        download(account)
        mutableAccounts.update { list -> list.filter { it.id != account.id } + account }
        problems.update { it - account.id }
        saveAccounts()
        rebuild()
    }

    /** iPhone yedeğindekileri buradakilere ekler. Aynı hesap zaten ekliyse yedektekilerin hepsi ona bağlanır. Eklenen hesap sayısını verir. */
    suspend fun restore(backup: PhoneBackup.Result): Int {
        val known = mutableAccounts.value
        val ids = HashMap<String, String>()
        val new = backup.accounts.filter { candidate ->
            val same = known.firstOrNull { it.id == candidate.id || (it.server == candidate.server && it.username == candidate.username && it.playlist == candidate.playlist && it.kind == candidate.kind) }
            ids[candidate.id] = same?.id ?: candidate.id
            same == null
        }
        withContext(Dispatchers.IO) { for (account in new) backup.playlists[account.id]?.let { playlistFile(account.id).writeAtomically(it) } }
        mutableAccounts.update { it + new }
        saveAccounts()
        refreshing?.join()
        refresh()
        refreshing?.join()

        fun id(text: String) = ids[text.substringBefore('/')]?.let { it + "/" + text.substringAfter('/') }
        val lists = HashMap<Pair<String, MediaKind>, Map<String, MediaItem>>()
        fun here(item: MediaItem): MediaItem? {
            val account = ids[item.account] ?: return null
            if (item.remoteId != 0) return item.copy(id = id(item.id)!!, account = account)
            // M3U listesindeki adres yedeğe yazılmaz, aynı adlı öğe yeni alınan listede aranır.
            return lists.getOrPut(account to item.kind) { CatalogFile.read(file(account, item.kind), account)?.items.orEmpty().associateBy { it.name } }[item.name]
        }
        // Yedeğin asıl kayıtları ilk profilindir.
        val opened = mutableProfile.value.id
        openProfile(Profile.MAIN)
        fun progress(marks: List<PhoneBackup.Mark>) = marks.sortedByDescending { it.watchedAt }.distinctBy { it.item.id }.mapNotNull { mark -> here(mark.item)?.let { Progress(it, mark.position, mark.duration, mark.watchedAt, mark.season, mark.episode) } }
        for (entry in backup.profiles) {
            if (mutableProfiles.value.any { it.id == entry.profile.id } || Profile.complete(listOf(entry.profile)).none { it.id == entry.profile.id }) continue
            withContext(Dispatchers.IO) { historyLock.withLock {
                writeList(entry.profile.file("favoriler"), MediaItem.serializer(), entry.favorites.mapNotNull(::here))
                writeList(entry.profile.file("sonKanallar"), MediaItem.serializer(), entry.recents.mapNotNull(::here))
                writeList(entry.profile.file("ilerleme"), Progress.serializer(), progress(entry.marks))
                writeList(entry.profile.file("izlenenler"), Mark.serializer(), entry.marks.filter { it.isOver }.mapNotNull { mark -> here(mark.item)?.let { Mark(markKey(it, mark.season, mark.episode), mark.watchedAt) } }.distinctBy { it.key })
            } }
            save(entry.profile)
        }
        (backup.settings["profilSor"] as? Boolean)?.let { asksProfile = it }
        val favorites = backup.favorites.mapNotNull(::here)
        val recents = backup.recents.mapNotNull(::here)
        val marks = backup.marks.sortedByDescending { it.watchedAt }.distinctBy { it.item.id }.mapNotNull { mark ->
            here(mark.item)?.let { Progress(it, mark.position, mark.duration, mark.watchedAt, mark.season, mark.episode) }
        }
        mutableFavorites.update { old -> (old + favorites).distinctBy { it.id } }
        mutableRecents.update { old -> (old + recents).distinctBy { it.id }.take(30) }
        mutableProgress.update { old -> (old + marks).sortedByDescending { it.watchedAt }.distinctBy { it.item.id }.take(200) }
        (backup.settings["favoriRadyolar"] as? ByteArray)?.let { decode(it.toString(Charsets.UTF_8), ListSerializer(RadioStation.serializer())) }
            ?.let { radios -> mutableStations.update { old -> (old + radios).distinctBy { it.id } } }
        saveHistory()

        mutableMarks.update { old -> backup.marks.filter { it.isOver }.mapNotNull { mark -> here(mark.item)?.let { markKey(it, mark.season, mark.episode) to mark.watchedAt } }.toMap() + old }
        saveHistory()

        fun rules(key: String) = (backup.settings[key] as? Map<*, *>).orEmpty().entries.mapNotNull { (kind, list) ->
            val own = MediaKind.entries.firstOrNull { it.name.equals(kind.toString(), ignoreCase = true) } ?: return@mapNotNull null
            own to (list as? List<*>).orEmpty().filterIsInstance<String>().map { ids[it.substringBefore('/')]?.let { _ -> id(PhoneBackup.localId(it)) } ?: it }.toSet()
        }.toMap()
        Names.restore(backup.settings) { old -> if (ids[old.substringBefore('/')] != null) id(PhoneBackup.localId(old)) ?: old else old }
        // Kilit şifresi yedekte yoktur, kilitliler burada gizli gelir.
        val (hidden, locked) = rules("gizliKategoriler") to rules("kilitliKategoriler")
        if (hidden.isNotEmpty() || locked.isNotEmpty()) updateRules { old -> old.copy(hidden = MediaKind.entries.associateWith { old.hidden[it].orEmpty() + hidden[it].orEmpty() + locked[it].orEmpty() }) }

        updateOptions { it.restored(backup.settings) }
        // Uygulama bir sonraki açılışta bu dile geçer.
        (backup.settings[com.olcayaksoy01.olcstream.core.AppLanguage.KEY] as? String)?.let { preferences.edit().putString(com.olcayaksoy01.olcstream.core.AppLanguage.KEY, com.olcayaksoy01.olcstream.core.AppLanguage.of(it).code).apply() }
        (backup.settings["cocukGunlukSure"] as? Number)?.toInt()?.takeIf { it in 0..ChildTime.MOST }?.let { limit -> updateChild { it.copy(minutes = limit) } }
        updateLook { it.restored(backup.settings) }
        update { old ->
            old.copy(
                theme = ThemeMode.entries.firstOrNull { it.phone == backup.settings["gorunumModu"] } ?: old.theme,
                color = (backup.settings["menuRengi"] as? String) ?: if ("simgeRengi" in backup.settings || "simgeTemasi" in backup.settings) "" else old.color)
        }

        val modes = (backup.settings["kanalSiralari"] as? Map<*, *>).orEmpty().entries.mapNotNull { (section, mode) ->
            val chosen = when (mode) { "own" -> OrderMode.Own; "accounts" -> OrderMode.Accounts; "mixed" -> OrderMode.Mixed; else -> return@mapNotNull null }
            // Ortak kategorilerin kimliği iPhone'da Türkçe adıdır.
            (LiveGroup.entries.firstOrNull { it.turkish == section }?.name ?: section.toString()) to chosen
        }
        val first = (backup.settings["filmKanallariBasta"] as? List<*>).orEmpty().mapNotNull { (it as? String)?.let(PhoneBackup::localId)?.let(::id) }
        arrange { it.copy(modes = modes.toMap() + it.modes, first = (it.first + first).distinct()) }
        openProfile(opened)
        return new.size
    }

    fun remove(account: Account) = scope.launch {
        mutableAccounts.update { list -> list.filter { it.id != account.id } }
        problems.update { it - account.id }
        mutableFavorites.update { list -> list.filter { it.account != account.id } }
        mutableRecents.update { list -> list.filter { it.account != account.id } }
        mutableProgress.update { list -> list.filter { it.item.account != account.id } }
        saveHistory()
        saveAccounts()
        withContext(Dispatchers.IO) { MediaKind.entries.forEach { held.remove(account.id to it); file(account.id, it).delete() }; playlistFile(account.id).delete() }
        rebuild()
    }

    fun setHidden(account: Account, hidden: Boolean) = scope.launch {
        mutableAccounts.update { list -> list.map { if (it.id == account.id) it.copy(isHidden = hidden) else it } }
        saveAccounts()
        rebuild()
    }

    /** Jellyfin, Plex, Stalker ve eklentilerin açık oturumları. Hesap değişince yenisi kurulur. */
    private val servers = java.util.concurrent.ConcurrentHashMap<Account, MediaServer>()
    fun server(account: String): MediaServer? = account(account)?.let(::server)
    private fun server(account: Account): MediaServer? = if (account.type == null) null else servers.getOrPut(account.copy(isHidden = false, name = "")) { MediaServer.open(account)!! }

    fun account(id: String): Account? = mutableAccounts.value.firstOrNull { it.id == id }

    fun count(account: Account, kind: MediaKind): Int = held[account.id to kind]?.count ?: 0

    suspend fun status(account: Account): AccountStatus = Xtream(account).authenticate()

    private suspend fun saveAccounts() = withContext(Dispatchers.IO) {
        vault.write(json.encodeToString(ListSerializer(Account.serializer()), mutableAccounts.value))
    }

    // endregion
    // region Listeler

    fun refreshIfStale() {
        // Açılış bitince yeniden sorulur.
        if (isOpening) return
        // "Her açılışta": kısa süre çıkıp dönünce bütün listeler yeniden inmez, mobil veride daha seyrek bakılır.
        val hours = mutableOptions.value.refreshHours
        if (hours == MANUAL_REFRESH) {
            // Hiç indirilmemiş hesap boş kalmasın diye bir kez sorulur.
            if (mutableAccounts.value.any(::isMissing)) refresh(isAutomatic = true, onlyMissing = true)
            guide.refreshIfStale()
            return
        }
        val age = if (hours > 0) hours * 3_600_000L else if (isMetered()) 3 * 3_600_000L else 15 * 60_000L
        if (System.currentTimeMillis() - lastRefresh > age) refresh(isAutomatic = true)
        guide.refreshIfStale()
    }

    private val network = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private fun isMetered() = network.isActiveNetworkMetered

    var onRefreshed: () -> Unit = {}

    /** Kendiliğinden yenileme, zayıf televizyonda kumanda bu kadar bırakılınca başlar: açılıştaki ilk gezinme takılmasın. */
    private val idle = 45_000_000_000L
    private var isWaiting = false
    /** Saklanan listeler okunuyor. Kendiliğinden yenileme onları bekler, ikisi birden zayıf televizyonu kilitler. */
    private var isOpening = true

    private fun isMissing(account: Account) = !account.isHidden && MediaKind.entries.none { held.containsKey(account.id to it) }

    fun refresh(isAutomatic: Boolean = false, onlyMissing: Boolean = false) {
        if (mutableAccounts.value.isEmpty()) return
        if (refreshing?.isActive == true) { if (isWaiting && !isAutomatic) refreshing?.cancel() else return }
        val waits = isAutomatic && isSmall && held.isNotEmpty()
        isWaiting = waits
        // İlk listeler ekranda beklenir, sonraki yenilemeler arkada acele etmeden yapılır.
        refreshing = scope.launch(if (held.isEmpty()) EmptyCoroutineContext else Quiet) {
            if (waits) {
                // Açılışta henüz tuşa basılmamış olması kumandanın bırakıldığını göstermez.
                val asked = System.nanoTime()
                while (System.nanoTime() - asked < idle || Pace.isBusy(idle) || isWatching()) delay(1_000)
                isWaiting = false
            }
            Pace.lull = if (waits) Pace.LONG else Pace.SHORT
            isRefreshing.value = true
            val began = SystemClock.elapsedRealtime()
            Log.i("OlcStream", "Listeler yenileniyor")
            try {
                val accounts = mutableAccounts.value.filter { if (onlyMissing) isMissing(it) else !it.isHidden }
                val failures = coroutineScope {
                    accounts.map { account ->
                        async { downloads.withPermit { account.id to try { download(account); null } catch (error: SourceException) { error.message } } }
                    }.awaitAll()
                }
                problems.value = failures.mapNotNull { (id, message) -> message?.let { id to it } }.toMap()
                if (failures.any { it.second == null }) preferences.edit().putLong("yenilendi", System.currentTimeMillis()).apply()
                calm()
                // Zayıf televizyonda listeler kumanda bir an durunca kurulur, en çok yarım dakika beklenir.
                if (isSmall) withTimeoutOrNull(30_000) { while (Pace.isBusy()) delay(500) }
                rebuild(MediaKind.entries.filter(news::contains))
            } finally {
                isRefreshing.value = false
                Pace.lull = Pace.SHORT
                Log.i("OlcStream", "Yenileme bitti: ${(SystemClock.elapsedRealtime() - began) / 1000} sn")
            }
            onRefreshed()
        }
    }

    suspend fun refreshNow() { refresh(isAutomatic = true); refreshing?.join() }

    private suspend fun download(account: Account) = withContext(Dispatchers.IO) {
        if (account.playlist != null) {
            val lists = if (account.playlist.startsWith(PhoneBackup.LOCAL_PLAYLIST)) {
                try { playlistFile(account.id).inputStream().use { M3u.read(account.id, it) } } catch (_: IOException) { throw SourceException(tr("Liste dosyası bulunamadı.")) }
            } else Http.fetch(account.playlist) { M3u.read(account.id, it) }
            for (kind in MediaKind.entries) keep(account, kind, lists[kind] ?: RawCatalog(emptyList(), emptyList()))
            return@withContext
        }
        val client = if (account.type == null) Xtream(account) else null
        val server = server(account)
        // Sunucular aynı hesaptan gelen eş zamanlı istekleri sınırlayabilir, listeler sırayla alınır.
        var failure: SourceException? = null
        var succeeded = 0
        // Yeni film ve diziler kanalların inmesini beklemez.
        for (kind in (server?.kinds ?: MediaKind.entries).sortedBy { it == MediaKind.Live }) {
            calm()
            try {
                val list = client?.catalog(kind) ?: server?.catalog(kind) ?: return@withContext
                unhurried(currentCoroutineContext()[QuietKey] != null) { keep(account, kind, list) }
                succeeded++
            } catch (error: SourceException) {
                failure = error
            }
        }
        // Yalnızca kanal satan sağlayıcıda film listesinin hata vermesi hesabı bozmaz.
        if (succeeded == 0) failure?.let { throw it }
    }

    private fun keep(account: Account, kind: MediaKind, catalog: RawCatalog) {
        // Sunucu arada boş yanıt verir, eldeki liste onunla silinmez.
        if (catalog.items.isEmpty() && (held[account.id to kind]?.count ?: 0) > 0) return
        held[account.id to kind] = Held(catalog.categories, catalog.items.size)
        // Değişmeyen liste için ekrandakiler baştan kurulmaz.
        if (!CatalogFile.write(file(account.id, kind), catalog)) return
        news += kind
        // Bütün listenin kurulması uzun sürer, yeni eklenenler ana sayfaya hemen gelir.
        if (kind != MediaKind.Live && mutableAccounts.value.any { it.id == account.id }) catalogs.getValue(kind).let { flow ->
            val fresh = gather(kind, sequenceOf(account.id to catalog)).newest()
            flow.update { it.withNewest(fresh) }
        }
    }

    /** Son kurulumdan beri listesi değişen bölümler. */
    private val news = ConcurrentHashMap.newKeySet<MediaKind>()

    private suspend fun rebuild(kinds: List<MediaKind> = MediaKind.entries) = rebuilding.withLock {
        withContext(Dispatchers.Default) {
            val isQuiet = currentCoroutineContext()[QuietKey] != null
            news -= kinds.toSet()
            coroutineScope { for (kind in kinds) launch { gate.withPermit { unhurried(isQuiet) { show(kind, gather(kind)) } } } }
        }
    }

    private fun show(kind: MediaKind, list: Gathered) {
        val catalog = list.full(notes(kind))
        // Ekran yeni listeyle çizilirken kumandaya basılıyor olmasın.
        Pace.rest(0)
        catalogs.getValue(kind).value = catalog
        // Şifreyle açılmış kategoriler sonraki açılışta ana sayfada görünmesin.
        if (kind == MediaKind.Live || (mutableRules.value.hasLocks && mutableUnlocked.value)) return
        try { front(kind).writeAtomically(json.encodeToString(Front.serializer(), Front(catalog.newest, catalog.platforms.keys)).toByteArray()) } catch (_: IOException) { }
    }

    private fun front(kind: MediaKind) = File(folder, "vitrin-${kind.name}")
    private fun notes(kind: MediaKind) = File(folder, "baglar-${kind.name}")

    private fun gather(kind: MediaKind) = gather(kind, mutableAccounts.value.filter { !it.isHidden }.asSequence().mapNotNull { account ->
        CatalogFile.read(file(account.id, kind), account.id)?.let { held[account.id to kind] = Held(it.categories, it.items.size); account.id to it }
    })

    private fun gather(kind: MediaKind, sources: Sequence<Pair<String, RawCatalog>>): Gathered {
        val child = mutableChild.value
        val rules = mutableRules.value
        val isLocked = rules.hasLocks && !mutableUnlocked.value
        return Gathered.of(
            kind, sources,
            mutableSettings.value.hidesAdult, if (child.isOn) child.categories[kind].orEmpty() else null,
            rules.hidden[kind].orEmpty() + if (isLocked) rules.locked[kind].orEmpty() else emptySet(), rules.order[kind].orEmpty())
    }

    private fun playlistFile(account: String) = File(folder, "liste-$account.m3u")
    private fun file(account: String, kind: MediaKind) = File(folder, "liste-$account-${kind.name}")

    suspend fun details(item: MediaItem): Details {
        server(item.account)?.let { return it.details(item) }
        val account = account(item.account)?.takeIf { it.isXtream } ?: return Details()
        return if (item.kind == MediaKind.Series) Xtream(account).series(item.remoteId) else Xtream(account).movie(item.remoteId)
    }

    /** Yayın akışı. İlk hesap vermiyorsa kanalın öteki hesaplardaki karşılıklarına sorulur. */
    suspend fun programmes(item: MediaItem): List<Programme> {
        for (variant in catalog(MediaKind.Live).value.variants(item).take(3)) {
            val server = server(variant.account)
            val account = account(variant.account)?.takeIf { it.isXtream || server != null } ?: continue
            val list = try { server?.programmes(variant) ?: Xtream(account).programmes(variant.remoteId) } catch (_: SourceException) { emptyList() }
            // Sunucunun saati yanlışsa ayardaki kadar kaydırılır.
            if (list.isNotEmpty()) return mutableOptions.value.guideShift.let { hours -> if (hours == 0) list else list.map { it.copy(start = it.start + hours * 3600, end = it.end + hours * 3600) } }
        }
        return guide.programmes(item)
    }

    // endregion
    // region Favoriler ve geçmiş

    fun isFavorite(item: MediaItem) = mutableFavorites.value.any { it.id == item.id }

    fun toggleFavorite(item: MediaItem) {
        mutableFavorites.update { list -> if (list.any { it.id == item.id }) list.filter { it.id != item.id } else listOf(item) + list }
        saveHistory()
    }

    /** Bir türün favorilerini yeniden sıralar. Listede görünmeyenler yerinde kalır. */
    fun arrangeFavorites(sorted: List<MediaItem>) {
        val ids = sorted.mapTo(HashSet()) { it.id }
        mutableFavorites.update { list -> val next = sorted.iterator(); list.map { if (it.id in ids && next.hasNext()) next.next() else it } }
        saveHistory()
    }

    fun forgetRecent(channel: MediaItem) { recentTimes = recentTimes - channel.id; mutableRecents.update { list -> list.filter { it.id != channel.id } }; saveHistory() }

    fun toggleFavorite(station: RadioStation) {
        mutableStations.update { list -> if (list.any { it.id == station.id }) list.filter { it.id != station.id } else listOf(station) + list }
        saveHistory()
    }

    fun watched(channel: MediaItem) {
        recentTimes = recentTimes + (channel.id to System.currentTimeMillis())
        mutableRecents.update { list -> (listOf(channel) + list.filter { it.id != channel.id }).take(30) }
        saveHistory()
    }

    /** Süresi dolan son izlenen kanalları, filmleri ve dizileri siler. Film ve dizide kalınan yer ve izlendi işareti de gider. */
    fun expireRecents() {
        val options = mutableOptions.value
        val now = System.currentTimeMillis()
        for ((kind, hours) in listOf(MediaKind.Movie to options.filmHours, MediaKind.Series to options.seriesHours)) {
            if (hours == Recents.OFF || isWatching()) continue
            // İşaretin anahtarı öğenin kimliğiyle başlar. Türü kimlikte yazmıyorsa listeye bakılır.
            val items = catalog(kind).value
            fun owner(key: String) = key.substringBefore('#')
            val seen = mutableProgress.value.filter { it.item.kind == kind }.map { it.item.id to it.watchedAt } + mutableMarks.value.filterKeys { "/${kind.name}-" in it || items.item(owner(it)) != null }.map { owner(it.key) to it.value }
            val old = Recents.expired(seen, hours, now)
            if (old.isEmpty()) continue
            mutableProgress.update { list -> list.filter { it.item.id !in old } }
            mutableMarks.update { marks -> marks.filterKeys { owner(it) !in old } }
            saveHistory()
        }
        val (channels, times) = Recents.kept(mutableRecents.value, recentTimes, options.recentHours, now, playingChannel())
        if (times == recentTimes && channels.size == mutableRecents.value.size) return
        recentTimes = times
        mutableRecents.value = channels
        saveHistory()
    }

    fun watched(entry: Progress) {
        mutableProgress.update { list -> (listOf(entry) + list.filter { it.item.id != entry.item.id }).take(200) }
        if (entry.isFinished) mutableMarks.update { it + (markKey(entry.item, entry.season, entry.episode) to entry.watchedAt) }
        saveHistory()
    }

    fun mark(item: MediaItem, season: Int?, episode: Int?, isWatched: Boolean, at: Long = System.currentTimeMillis()) {
        val key = markKey(item, season, episode)
        if ((key in mutableMarks.value) == isWatched) return
        mutableMarks.update { if (isWatched) it + (key to at) else it - key }
        saveHistory()
    }

    /** Yarım kalanlar, son izlenen kanallar ve izlendi işaretleri. Favoriler kalır. */
    fun clearHistory() {
        mutableRecents.value = emptyList()
        mutableProgress.value = emptyList()
        mutableMarks.value = emptyMap()
        saveHistory()
    }

    /** Aynı içerik birkaç hesapta varsa önce üsttekinden açılır. */
    fun move(account: Account, by: Int) = scope.launch {
        mutableAccounts.update { list ->
            // Hesaplar ve eklentiler kendi aralarında sıralanır.
            val own = list.indices.filter { list[it].isAddon == account.isAddon }
            val from = list.indexOfFirst { it.id == account.id }
            val to = own.getOrNull(own.indexOf(from) + by) ?: from
            if (from < 0 || from == to) list else list.toMutableList().apply { add(to, removeAt(from)) }
        }
        saveAccounts()
        rebuild()
    }
    val lastRefresh get() = preferences.getLong("yenilendi", 0)

    fun forget(entry: Progress) {
        mutableProgress.update { list -> list.filter { it.item.id != entry.item.id } }
        saveHistory()
    }

    private fun saveHistory() { scope.launch(Dispatchers.IO) { historyLock.withLock { writeHistory() } } }

    private fun writeHistory() {
        val profile = mutableProfile.value
        writeList(profile.file("favoriler"), MediaItem.serializer(), mutableFavorites.value)
        writeList(profile.file("sonKanallar"), MediaItem.serializer(), mutableRecents.value)
        writeList(profile.file("sonKanalZamanlari"), Mark.serializer(), recentTimes.map { Mark(it.key, it.value) })
        writeList(profile.file("ilerleme"), Progress.serializer(), mutableProgress.value)
        writeList(profile.file("izlenenler"), Mark.serializer(), mutableMarks.value.map { Mark(it.key, it.value) })
        writeList("radyolar", RadioStation.serializer(), mutableStations.value)
    }

    /** İzlerken konum on saniyede bir yazılır. Değişmeyen listeler diski ve filmi boşuna meşgul etmesin. */
    private fun <T> writeList(name: String, serializer: KSerializer<T>, list: List<T>) {
        if (written[name] == list) return
        File(folder, "$name.json").writeAtomically(json.encodeToString(ListSerializer(serializer), list).toByteArray())
        written[name] = list
    }

    private fun <T> readList(name: String, serializer: KSerializer<T>): List<T> {
        val file = File(folder, "$name.json")
        return if (file.exists()) decode(file.readText(), ListSerializer(serializer)).orEmpty() else emptyList()
    }

    private fun <T> decode(text: String, serializer: KSerializer<T>): T? =
        try { json.decodeFromString(serializer, text) } catch (_: SerializationException) { null }

    // endregion
    // region Ayarlar

    private inline fun <reified T : Enum<T>> stored(key: String, fallback: T): T =
        preferences.getString(key, null)?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: fallback

    private fun readSettings() = Settings(
        player = stored("oynatici", PlayerChoice.Automatic), theme = stored("gorunum", ThemeMode.System),
        color = preferences.getString("renk", null) ?: "mor", hidesAdult = preferences.getBoolean("yetiskinGizli", false),
        startsChannel = preferences.getBoolean("kanalBaslat", true), playsNext = preferences.getBoolean("sonrakiBolum", true),
        isTv = if (preferences.contains("televizyon")) preferences.getBoolean("televizyon", false) else null,
    )

    fun update(change: (Settings) -> Settings) {
        val old = mutableSettings.value
        val new = change(old)
        mutableSettings.value = new
        preferences.edit().putString("oynatici", new.player.name).putString("gorunum", new.theme.name).putString("renk", new.color)
            .putBoolean("yetiskinGizli", new.hidesAdult).putBoolean("kanalBaslat", new.startsChannel).putBoolean("sonrakiBolum", new.playsNext)
            .apply { new.isTv?.let { putBoolean("televizyon", it) } }.apply()
        if (old.hidesAdult != new.hidesAdult) scope.launch { rebuild() }
    }

    /** Yapımcıların kanallarına eklenen filmler. Akış yalnızca son 15 videoyu verdiği için bulunanlar saklanır. */
    private val mutableNewFilms = MutableStateFlow(stored("yeniFilmler", ListSerializer(FilmFeed.Film.serializer())).orEmpty())
    val newFilms: StateFlow<List<FilmFeed.Film>> = mutableNewFilms
    private var filmsChecked = 0L

    suspend fun refreshFilms(known: Set<String>) {
        if (System.currentTimeMillis() - filmsChecked < 3_600_000) return
        val found = FilmFeed().newest().ifEmpty { return }
        filmsChecked = System.currentTimeMillis()
        mutableNewFilms.update { old -> (found + old).distinctBy { it.id }.filter { it.id !in known }.sortedByDescending { it.published }.take(200) }
        preferences.edit().putString("yeniFilmler", json.encodeToString(ListSerializer(FilmFeed.Film.serializer()), mutableNewFilms.value)).apply()
    }

    /** Keşfet'te görünen platformlar. */
    private val mutableApps = MutableStateFlow(preferences.getStringSet("platformlar", null).orEmpty().toSet())
    val apps: StateFlow<Set<String>> = mutableApps
    fun toggleApp(name: String) {
        mutableApps.update { if (name in it) it - name else it + name }
        preferences.edit().putStringSet("platformlar", mutableApps.value).apply()
    }

    private fun <T> stored(key: String, serializer: KSerializer<T>): T? = preferences.getString(key, null)?.let { decode(it, serializer) }

    fun arrange(change: (ChannelOrder) -> ChannelOrder) {
        mutableOrder.update(change)
        preferences.edit().putString("kanalSirasi", json.encodeToString(ChannelOrder.serializer(), mutableOrder.value)).apply()
    }

    private val mutableChildTime = MutableStateFlow(ChildTime(preferences.getString("cocukGunu", null).orEmpty(), preferences.getLong("cocukKullanilan", 0)))
    val childTime: StateFlow<ChildTime> = mutableChildTime

    fun addChildTime(seconds: Long) {
        mutableChildTime.update { it.plus(seconds, java.time.LocalDate.now().toString()) }
        mutableChildTime.value.let { preferences.edit().putString("cocukGunu", it.day).putLong("cocukKullanilan", it.seconds).apply() }
    }

    fun updateChild(change: (ChildMode) -> ChildMode) {
        val wasOn = mutableChild.value.isOn
        mutableChild.update(change)
        preferences.edit().putString("cocukModu", json.encodeToString(ChildMode.serializer(), mutableChild.value)).apply()
        if (wasOn != mutableChild.value.isOn) scope.launch { rebuild() }
    }

    // endregion

    companion object {
        @Volatile private var shared: Library? = null

        fun get(context: Context): Library = shared ?: synchronized(this) { shared ?: Library(context.applicationContext).also { shared = it } }
    }
}
