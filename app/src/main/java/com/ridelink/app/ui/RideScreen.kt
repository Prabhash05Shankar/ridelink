package com.ridelink.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.CallAction
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.MediaAction
import com.ridelink.app.core.Message
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.ui.nav.SearchSheet
import com.ridelink.app.ui.nav.TripBar
import com.ridelink.app.ui.nav.TurnCard
import com.ridelink.app.ui.nav.maneuverKindOf
import com.ridelink.app.ui.theme.AnswerGreen
import com.ridelink.app.ui.theme.OkGreen
import com.ridelink.app.ui.theme.RejectRed
import com.ridelink.app.ui.theme.WarnRed
import kotlin.math.abs
import kotlin.math.roundToInt

/** Main control surface for SOLO (with speed) and CONTROLLER (with link status + peer telemetry). */
@Composable
fun RideScreen(role: Role, showSpeed: Boolean, prefs: Prefs, onEndRide: () -> Unit) {
    val call by RideHub.call.collectAsStateWithLifecycle()
    if (call.status == CallStatus.RINGING) {
        CallTakeover(call.caller)
        return
    }
    val isController = role == Role.CONTROLLER
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusStrip(isController)
        if (call.status == CallStatus.ACTIVE) ActiveCallBar(call.caller)
        if (landscape) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isController) PeerGuidance()
                    if (showSpeed) LocalSpeed(fontSizeSp = 96) // smaller so media controls fit without scrolling
                    MediaPanel()
                }
                Column(
                    Modifier.weight(1.2f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { ControlSections(prefs, onEndRide) }
            }
        } else {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (isController) PeerGuidance()
                if (showSpeed) LocalSpeed()
                MediaPanel()
                ControlSections(prefs, onEndRide)
            }
        }
    }
}

@Composable
private fun ColumnScope.ControlSections(prefs: Prefs, onEndRide: () -> Unit) {
    NavigatePanel(prefs)
    FavouritesPanel(prefs)
    MessagesPanel()
    EndRideButton(onEndRide)
}

// ---------------------------------------------------------------- status

@Composable
private fun StatusStrip(isController: Boolean) {
    val local by RideHub.localTelemetry.collectAsStateWithLifecycle()
    val peer by RideHub.peerTelemetry.collectAsStateWithLifecycle()
    val destination by RideHub.destination.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isController) LinkChip(Modifier.weight(1f, fill = false))
            Spacer(Modifier.weight(1f))
            BatteryBadge(local, label = if (isController) "This" else null)
        }
        if (isController && peer != null) PeerTelemetryCard(peer!!)
        // While the peer is guiding, the turn card shows the destination; hide raw "lat,lng" queries.
        val peerNav by RideHub.peerNav.collectAsStateWithLifecycle()
        val guiding = peerNav?.state.let { it == "active" || it == "routing" }
        destination?.takeIf { !guiding && GeoPoint.parse(it) == null }?.let { DestinationLine(it) }
    }
}

