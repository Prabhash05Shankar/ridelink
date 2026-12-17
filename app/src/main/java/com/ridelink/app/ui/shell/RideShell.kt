package com.ridelink.app.ui.shell

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ridelink.app.core.CallStatus
import com.ridelink.app.core.NavState
import com.ridelink.app.core.RideHub
import com.ridelink.app.core.Role
import com.ridelink.app.ui.ActiveCallBar
import com.ridelink.app.ui.CallTakeover
import com.ridelink.app.ui.Prefs
import com.ridelink.app.ui.theme.Amber
import com.ridelink.app.ui.theme.NearBlack
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Screens of the ride shell. HOME is the Android-Auto-style launcher every ride starts on. */
enum class Dest { HOME, NAVIGATION, MUSIC, PHONE, MESSAGES, SETTINGS }

/**
 * Top level for the mounted phone (SOLO / DISPLAY): a persistent rail (left in landscape, bottom in
 * portrait) plus the current screen. Like Android Auto it jumps to the map when a trip starts,
 * an incoming call takes over everything, and Back returns to the dashboard.
 */
@Composable
fun RideShell(role: Role, prefs: Prefs, onEndRide: () -> Unit) {
    val call by RideHub.call.collectAsStateWithLifecycle()
    val nav by RideHub.nav.collectAsStateWithLifecycle()
    val notifications by RideHub.notifications.collectAsStateWithLifecycle()
    var dest by rememberSaveable { mutableStateOf(Dest.HOME) }

    // Auto-open the map only on the not-navigating -> navigating edge (survives rotation via saveable).
    val navigating = nav is NavState.Routing || nav is NavState.Active
    var wasNavigating by rememberSaveable { mutableStateOf(navigating) }
    LaunchedEffect(navigating) {
        if (navigating && !wasNavigating) dest = Dest.NAVIGATION
        wasNavigating = navigating
    }

    // Unread = posted after the newest message seen while the Messages screen was open.
    var lastSeenAt by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(dest, notifications) {
        if (dest == Dest.MESSAGES) lastSeenAt = maxOf(lastSeenAt, notifications.maxOfOrNull { it.postedAt } ?: 0L)
    }
    val unread = notifications.count { it.postedAt > lastSeenAt }

    // Takes precedence over AppRoot's end-ride handler (registered earlier); on HOME that one runs.
    BackHandler(enabled = dest != Dest.HOME) { dest = Dest.HOME }

    if (call.status == CallStatus.RINGING) {
        CallTakeover(call.caller)
        return
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val go: (Dest) -> Unit = { dest = it }

    @Composable
    fun Content(modifier: Modifier) = Column(modifier) {
        if (call.status == CallStatus.ACTIVE) {
            Box(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp)) { ActiveCallBar(call.caller) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (dest) {
                Dest.HOME -> DashboardScreen(role, prefs, unread, onOpen = go, onEndRide = onEndRide)
                Dest.NAVIGATION -> NavigationScreen(role, prefs, onEndRide)
                Dest.MUSIC -> MusicScreen()
                Dest.PHONE -> PhoneScreen(role, prefs)
                Dest.MESSAGES -> MessagesScreen(role)
                Dest.SETTINGS -> SettingsScreen(prefs)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(NearBlack).safeDrawingPadding()) {
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                SideRail(dest, unread, go)
                Content(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Content(Modifier.weight(1f).fillMaxWidth())
                BottomBar(dest, unread, go)
            }
        }
    }
}

// ---------------------------------------------------------------- rail

private data class RailItem(val dest: Dest, val icon: ImageVector, val label: String)

private val RAIL_ITEMS = listOf(
    RailItem(Dest.HOME, Icons.Filled.Apps, "Home"),
    RailItem(Dest.NAVIGATION, Icons.Filled.Navigation, "Navigation"),
    RailItem(Dest.MUSIC, Icons.Filled.MusicNote, "Music"),
    RailItem(Dest.PHONE, Icons.Filled.Call, "Phone"),
    RailItem(Dest.MESSAGES, Icons.Filled.Sms, "Messages"),
)

private val RailBg = Color(0xFF141414)

@Composable
private fun SideRail(current: Dest, unread: Int, onSelect: (Dest) -> Unit) {
    BoxWithConstraints(Modifier.width(96.dp).fillMaxHeight().background(RailBg)) {
        // Share the height between the buttons; scroll only on very short screens.
        val clockH = 48.dp
        val itemH = ((maxHeight - clockH - 8.dp) / RAIL_ITEMS.size).coerceIn(64.dp, 96.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(clockH), contentAlignment = Alignment.Center) { Clock(fontSize = 26) }
            RAIL_ITEMS.forEach { item ->
                RailButton(item, current == item.dest, if (item.dest == Dest.MESSAGES) unread else 0, itemH) {
                    onSelect(item.dest)
                }
            }
        }
    }
}

@Composable
private fun BottomBar(current: Dest, unread: Int, onSelect: (Dest) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(84.dp).background(RailBg).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RAIL_ITEMS.forEach { item ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                RailButton(item, current == item.dest, if (item.dest == Dest.MESSAGES) unread else 0, 76.dp) {
                    onSelect(item.dest)
                }
            }
        }
    }
}

@Composable
private fun RailButton(item: RailItem, selected: Boolean, badge: Int, height: Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 80.dp, height = height).padding(4.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Amber else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (selected) Color.Black else Color.White
        BadgedBox(badge = {
            if (badge > 0) Badge { Text(if (badge > 9) "9+" else "$badge", style = MaterialTheme.typography.labelMedium) }
        }) {
            Icon(item.icon, item.label, Modifier.size(36.dp), tint = tint)
        }
    }
}

// ---------------------------------------------------------------- clock

/** Wall-clock millis, refreshed every [periodMs] (aligned to the period, so minutes flip on time). */
@Composable
internal fun rememberNow(periodMs: Long = 60_000L): Long {
    val now by produceState(System.currentTimeMillis(), periodMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(periodMs - value % periodMs)
        }
    }
    return now
}

@Composable
internal fun Clock(fontSize: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val now = rememberNow()
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    Text(
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(now)),
        fontSize = fontSize.sp, lineHeight = fontSize.sp, fontWeight = FontWeight.Black,
        color = Color.White, maxLines = 1, modifier = modifier,
    )
}
