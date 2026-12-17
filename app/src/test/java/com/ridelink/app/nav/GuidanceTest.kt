package com.ridelink.app.nav

import com.ridelink.app.core.Fix
import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Maneuver
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.NavProgress
import com.ridelink.app.core.Place
import com.ridelink.app.core.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L-shaped route: ~1 km east, then left (north) ~1.1 km. Points every 0.001 deg. */
internal fun lRoute(): Route {
    val east = (0..10).map { GeoPoint(26.85, 75.80 + it * 0.001) }
    val north = (1..10).map { GeoPoint(26.85 + it * 0.001, 75.81) }
    val pts = east + north
    val leg1 = Geo.distanceM(pts[0], pts[10])
    val leg2 = Geo.distanceM(pts[10], pts.last())
    return Route(
        points = pts,
        maneuvers = listOf(
            Maneuver(ManeuverKind.DEPART, "Drive east.", "Drive east", null, 0, leg1, 100.0),
            Maneuver(ManeuverKind.LEFT, "Turn left onto MG Road.", "Turn left onto MG Road", "MG Road", 10, leg2, 100.0),
            Maneuver(ManeuverKind.ARRIVE, "You have arrived.", null, null, pts.lastIndex, 0.0, 0.0),
        ),
        lengthM = leg1 + leg2, timeS = 200.0,
        destination = Place("Dest", null, pts.last()),
    )
}

internal fun fixAt(lat: Double, lng: Double, acc: Float? = 5f) = Fix(GeoPoint(lat, lng), null, null, acc, 0)

class GuidanceTest {
    private val route = lRoute()

    @Test fun distanceToTurnDecreasesThenAdvancesAfterCorner() {
        var seg = 0
        var last = Double.MAX_VALUE
        for (i in 0..9) {
            val p = Guidance.progress(route, fixAt(26.85 + 0.00005, 75.8003 + i * 0.001), seg)
            seg = p.segmentIndex
            assertEquals(1, p.nextManeuverIndex)
            assertTrue(p.distanceToNextM < last)
            assertFalse(p.offRoute)
            last = p.distanceToNextM
        }
        val after = Guidance.progress(route, fixAt(26.8525, 75.81), seg)
        assertEquals(2, after.nextManeuverIndex)
        assertEquals(after.remainingM, after.distanceToNextM, 1e-6)
        assertTrue(after.segmentIndex >= 10)
    }

    @Test fun snapsOntoLine() {
        val p = Guidance.progress(route, fixAt(26.85009, 75.8055), 0)
        assertEquals(26.85, p.snapped.lat, 1e-6)
        assertEquals(75.8055, p.snapped.lng, 1e-6)
        assertEquals(5, p.segmentIndex)
        val total = RouteGeometry(route).totalM
        assertEquals(total - Geo.distanceM(route.points[0], p.snapped), p.remainingM, 1.0)
        assertEquals(p.remainingM / (route.lengthM / route.timeS), p.remainingS, 1e-6)
    }

    @Test fun offRouteWhen100mAway() {
        // ~100 m south of the east leg.
        val p = Guidance.progress(route, fixAt(26.85 - 0.0009, 75.805), 0)
        assertTrue(p.offRoute)
        // Poor accuracy widens the tolerance.
        assertFalse(Guidance.progress(route, fixAt(26.85 - 0.0004, 75.805, acc = 40f), 0).offRoute)
    }

    @Test fun globalSearchWhenFarFromWindow() {
        // A route longer than the 40-segment window; previousSegment 0 but rider is far along it.
        val pts = (0..100).map { GeoPoint(26.85, 75.80 + it * 0.0005) }
        val long = route.copy(points = pts, maneuvers = listOf(route.maneuvers.last().copy(beginIndex = 100)))
        val p = Guidance.progress(long, fixAt(26.85, 75.80 + 90.5 * 0.0005), 0)
        assertEquals(90, p.segmentIndex)
        assertFalse(p.offRoute)
    }

    @Test fun snapsFarAlongRoute() {
        val p = Guidance.progress(route, fixAt(26.859, 75.81), 0)
        assertTrue(p.segmentIndex >= 18)
        assertFalse(p.offRoute)
    }

    @Test fun arrival() {
        val p = Guidance.progress(route, fixAt(26.8599, 75.81), 19)
        assertTrue(Guidance.isArrived(route, p))
        assertFalse(Guidance.isArrived(route, Guidance.progress(route, fixAt(26.855, 75.81), 15)))
    }
}

class VoicePolicyTest {
    private val route = lRoute()
    private fun at(next: Int, d: Double, off: Boolean = false) =
        NavProgress(next, d, 1000.0, 100.0, GeoPoint(0.0, 0.0), 0, off)

    @Test fun announcesEachBandOnce() {
        val v = VoicePolicy()
        assertNull(v.onProgress(route, at(1, 700.0)))
        assertEquals("In 500 metres, turn left onto MG Road", v.onProgress(route, at(1, 480.0)))
        assertNull(v.onProgress(route, at(1, 400.0)))
        assertNull(v.onProgress(route, at(1, 200.0)))
        assertEquals("Turn left onto MG Road", v.onProgress(route, at(1, 140.0)))
        assertNull(v.onProgress(route, at(1, 50.0)))
        assertNull(v.onProgress(route, at(1, 10.0)))
        // Next maneuver's preceding stretch (~1.1 km) is long, so it gets a far prompt too.
        assertEquals("In 300 metres, you have arrived", v.onProgress(route, at(2, 320.0)))
        v.reset()
        assertEquals("Turn left onto MG Road", v.onProgress(route, at(1, 100.0)))
        assertNull(v.onProgress(route, at(1, 400.0)))
    }

    @Test fun skipsFarPromptAfterShortStretchAndWhenOffRoute() {
        val short = route.copy(maneuvers = route.maneuvers.mapIndexed { i, m -> if (i == 0) m.copy(lengthM = 400.0) else m })
        val v = VoicePolicy()
        assertNull(v.onProgress(short, at(1, 350.0)))
        assertNull(v.onProgress(short, at(1, 100.0, off = true)))
        assertEquals("Turn left onto MG Road", v.onProgress(short, at(1, 100.0)))
    }

    @Test fun friendlyDistances() {
        assertEquals("500 metres", VoicePolicy.friendlyDistance(470.0))
        assertEquals("200 metres", VoicePolicy.friendlyDistance(190.0))
        assertEquals("1 kilometre", VoicePolicy.friendlyDistance(1100.0))
        assertEquals("2.5 kilometres", VoicePolicy.friendlyDistance(2600.0))
    }
}
