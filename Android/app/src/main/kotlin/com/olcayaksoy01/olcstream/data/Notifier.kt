package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.olcayaksoy01.olcstream.MainActivity
import com.olcayaksoy01.olcstream.OlcStreamApp
import com.olcayaksoy01.olcstream.R
import com.olcayaksoy01.olcstream.app
import com.olcayaksoy01.olcstream.core.AlertPlan
import com.olcayaksoy01.olcstream.core.AlertSettings
import com.olcayaksoy01.olcstream.core.FoundProgramme
import com.olcayaksoy01.olcstream.core.Genre
import com.olcayaksoy01.olcstream.core.Lead
import com.olcayaksoy01.olcstream.core.LiveGroup
import com.olcayaksoy01.olcstream.core.MediaItem
import com.olcayaksoy01.olcstream.core.MediaKind
import com.olcayaksoy01.olcstream.core.Programme
import com.olcayaksoy01.olcstream.core.ProviderTitle
import com.olcayaksoy01.olcstream.core.RainForecast
import com.olcayaksoy01.olcstream.core.Reminder
import com.olcayaksoy01.olcstream.core.SportsMatch
import com.olcayaksoy01.olcstream.core.TitleInfo
import com.olcayaksoy01.olcstream.core.WeatherDetails
import com.olcayaksoy01.olcstream.core.addedAfter
import com.olcayaksoy01.olcstream.core.lenientJson
import com.olcayaksoy01.olcstream.core.now
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.core.titleKey
import com.olcayaksoy01.olcstream.isSmall
import com.olcayaksoy01.olcstream.ui.isTelevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer

/** Cihazın kendi ürettiği bildirimler. Sunucu yoktur, yeni içerik listeler yenilendikçe fark edilir. */
class Notifier(private val app: OlcStreamApp) {
    private val preferences = app.getSharedPreferences("bildirimler", Context.MODE_PRIVATE)
    private val library get() = app.library

    private fun <T> stored(key: String, serializer: KSerializer<T>): T? = preferences.getString(key, null)?.let { try { lenientJson.decodeFromString(serializer, it) } catch (_: SerializationException) { null } }
    private fun <T> keep(key: String, serializer: KSerializer<T>, value: T) = preferences.edit().putString(key, lenientJson.encodeToString(serializer, value)).apply()

    private val mutableSettings = MutableStateFlow(stored("ayarlar", AlertSettings.serializer()) ?: AlertSettings())
    val settings: StateFlow<AlertSettings> = mutableSettings
    private val mutableReminders = MutableStateFlow(stored("bekleyenler", ListSerializer(Reminder.serializer())).orEmpty())
    /** Saati gelmemiş bildirimler. */
    val reminders: StateFlow<List<Reminder>> = mutableReminders
    private val mutableMatches = MutableStateFlow(stored("maclar", ListSerializer(SportsMatch.serializer())).orEmpty())
    /** Tek tek "Hatırlat" denen maçlar. */
    val matches: StateFlow<List<SportsMatch>> = mutableMatches
    private val mutableUpcoming = MutableStateFlow(stored("bulunanlar", ListSerializer(FoundProgramme.serializer())).orEmpty())
    val upcoming: StateFlow<List<FoundProgramme>> = mutableUpcoming
    val isScanning = MutableStateFlow(false)
    private var scanned = 0L

    val isAllowed get() = NotificationManagerCompat.from(app).areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun update(change: (AlertSettings) -> AlertSettings) {
        val old = mutableSettings.value
        val new = change(old)
        mutableSettings.value = new
        keep("ayarlar", AlertSettings.serializer(), new)
        if (!new.isOn) plan("") { emptyList() }
        if (old.episodes != new.episodes) preferences.edit().remove("bolumBakisi").apply()
        schedule()
        if (new.isOn && old != new) library.scope.launch { if (old.followed != new.followed) scan(); check() }
    }

    // region Zamanlama

