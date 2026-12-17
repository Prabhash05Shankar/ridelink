package com.ridelink.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.ridelink.app.MainActivity
import com.ridelink.app.R
import com.ridelink.app.call.CallBridge
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.link.NearbyLink
import com.ridelink.app.media.MediaBridge
import com.ridelink.app.nav.InAppNavigator
import com.ridelink.app.nav.osm.PhotonSearch
import com.ridelink.app.telemetry.TelemetryTracker

/**
 * Foreground service that keeps the ride alive while Maps is in front or the screen is off.
 * It owns all platform bridges and plugs them into [RideHub] as ports.
 */
class RideService : LifecycleService() {

    private var link: NearbyLink? = null
    private var media: MediaBridge? = null
    private var calls: CallBridge? = null
    private var telemetry: TelemetryTracker? = null
    private var navigator: InAppNavigator? = null
    private var currentRole: Role? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val role = intent?.getStringExtra(EXTRA_ROLE)?.let(Role::valueOf) ?: currentRole ?: Role.SOLO
        goForeground(role)
        if (role != currentRole) {
            tearDown()
            setUp(role)
        }
        return START_STICKY
    }

    private fun setUp(role: Role) {
        currentRole = role
        RideHub.setRole(role)

        // Search works on every phone (the remote searches with its own data, then sends lat,lng).
        RideHub.placeSearch = PhotonSearch()
        // The phone with the map (SOLO / DISPLAY) runs routing + guidance. A CONTROLLER's Navigate
        // commands are routed to the peer by RideHub; if the peer is gone it still navigates locally.
        navigator = InAppNavigator(this, lifecycleScope).also { it.start(); RideHub.navPort = it }

        // Audio + calls live on the phone that has the SIM/headset: SOLO or CONTROLLER.
        if (role != Role.DISPLAY) {
            media = MediaBridge(this, lifecycleScope).also { it.start(); RideHub.mediaPort = it }
            calls = CallBridge(this).also { it.start(); RideHub.callPort = it }
        }
        // GPS speed comes from the mounted phone: SOLO or DISPLAY. Battery is reported by all.
        telemetry = TelemetryTracker(this, lifecycleScope).also { it.start(trackSpeed = role != Role.CONTROLLER) }

        if (role != Role.SOLO) {
            link = NearbyLink(this, lifecycleScope).also { RideHub.transport = it; it.start(role) }
        }
    }

    private fun tearDown() {
        link?.stop(); link = null
        media?.stop(); media = null
        calls?.stop(); calls = null
        telemetry?.stop(); telemetry = null
        navigator?.close(); navigator = null
        RideHub.transport = null; RideHub.navPort = null; RideHub.placeSearch = null; RideHub.mediaPort = null; RideHub.callPort = null
        RideHub.setLinkState(LinkState.Idle)
        currentRole = null
    }

    override fun onDestroy() {
        tearDown()
        RideHub.setRole(null)
        super.onDestroy()
    }

    private fun goForeground(role: Role) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.channel_ride), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RideService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ride)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.ride_active, role.name.lowercase()))
            .setContentIntent(open)
            .addAction(0, getString(R.string.end_ride), stop)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 29) {
            var t = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            if (role != Role.CONTROLLER && hasLocationPermission()) t = t or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            t
        } else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n, type)
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    companion object {
        private const val CHANNEL_ID = "ride"
        private const val NOTIFICATION_ID = 7
        private const val EXTRA_ROLE = "role"
        private const val ACTION_STOP = "com.ridelink.app.STOP"

        fun start(context: Context, role: Role) {
            ContextCompat.startForegroundService(
                context, Intent(context, RideService::class.java).putExtra(EXTRA_ROLE, role.name),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RideService::class.java))
        }
    }
}