@Composable
internal fun LinkChip(modifier: Modifier = Modifier) {
    val link by RideHub.link.collectAsStateWithLifecycle()
    val (text, icon, color) = when (val l = link) {
        is LinkState.Connected -> Triple("Connected · ${l.peerName}", Icons.Filled.Link, OkGreen)
        is LinkState.Connecting -> Triple("Connecting · ${l.peerName}", Icons.Filled.Sync, MaterialTheme.colorScheme.primary)
        LinkState.Advertising, LinkState.Discovering -> Triple("Searching…", Icons.Filled.Sync, MaterialTheme.colorScheme.primary)
        LinkState.Idle -> Triple("Not linked", Icons.Filled.LinkOff, MaterialTheme.colorScheme.outline)
        is LinkState.Error -> Triple("Link error", Icons.Filled.LinkOff, WarnRed)
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BatteryBadge(t: Message.Telemetry?, label: String? = null) {
    if (t == null) return
    val pct = t.batteryPct ?: return
    val low = pct <= 15 && !t.charging
    val color = if (low) WarnRed else MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            if (t.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
            null, tint = color, modifier = Modifier.size(26.dp),
        )
        Text("$pct%", style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun PeerTelemetryCard(peer: Message.Telemetry) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Speed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(10.dp))
        Text(formatSpeed(peer.speedKmh), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(" km/h", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.weight(1f))
        BatteryBadge(peer, label = "Bike")
    }
}

@Composable
internal fun DestinationLine(destination: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Place, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(6.dp))
        Text(destination, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun formatSpeed(kmh: Float?): String = kmh?.roundToInt()?.coerceAtLeast(0)?.toString() ?: "--"

// ---------------------------------------------------------------- speed

@Composable
private fun LocalSpeed(fontSizeSp: Int = 140) {
    val t by RideHub.localTelemetry.collectAsStateWithLifecycle()
    SpeedReadout(t.speedKmh, Modifier.fillMaxWidth(), fontSizeSp)
}

@Composable
internal fun SpeedReadout(kmh: Float?, modifier: Modifier = Modifier, fontSizeSp: Int = 140) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            formatSpeed(kmh),
            style = TextStyle(fontSize = fontSizeSp.sp, lineHeight = fontSizeSp.sp, fontWeight = FontWeight.Black),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Text("km/h", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
    }
}

// ---------------------------------------------------------------- media

@Composable
internal fun MediaPanel(compact: Boolean = false) {
    val media by RideHub.media.collectAsStateWithLifecycle()
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    media?.title ?: "Nothing playing",
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                media?.artist?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val side = if (compact) 72.dp else 88.dp
        val main = if (compact) 88.dp else 108.dp
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { RideHub.dispatch(Message.Media(MediaAction.PREVIOUS)) },
                modifier = Modifier.size(side),
            ) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(side * 0.55f)) }
            FilledIconButton(
                onClick = { RideHub.dispatch(Message.Media(MediaAction.TOGGLE)) },
                modifier = Modifier.size(main),
            ) {
                Icon(
                    if (media?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (media?.playing == true) "Pause" else "Play",
                    Modifier.size(main * 0.6f),
                )
            }
            FilledTonalIconButton(
                onClick = { RideHub.dispatch(Message.Media(MediaAction.NEXT)) },
                modifier = Modifier.size(side),
            ) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(side * 0.55f)) }
        }
    }
}

// ---------------------------------------------------------------- navigation

/** Search is done on this phone (pillion types); the pick is sent as lat,lng to the navigating phone. */
@Composable
private fun NavigatePanel(prefs: Prefs) {
    var searching by rememberSaveable { mutableStateOf(false) }
    val destination by RideHub.destination.collectAsStateWithLifecycle()
    SectionCard {
        SectionTitle(Icons.Filled.Navigation, "Navigate")
        Button(
            onClick = { searching = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        ) {
            Icon(Icons.Filled.Search, null, Modifier.size(32.dp))
            Spacer(Modifier.width(8.dp))
            Text("Where to?", style = MaterialTheme.typography.titleLarge)
        }
        if (destination != null) {
            Button(
                onClick = { RideHub.dispatch(Message.StopNavigation) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RejectRed, contentColor = Color.White),
            ) {
                Icon(Icons.Filled.Stop, null, Modifier.size(32.dp))
                Spacer(Modifier.width(8.dp))
                Text("Stop navigation", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
    if (searching) SearchSheet(prefs, onDismiss = { searching = false })
}

/** Turn-by-turn mirrored from the navigating phone (CONTROLLER only). */
@Composable
private fun PeerGuidance() {
    val status by RideHub.peerNav.collectAsStateWithLifecycle()
    val s = status ?: return
    when (s.state) {
        "active" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TurnCard(
                kind = maneuverKindOf(s.maneuver) ?: ManeuverKind.STRAIGHT,
                distanceM = s.distanceToNextM,
                primary = s.instruction ?: "Continue",
                secondary = s.destination?.let { "To $it" },
                modifier = Modifier.fillMaxWidth(),
                iconSize = 64.dp,
            )
            TripBar(s.remainingS, s.remainingM)
        }
        "routing" -> PeerStatusLine("Finding route to ${s.destination ?: "destination"}…", MaterialTheme.colorScheme.primary)
        "error" -> PeerStatusLine(s.instruction ?: "Navigation error", WarnRed)
        else -> Unit
    }
}

@Composable
private fun PeerStatusLine(text: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.18f))
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = color, modifier = Modifier.weight(1f), maxLines = 2)
        IconButton(onClick = { RideHub.dispatch(Message.StopNavigation) }, modifier = Modifier.size(64.dp)) {
            Icon(Icons.Filled.Close, "Cancel navigation", Modifier.size(30.dp))
        }
    }
}

// ---------------------------------------------------------------- calls

