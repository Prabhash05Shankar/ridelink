package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Maneuver
import com.ridelink.app.core.ManeuverKind
import com.ridelink.app.core.Place
import com.ridelink.app.core.Route
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.math.roundToInt

/** Motorcycle routing on a Valhalla server (default: FOSSGIS public instance, fair use only). */
class ValhallaRouter(private val baseUrl: String = "https://valhalla1.openstreetmap.de") {

    /** [headingDeg] (GPS bearing) makes Valhalla prefer routes that start in the riding direction. */
    suspend fun route(from: GeoPoint, to: Place, headingDeg: Float?): Route {
        val start = JSONObject().put("lat", from.lat).put("lon", from.lng)
        if (headingDeg != null) {
            start.put("heading", ((headingDeg.roundToInt() % 360) + 360) % 360).put("heading_tolerance", 45)
        }
        val body = JSONObject()
            .put("locations", JSONArray().put(start).put(JSONObject().put("lat", to.point.lat).put("lon", to.point.lng)))
            .put("costing", "motorcycle")
            .put("units", "kilometers")
            .put("directions_options", JSONObject().put("units", "kilometers").put("language", "en-US"))
        val json = try {
            Http.postJson(baseUrl.trimEnd('/') + "/route", body.toString())
        } catch (e: HttpException) {
            // Valhalla answers errors with 4xx + {"error_code":..,"error":..}; parse for a better message.
            throw runCatching { valhallaError(JSONObject(e.body)) }.getOrElse { e }
        }
        return parseValhalla(json, to)
    }
}

internal fun parseValhalla(json: String, destination: Place): Route {
    val root = JSONObject(json)
    if (root.has("error") || root.has("error_code")) throw valhallaError(root)
    val trip = root.optJSONObject("trip") ?: throw IOException("No route found")
    val legs = trip.getJSONArray("legs")
    val points = ArrayList<GeoPoint>()
    val maneuvers = ArrayList<Maneuver>()

    for (l in 0 until legs.length()) {
        val leg = legs.getJSONObject(l)
        val shape = Polyline.decode(leg.getString("shape"), 6)
        // Consecutive legs share their joint point; drop the duplicate.
        val offset = if (points.isEmpty()) 0 else points.size - 1
        points += if (points.isEmpty()) shape else shape.drop(1)
        val ms = leg.getJSONArray("maneuvers")
        for (i in 0 until ms.length()) {
            val m = ms.getJSONObject(i)
            val type = m.optInt("type", 0)
            if (l > 0 && type in 1..3) continue                    // start of a via leg
            if (l < legs.length() - 1 && type in 4..6) continue     // intermediate "destination"
            maneuvers += Maneuver(
                kind = maneuverKind(type),
                instruction = m.optString("instruction", ""),
                verbal = m.optString("verbal_pre_transition_instruction", "").ifEmpty { null },
                street = firstString(m.optJSONArray("street_names")) ?: firstString(m.optJSONArray("begin_street_names")),
                beginIndex = (offset + m.optInt("begin_shape_index", 0)).coerceIn(0, maxOf(0, points.size - 1)),
                lengthM = m.optDouble("length", 0.0) * 1000.0,
                timeS = m.optDouble("time", 0.0),
                exitNumber = m.optInt("roundabout_exit_count", 0).takeIf { it > 0 },
            )
        }
    }
    if (points.size < 2) throw IOException("No route found")
    val summary = trip.optJSONObject("summary")
    return Route(
        points = points,
        maneuvers = maneuvers,
        lengthM = (summary?.optDouble("length", 0.0) ?: 0.0) * 1000.0,
        timeS = summary?.optDouble("time", 0.0) ?: 0.0,
        destination = destination,
    )
}

private fun firstString(a: JSONArray?): String? =
    if (a == null || a.length() == 0) null else a.optString(0, "").ifEmpty { null }

/** Short, human error for Valhalla's error JSON (see Valhalla's error code list). */
internal fun valhallaError(o: JSONObject): IOException {
    val code = o.optInt("error_code", 0)
    val msg = when (code) {
        442, 443 -> "No route found"
        154 -> "Destination is too far"
        170, 171 -> "No road near start or destination"
        else -> o.optString("error", "").ifEmpty { "Routing failed" }.let { "Routing failed: $it" }
    }
    return IOException(msg)
}

/** Valhalla maneuver type (directions docs) -> our kind. */
internal fun maneuverKind(type: Int): ManeuverKind = when (type) {
    1, 2, 3 -> ManeuverKind.DEPART
    4, 5, 6 -> ManeuverKind.ARRIVE
    7, 8, 17, 22 -> ManeuverKind.STRAIGHT
    9 -> ManeuverKind.SLIGHT_RIGHT
    10 -> ManeuverKind.RIGHT
    11 -> ManeuverKind.SHARP_RIGHT
    12, 13 -> ManeuverKind.U_TURN
    14 -> ManeuverKind.SHARP_LEFT
    15 -> ManeuverKind.LEFT
    16 -> ManeuverKind.SLIGHT_LEFT
    18, 20 -> ManeuverKind.RAMP_RIGHT
    19, 21 -> ManeuverKind.RAMP_LEFT
    23 -> ManeuverKind.FORK_RIGHT
    24 -> ManeuverKind.FORK_LEFT
    25, 37, 38 -> ManeuverKind.MERGE
    26, 27 -> ManeuverKind.ROUNDABOUT
    else -> ManeuverKind.OTHER
}
