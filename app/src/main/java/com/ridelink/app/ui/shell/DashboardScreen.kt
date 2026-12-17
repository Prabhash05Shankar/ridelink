package com.ridelink.app.ui.shell

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.Message
import com.ridelink.app.core.NavState
import com.ridelink.app.core.PlaceCategory
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.media.NowPlayingArt
import com.ridelink.app.ui.BatteryBadge
import com.ridelink.app.ui.LinkChip
import com.ridelink.app.ui.NowPlaying
import com.ridelink.app.ui.Prefs
import com.ridelink.app.ui.formatSpeed
import com.ridelink.app.ui.nav.NavCommands
import com.ridelink.app.ui.nav.formatEta
import com.ridelink.app.ui.theme.Amber
import com.ridelink.app.ui.theme.RejectRed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TileShape = RoundedCornerShape(28.dp)
private val TileBg = Color(0xFF1C1C1C)

private val NavBlue = Color(0xFF1A73E8)
private val MusicPink = Color(0xFFD81B60)
private val PhoneGreen = Color(0xFF2E7D32)
private val MsgPurple = Color(0xFF6A1B9A)
private val FuelOrange = Color(0xFFEF6C00)
private val SettingsGrey = Color(0xFF455A64)

/** One launcher tile. Either [icon] (in a coloured circle) or [appIcon] (an app's own launcher icon). */
private data class Tile(
    val key: String,
    val label: String,
    val subtitle: String,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val color: Color = SettingsGrey,
    val appIcon: ImageBitmap? = null,
    val badge: Int = 0,
    val background: ImageBitmap? = null,
    val container: Color = TileBg,
)

/** Android-Auto-style launcher: status header, grid of big tiles, now-playing card. */
@Composable
fun DashboardScreen(role: Role, prefs: Prefs, unread: Int, onOpen: (Dest) -> Unit, onEndRide: () -> Unit) {
    val context = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val nav by RideHub.nav.collectAsStateWithLifecycle()
    val peerNav by RideHub.peerNav.collectAsStateWithLifecycle()
    val media by RideHub.media.collectAsStateWithLifecycle()
    val notifications by RideHub.notifications.collectAsStateWithLifecycle()
    val art by NowPlayingArt.bitmap.collectAsStateWithLifecycle()
    val artImage = remember(art) { art?.asImageBitmap() }
    val favourites = remember { prefs.favourites }
    val maps = rememberGoogleMaps()
    val musicApps = rememberMusicApps()

    val navSubtitle = when (val n = nav) {
        is NavState.Active -> "To ${n.route.destination.label} · ${formatEta(n.progress.remainingS)}"
        is NavState.Routing -> "Finding route…"
        is NavState.Arrived -> "Arrived · ${n.destination.label}"
        else -> peerNav?.takeIf { it.state == "active" && it.destination != null }
            ?.let { p -> "To ${p.destination}" + (p.remainingS?.let { " · ${formatEta(it)}" } ?: "") }
            ?: "Where to?"
    }
    val m = media
    val musicSubtitle = if (m?.title != null) listOfNotNull(m.title, m.artist).joinToString(" – ") else "Nothing playing"
    val latest = notifications.firstOrNull()

    val tiles = buildList {
        add(Tile("nav", "Navigation", navSubtitle, { onOpen(Dest.NAVIGATION) }, Icons.Filled.Navigation, NavBlue))
        add(Tile("music", "Music", musicSubtitle, { onOpen(Dest.MUSIC) }, Icons.Filled.MusicNote, MusicPink, background = artImage))
        add(
            Tile(
                "phone", "Phone",
                if (favourites.isEmpty()) "Add favourites" else "${favourites.size} favourite${if (favourites.size == 1) "" else "s"}",
                { onOpen(Dest.PHONE) }, Icons.Filled.Call, PhoneGreen,
            ),
        )
        add(
            Tile(
                "messages", "Messages", latest?.let { "${it.app}: ${it.title}" } ?: "No new messages",
                { onOpen(Dest.MESSAGES) }, Icons.Filled.Sms, MsgPurple, badge = unread,
            ),
        )
        maps?.let { add(Tile("maps", it.label, "Open app", { launchApp(context, it.packageName) }, appIcon = it.icon)) }
        add(
            Tile("fuel", "Fuel", "Find nearby", {
                NavCommands.go(Message.Navigate(query = "Fuel", label = "Fuel", category = PlaceCategory.FUEL))
            }, Icons.Filled.LocalGasStation, FuelOrange),
        )
        musicApps.forEach { app ->
            val playing = m?.sourceApp == app.label
            add(Tile(app.packageName, app.label, if (playing) "Now playing" else "Open app", { launchApp(context, app.packageName) }, appIcon = app.icon))
        }
        add(Tile("settings", "Settings", "Places & permissions", { onOpen(Dest.SETTINGS) }, Icons.Filled.Settings, SettingsGrey))
        add(Tile("end", "End ride", "Stop RideLink", onEndRide, Icons.Filled.PowerSettingsNew, RejectRed, container = Color(0xFF2A1414)))
    }

    val showPlayer = m?.title != null

    @Composable
    fun Grid(modifier: Modifier) = LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(tiles, key = { it.key }) { DashTile(it) }
    }

    if (landscape) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Header(role, showClock = false)
                Grid(Modifier.weight(1f).fillMaxWidth())
            }
            if (showPlayer) {
                Column(
                    Modifier.width(280.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 12.dp, end = 12.dp, bottom = 12.dp),
                ) {
                    NowPlaying(stacked = true, modifier = Modifier.clickable { onOpen(Dest.MUSIC) })
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Header(role, showClock = true)
            Grid(Modifier.weight(1f).fillMaxWidth())
            if (showPlayer) {
                NowPlaying(stacked = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).clickable { onOpen(Dest.MUSIC) })
            }
        }
    }
}

