package com.ridelink.app.ui

import androidx.compose.material.icons.filled.Map

import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.widthIn

import androidx.compose.ui.draw.shadow

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.LinkState
import com.ridelink.app.core.MediaAction
import com.ridelink.app.core.Message
import com.ridelink.app.core.NavState
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.media.NowPlayingArt
import com.ridelink.app.ui.map.RideMap
import com.ridelink.app.ui.nav.GuidanceBanner
import com.ridelink.app.ui.nav.SearchSheet
import com.ridelink.app.ui.nav.TripBar
import com.ridelink.app.ui.theme.Amber
import com.ridelink.app.ui.theme.OkGreen
import com.ridelink.app.ui.theme.WarnRed

/**
 * Android-Auto-style ride screen for SOLO and DISPLAY: live map with turn-by-turn on 2/3 of the
 * screen, now-playing + live notifications on the other 1/3 (side panel in landscape, bottom in portrait).
 */
@Composable
fun DriveScreen(role: Role, prefs: Prefs, onEndRide: () -> Unit) {
    val call by RideHub.call.collectAsStateWithLifecycle()
    if (call.status == CallStatus.RINGING) {
        CallTakeover(call.caller)
        return
    }
    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        DriveContent(role, prefs, onEndRide)
    }
}

/**
 * The 2/3 map + 1/3 media/notifications split, without call takeover or window insets, so the
 * dashboard shell can host it next to its rail. [inShell] drops the panel's menu and call bar
 * (the shell provides favourites, end ride and the active-call bar itself).
 */
@Composable
internal fun DriveContent(role: Role, prefs: Prefs, onEndRide: () -> Unit, modifier: Modifier = Modifier, inShell: Boolean = false) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var searching by rememberSaveable { mutableStateOf(false) }
    if (landscape) {
        Row(modifier.fillMaxSize()) {
            SidePanel(role, prefs, onEndRide, landscape = true, inShell, Modifier.weight(1f).fillMaxHeight())
            MapArea(onSearch = { searching = true }, modifier = Modifier.weight(2f).fillMaxHeight())
        }
    } else {
        Column(modifier.fillMaxSize()) {
            MapArea(onSearch = { searching = true }, modifier = Modifier.weight(2f).fillMaxWidth())
            SidePanel(role, prefs, onEndRide, landscape = false, inShell, Modifier.weight(1f).fillMaxWidth())
        }
    }
    if (searching) SearchSheet(prefs, onDismiss = { searching = false })
}

// ---------------------------------------------------------------- map (2/3)

@Composable
private fun MapArea(onSearch: () -> Unit, modifier: Modifier) {
    val fix by RideHub.location.collectAsStateWithLifecycle()
    val nav by RideHub.nav.collectAsStateWithLifecycle()
    var follow by rememberSaveable { mutableStateOf(true) }
    val active = nav as? NavState.Active
    val canSearch = nav is NavState.Idle || nav is NavState.Error || nav is NavState.Arrived

    // A newly started route always snaps the camera back onto the rider.
    LaunchedEffect(nav is NavState.Active) { if (nav is NavState.Active) follow = true }
    // Like Android Auto: snap back to following the rider 10 s after the last map gesture.
    var lastPanAt by remember { mutableStateOf(0L) }
    LaunchedEffect(follow, lastPanAt) {
        if (!follow) { kotlinx.coroutines.delay(10_000); follow = true }
    }

    Box(modifier) {
        RideMap(fix = fix, nav = nav, follow = follow, onUserPan = { follow = false; lastPanAt = System.currentTimeMillis() }, modifier = Modifier.fillMaxSize())
        if (fix == null) {
            Text(
                "Waiting for GPS…",
                style = MaterialTheme.typography.titleMedium, color = Color.White,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(50))
                    .background(Color(0xCC000000)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (canSearch) SlimSearchBar(onSearch)
            GuidanceBanner(nav)
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.align(Alignment.End),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!follow && fix != null) {
                    FloatingActionButton(
                        onClick = { follow = true },
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        containerColor = Color(0xFF262626),
                        contentColor = Amber,
                    ) { Icon(Icons.Filled.MyLocation, "Re-centre", Modifier.size(36.dp)) }
                }
            }
            if (active != null) TripBar(active.progress.remainingS, active.progress.remainingM)
        }
    }
}

