package com.olcayaksoy01.olcstream.data

import com.olcayaksoy01.olcstream.core.tr

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.olcayaksoy01.olcstream.core.SourceException
import com.olcayaksoy01.olcstream.core.Weather
import com.olcayaksoy01.olcstream.core.WeatherDetails
import com.olcayaksoy01.olcstream.core.WeatherPlace
import com.olcayaksoy01.olcstream.core.WeatherProvider
import com.olcayaksoy01.olcstream.core.WeatherStation
import com.olcayaksoy01.olcstream.core.lenientJson
import com.olcayaksoy01.olcstream.core.quietly
import com.olcayaksoy01.olcstream.core.searchKey
import com.olcayaksoy01.olcstream.core.whole
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer

/** Saatlik tahminin altında yazan ek bilgi. */
enum class HourExtra(val title: String) { None(tr("Yok")), Wind(tr("Rüzgâr")), Gust(tr("Ani rüzgâr")), Feels(tr("Hissedilen")), Uv(tr("UV")), Rain(tr("Yağış miktarı")), Air(tr("Hava kalitesi")) }

data class WeatherState(
    val isOn: Boolean = true, val place: WeatherPlace? = null, val places: List<WeatherPlace> = emptyList(), val chosen: WeatherProvider? = null,
    val keys: Map<WeatherProvider, String> = emptyMap(), val feels: Boolean = false, val extra: HourExtra = HourExtra.Wind, val showsWarnings: Boolean = true,
    val weather: Weather? = null, val city: String? = null, val providers: List<WeatherProvider> = emptyList(), val station: WeatherStation? = null, val details: WeatherDetails? = null,
    val spot: Pair<Double, Double>? = null, val isLoading: Boolean = false, val problem: String? = null,
) {
    val temperatureText get() = details?.feelsLike?.takeIf { feels }?.let { "${it.whole()}°" } ?: weather?.temperatureText
    val rainChance get() = details?.hours?.take(6)?.mapNotNull { it.chance }?.maxOrNull()
}

