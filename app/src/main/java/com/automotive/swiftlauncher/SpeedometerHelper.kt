package com.automotive.swiftlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

class SpeedometerHelper(
    private val context: Context,
    private val onSpeedUpdate: (speedValue: Int, location: Location?) -> Unit
) {
    private val locationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var isListening = false

    private val handler = android.os.Handler(Looper.getMainLooper())
    private val expired = Runnable { onSpeedUpdate(-1, null) }
    private fun invalidate() {
        handler.removeCallbacks(expired)
        expired.run()
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val age = ((android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1000000L).coerceAtLeast(0L)
            if (age >= 5000L) {
                invalidate()
                return
            }
            handler.removeCallbacks(expired)
            handler.postDelayed(expired, 5000L - age)
            if (!location.hasSpeed() || !location.speed.isFinite()) {
                onSpeedUpdate(-1, location)
                return
            }
            val kmh = location.speed * 3.6f
            // Filter minor stationary GPS drift under 2 km/h
            val cleanKmh = if (kmh < 2.0f) 0 else kmh.roundToInt()
            onSpeedUpdate(cleanKmh, location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) = invalidate()
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isListening || !hasLocationPermission() || locationManager == null) return
        try {
            if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1000L,
                    0f,
                    locationListener,
                    Looper.getMainLooper()
                )
                isListening = true
            }
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(): Location? {
        if (!hasLocationPermission() || locationManager == null) return null
        return try {
            locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) {
            null
        }
    }

    fun stop() {
        invalidate()
        if (!isListening) return
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {}
        isListening = false
    }
}
