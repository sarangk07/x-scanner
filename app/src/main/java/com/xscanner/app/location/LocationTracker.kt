package com.xscanner.app.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** GPS location without Google Play Services. */
class LocationTracker(context: Context) {
    private val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @SuppressLint("MissingPermission")
    fun lastKnown(): Location? = try {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in lm.allProviders }
            .mapNotNull { lm.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
    } catch (e: Exception) {
        null
    }

    @SuppressLint("MissingPermission")
    fun updates(): Flow<Location> = callbackFlow {
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                trySend(location)
            }
        }
        val all = lm.allProviders
        val providers = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in all) {
            providers.add(LocationManager.FUSED_PROVIDER)
        } else {
            if (LocationManager.GPS_PROVIDER in all) providers.add(LocationManager.GPS_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in all) providers.add(LocationManager.NETWORK_PROVIDER)
        }
        val request = LocationRequestCompat.Builder(1_000L)
            .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY)
            .setMinUpdateDistanceMeters(0f)
            .build()
        try {
            for (p in providers) {
                LocationManagerCompat.requestLocationUpdates(lm, p, request, listener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            LocationManagerCompat.removeUpdates(lm, listener)
            close(e)
            return@callbackFlow
        }
        awaitClose { LocationManagerCompat.removeUpdates(lm, listener) }
    }
}
