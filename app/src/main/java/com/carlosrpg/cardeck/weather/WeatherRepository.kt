package com.carlosrpg.cardeck.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException

/**
 * The weather where the car is, from Open-Meteo, which asks for no key or account. Only the position leaves the car, [rounded], and only
 * while a card shows the weather: every half an hour, and sooner after a failure. The last answer is kept in a file of the app, with
 * the rounded position it was for. [simulated]: a forecast in place of all that, for the emulator.
 */
class WeatherRepository(private val context: Context, scope: CoroutineScope, private val simulated: (() -> Forecast)?) {
    private val prefs by lazy { context.getSharedPreferences("weather", Context.MODE_PRIVATE) }
    private val wake = Channel<Unit>(Channel.CONFLATED)

    // Only touched by the one reader of [state], and kept while nothing shows it.
    private var kept: Forecast? = null
    private var problem: WeatherProblem? = null
    private var tries = 0
    private var next = 0L
    private var triedAt = 0L
    private var loaded = false

    val state: StateFlow<WeatherState> = flow {
        if (!loaded) load()
        while (true) {
            emit(now())
            if (SystemClock.elapsedRealtime() >= next) {
                problem = fetch()
                tries = failures(tries, problem)
                triedAt = SystemClock.elapsedRealtime()
                next = SystemClock.elapsedRealtime() + when (problem) {
                    null -> FRESH_MS
                    // Nothing was sent: it is only waiting for the owner to type the command.
                    WeatherProblem.NO_PERMISSION -> GRANT_MS
                    else -> retryMs(tries - 1)
                }
                emit(now())
            }
            withTimeoutOrNull((next - SystemClock.elapsedRealtime()).coerceIn(1, LOOK_MS)) { wake.receive() }
        }
    }.flowOn(Dispatchers.IO.limitedParallelism(1)).stateIn(scope, SharingStarted.WhileSubscribed(KEEP_MS), WeatherState())

    /** From a tap, after a problem. */
    fun retry() {
        next = 0
        wake.trySend(Unit)
    }

    private fun now() = WeatherState(kept?.usable(System.currentTimeMillis(), LocalDate.now()), problem, triedAt)

    private fun load() {
        loaded = true
        val body = prefs.getString(KEY_BODY, null) ?: return
        val at = prefs.getLong(KEY_AT, 0)
        kept = parsed(body, at, prefs.getString(KEY_PLACE, null)) ?: return
        val age = System.currentTimeMillis() - at
        if (age in 0..FRESH_MS) next = SystemClock.elapsedRealtime() + FRESH_MS - age
    }

    /** Null when it worked. */
    private suspend fun fetch(): WeatherProblem? {
        val at = System.currentTimeMillis()
        if (simulated != null) {
            kept = simulated.invoke()
            return null
        }
        if (LOCATION.none { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return WeatherProblem.NO_PERMISSION
        val fix = location()?.let { rounded(it.latitude) to rounded(it.longitude) }
        // No position yet: where the car last was.
        val (lat, lon) = fix ?: prefs.getString(KEY_WHERE, null)?.split(',')?.mapNotNull(String::toDoubleOrNull)?.takeIf { it.size == 2 }
            ?.let { (lat, lon) -> lat to lon } ?: return WeatherProblem.NO_LOCATION
        val body = try {
            ask(lat, lon)
        } catch (e: IOException) {
            Log.w(TAG, "no forecast: $e")
            return WeatherProblem.OFFLINE
        }
        val place = town(lat, lon)
        kept = parsed(body, at, place) ?: return WeatherProblem.OFFLINE
        prefs.edit {
            putString(KEY_BODY, body)
            putString(KEY_PLACE, place)
            putLong(KEY_AT, at)
            putString(KEY_WHERE, "$lat,$lon")
        }
        return null
    }

    private fun parsed(body: String, at: Long, place: String?) = try {
        parseForecast(body, at, place)
    } catch (e: JSONException) {
        null.also { Log.w(TAG, "forecast", e) }
    } catch (e: RuntimeException) {
        // A date that is none.
        null.also { Log.w(TAG, "forecast", e) }
    }

    /** The newest that any app has had, which costs nothing, else a new one. */
    @SuppressLint("MissingPermission") // [fetch] looks first; taken away in between, it throws.
    private suspend fun location(): Location? = try {
        val manager = context.getSystemService(LocationManager::class.java)
        // A provider can be off limits for the permission there is.
        fun last(provider: String) = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        val providers = manager.getProviders(true)
        val last = providers.mapNotNull(::last).maxByOrNull { it.time }
        val age = last?.let { System.currentTimeMillis() - it.time }
        val live = providers.filter { it != LocationManager.PASSIVE_PROVIDER }.maxByOrNull { it == LocationManager.GPS_PROVIDER }
        if (live == null || age != null && age in 0..OLD_MS) last else withTimeoutOrNull(LOCATE_MS) {
            suspendCancellableCoroutine { waiting ->
                val stop = CancellationSignal()
                waiting.invokeOnCancellation { stop.cancel() }
                manager.getCurrentLocation(live, stop, context.mainExecutor) { if (waiting.isActive) waiting.resume(it) }
            }
        } ?: last
    } catch (e: SecurityException) {
        null.also { Log.w(TAG, "location", e) }
    }

    private fun town(lat: Double, lon: Double): String? = try {
        // The form with a callback is of a later Android.
        @Suppress("DEPRECATION")
        if (!Geocoder.isPresent()) null else Geocoder(context).getFromLocation(lat, lon, 1)?.firstOrNull()
            ?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
    } catch (_: IOException) {
        null
    }

    private fun ask(lat: Double, lon: Double): String {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=7"
        val connection = URL(url).openConnection() as HttpURLConnection
        // The usual one names the device and its system.
        connection.setRequestProperty("User-Agent", "CarDeck")
        connection.connectTimeout = CONNECT_MS
        // It sometimes takes 15 s to answer.
        connection.readTimeout = ANSWER_MS
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        /** Either will do: the car may have no other source of a position than the GPS, which needs the first. */
        val LOCATION = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        private const val TAG = "DeckWeather"
        private const val KEY_BODY = "body"
        private const val KEY_PLACE = "place"
        private const val KEY_AT = "at"
        private const val KEY_WHERE = "where"
        private const val FRESH_MS = 30 * 60_000L
        private const val GRANT_MS = 5_000L
        private const val LOOK_MS = 60_000L
        private const val KEEP_MS = 5_000L
        private const val OLD_MS = 3_600_000L
        private const val LOCATE_MS = 15_000L
        private const val CONNECT_MS = 10_000
        private const val ANSWER_MS = 30_000
    }
}
