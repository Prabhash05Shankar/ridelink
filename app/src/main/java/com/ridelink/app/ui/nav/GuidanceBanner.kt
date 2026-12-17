package com.ridelink.app.ui.nav

import androidx.compose.material3.IconButtonDefaults

import androidx.compose.material3.FilledTonalIconButton

import androidx.compose.material.icons.filled.Map

import android.content.Context

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.Message
import com.ridelink.app.core.NavState
import com.ridelink.app.core.RideHub
import com.ridelink.app.nav.MapsNavigator
import com.ridelink.app.ui.theme.Amber
import com.ridelink.app.ui.theme.RejectRed

/** Android-Auto-like turn card colour: deep teal-green, white text — readable in sunlight. */
val GuidanceGreen = Color(0xFF0B5D4B)
private val ErrorCard = Color(0xFF8E1B1B)
private val CardShape = RoundedCornerShape(20.dp)

/** Remembers the last Navigate command so "Retry" / "Open in Google Maps" can reuse it. */
object NavCommands {
    @Volatile var last: Message.Navigate? = null
        private set

    fun go(cmd: Message.Navigate) {
        last = cmd
        RideHub.dispatch(cmd)
    }

    fun stop() = RideHub.dispatch(Message.StopNavigation)

    /** Text Google Maps understands for [cmd] (a category becomes "fuel near me"). */
    fun mapsQuery(cmd: Message.Navigate): String =
        if (cmd.category != null) "${cmd.label ?: cmd.query} near me" else cmd.query

    /**
     * Hand the trip to the Google Maps app (two-wheeler mode). Uses the exact routed destination when
     * navigating, else the last request. Stops RideLink's own guidance so two voices don't talk at once.
     */
    fun openInGoogleMaps(context: Context, query: String? = null) {
        val dest = query
            ?: (RideHub.nav.value as? NavState.Active)?.route?.destination?.point?.toString()
            ?: (RideHub.nav.value as? NavState.Arrived)?.destination?.point?.toString()
            ?: last?.let(::mapsQuery)
            ?: return
        if (RideHub.nav.value !is NavState.Idle) stop()
        MapsNavigator(context).navigate(dest, twoWheeler = true)
    }
}

/** Top-left guidance card for every non-idle [NavState] (Idle -> nothing). */
@Composable
fun GuidanceBanner(nav: NavState, modifier: Modifier = Modifier) {
    val m = modifier.widthIn(max = 460.dp).fillMaxWidth()
    when (nav) {
        NavState.Idle -> Unit
        is NavState.Routing -> StatusCard(GuidanceGreen, m) {
            CircularProgressIndicator(Modifier.size(40.dp), color = Color.White, strokeWidth = 4.dp)
            Spacer(Modifier.width(14.dp))
            Text(
                "Finding route to ${nav.destination?.label ?: nav.query}…",
                style = MaterialTheme.typography.titleLarge, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            CloseButton { NavCommands.stop() }
        }
        is NavState.Active -> {
            val next = nav.route.maneuvers.getOrNull(nav.progress.nextManeuverIndex)
            TurnCard(
                kind = next?.kind ?: ManeuverKind.STRAIGHT,
                distanceM = nav.progress.distanceToNextM,
                primary = next?.street ?: next?.instruction ?: "Continue",
                secondary = if (next?.street != null) next.instruction else null,
                exitNumber = next?.exitNumber,
                offRoute = nav.progress.offRoute,
                modifier = m,
            )
        }
        is NavState.Arrived -> StatusCard(GuidanceGreen, m) {
            Icon(Icons.Filled.SportsScore, null, tint = Color.White, modifier = Modifier.size(56.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("You've arrived", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.8f))
                Text(
                    nav.destination.label, style = MaterialTheme.typography.headlineSmall, color = Color.White,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            CloseButton { NavCommands.stop() }
        }
        is NavState.Error -> ErrorBanner(nav.message, m)
    }
}

/** The big turn card: maneuver arrow + distance, street/instruction below. Also used by the CONTROLLER. */
@Composable
fun TurnCard(
    kind: ManeuverKind,
    distanceM: Double?,
    primary: String,
    secondary: String?,
    modifier: Modifier = Modifier,
    exitNumber: Int? = null,
    offRoute: Boolean = false,
    iconSize: Dp = 80.dp,
) {
    Surface(modifier, shape = CardShape, color = GuidanceGreen, contentColor = Color.White, shadowElevation = 6.dp) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kind.icon(), kind.name, Modifier.size(iconSize), tint = Color.White)
                Spacer(Modifier.width(12.dp))
                Column {
                    if (distanceM != null) {
                        Text(formatDistance(distanceM), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                    }
                    if (exitNumber != null) {
                        Text("Exit $exitNumber", style = MaterialTheme.typography.titleMedium, color = Amber)
                    }
                }
            }
            Text(primary, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!secondary.isNullOrBlank() && secondary != primary) {
                Text(
                    secondary, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (offRoute) {
                Text("Rerouting…", style = MaterialTheme.typography.titleMedium, color = Amber)
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, modifier: Modifier) {
    val context = LocalContext.current
    val last = NavCommands.last ?: RideHub.destination.value?.let { Message.Navigate(it) }
    Surface(modifier, shape = CardShape, color = ErrorCard, contentColor = Color.White, shadowElevation = 6.dp) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ErrorOutline, null, Modifier.size(40.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    message, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                CloseButton { NavCommands.stop() }
            }
            if (last != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BannerButton("Retry", Icons.Filled.Refresh, Modifier.weight(1f)) { NavCommands.go(last) }
                    BannerButton("Google Maps", Icons.AutoMirrored.Filled.OpenInNew, Modifier.weight(1f)) {
                        MapsNavigator(context).navigate(NavCommands.mapsQuery(last), last.twoWheeler)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(color: Color, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Surface(modifier, shape = CardShape, color = color, contentColor = Color.White, shadowElevation = 6.dp) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(64.dp)) {
        Icon(Icons.Filled.Close, "Dismiss", Modifier.size(34.dp), tint = Color.White)
    }
}

@Composable
private fun BannerButton(text: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
    ) {
        Icon(icon, null, Modifier.size(24.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

/** Bottom trip bar while navigating: arrival time, minutes + km left, red End. */
@Composable
fun TripBar(remainingS: Double?, remainingM: Double?, modifier: Modifier = Modifier, onEnd: () -> Unit = NavCommands::stop) {
    val context = LocalContext.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xF0121212))
            .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (remainingS != null) {
                Text(formatArrival(remainingS), style = MaterialTheme.typography.headlineMedium, color = Amber, maxLines = 1)
            }
            Text(
                listOfNotNull(remainingS?.let(::formatDuration), remainingM?.let(::formatDistance)).joinToString("  ·  "),
                style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
            )
        }
        GoogleMapsButton(onClick = { NavCommands.openInGoogleMaps(context) })
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onEnd,
            modifier = Modifier.heightIn(min = 72.dp),
            colors = ButtonDefaults.buttonColors(containerColor = RejectRed, contentColor = Color.White),
        ) {
            Icon(Icons.Filled.Close, null, Modifier.size(32.dp))
            Spacer(Modifier.width(6.dp))
            Text("End", style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Round glove-size button that opens the current trip in the Google Maps app. */
@Composable
fun GoogleMapsButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 72.dp) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Color(0xFF2A2A2A), contentColor = Color.White),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Map, "Open in Google Maps", Modifier.size(size * 0.42f), tint = Color(0xFF8AB4F8))
            Text("Maps", style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
        }
    }
}
