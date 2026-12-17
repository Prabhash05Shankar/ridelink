package com.ridelink.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ridelink.app.core.Role
import com.ridelink.app.notify.RideNotificationListener
import com.ridelink.app.ui.theme.OkGreen
import com.ridelink.app.ui.theme.WarnRed

/** Which runtime permissions each role wants. Features degrade gracefully if any are denied. */
object RidePermissions {
    fun required(role: Role): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        if (role == Role.DISPLAY || role == Role.SOLO) {
            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (role == Role.DISPLAY || role == Role.CONTROLLER) {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        if (role == Role.SOLO || role == Role.CONTROLLER) {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.CALL_PHONE)
        }
    }.distinct()

    fun needsNotificationAccess(role: Role) = role == Role.SOLO || role == Role.CONTROLLER

    fun missing(context: Context, role: Role): List<String> = required(role).filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    /** Human label for a permission, so denials can be shown as features. */
    fun featureOf(permission: String): String = when (permission) {
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION ->
            if (Build.VERSION.SDK_INT < 31) "Location (speed & phone link)" else "Location (speed)"
        Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.NEARBY_WIFI_DEVICES -> "Nearby devices (phone link)"
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS,
        Manifest.permission.CALL_PHONE -> "Phone (calls)"
        "android.permission.POST_NOTIFICATIONS" -> "Notifications (ride status)"
        else -> permission.substringAfterLast('.')
    }
}

private enum class GateStep { REQUEST, NOTIFICATION_ACCESS, SUMMARY }

/**
 * Asks for everything [role] needs, then calls [onReady]. Never blocks the ride: denied items are
 * listed and the user can start anyway. [onCancel] returns to role selection.
 */
@Composable
fun PermissionGate(role: Role, onReady: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable(role) { mutableStateOf(GateStep.REQUEST) }
    var denied by remember(role) { mutableStateOf(listOf<String>()) }
    var notifSkipped by rememberSaveable(role) { mutableStateOf(false) }

    fun afterRuntime() {
        step = if (RidePermissions.needsNotificationAccess(role) && !RideNotificationListener.isGranted(context)) {
            GateStep.NOTIFICATION_ACCESS
        } else GateStep.SUMMARY
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        denied = result.filterValues { !it }.keys.map(RidePermissions::featureOf).distinct()
        afterRuntime()
    }

    LaunchedEffect(role, step) {
        when (step) {
            GateStep.REQUEST -> {
                val missing = RidePermissions.missing(context, role)
                if (missing.isEmpty()) afterRuntime() else launcher.launch(missing.toTypedArray())
            }
            GateStep.SUMMARY -> if (denied.isEmpty() && !notifSkipped) onReady()
            GateStep.NOTIFICATION_ACCESS -> Unit
        }
    }

    // Coming back from the settings screen: continue automatically once access is granted.
    LifecycleResumeEffect(step) {
        if (step == GateStep.NOTIFICATION_ACCESS && RideNotificationListener.isGranted(context)) step = GateStep.SUMMARY
        onPauseOrDispose { }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (step) {
            GateStep.REQUEST -> {
                CircularProgressIndicator(Modifier.size(64.dp))
                Text("Checking permissions…", style = MaterialTheme.typography.titleLarge)
            }
            GateStep.NOTIFICATION_ACCESS -> NotificationAccessCard(
                onOpen = { runCatching { context.startActivity(RideNotificationListener.settingsIntent()) } },
                onSkip = { notifSkipped = true; step = GateStep.SUMMARY },
            )
            GateStep.SUMMARY -> {
                val problems = denied + if (notifSkipped) listOf("Notification access (music & messages)") else emptyList()
                if (problems.isEmpty()) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(72.dp), tint = OkGreen)
                    Text("Starting ride…", style = MaterialTheme.typography.headlineMedium)
                } else {
                    Icon(Icons.Filled.Warning, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("Some features are off", style = MaterialTheme.typography.headlineMedium)
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            problems.forEach {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Warning, null, tint = WarnRed)
                                    Spacer(Modifier.size(12.dp))
                                    Text(it, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            Text(
                                "You can enable them later in Android settings.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    BigButton("Start ride anyway", onClick = onReady)
                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                        Text("Back", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationAccessCard(onOpen: () -> Unit, onSkip: () -> Unit) {
    Icon(Icons.Filled.Notifications, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
    Text("Allow notification access", style = MaterialTheme.typography.headlineMedium)
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("RideLink needs this to:", style = MaterialTheme.typography.titleMedium)
            Text("• Show and control your music", style = MaterialTheme.typography.bodyLarge)
            Text("• Show incoming messages on your ride screen", style = MaterialTheme.typography.bodyLarge)
            Text(
                "On the next screen, find RideLink and switch it on, then come back.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    BigButton("Open settings", onClick = onOpen)
    OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Text("Skip for now", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun BigButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.fillMaxWidth().heightIn(min = 72.dp)) {
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}
