package com.ridelink.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.service.RideService
import com.ridelink.app.ui.shell.RideShell
import com.ridelink.app.ui.theme.WarnRed

@Composable
fun AppRoot(prefs: Prefs) {
    val context = LocalContext.current
    val role by RideHub.role.collectAsStateWithLifecycle()
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    val askEnd = { confirmEnd = true }

    // Registered before the screens so their own BackHandlers (e.g. shell: back -> dashboard) take precedence.
    BackHandler(enabled = role != null) { confirmEnd = true }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (val r = role) {
            null -> RoleSelectScreen(prefs)
            // Phones on the mount get the Android-Auto-style dashboard shell; the pocket phone keeps the remote.
            Role.SOLO, Role.DISPLAY -> RideShell(r, prefs = prefs, onEndRide = askEnd)
            Role.CONTROLLER -> RideScreen(r, showSpeed = false, prefs = prefs, onEndRide = askEnd)
        }
    }

    if (confirmEnd && role != null) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { ImmersiveDialog(); Text("End ride?") },
            text = { Text("This stops the phone link, music and call controls.") },
            confirmButton = {
                TextButton(onClick = { confirmEnd = false; RideService.stop(context) }) {
                    Text("End ride", color = WarnRed, style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEnd = false }) {
                    Text("Keep riding", style = MaterialTheme.typography.titleMedium)
                }
            },
        )
    }
}