@Composable
private fun Header(role: Role, showClock: Boolean) {
    val t by RideHub.localTelemetry.collectAsStateWithLifecycle()
    val now = rememberNow()
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showClock) {
            Column {
                Clock(fontSize = 48)
                Text(
                    SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(now)),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline,
                )
            }
            Spacer(Modifier.width(20.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                formatSpeed(t.speedKmh), fontSize = 48.sp, lineHeight = 48.sp,
                fontWeight = FontWeight.Black, color = Color.White, maxLines = 1,
            )
            Text(" km/h", style = MaterialTheme.typography.titleMedium, color = Amber, modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.weight(1f))
        if (!showClock) {
            Text(
                SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(now)),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(end = 16.dp),
            )
        }
        if (role == Role.DISPLAY) {
            LinkChip(Modifier.padding(end = 12.dp).weight(1f, fill = false))
        }
        BatteryBadge(t)
    }
}

@Composable
private fun DashTile(tile: Tile) {
    Box(
        Modifier.fillMaxWidth().height(150.dp).clip(TileShape).background(tile.container).clickable(onClick = tile.onClick),
    ) {
        tile.background?.let {
            Image(it, null, contentScale = ContentScale.Crop, alpha = 0.35f, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box {
                when {
                    tile.appIcon != null -> Image(tile.appIcon, null, Modifier.size(50.dp).clip(RoundedCornerShape(13.dp)))
                    tile.icon != null -> Box(
                        Modifier.size(50.dp).clip(CircleShape).background(tile.color),
                        contentAlignment = Alignment.Center,
                    ) { Icon(tile.icon, null, Modifier.size(30.dp), tint = Color.White) }
                }
                if (tile.badge > 0) {
                    Badge(Modifier.align(Alignment.TopEnd)) {
                        Text(if (tile.badge > 9) "9+" else "${tile.badge}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(tile.label, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                tile.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFBDBDBD),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