    /** Öneki `prefix` olan bekleyenlerin yerine yenilerini koyar. */
    private fun plan(prefix: String, list: (List<Reminder>) -> List<Reminder>) {
        mutableReminders.update { old -> (old.filter { !it.id.startsWith(prefix) } + list(old.filter { it.id.startsWith(prefix) })).distinctBy { it.id }.sortedBy { it.at } }
        keep("bekleyenler", ListSerializer(Reminder.serializer()), mutableReminders.value)
        arm()
    }

    /** Saati gelenleri gösterir ve sıradaki için alarm kurar. */
    fun arm() {
        val due = mutableReminders.value.filter { it.at <= now() }
        if (due.isNotEmpty()) {
            mutableReminders.update { list -> list.filter { it.at > now() } }
            keep("bekleyenler", ListSerializer(Reminder.serializer()), mutableReminders.value)
            // Cihaz uzun süre kapalı kaldıysa geçmiş bildirimler yığılmasın.
            if (mutableSettings.value.isOn) for (reminder in due) if (reminder.at > now() - 3 * 3600) show(reminder)
        }
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = PendingIntent.getBroadcast(app, 1, Intent(app, AlertReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val next = mutableReminders.value.firstOrNull()
        if (next == null) alarms.cancel(intent)
        else if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at * 1000, intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at * 1000, intent)
    }

    private fun show(reminder: Reminder) {
        if (!isAllowed) return
        val channel = if (reminder.isSilent) "sessiz" else "genel"
        if (Build.VERSION.SDK_INT >= 26) (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel(channel, if (reminder.isSilent) tr("Gece bildirimleri (sessiz)") else tr("Bildirimler"), if (reminder.isSilent) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(app, reminder.id.hashCode(), link(app, reminder.open), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification: Notification = NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.bildirim).setContentTitle(reminder.title).setContentText(reminder.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.text)).setContentIntent(open).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(app).notify(reminder.id.hashCode(), notification) } catch (_: SecurityException) { }
    }

    private fun send(id: String, title: String, text: String, item: MediaItem) = show(Reminder(id, now(), title, text, linkTo(item)))

    /** Listeler ve widget'lar dört saatte bir arkada yenilenir. Ne zaman çalışacağına Android karar verir. */
    fun schedule() {
        val jobs = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        // Uygulama açılınca yeni filmler hazır olsun diye bildirimler kapalıyken de çalışır, o zaman mobil veri harcamaz.
        val network = if (mutableSettings.value.isOn) JobInfo.NETWORK_TYPE_ANY else JobInfo.NETWORK_TYPE_UNMETERED
        val period = (if (app.isTelevision()) 2 else 4) * 3_600_000L
        @Suppress("DEPRECATION") if (jobs.allPendingJobs.any { it.id == JOB && it.intervalMillis == period && it.networkType == network }) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(app, RefreshJob::class.java)).setRequiredNetworkType(network).setPeriodic(period).setPersisted(true).build())
    }

    // endregion
    // region Elle kurulanlar

    private fun programmeId(channel: MediaItem, programme: Programme) = "program-${channel.id}-${programme.start}"
    fun reminds(list: List<Reminder>, channel: MediaItem, programme: Programme) = programmeId(channel, programme).let { id -> list.any { it.id == id } }

    fun forget(reminder: Reminder) = plan(reminder.id) { emptyList() }

    /** İki dakika önce haber verir. */
    fun toggle(channel: MediaItem, programme: Programme) = programmeId(channel, programme).let { id ->
        plan(id) { old -> if (old.isNotEmpty() || programme.start <= now()) emptyList() else listOf(Reminder(id, programme.start - 120, programme.title, tr("{1} kanalında başlıyor.", channel.name), linkTo(channel))) }
    }

    fun toggle(match: SportsMatch) {
        mutableMatches.update { list -> (if (list.any { it.id == match.id }) list.filter { it.id != match.id } else list + match).filter { it.start > now() } }
        keep("maclar", ListSerializer(SportsMatch.serializer()), mutableMatches.value)
        planMatches()
    }

    private fun planMatches() {
        val (settings, sports) = mutableSettings.value to app.sports.state.value
        val own = if (settings.matches) sports.own.take(10) else emptyList()
        plan("mac-") { if (!settings.isOn) emptyList() else SportsMatch.unique(own + mutableMatches.value).mapNotNull { AlertPlan.match(it, settings.matchLead, sports.channels[it.id]?.firstOrNull()?.first?.name, now()) } }
    }

    fun follow(typed: String): Boolean {
        val name = AlertPlan.followName(typed) ?: return false
        if (mutableSettings.value.followed.none { it.searchKey == name.searchKey }) update { it.copy(followed = it.followed + name) }
        return true
    }

    fun unfollow(name: String) = update { it.copy(followed = it.followed - name) }

    /** Takip edilenleri yayın akışında arar. */
    suspend fun scan() {
        if (isScanning.value) return
        isScanning.value = true
        try {
            val keys = mutableSettings.value.followed.map { it.searchKey }
            val found = ArrayList<FoundProgramme>()
            if (keys.isNotEmpty()) {
                val live = library.catalog(MediaKind.Live).value
                fun group(group: LiveGroup) = live.liveSections.firstOrNull { it.id == group.name }?.items.orEmpty()
                // Maçlar çoğunlukla spor kanallarındadır.
                val channels = (library.favorites.value.filter { it.kind == MediaKind.Live } + library.recentChannels.value + group(LiveGroup.Sport).take(40) + group(LiveGroup.National)).distinctBy { it.name.searchKey }.take(90)
                // Sunucuyu yormamak için aynı anda dört kanala sorulur.
                for (batch in channels.chunked(4)) coroutineScope {
                    for ((channel, programmes) in batch.map { async { it to library.programmes(it) } }.awaitAll()) for (programme in programmes)
                        if (programme.start > now() && programme.title.searchKey.let { title -> keys.any(title::contains) }) found += FoundProgramme(channel, programme.title, programme.start, programme.end)
                }
                scanned = now()
            }
            mutableUpcoming.value = found.sortedBy { it.start }.take(12)
            keep("bulunanlar", ListSerializer(FoundProgramme.serializer()), mutableUpcoming.value)
            val announced = preferences.getStringSet("duyurulanlar", null).orEmpty()
            plan("takip-") { mutableUpcoming.value.filter { it.id !in announced }.map { Reminder("takip-${it.id}", maxOf(now(), it.start - 300), it.title, "${it.channel.name}, ${clock(it.start)}", linkTo(it.channel)) } }
            // Başlamasına az kala haber verilenler yeniden bakınca yinelenmez.
            preferences.edit().putStringSet("duyurulanlar", mutableUpcoming.value.filter { it.start - 300 <= now() }.mapTo(HashSet()) { it.id }).apply()
        } finally { isScanning.value = false }
    }

    private fun clock(at: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(at * 1000))

    // endregion
    // region Bakış

    private val checking = Mutex()

    /** Listeler yenilendikten sonra ve arka planda çağrılır. */
    suspend fun check() {
        if (!mutableSettings.value.isOn || !checking.tryLock()) return
        try {
            planWeather()
            if (mutableSettings.value.matches) { app.sports.refresh(); app.sports.settle(); app.sports.findChannels() }
            planMatches()
            for (kind in listOf(MediaKind.Movie, MediaKind.Series)) announce(kind)
            planEpisodes()
            if (scanned < now() - 30 * 60) scan()
        } finally { checking.unlock() }
    }

    private suspend fun planWeather() {
        val settings = mutableSettings.value
        val spot = app.weather.lastSpot
        if (!settings.rain || spot == null) plan("yagmur-") { emptyList() }
        else quietly { RainForecast.load(spot.first, spot.second) }?.let { forecast ->
            val last = preferences.getLong("yagmurHaberi", 0)
            val list = AlertPlan.rain(forecast.spells, settings.rainLead, last in now() - settings.rainLead.seconds - 3 * 3600..now(), now())
            // Henüz çıkmamış bildirimin saati ileridedir, yalnızca çıkan sayılır.
            (list.firstOrNull()?.at ?: last).let { if (it > last && last <= now()) preferences.edit().putLong("yagmurHaberi", it).apply() else if (last > now()) preferences.edit().putLong("yagmurHaberi", it).apply() }
            plan("yagmur-") { list }
        }
        if (!settings.warnings || spot == null) { plan("uyari-") { emptyList() }; return }
        val weather = app.weather.state.value
        val details = quietly { WeatherDetails.load(spot.first, spot.second, weather.chosen, weather.keys) } ?: return
        // Aynı uyarı bir buçuk gün yinelenmez.
        val sent = preferences.getStringSet("uyariSaatleri", null).orEmpty().mapNotNull { it.split('=').let { (kind, at) -> kind to at.toLong() } }.filter { it.second in now() - 36 * 3600..now() }.toMap()
        val list = AlertPlan.warnings(details.warnings, settings.warningLead, sent.keys, now())
        preferences.edit().putStringSet("uyariSaatleri", (sent + list.associate { it.id.removePrefix("uyari-") to it.at }).mapTo(HashSet()) { "${it.key}=${it.value}" }).apply()
        plan("uyari-") { list }
    }

    private suspend fun announce(kind: MediaKind) {
        val catalog = library.catalog(kind).value
        val newest = catalog.newest.firstOrNull()?.addedAt ?: 0
        val word = if (kind == MediaKind.Movie) tr("film") else tr("dizi")
        val wishes = app.extras.wishes.value.filter { it.kind == kind }
        if (wishes.isNotEmpty()) for ((wish, item) in withContext(Dispatchers.Default) { wishes.mapNotNull { wish -> catalog.find(wish)?.let { wish to it } } }) {
            send("geldi-${wish.id}", tr("{1} geldi", wish.name), tr("Beklediğin {1} artık hesabında. Açmak için dokun.", word), item)
            app.extras.toggleWish(wish)
        }
        val key = "sonGorulen-${kind.name}"
        val last = preferences.getLong(key, 0)
        if (newest > last) preferences.edit().putLong(key, newest).apply()
        // İlk bakışta eldeki içerik yeni sayılmaz.
        if (last == 0L || newest <= last) return
        val settings = mutableSettings.value
        val new = catalog.newest.filter { it.addedAt > last }
        val liked = withContext(Dispatchers.Default) {
            val seen = HashSet<String>()
            catalog.genres.filter { it.id in settings.genres.map(Genre::name) }.mapNotNull { genre -> genre.items.addedAfter(last).filter { seen.add(it.id) }.sortedByDescending { it.addedAt }.ifEmpty { null }?.let { genre.title to it } }
        }
        fun names(list: List<MediaItem>) = list.take(3).joinToString { ProviderTitle.of(it.name).name }
        if (kind == MediaKind.Movie && settings.films) {
            // Tek bildirimde toplanır, sevilen türler başta yazar.
            val ordered = (liked.flatMap { it.second } + new).distinctBy { it.id }
            val count = if (new.size == catalog.newest.size) "${new.size}+" else "${new.size}"
            send("yeni-filmler", if (new.size == 1) tr("Yeni film eklendi") else tr("{1} yeni film eklendi", count), names(ordered), ordered[0])
        } else for ((genre, items) in liked) send("yeni-${kind.name}-$genre", tr("{1}: {2} yeni {3}", genre, items.size, word), names(items), items[0])
    }

    /** Takip edilen diziler: favoriler, yarım kalanlar ve bölümü izlenmiş olanlar. */
    fun followedSeries(): List<MediaItem> = (library.favorites.value + library.progress.value.map { it.item }).filter { it.kind == MediaKind.Series }.distinctBy { it.id }

    /** İki haftalık yeni bölümler, günde bir kez kurulur. */
    private suspend fun planEpisodes() {
        if (!mutableSettings.value.episodes) { plan("bolum-") { emptyList() }; return }
        if (preferences.getLong("bolumBakisi", 0) > now() - 86_400) return
        val titles = app.extras.titles.value
        val list = followedSeries().take(30).flatMap { series ->
            val info = titles.info(series) ?: return@flatMap emptyList()
            AlertPlan.episodes(series, info.id, quietly { titles.guide.episodeDates(info.id) }.orEmpty(), now())
        }
        plan("bolum-") { list.take(40) }
        preferences.edit().putLong("bolumBakisi", now()).apply()
    }

    suspend fun refreshInBackground() {
        // Zayıf televizyonda başka uygulamada izlenen filmi dondurmasın.
        if (app.isSmall && (app.playback.state.value.isOn || (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive)) return
        library.isReady.first { it }
        if (System.currentTimeMillis() - library.lastRefresh > 3_600_000L && library.options.value.refreshHours != MANUAL_REFRESH) library.refreshNow()
        app.tvHome.send()
        check()
    }

    // endregion

    /** iPhone yedeğindeki ayarlar. Bildirim izni burada ayrıca istenir, o yüzden kapalı gelir. */
    fun restore(settings: Map<String, Any?>) {
        val followed = (settings["takipEdilenler"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        val genres = (settings["bildirimTurleri"] as? List<*>)?.mapNotNull { title -> Genre.entries.firstOrNull { it.turkish == title } }.orEmpty()
        fun flag(key: String, old: Boolean) = settings[key] as? Boolean ?: old
        update {
            it.copy(films = flag("filmBildirimi", it.films), genres = it.genres + genres, episodes = flag("bolumBildirimi", it.episodes), rain = flag("yagmurBildirimi", it.rain), rainLead = Lead.of(settings["yagmurKacDakikaOnce"]) ?: it.rainLead,
                warnings = flag("havaUyarilari", it.warnings), warningLead = Lead.of(settings["havaUyarisiKacDakikaOnce"]) ?: it.warningLead, matches = flag("macHatirlatmasi", it.matches), matchLead = Lead.of(settings["macKacDakikaOnce"]) ?: it.matchLead,
                followed = (it.followed + followed).distinctBy { name -> name.searchKey })
        }
    }

    companion object {
        private const val JOB = 1
        const val LINK = "ac"
        fun link(context: Context, place: String?): Intent = Intent(context, MainActivity::class.java).setAction("ac:$place").putExtra(LINK, place).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun linkTo(item: MediaItem) = "icerik:${item.id}"
    }
}

/** Beklenen yapımın hesaplardaki karşılığı. Yılı bir yıldan fazla ayrı olan başka yapımdır. */
fun com.olcayaksoy01.olcstream.core.Catalog.find(title: TitleInfo): MediaItem? {
    val names = setOfNotNull(title.name.titleKey, title.originalName?.titleKey)
    return search(title.name, 60).plus(title.originalName?.let { search(it, 60) }.orEmpty()).firstOrNull { item ->
        val own = ProviderTitle.of(item.name)
        own.name.titleKey in names && (own.year == null || title.year == null || kotlin.math.abs(own.year - title.year) <= 1)
    }
}

/** Alarm çalınca ve cihaz yeniden açılınca. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.app.notifier.arm()
        context.app.notifier.schedule()
    }
}

class RefreshJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(parameters: JobParameters): Boolean {
        work = app.library.scope.launch { app.notifier.refreshInBackground(); AppIcon.settle(app); jobFinished(parameters, false) }
        return true
    }
    override fun onStopJob(parameters: JobParameters): Boolean { work?.cancel(); return true }
}
