package com.ridelink.app.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.ridelink.app.core.Fix
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Battery level/charging (always) and GPS speed (optional) for this phone, reported to
 * [RideHub.onLocalTelemetry] on change, throttled to at most one report per second.
 */
class TelemetryTracker(context: Context, private val scope: CoroutineScope) {
    private val ctx = context.applicationContext
    private val locations = ctx.getSystemService(LocationManager::class.java)

    private var speedKmh: Float? = null
    private var batteryPct: Int? = null
    private var charging = false

    private var lastSent: Message.Telemetry? = null
    private var lastSentAt = 0L
    private var pendingJob: Job? = null
    private var staleJob: Job? = null
    private var batteryRegistered = false
    private var locationRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = onBattery(intent)
    }

    /** All callbacks implemented explicitly: on API < 30 they are not default methods. */
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onFix(location)
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = onStale()
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    @SuppressLint("MissingPermission")
    fun start(trackSpeed: Boolean) {
        if (!batteryRegistered) {
            val sticky = ContextCompat.registerReceiver(
                ctx, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            batteryRegistered = true
            sticky?.let(::onBattery)
        }
        if (trackSpeed && !locationRegistered && locations != null) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    locations.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER, 1000L, 0f, locationListener, Looper.getMainLooper(),
                    )
                    locationRegistered = true
                } catch (e: RuntimeException) { // SecurityException, or no GPS provider
                    Log.w(TAG, "GPS updates unavailable", e)
                }
            } else {
                Log.w(TAG, "ACCESS_FINE_LOCATION not granted; speed unavailable")
            }
        }
    }

    fun stop() {
        pendingJob?.cancel(); pendingJob = null
        staleJob?.cancel(); staleJob = null
        if (batteryRegistered) runCatching { ctx.unregisterReceiver(batteryReceiver) }
        if (locationRegistered) runCatching { locations?.removeUpdates(locationListener) }
        batteryRegistered = false
        locationRegistered = false
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        batteryPct = if (level >= 0 && scale > 0) level * 100 / scale else null
        charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        publish()
    }

    private fun onFix(location: Location) {
        speedKmh = if (location.hasSpeed()) location.speed * 3.6f else null
        RideHub.onLocalFix(
            Fix(
                point = GeoPoint(location.latitude, location.longitude),
                bearing = if (location.hasBearing()) location.bearing else null,
                speedKmh = speedKmh,
                accuracyM = if (location.hasAccuracy()) location.accuracy else null,
                timeMs = location.time,
            ),
        )
        staleJob?.cancel()
        staleJob = scope.launch {
            delay(STALE_MS)
            onStale()
        }
        publish()
    }

    private fun onStale() {
        speedKmh = null
        publish()
    }

    /** Sends now if the last report is >= 1s old, otherwise schedules one trailing report. */
    private fun publish() {
        val t = Message.Telemetry(speedKmh, batteryPct, charging)
        if (t == lastSent) return
        val wait = THROTTLE_MS - (SystemClock.elapsedRealtime() - lastSentAt)
        if (wait <= 0) {
            send(t)
        } else if (pendingJob?.isActive != true) {
            pendingJob = scope.launch {
                delay(wait)
                val latest = Message.Telemetry(speedKmh, batteryPct, charging)
                if (latest != lastSent) send(latest)
            }
        }
    }

    private fun send(t: Message.Telemetry) {
        lastSent = t
        lastSentAt = SystemClock.elapsedRealtime()
        RideHub.onLocalTelemetry(t)
    }

    private companion object {
        const val TAG = "TelemetryTracker"
        const val THROTTLE_MS = 1_000L
        const val STALE_MS = 5_000L
    }
}
