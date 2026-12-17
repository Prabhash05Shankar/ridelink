package com.ridelink.app.nav

import com.ridelink.app.core.Fix
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.NavProgress
import com.ridelink.app.core.Route
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Spherical-earth helpers (pure Kotlin). */
object Geo {
    const val EARTH_RADIUS_M = 6_371_008.8

    fun distanceM(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
    }

    /** Initial bearing a -> b, degrees 0..360 (0 = north). */
    fun bearingDeg(a: GeoPoint, b: GeoPoint): Double {
        val la1 = Math.toRadians(a.lat)
        val la2 = Math.toRadians(b.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val y = sin(dLng) * cos(la2)
        val x = cos(la1) * sin(la2) - sin(la1) * cos(la2) * cos(dLng)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Projection of [p] onto segment a-b: fraction [t] in 0..1 and distance in metres. */
    data class Projection(val t: Double, val distanceM: Double, val point: GeoPoint)

    /**
     * Local equirectangular projection centred on [p]: accurate to well under 1 % for segments a few
     * km long, which is all a route shape ever has between vertices.
     */
    fun project(p: GeoPoint, a: GeoPoint, b: GeoPoint): Projection {
        val kx = cos(Math.toRadians(p.lat)) * Math.toRadians(1.0) * EARTH_RADIUS_M
        val ky = Math.toRadians(1.0) * EARTH_RADIUS_M
        val ax = (a.lng - p.lng) * kx
        val ay = (a.lat - p.lat) * ky
        val dx = (b.lng - a.lng) * kx
        val dy = (b.lat - a.lat) * ky
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
        val x = ax + t * dx
        val y = ay + t * dy
        return Projection(t, sqrt(x * x + y * y), GeoPoint(a.lat + t * (b.lat - a.lat), a.lng + t * (b.lng - a.lng)))
    }
}

/** Per-route precomputation: cumulative along-route distance at every shape point. */
class RouteGeometry(val route: Route) {
    val cumulative: DoubleArray = DoubleArray(route.points.size).also { c ->
        for (i in 1 until c.size) c[i] = c[i - 1] + Geo.distanceM(route.points[i - 1], route.points[i])
    }
    val totalM: Double get() = if (cumulative.isEmpty()) 0.0 else cumulative.last()
}

object Guidance {
    /** Snap-window: look behind / ahead of the last known segment before searching globally. */
    private const val WINDOW_BACK = 2
    private const val WINDOW_AHEAD = 40
    private const val WINDOW_MAX_DIST_M = 60.0
    private const val OFF_ROUTE_MIN_M = 40.0
    const val ARRIVED_M = 30.0

    @Volatile private var cache: RouteGeometry? = null

    fun geometry(route: Route): RouteGeometry =
        cache?.takeIf { it.route === route } ?: RouteGeometry(route).also { cache = it }

    fun progress(route: Route, fix: Fix, previousSegment: Int): NavProgress {
        val g = geometry(route)
        val pts = route.points
        val segCount = pts.size - 1
        if (segCount < 1) {
            val p = pts.firstOrNull() ?: fix.point
            return NavProgress(route.maneuvers.lastIndex.coerceAtLeast(0), 0.0, 0.0, 0.0, p, 0, false)
        }

        fun best(range: IntRange): Pair<Int, Geo.Projection> {
            var bi = range.first
            var bp = Geo.project(fix.point, pts[bi], pts[bi + 1])
            for (i in range.first + 1..range.last) {
                val p = Geo.project(fix.point, pts[i], pts[i + 1])
                if (p.distanceM < bp.distanceM) { bi = i; bp = p }
            }
            return bi to bp
        }

        val prev = previousSegment.coerceIn(0, segCount - 1)
        var (seg, proj) = best((prev - WINDOW_BACK).coerceAtLeast(0)..(prev + WINDOW_AHEAD).coerceAtMost(segCount - 1))
        if (proj.distanceM > WINDOW_MAX_DIST_M) {
            val global = best(0..segCount - 1)
            if (global.second.distanceM < proj.distanceM) { seg = global.first; proj = global.second }
        }

        val along = g.cumulative[seg] + proj.t * (g.cumulative[seg + 1] - g.cumulative[seg])
        val remaining = (g.totalM - along).coerceAtLeast(0.0)
        val ms = route.maneuvers
        val next = ms.indexOfFirst { it.beginIndex > seg }.let { if (it < 0) ms.lastIndex.coerceAtLeast(0) else it }
        val toNext = ms.getOrNull(next)
            ?.let { (g.cumulative[it.beginIndex.coerceIn(0, pts.lastIndex)] - along).coerceAtLeast(0.0) }
            ?: remaining
        val speed = if (route.lengthM > 0 && route.timeS > 0) route.lengthM / route.timeS else 0.0

        return NavProgress(
            nextManeuverIndex = next,
            distanceToNextM = toNext,
            remainingM = remaining,
            remainingS = if (speed > 0) remaining / speed else 0.0,
            snapped = proj.point,
            segmentIndex = seg,
            offRoute = proj.distanceM > maxOf(OFF_ROUTE_MIN_M, (fix.accuracyM ?: 0f) * 1.5),
        )
    }

    fun isArrived(route: Route, progress: NavProgress): Boolean = progress.remainingM < ARRIVED_M
}

/**
 * When to speak. Each maneuver gets at most one "far" prompt (≤ 500 m, only after a long stretch)
 * and one "near" prompt (≤ 150 m). Call [reset] whenever a new route is installed.
 */
class VoicePolicy {
    private val spoken = HashSet<Long>()

    fun reset() = spoken.clear()

    /** Returns the text to announce for this progress update, or null for silence. */
    fun onProgress(route: Route, p: NavProgress): String? {
        if (p.offRoute) return null
        val idx = p.nextManeuverIndex
        val m = route.maneuvers.getOrNull(idx) ?: return null
        if (m.kind == ManeuverKind.DEPART) return null
        val text = (m.verbal ?: m.instruction).trim().trimEnd('.').ifEmpty { return null }
        val d = p.distanceToNextM
        val nearKey = idx * 2L + 1
        val farKey = idx * 2L
        if (d <= NEAR_M) {
            if (!spoken.add(nearKey)) return null
            spoken += farKey
            return text
        }
        if (d <= FAR_M) {
            val stretch = route.maneuvers.getOrNull(idx - 1)?.lengthM ?: Double.MAX_VALUE
            if (stretch <= MIN_STRETCH_FOR_FAR_M || !spoken.add(farKey)) return null
            return "In ${friendlyDistance(d)}, ${text.replaceFirstChar { it.lowercase() }}"
        }
        return null
    }

    companion object {
        const val FAR_M = 500.0
        const val NEAR_M = 150.0
        const val MIN_STRETCH_FOR_FAR_M = 600.0
        const val REROUTING = "Rerouting"

        fun arrived(label: String) = "You have arrived at $label"

        /** 480 -> "500 metres", 1200 -> "1 kilometre", 2600 -> "2.5 kilometres". */
        fun friendlyDistance(m: Double): String {
            if (m >= 950) {
                val km = (m / 500.0).roundToInt() / 2.0
                val txt = if (km % 1.0 == 0.0) km.toInt().toString() else km.toString()
                return if (km == 1.0) "1 kilometre" else "$txt kilometres"
            }
            val steps = intArrayOf(50, 100, 200, 300, 500, 800)
            return "${steps.minBy { kotlin.math.abs(it - m) }} metres"
        }
    }
}
