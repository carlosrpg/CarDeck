package com.carlosrpg.cardeck.car

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class Position(val lat: Double, val lon: Double, val accuracyM: Float)

/** Where the car is, from its GPS and from what other apps ask for, for as long as it is collected. Nothing without the fine location. */
fun positions(context: Context): Flow<Position> = callbackFlow {
    val manager = context.getSystemService(LocationManager::class.java)
    val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            if (l.hasAccuracy()) trySend(Position(l.latitude, l.longitude, l.accuracy))
        }

        // Android 11 calls them, and its own interface has no body for them.
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }
    while (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) delay(GRANT_MS)
    // Of the same listener Android keeps one request for each.
    for ((provider, every) in listOf(LocationManager.PASSIVE_PROVIDER to 0L, LocationManager.GPS_PROVIDER to EVERY_MS)) try {
        manager.requestLocationUpdates(provider, every, 0f, listener, Looper.getMainLooper())
    } catch (e: SecurityException) {
        Log.w("DeckGps", "no position", e)
    } catch (e: IllegalArgumentException) {
        Log.w("DeckGps", "no provider: $provider", e)
    }
    awaitClose { manager.removeUpdates(listener) }
}

private const val GRANT_MS = 10_000L
private const val EVERY_MS = 2_000L
