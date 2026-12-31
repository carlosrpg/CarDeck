package com.carlosrpg.cardeck.car

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/**
 * The speed by GPS, for the gates only: it can say no, never yes. It takes the positions that other apps ask for (the passive
 * provider: a map app that guides has the GPS on), so it costs nothing, and without the location permission there is none.
 */
class GpsSpeed(private val context: Context) {
    @Volatile private var last: Pair<Int, Long>? = null

    fun kmh(): Int? = last?.let { (kmh, at) -> gpsKmh(kmh, SystemClock.elapsedRealtime() - at) }

    /** Until it is cancelled: while the deck can be seen. From the main thread. */
    suspend fun listen() {
        val manager = context.getSystemService(LocationManager::class.java)
        val listener = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                // By when it came: some GPS drivers put the time of day where Android wants the time since the start.
                if (l.hasSpeed() && l.hasAccuracy() && l.accuracy <= ACCURATE_M) {
                    last = (l.speed * 3.6f).roundToInt() to SystemClock.elapsedRealtime()
                }
            }

            // Android 11 calls them, and its own interface has no body for them.
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        while (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) delay(GRANT_MS)
        try {
            manager.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 0, 0f, listener, Looper.getMainLooper())
            awaitCancellation()
        } catch (e: SecurityException) {
            Log.w("DeckGps", "no GPS speed", e)
        } catch (e: IllegalArgumentException) {
            Log.w("DeckGps", "no passive provider", e)
        } finally {
            manager.removeUpdates(listener)
        }
    }

    private companion object {
        const val ACCURATE_M = 30f
        const val GRANT_MS = 10_000L
    }
}

/** Not an old one, and not the wandering of a car that stands. */
internal fun gpsKmh(kmh: Int, ageMs: Long): Int? = kmh.takeIf { ageMs in 0..5_000 && it >= 5 }
