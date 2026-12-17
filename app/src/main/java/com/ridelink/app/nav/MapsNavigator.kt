package com.ridelink.app.nav

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.ridelink.app.core.Message
import com.ridelink.app.core.NavPort

/**
 * Starts Google Maps turn-by-turn navigation.
 *
 * Background activity starts are restricted on Android 10+. This works because RideService is a
 * foreground service with a visible notification and/or the app is in the foreground when the
 * command arrives. A later improvement would be a full-screen intent or the overlay
 * (SYSTEM_ALERT_WINDOW) permission, which are both exempt from the restriction.
 */
class MapsNavigator(context: Context) : NavPort {
    private val ctx = context.applicationContext

    override fun navigate(cmd: Message.Navigate) = navigate(cmd.query, cmd.twoWheeler)

    /** Fallback "Open in Google Maps": hands the trip to the Maps app (full screen). */
    fun navigate(query: String, twoWheeler: Boolean) {
        val q = Uri.encode(query)
        val mode = if (twoWheeler) "l" else "d"
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$q&mode=$mode"))
            .setPackage(MAPS_PACKAGE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (start(maps)) return
        start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Google Maps has no public API to end navigation. Best effort: bring our own UI back to the
     * front; the rider can end guidance in Maps itself.
     */
    override fun stop() {
        start(
            Intent().setClassName(ctx.packageName, "com.ridelink.app.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        )
    }

    private fun start(intent: Intent): Boolean = try {
        ctx.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No activity for $intent", e)
        false
    } catch (e: RuntimeException) { // e.g. SecurityException / background start blocked
        Log.w(TAG, "Failed to start $intent", e)
        false
    }

    private companion object {
        const val TAG = "MapsNavigator"
        const val MAPS_PACKAGE = "com.google.android.apps.maps"
    }
}
