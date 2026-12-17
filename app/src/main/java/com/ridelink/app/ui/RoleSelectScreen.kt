package com.ridelink.app.ui

import android.content.res.Configuration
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ridelink.app.core.Role
import com.ridelink.app.service.RideService

private data class RoleOption(val role: Role, val title: String, val blurb: String, val icon: ImageVector)

private val options = listOf(
    RoleOption(Role.SOLO, "Single phone", "This phone on the mount does maps, music and calls", Icons.Filled.TwoWheeler),
    RoleOption(Role.DISPLAY, "Mounted screen", "This phone sits on the handlebar and shows the map", Icons.Filled.Smartphone),
    RoleOption(Role.CONTROLLER, "Remote / Pillion", "Control the mounted phone from your pocket or the back seat", Icons.Filled.SettingsRemote),
)

internal fun Role.label() = when (this) {
    Role.SOLO -> "Single phone"
    Role.DISPLAY -> "Mounted screen"
    Role.CONTROLLER -> "Remote / Pillion"
}

@Composable
fun RoleSelectScreen(prefs: Prefs) {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Role?>(null) }
    val lastRole = remember { prefs.lastRole }

    pending?.let { role ->
        PermissionGate(
            role = role,
            onReady = {
                prefs.lastRole = role
                pending = null
                RideService.start(context, role)
            },
            onCancel = { pending = null },
        )
        return
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "RideLink",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text("How is this phone riding today?", style = MaterialTheme.typography.titleMedium)

        if (lastRole != null) {
            Button(
                onClick = { pending = lastRole },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
            ) {
                Icon(Icons.Filled.Replay, null, Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text("Resume ${lastRole.label()}", style = MaterialTheme.typography.titleLarge)
            }
        }

        if (landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                options.forEach { RoleCard(it, Modifier.weight(1f)) { pending = it.role } }
            }
        } else {
            options.forEach { RoleCard(it, Modifier.fillMaxWidth()) { pending = it.role } }
        }
    }
}

@Composable
private fun RoleCard(option: RoleOption, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 140.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(option.icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(option.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    option.blurb,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
