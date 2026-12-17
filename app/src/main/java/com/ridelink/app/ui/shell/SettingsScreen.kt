package com.ridelink.app.ui.shell

import com.ridelink.app.ui.ImmersiveDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ridelink.app.notify.RideNotificationListener
import com.ridelink.app.service.RideService
import com.ridelink.app.ui.Prefs
import com.ridelink.app.ui.nav.SavedPlaceDialog
import com.ridelink.app.ui.theme.Amber
import com.ridelink.app.ui.theme.WarnRed

private enum class EditPlace { HOME, WORK }

@Composable
fun SettingsScreen(prefs: Prefs) {
    val context = LocalContext.current
    var home by remember { mutableStateOf(prefs.home) }
    var work by remember { mutableStateOf(prefs.work) }
    var editing by remember { mutableStateOf<EditPlace?>(null) }
    var confirmMode by remember { mutableStateOf(false) }
    val version = remember { appVersion(context) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 4.dp))
        SettingRow(Icons.Filled.Home, "Home address", home.ifBlank { "Not set — tap to add" }) { editing = EditPlace.HOME }
        SettingRow(Icons.Filled.Work, "Work address", work.ifBlank { "Not set — tap to add" }) { editing = EditPlace.WORK }
        SettingRow(Icons.Filled.SwapHoriz, "Change mode", "Ends this ride and goes back to choosing Solo / Display / Remote") {
            confirmMode = true
        }
        SettingRow(Icons.Filled.Notifications, "Notification access", "Lets RideLink show your messages while riding") {
            runCatching { context.startActivity(RideNotificationListener.settingsIntent()) }
        }
        SettingRow(Icons.Filled.BatterySaver, "Battery optimisation", "Turn it off for RideLink so the ride isn't stopped in the background") {
            runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        SettingRow(Icons.Filled.Info, "RideLink", "Version $version", onClick = null)
    }

    editing?.let { which ->
        SavedPlaceDialog(
            title = if (which == EditPlace.HOME) "Home address" else "Work address",
            initial = if (which == EditPlace.HOME) home else work,
            onDismiss = { editing = null },
            onSave = { v ->
                if (which == EditPlace.HOME) { prefs.home = v; home = prefs.home } else { prefs.work = v; work = prefs.work }
                editing = null
            },
        )
    }
    if (confirmMode) {
        AlertDialog(
            onDismissRequest = { confirmMode = false },
            title = { ImmersiveDialog(); Text("Change mode?") },
            text = { Text("This ends the ride. You can then pick a different mode.") },
            confirmButton = {
                TextButton(onClick = { confirmMode = false; RideService.stop(context) }) {
                    Text("End ride", color = WarnRed, style = MaterialTheme.typography.titleMedium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmMode = false }) { Text("Cancel", style = MaterialTheme.typography.titleMedium) }
            },
        )
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF1C1C1C))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF2E2E2E)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(30.dp), tint = Amber)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Text(
                subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun appVersion(context: Context): String = runCatching {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, 0)
    }
    info.versionName
}.getOrNull() ?: "?"
