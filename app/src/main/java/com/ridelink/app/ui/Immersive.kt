package com.ridelink.app.ui

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Full-screen ("immersive sticky") mode: hides the status bar and the navigation bar / gesture pill.
 *
 * Android never lets a normal app block system gestures completely: an edge swipe still reveals the
 * bars briefly, and they hide again by themselves (BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE). Full
 * lock-down would need app pinning, which would also block hand-offs to Google Maps and music apps.
 */
fun Window.enterImmersive() {
    WindowCompat.setDecorFitsSystemWindows(this, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        // Use the area beside the camera cut-out in landscape too.
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    WindowCompat.getInsetsController(this, decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * Call inside a Compose `Dialog` / `AlertDialog` slot: dialogs get their own window, which would
 * otherwise bring the system bars back while it is open.
 */
@Composable
fun ImmersiveDialog() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SideEffect { window.enterImmersive() }
}
