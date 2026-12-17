package com.ridelink.app.media

import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Album art of the current track on THIS phone. Local only: bitmaps are not sent over the link. */
object NowPlayingArt {
    private val _bitmap = MutableStateFlow<Bitmap?>(null)
    val bitmap: StateFlow<Bitmap?> = _bitmap.asStateFlow()

    fun set(b: Bitmap?) { _bitmap.value = b }
}
