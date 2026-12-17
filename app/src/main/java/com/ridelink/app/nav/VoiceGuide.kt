package com.ridelink.app.nav

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Spoken turn prompts. Uses the navigation-guidance audio usage and grabs transient "may duck"
 * focus while speaking, so music lowers briefly and the prompt follows audio routing to the
 * Bluetooth headset. Call from the main thread.
 */
class VoiceGuide(context: Context) : TextToSpeech.OnInitListener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .build()
    private val tts = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    private var pending: String? = null
    private var seq = 0

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val r = tts.setLanguage(Locale.forLanguageTag("en-IN"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.getDefault())
        tts.setAudioAttributes(attrs)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = release()
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = release()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = release()
        })
        ready = true
        pending?.let { pending = null; announce(it) }
    }

    /** Speaks [text], interrupting any prompt still playing. Queued (latest wins) until TTS is ready. */
    fun announce(text: String) {
        if (!ready) { pending = text; return }
        audio?.requestAudioFocus(focus)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ridelink-${seq++}")
    }

    fun shutdown() {
        ready = false
        pending = null
        tts.stop()
        tts.shutdown()
        audio?.abandonAudioFocusRequest(focus)
    }

    private fun release() {
        if (ready && !tts.isSpeaking) audio?.abandonAudioFocusRequest(focus)
    }
}
