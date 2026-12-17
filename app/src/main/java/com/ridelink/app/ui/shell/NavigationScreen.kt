package com.ridelink.app.ui.shell

import androidx.compose.runtime.Composable
import com.ridelink.app.core.Role
import com.ridelink.app.ui.DriveContent
import com.ridelink.app.ui.Prefs

/**
 * The map experience inside the shell: ~2/3 live map (slim search, turn card, trip bar, Google Maps
 * hand-off) and ~1/3 current song + live notifications, next to the rail. Shares DriveScreen's code.
 */
@Composable
fun NavigationScreen(role: Role, prefs: Prefs, onEndRide: () -> Unit) {
    DriveContent(role, prefs, onEndRide, inShell = true)
}
