package com.ridelink.app.media

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import com.ridelink.app.core.MediaAction
import com.ridelink.app.core.MediaPort
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.notify.RideNotificationListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Observes and controls whatever app is playing media on this phone.
 *
 * Reading other apps' media sessions requires notification-listener access; until that is
 * granted we wait on [RideNotificationListener.connected] and attach once it flips to true.
 */
class MediaBridge(context: Context, private val scope: CoroutineScope) : MediaPort {
    private val ctx = context.applicationContext
    private val sessions: MediaSessionManager? = ctx.getSystemService(MediaSessionManager::class.java)
    private val audio: AudioManager? = ctx.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    private var current: MediaController? = null
    private var listening = false
    private var waitJob: Job? = null

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        pick(list.orEmpty())
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = report()
        override fun onPlaybackStateChanged(state: PlaybackState?) = report()
        override fun onSessionDestroyed() = refresh()
    }

    fun start() {
        if (attach()) return
        waitJob?.cancel()
        waitJob = scope.launch {
            RideNotificationListener.connected.filter { it }.first()
            attach()
        }
    }

    fun stop() {
        waitJob?.cancel(); waitJob = null
        if (listening) runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsListener) }
        listening = false
        current?.unregisterCallback(callback)
        current = null
        NowPlayingArt.set(null)
    }

    /** @return false if notification access is not granted yet. */
    private fun attach(): Boolean = if (sessions == null) true else try {
        val component = RideNotificationListener.componentName(ctx)
        if (!listening) {
            sessions.addOnActiveSessionsChangedListener(sessionsListener, component, main)
            listening = true
        }
        pick(sessions.getActiveSessions(component))
        true
    } catch (e: SecurityException) {
        Log.i(TAG, "No notification access yet; media sessions unavailable")
        false
    }

    private fun refresh() {
        val s = sessions ?: return pick(emptyList())
        try {
            pick(s.getActiveSessions(RideNotificationListener.componentName(ctx)))
        } catch (e: SecurityException) {
            pick(emptyList())
        }
    }

    /** Prefer the session that is actually playing; else the most recent one (list is ordered). */
    private fun pick(list: List<MediaController>) {
        val next = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        if (next?.sessionToken != current?.sessionToken) {
            current?.unregisterCallback(callback)
            current = next
            next?.registerCallback(callback, main)
        }
        report()
    }

    private fun report() {
        val c = current
        if (c == null) {
            RideHub.onLocalMediaState(null)
            NowPlayingArt.set(null)
            return
        }
        val md = c.metadata
        NowPlayingArt.set(
            md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
        )
        RideHub.onLocalMediaState(
            Message.MediaState(
                title = md?.getString(MediaMetadata.METADATA_KEY_TITLE),
                artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                playing = c.playbackState?.state == PlaybackState.STATE_PLAYING,
                sourceApp = appLabel(c.packageName),
            ),
        )
    }

    private fun appLabel(pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    override fun perform(action: MediaAction) {
        val c = current
        if (c != null) {
            val t = c.transportControls
            when (action) {
                MediaAction.PLAY -> t.play()
                MediaAction.PAUSE -> t.pause()
                MediaAction.TOGGLE ->
                    if (c.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play()
                MediaAction.NEXT -> t.skipToNext()
                MediaAction.PREVIOUS -> t.skipToPrevious()
            }
            return
        }
        // No session yet: a media key wakes the last-used music app.
        val code = when (action) {
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.TOGGLE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        val am = audio ?: return
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }

    private companion object { const val TAG = "MediaBridge" }
}