/** Google-Maps-style slim search pill across the top of the map; opens the search sheet. */
@Composable
private fun SlimSearchBar(onSearch: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().height(56.dp)
            .shadow(6.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp)).background(Color(0xF2202124))
            .clickable(onClick = onSearch)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(26.dp), tint = Amber)
        Spacer(Modifier.width(12.dp))
        Text(
            "Search here", style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFBDC1C6), modifier = Modifier.weight(1f), maxLines = 1,
        )
        // Quick hand-off: open the Google Maps app itself.
        IconButton(
            onClick = {
                context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                    ?.let { runCatching { context.startActivity(it) } }
            },
            modifier = Modifier.size(48.dp),
        ) {
            Icon(Icons.Filled.Map, "Open Google Maps", Modifier.size(24.dp), tint = Color(0xFF8AB4F8))
        }
    }
}

// ---------------------------------------------------------------- panel (1/3)

@Composable
private fun SidePanel(role: Role, prefs: Prefs, onEndRide: () -> Unit, landscape: Boolean, inShell: Boolean, modifier: Modifier) {
    val call by RideHub.call.collectAsStateWithLifecycle()
    Column(
        modifier.background(MaterialTheme.colorScheme.background).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusRow(role, prefs, onEndRide, bigSpeed = landscape, showMenu = !inShell)
        if (role == Role.DISPLAY && landscape) LinkChip(Modifier.fillMaxWidth())
        if (!inShell && call.status == CallStatus.ACTIVE) ActiveCallBar(call.caller)
        NowPlaying(stacked = landscape)
        NotificationFeed()
    }
}

@Composable
private fun StatusRow(role: Role, prefs: Prefs, onEndRide: () -> Unit, bigSpeed: Boolean, showMenu: Boolean = true) {
    val t by RideHub.localTelemetry.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var favourites by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            formatSpeed(t.speedKmh),
            fontSize = if (bigSpeed) 64.sp else 40.sp, lineHeight = if (bigSpeed) 64.sp else 40.sp,
            fontWeight = FontWeight.Black, color = Color.White, maxLines = 1,
        )
        Text(" km/h", style = MaterialTheme.typography.titleMedium, color = Amber)
        Spacer(Modifier.weight(1f))
        if (role == Role.DISPLAY && !bigSpeed) LinkDot()
        BatteryBadge(t)
        if (showMenu) Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(64.dp)) {
                Icon(Icons.Filled.MoreVert, "Menu", Modifier.size(34.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Favourites", style = MaterialTheme.typography.titleLarge) },
                    leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(30.dp)) },
                    onClick = { menu = false; favourites = true },
                    modifier = Modifier.heightIn(min = 64.dp),
                )
                DropdownMenuItem(
                    text = { Text("End ride", style = MaterialTheme.typography.titleLarge, color = WarnRed) },
                    leadingIcon = { Icon(Icons.Filled.PowerSettingsNew, null, Modifier.size(30.dp), tint = WarnRed) },
                    onClick = { menu = false; onEndRide() },
                    modifier = Modifier.heightIn(min = 64.dp),
                )
            }
        }
    }
    if (favourites) QuickDialDialog(prefs, canDial = role == Role.SOLO || RideHub.link.value is LinkState.Connected) {
        favourites = false
    }
}