/** Bulunulan ya da seçilen yerin hava durumu. Konum yalnızca yaklaşık istenir ve hava açıkken sorulur. */
class WeatherStore(private val context: Context, private val scope: CoroutineScope) {
    private val preferences = context.getSharedPreferences("hava", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(read())
    val state: StateFlow<WeatherState> = mutableState
    /** Son öğrenilen havanın kodu ve zamanı. Açılış sahnesi yeni hava gelmeden bununla çizilir. */
    val recent = MutableStateFlow(preferences.getInt("sonKod", -1).takeIf { it >= 0 }?.let { it to preferences.getLong("sonKodZamani", 0) })
    private var updated = 0L
    private var work: Job? = null

    private fun read(): WeatherState {
        val places = preferences.getString("yerler", null)?.let { lenientJson.decodeFromString(ListSerializer(WeatherPlace.serializer()), it) }.orEmpty()
        return WeatherState(
            preferences.getBoolean("acik", true), preferences.getString("yer", null)?.let { lenientJson.decodeFromString(WeatherPlace.serializer(), it) }, places,
            WeatherProvider.of(preferences.getString("kaynak", null)), WeatherProvider.entries.filter { it.needsKey }.associateWith { preferences.getString("anahtar-${it.id}", "").orEmpty() },
            preferences.getBoolean("hissedilen", false), HourExtra.entries.firstOrNull { it.name == preferences.getString("ek", null) } ?: HourExtra.Wind, preferences.getBoolean("uyarilar", true))
    }

    /** Yer, kaynak veya anahtar değişince hava beklemeden yenilenir. */
    fun update(change: (WeatherState) -> WeatherState) {
        val old = mutableState.value
        mutableState.update(change)
        val new = mutableState.value
        preferences.edit().putBoolean("acik", new.isOn).putString("yer", new.place?.let { lenientJson.encodeToString(WeatherPlace.serializer(), it) })
            .putString("yerler", lenientJson.encodeToString(ListSerializer(WeatherPlace.serializer()), new.places)).putString("kaynak", new.chosen?.id)
            .putBoolean("hissedilen", new.feels).putString("ek", new.extra.name).putBoolean("uyarilar", new.showsWarnings)
            .apply { for ((provider, key) in new.keys) putString("anahtar-${provider.id}", key) }.apply()
        if (old.place != new.place) mutableState.update { it.copy(weather = null, details = null, city = null, station = null, spot = null, problem = null) }
        if (old.place != new.place || old.chosen != new.chosen || old.keys != new.keys || old.isOn != new.isOn) refresh(force = true)
    }

    fun choose(place: WeatherPlace?) = update { it.copy(place = place, places = if (place == null || place in it.places) it.places else it.places + place) }
    fun remove(place: WeatherPlace) = update { it.copy(places = it.places - place, place = it.place.takeIf { chosen -> chosen != place }) }

    val isAllowed get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    /** Yer yazılmadı, konum izni de yok. */
    val needsPlace get() = state.value.place == null && !isAllowed

    /** Hava yarım saatten eskiyse yenilenir. */
    fun refresh(force: Boolean = false) {
        if (!state.value.isOn || needsPlace) return
        if (!force && (work?.isActive == true || System.currentTimeMillis() - updated < 30 * 60_000)) { updateDaylight(); return }
        work?.cancel()
        work = scope.launch {
            mutableState.update { it.copy(isLoading = true, problem = null) }
            val asked = state.value
            val spot = asked.place?.let { it.latitude to it.longitude } ?: locate()
            if (spot == null) { mutableState.update { it.copy(isLoading = false, problem = tr("Konum bulunamadı. Yerini elle yazabilirsin.")) }; return@launch }
            preferences.edit().putString("sonYer", "${(spot.first * 10).whole() / 10.0},${(spot.second * 10).whole() / 10.0}").apply()
            val report = WeatherProvider.current(spot.first, spot.second, asked.chosen, asked.keys)
            if (report == null) {
                mutableState.update { it.copy(isLoading = false, problem = if (asked.chosen?.needsKey == true) tr("{1} yanıt vermedi. Anahtarını kontrol et.", asked.chosen.title) else tr("Hava alınamadı. İnternet bağlantını kontrol et.")) }
                return@launch
            }
            val now = System.currentTimeMillis()
            recent.value = report.weather.code to now
            preferences.edit().putInt("sonKod", report.weather.code).putLong("sonKodZamani", now).apply()
            fun show() = mutableState.update { it.copy(weather = report.weather, providers = report.providers, station = report.station, spot = spot, city = asked.place?.name ?: it.city) }
            updated = System.currentTimeMillis()
            // Hissedilen derece ayrıntılarla gelir. Önce ölçülen yazılıp birkaç saniye sonra başka bir dereceye dönmesin.
            if (!asked.feels) show()
            val details = quietly { WeatherDetails.load(spot.first, spot.second, asked.chosen, asked.keys) }?.corrected(report.correction, report.weather)
            if (asked.feels) show()
            mutableState.update { it.copy(details = details ?: it.details, isLoading = false) }
            if (asked.place == null) cityName(spot)?.let { name -> mutableState.update { it.copy(city = name) } }
        }
    }

    suspend fun settle() { work?.join() }

    /** Eldeki hava yenilenmeden güneş battıysa "Güneşli" yazısı ve simgesi kalmaz. */
    private fun updateDaylight() = mutableState.update { now ->
        val (weather, spot) = (now.weather ?: return@update now) to (now.spot ?: return@update now)
        val lit = weather.lit(spot.first, spot.second)
        if (lit == weather) now else now.copy(weather = lit, details = now.details?.corrected(0.0, lit))
    }

    /** Arka plandaki işler ve widget'lar konum soramaz, seçili yeri ya da son öğrenilen yaklaşık yeri kullanır. */
    val lastSpot: Pair<Double, Double>? get() = state.value.place?.let { it.latitude to it.longitude }
        ?: preferences.getString("sonYer", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    @SuppressLint("MissingPermission")
    private suspend fun locate(): Pair<Double, Double>? {
        if (!isAllowed) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return lastSpot
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER).filter { it in manager.allProviders }
        fun known(provider: String): Location? = try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
        val recent = providers.mapNotNull(::known).maxByOrNull { it.time }?.takeIf { System.currentTimeMillis() - it.time < 30 * 60_000 }
        val found = recent ?: providers.firstOrNull { it == LocationManager.NETWORK_PROVIDER && manager.isProviderEnabled(it) }?.let { provider ->
            withTimeoutOrNull(12_000) {
                suspendCancellableCoroutine { next ->
                    val stop = CancellationSignal()
                    next.invokeOnCancellation { stop.cancel() }
                    try { LocationManagerCompat.getCurrentLocation(manager, provider, stop, ContextCompat.getMainExecutor(context)) { if (next.isActive) next.resume(it) } }
                    catch (_: SecurityException) { next.resume(null) }
                }
            }
        } ?: providers.mapNotNull(::known).maxByOrNull { it.time }
        return found?.let { it.latitude to it.longitude } ?: lastSpot
    }

    /** İl yerine ilçe gösterilir. */
    private suspend fun cityName(spot: Pair<Double, Double>): String? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        @Suppress("DEPRECATION")
        val found = try { Geocoder(context, Locale.forLanguageTag("tr")).getFromLocation(spot.first, spot.second, 1)?.firstOrNull() } catch (_: java.io.IOException) { null }
        listOfNotNull(found?.subAdminArea, found?.locality, found?.subLocality).firstOrNull { it != found?.adminArea } ?: found?.adminArea
    }

    suspend fun search(text: String): List<Pair<WeatherPlace, String>> {
        // "Kadıköy, İstanbul": virgülden sonrası sonuçları süzer.
        val (name, area) = text.substringBefore(',').trim() to text.substringAfter(',', "").trim().searchKey
        if (name.length < 2) return emptyList()
        return WeatherPlace.find(name).let { list -> list.filter { area.isEmpty() || area in it.second.searchKey }.ifEmpty { list } }
    }

    /** iPhone yedeğindeki yerler, kaynak ve anahtarlar. */
    fun restore(settings: Map<String, Any?>) {
        fun <T> decode(key: String, serializer: kotlinx.serialization.KSerializer<T>): T? = (settings[key] as? ByteArray)?.let {
            try { lenientJson.decodeFromString(serializer, it.toString(Charsets.UTF_8)) } catch (_: kotlinx.serialization.SerializationException) { null }
        }
        val place = decode("havaYeri", WeatherPlace.serializer())
        val places = decode("havaYerleri", ListSerializer(WeatherPlace.serializer())).orEmpty()
        update { old ->
            old.copy(
                place = old.place ?: place, places = (old.places + places + listOfNotNull(place)).distinct(), isOn = settings["havaDurumu"] as? Boolean ?: old.isOn,
                chosen = WeatherProvider.of(settings["havaKaynagi"] as? String) ?: old.chosen, feels = settings["havaHissedilen"] as? Boolean ?: old.feels,
                keys = old.keys.mapValues { (provider, key) -> key.ifEmpty { settings["${provider.id}Anahtari"] as? String ?: "" } },
                showsWarnings = (settings["havaUyariGizle"] as? Boolean)?.not() ?: old.showsWarnings)
        }
    }
}