@Composable
internal fun CallTakeover(caller: String?) {
    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Call, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            Text("Incoming call", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
            Text(
                caller ?: "Unknown",
                style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundAction("Reject", Icons.Filled.CallEnd, RejectRed) { RideHub.dispatch(Message.Call(CallAction.REJECT)) }
            RoundAction("Answer", Icons.Filled.Call, AnswerGreen) { RideHub.dispatch(Message.Call(CallAction.ANSWER)) }
        }
    }
}

@Composable
private fun RoundAction(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick = onClick,
            shape = CircleShape,
            modifier = Modifier.size(128.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        ) { Icon(icon, label, Modifier.size(64.dp)) }
        Spacer(Modifier.size(8.dp))
        Text(label, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun ActiveCallBar(caller: String?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AnswerGreen.copy(alpha = 0.25f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Call, null, tint = OkGreen, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("On call", style = MaterialTheme.typography.labelMedium, color = OkGreen)
            Text(caller ?: "", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = { RideHub.dispatch(Message.Call(CallAction.END)) },
            modifier = Modifier.heightIn(min = 72.dp),
            colors = ButtonDefaults.buttonColors(containerColor = RejectRed, contentColor = Color.White),
        ) {
            Icon(Icons.Filled.CallEnd, null, Modifier.size(30.dp))
            Spacer(Modifier.width(6.dp))
            Text("End", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FavouritesPanel(prefs: Prefs) {
    var favourites by remember { mutableStateOf(prefs.favourites) }
    var editing by remember { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle(Icons.Filled.Person, "Favourites") }
            IconButton(onClick = { editing = true }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.Edit, "Edit favourites")
            }
        }
        if (favourites.isEmpty()) {
            Text(
                "Tap ✎ to add up to ${Prefs.MAX_FAVOURITES} quick-dial contacts",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline,
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                favourites.forEach { f ->
                    Button(
                        onClick = { RideHub.dispatch(Message.Dial(f.number)) },
                        modifier = Modifier.heightIn(min = 72.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(Icons.Filled.Call, null, tint = OkGreen, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(f.name.ifBlank { f.number }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                }
            }
        }
    }
    if (editing) {
        FavouritesDialog(
            initial = favourites,
            onDismiss = { editing = false },
            onSave = { list -> prefs.favourites = list; favourites = prefs.favourites; editing = false },
        )
    }
}

@Composable
internal fun FavouritesDialog(initial: List<Favourite>, onDismiss: () -> Unit, onSave: (List<Favourite>) -> Unit) {
    val rows = remember {
        mutableStateListOf<Favourite>().apply {
            addAll(initial)
            while (size < Prefs.MAX_FAVOURITES) add(Favourite("", ""))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ImmersiveDialog(); Text("Favourites") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEachIndexed { i, f ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = f.name, onValueChange = { rows[i] = f.copy(name = it) },
                            modifier = Modifier.weight(1f), singleLine = true, label = { Text("Name") },
                        )
                        OutlinedTextField(
                            value = f.number, onValueChange = { rows[i] = f.copy(number = it) },
                            modifier = Modifier.weight(1f), singleLine = true, label = { Text("Number") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(rows.toList()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- messages

@Composable
private fun MessagesPanel() {
    val notifications by RideHub.notifications.collectAsStateWithLifecycle()
    if (notifications.isEmpty()) return
    SectionCard {
        SectionTitle(Icons.Filled.Notifications, "Messages")
        notifications.take(3).forEach { n -> key(n) { NotificationRow(n) } }
    }
}

@Composable
private fun NotificationRow(n: Message.RideNotification) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier.fillMaxWidth()
            .offset { IntOffset(offsetX.roundToInt(), 0) }
            .pointerInput(n) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(offsetX) > size.width / 3f) RideHub.dismissNotification(n) else offsetX = 0f },
                    onDragCancel = { offsetX = 0f },
                ) { _, dx -> offsetX += dx }
            }
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(n.app, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (n.text.isNotBlank()) {
                Text(
                    n.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = { RideHub.dismissNotification(n) }, modifier = Modifier.size(64.dp)) {
            Icon(Icons.Filled.Close, "Dismiss", Modifier.size(30.dp))
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
internal fun EndRideButton(onEndRide: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onEndRide,
        modifier = modifier.fillMaxWidth().heightIn(min = 72.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = WarnRed,
        ),
    ) {
        Icon(Icons.Filled.PowerSettingsNew, null, Modifier.size(30.dp))
        Spacer(Modifier.width(8.dp))
        Text("End ride", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun SectionTitle(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}