/** Compact link indicator for the portrait panel (the full LinkChip doesn't fit there). */
@Composable
private fun LinkDot() {
    val link by RideHub.link.collectAsStateWithLifecycle()
    val connected = link is LinkState.Connected
    Icon(
        if (connected) Icons.Filled.Link else Icons.Filled.LinkOff,
        if (connected) "Linked" else "Not linked",
        tint = if (connected) OkGreen else WarnRed,
        modifier = Modifier.padding(end = 8.dp).size(30.dp),
    )
}

/** Quick-dial favourites; Dial is routed by RideHub to the phone with the SIM. */
@Composable
private fun QuickDialDialog(prefs: Prefs, canDial: Boolean, onDismiss: () -> Unit) {
    var list by remember { mutableStateOf(prefs.favourites) }
    var editing by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ImmersiveDialog(); Text("Favourites") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!canDial) {
                    Text("Phone not linked — calls go through the linked phone.", color = WarnRed)
                }
                if (list.isEmpty()) Text("No favourites yet. Tap Edit to add up to ${Prefs.MAX_FAVOURITES}.")
                list.forEach { f ->
                    Button(
                        onClick = { RideHub.dispatch(Message.Dial(f.number)); onDismiss() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(Icons.Filled.Call, null, tint = OkGreen, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(f.name.ifBlank { f.number }, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = { editing = true }) { Text("Edit") } },
    )
    if (editing) {
        FavouritesDialog(
            initial = list,
            onDismiss = { editing = false },
            onSave = { v -> prefs.favourites = v; list = prefs.favourites; editing = false },
        )
    }
}

@Composable
internal fun NowPlaying(stacked: Boolean, modifier: Modifier = Modifier) {
    val media by RideHub.media.collectAsStateWithLifecycle()
    val art by NowPlayingArt.bitmap.collectAsStateWithLifecycle()
    val playing = media?.playing == true
    val artSize = if (stacked) 72.dp else 60.dp

    @Composable
    fun Info(modifier: Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val bmp = art
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(
                image, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(artSize).clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                Modifier.size(artSize).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.MusicNote, null, tint = Amber, modifier = Modifier.size(artSize * 0.55f)) }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                media?.title ?: "Nothing playing", style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val sub = media?.artist ?: media?.sourceApp
            if (sub != null) {
                Text(
                    sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    fun Controls(side: Dp, main: Dp) {
        FilledTonalIconButton(
            onClick = { RideHub.dispatch(Message.Media(MediaAction.PREVIOUS)) }, modifier = Modifier.size(side),
        ) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(side * 0.55f)) }
        FilledIconButton(
            onClick = { RideHub.dispatch(Message.Media(MediaAction.TOGGLE)) }, modifier = Modifier.size(main),
        ) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (playing) "Pause" else "Play", Modifier.size(main * 0.6f),
            )
        }
        FilledTonalIconButton(
            onClick = { RideHub.dispatch(Message.Media(MediaAction.NEXT)) }, modifier = Modifier.size(side),
        ) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(side * 0.55f)) }
    }

    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (stacked) {
            Info(Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) { Controls(side = 72.dp, main = 88.dp) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Info(Modifier.weight(1f))
                Controls(side = 60.dp, main = 76.dp)
            }
        }
    }
}

@Composable
private fun ColumnScope.NotificationFeed() {
    val notifications by RideHub.notifications.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(notifications.firstOrNull()) {
        if (notifications.isNotEmpty()) listState.animateScrollToItem(0)
    }
    if (notifications.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("No new messages", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline)
        }
        return
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(notifications, key = { "${it.postedAt}|${it.app}|${it.title}|${it.text}" }) { n -> LiveNotification(n) }
    }
}

@Composable
private fun LiveNotification(n: Message.RideNotification) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(n.app, style = MaterialTheme.typography.labelMedium, color = Amber, maxLines = 1)
            Text(n.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (n.text.isNotBlank()) {
                Text(
                    n.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = { RideHub.dismissNotification(n) }, modifier = Modifier.size(64.dp)) {
            Icon(Icons.Filled.Close, "Dismiss", Modifier.size(30.dp))
        }
    }
}
