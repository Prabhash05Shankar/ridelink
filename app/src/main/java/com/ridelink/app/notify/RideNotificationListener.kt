package com.ridelink.app.notify

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Forwards incoming chat messages to [RideHub] while a ride is active. Notification access also
 * unlocks MediaSessionManager.getActiveSessions for [com.ridelink.app.media.MediaBridge].
 * The user must grant it manually via [settingsIntent].
 */
class RideNotificationListener : NotificationListenerService() {

    private var lastKey: Triple<String, String, String>? = null
    private var lastAt = 0L

    override fun onListenerConnected() { _connected.value = true }
    override fun onListenerDisconnected() { _connected.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (RideHub.role.value == null) return
        val pkg = sbn.packageName
        val n = sbn.notification ?: return
        if (pkg == packageName || sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category != Notification.CATEGORY_MESSAGE && pkg !in MESSENGERS) return

        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isEmpty() && text.isEmpty()) return

        val app = appLabel(pkg)
        val key = Triple(app, title, text)
        val now = System.currentTimeMillis()
        if (key == lastKey && now - lastAt < DEDUPE_MS) return
        lastKey = key; lastAt = now

        RideHub.onLocalNotification(Message.RideNotification(app, title, text, sbn.postTime))
    }

    /** Android 11+ package visibility may hide other apps; fall back to known names / package. */
    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        KNOWN_LABELS[pkg] ?: pkg
    }

    companion object {
        private const val DEDUPE_MS = 2_000L

        private val KNOWN_LABELS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram",
            "com.google.android.apps.messaging" to "Messages",
            "com.samsung.android.messaging" to "Messages",
            "com.instagram.android" to "Instagram",
            "com.facebook.orca" to "Messenger",
            "com.snapchat.android" to "Snapchat",
        )
        private val MESSENGERS = KNOWN_LABELS.keys

        private val _connected = MutableStateFlow(false)
        /** True while the system has this listener bound (access granted and service running). */
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        fun componentName(context: Context) = ComponentName(context, RideNotificationListener::class.java)

        fun isGranted(context: Context): Boolean =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun settingsIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}
