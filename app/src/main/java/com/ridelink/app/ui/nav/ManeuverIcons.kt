package com.ridelink.app.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ForkLeft
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.RampLeft
import androidx.compose.material.icons.filled.RampRight
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnRight
import androidx.compose.ui.graphics.vector.ImageVector
import com.ridelink.app.core.ManeuverKind
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Turn arrow for a maneuver. U-turn is drawn turning right (left-hand traffic, e.g. India). */
fun ManeuverKind.icon(): ImageVector = when (this) {
    ManeuverKind.DEPART -> Icons.Filled.Navigation
    ManeuverKind.STRAIGHT -> Icons.Filled.Straight
    ManeuverKind.SLIGHT_RIGHT -> Icons.Filled.TurnSlightRight
    ManeuverKind.RIGHT -> Icons.Filled.TurnRight
    ManeuverKind.SHARP_RIGHT -> Icons.Filled.TurnSharpRight
    ManeuverKind.U_TURN -> Icons.Filled.UTurnRight
    ManeuverKind.SHARP_LEFT -> Icons.Filled.TurnSharpLeft
    ManeuverKind.LEFT -> Icons.Filled.TurnLeft
    ManeuverKind.SLIGHT_LEFT -> Icons.Filled.TurnSlightLeft
    ManeuverKind.ROUNDABOUT -> Icons.Filled.RoundaboutRight
    ManeuverKind.MERGE -> Icons.Filled.Merge
    ManeuverKind.RAMP_RIGHT -> Icons.Filled.RampRight
    ManeuverKind.RAMP_LEFT -> Icons.Filled.RampLeft
    ManeuverKind.FORK_RIGHT -> Icons.Filled.ForkRight
    ManeuverKind.FORK_LEFT -> Icons.Filled.ForkLeft
    ManeuverKind.ARRIVE -> Icons.Filled.SportsScore
    ManeuverKind.OTHER -> Icons.Filled.Straight
}

/** Parses a wire maneuver name (Message.NavStatus.maneuver); unknown/null -> null. */
fun maneuverKindOf(name: String?): ManeuverKind? =
    name?.let { runCatching { ManeuverKind.valueOf(it) }.getOrNull() }

/** "8 m" → "90 m" (10 m steps), "850 m" (50 m steps), "1.2 km", "14 km". */
fun formatDistance(m: Double): String {
    if (m.isNaN() || m < 0) return "--"
    if (m < 100) return "${((m / 10).roundToInt() * 10).coerceAtLeast(0)} m"
    val r50 = (m / 50).roundToLong() * 50
    if (r50 < 1000) return "$r50 m"
    val km = m / 1000
    return if (km < 10) String.format(Locale.getDefault(), "%.1f km", km) else "${km.roundToInt()} km"
}

/** Remaining duration only: "12 min", "1 h 05 min". */
fun formatDuration(remainingS: Double): String {
    val mins = (remainingS / 60).roundToInt().coerceAtLeast(0)
    return if (mins < 60) "$mins min" else "${mins / 60} h ${"%02d".format(mins % 60)} min"
}

/** Arrival clock time in the device's locale style, e.g. "3:45 PM". */
fun formatArrival(remainingS: Double): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(System.currentTimeMillis() + (remainingS * 1000).toLong()))

/** "12 min · 3:45 PM" */
fun formatEta(remainingS: Double): String = "${formatDuration(remainingS)} · ${formatArrival(remainingS)}"
