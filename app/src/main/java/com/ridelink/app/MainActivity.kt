package com.ridelink.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.RideHub
import com.ridelink.app.ui.AppRoot
import com.ridelink.app.ui.Prefs
import com.ridelink.app.ui.enterImmersive
import com.ridelink.app.ui.theme.RideLinkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.enterImmersive()
        setContent {
            val prefs = remember { Prefs(applicationContext) }
            val role by RideHub.role.collectAsStateWithLifecycle()
            // Keep the screen awake for the whole ride; let it sleep on the start screen.
            LaunchedEffect(role) {
                if (role != null) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    prefs.lastRole = role
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            RideLinkTheme { AppRoot(prefs) }
        }
    }

    // Coming back from Google Maps, a music app, the shade or a dialog can restore the bars.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.enterImmersive()
    }

    override fun onResume() {
        super.onResume()
        window.enterImmersive()
    }
}
