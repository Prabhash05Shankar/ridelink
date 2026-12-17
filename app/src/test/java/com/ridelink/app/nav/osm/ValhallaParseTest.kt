package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.Place
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ValhallaParseTest {
    private val dest = Place("Hawa Mahal", null, GeoPoint(26.86, 75.81))
    private val shape = encodePolyline(
        listOf(GeoPoint(26.85, 75.80), GeoPoint(26.85, 75.805), GeoPoint(26.855, 75.805), GeoPoint(26.86, 75.81)),
    )

    // Trimmed copy of a real motorcycle response from valhalla1.openstreetmap.de.
    private val json = """
        {"trip":{"locations":[{"type":"break","lat":26.85,"lon":75.8},{"type":"break","lat":26.86,"lon":75.81}],
         "legs":[{"maneuvers":[
           {"type":2,"instruction":"Drive east.","verbal_pre_transition_instruction":"Drive east. Then Turn left.",
            "time":60.0,"length":0.497,"begin_shape_index":0,"end_shape_index":1,"travel_type":"motorcycle"},
           {"type":15,"instruction":"Turn left onto JLN Marg.","verbal_pre_transition_instruction":"Turn left onto JLN Marg.",
            "street_names":["JLN Marg"],"time":70.0,"length":0.556,"begin_shape_index":1,"end_shape_index":2},
           {"type":26,"instruction":"Enter the roundabout and take the 2nd exit.","roundabout_exit_count":2,
            "time":50.0,"length":0.72,"begin_shape_index":2,"end_shape_index":3},
           {"type":5,"instruction":"Your destination is on the right.","time":0.0,"length":0.0,"begin_shape_index":3,"end_shape_index":3}],
          "summary":{"length":1.773,"time":180.0},"shape":${JSONObject.quote(shape)}}],
         "summary":{"has_toll":false,"time":180.0,"length":1.773},"status_message":"Found route between points","status":0,"units":"kilometers","language":"en-US"},
         "id":"x"}
    """.trimIndent()

    @Test fun parsesRoute() {
        val r = parseValhalla(json, dest)
        assertEquals(4, r.points.size)
        assertEquals(GeoPoint(26.855, 75.805), r.points[2])
        assertEquals(1773.0, r.lengthM, 1e-6)
        assertEquals(180.0, r.timeS, 1e-6)
        assertEquals(dest, r.destination)
        assertEquals(listOf(ManeuverKind.DEPART, ManeuverKind.LEFT, ManeuverKind.ROUNDABOUT, ManeuverKind.ARRIVE), r.maneuvers.map { it.kind })
        val left = r.maneuvers[1]
        assertEquals("JLN Marg", left.street)
        assertEquals("Turn left onto JLN Marg.", left.verbal)
        assertEquals(1, left.beginIndex)
        assertEquals(556.0, left.lengthM, 1e-6)
        assertEquals(2, r.maneuvers[2].exitNumber)
        assertNull(r.maneuvers[3].verbal)
        assertEquals(3, r.maneuvers[3].beginIndex)
    }

    @Test fun errorJsonBecomesNoRoute() {
        val e = runCatching { parseValhalla("""{"error_code":442,"error":"No path could be found for input","status_code":400}""", dest) }
            .exceptionOrNull()
        assertTrue(e is IOException)
        assertEquals("No route found", e!!.message)
    }

    @Test fun maneuverTypeMapping() {
        assertEquals(ManeuverKind.RIGHT, maneuverKind(10))
        assertEquals(ManeuverKind.U_TURN, maneuverKind(13))
        assertEquals(ManeuverKind.MERGE, maneuverKind(38))
        assertEquals(ManeuverKind.OTHER, maneuverKind(28))
    }
}
