package com.ridelink.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.ui.theme.RejectRed
import com.ridelink.app.ui.theme.WarnRed

/** Mounted phone, shown whenever Google Maps is not in front. */
@Composable
fun DisplayScreen(onEndRide: () -> Unit) {
    val link by RideHub.link.collectAsStateWithLifecycle()
    val call by RideHub.call.collectAsStateWithLifecycle()
    val telemetry by RideHub.localTelemetry.collectAsStateWithLifecycle()
    // RideHub forwards Answer/Reject/End to the controller, which owns the SIM.
    if (call.status == CallStatus.RINGING) {
        CallTakeover(call.caller)
        return
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val connected = link is LinkState.Connected

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LinkChip(Modifier.weight(1f, fill = false))
            Spacer(Modifier.weight(1f))
            BatteryBadge(telemetry)
        }
        if (call.status == CallStatus.ACTIVE) ActiveCallBar(call.caller)

        if (landscape) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { SpeedReadout(telemetry.speedKmh, fontSizeSp = 160) }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { DisplayDetails(connected, link, onEndRide) }
            }
        } else {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SpeedReadout(telemetry.speedKmh, Modifier.fillMaxWidth().padding(vertical = 16.dp), fontSizeSp = 180)
                DisplayDetails(connected, link, onEndRide)
            }
        }
    }
}

@Composable
private fun ColumnScope.DisplayDetails(connected: Boolean, link: LinkState, onEndRide: () -> Unit) {
    if (connected) {
        DestinationPanel()
        MediaPanel(compact = true)
    } else {
        PairingPanel(link)
        DestinationPanel()
    }
    EndRideButton(onEndRide)
}

@Composable
private fun DestinationPanel() {
    val destination by RideHub.destination.collectAsStateWithLifecycle()
    val dest = destination ?: return
    SectionCard {
        DestinationLine(dest)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { RideHub.dispatch(Message.Navigate(dest, twoWheeler = true)) },
                modifier = Modifier.weight(1f).heightIn(min = 80.dp),
            ) {
                Icon(Icons.Filled.Map, null, Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open map", style = MaterialTheme.typography.titleLarge)
            }
            Button(
                onClick = { RideHub.dispatch(Message.StopNavigation) },
                modifier = Modifier.weight(1f).heightIn(min = 80.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RejectRed, contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Stop, null, Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
                Text("Stop", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
private fun PairingPanel(link: LinkState) {
    SectionCard {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (link) {
                is LinkState.Connecting -> CircularProgressIndicator(Modifier.size(64.dp))
                else -> Icon(
                    Icons.Filled.SettingsRemote, null, Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                when (link) {
                    is LinkState.Connecting -> "Connecting to ${link.peerName}…"
                    else -> "Waiting for your remote phone…"
                },
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                "Open RideLink on the other phone and tap Remote / Pillion",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (link is LinkState.Error) {
                Text(
                    link.message, style = MaterialTheme.typography.bodyMedium, color = WarnRed,
                    textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
