package com.ridelink.app.core

/**
 * In-app navigation model (OSM stack: MapLibre map, Valhalla motorcycle routing, Photon search).
 * Pure Kotlin — no Android types — so the guidance engine is unit-testable on the JVM.
 */
data class GeoPoint(val lat: Double, val lng: Double) {
    override fun toString() = "%.6f,%.6f".format(java.util.Locale.US, lat, lng)

    companion object {
        /** Parses "lat,lng"; null if the text isn't a coordinate pair. */
        fun parse(text: String): GeoPoint? {
            val parts = text.split(',').map { it.trim() }
            if (parts.size != 2) return null
            val lat = parts[0].toDoubleOrNull() ?: return null
            val lng = parts[1].toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            return GeoPoint(lat, lng)
        }
    }
}

/** One GPS fix from the phone that navigates (SOLO or DISPLAY). */
data class Fix(
    val point: GeoPoint,
    val bearing: Float?,
    val speedKmh: Float?,
    val accuracyM: Float?,
    val timeMs: Long,
)

enum class ManeuverKind {
    DEPART, STRAIGHT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, U_TURN, SHARP_LEFT, LEFT, SLIGHT_LEFT,
    ROUNDABOUT, MERGE, RAMP_RIGHT, RAMP_LEFT, FORK_RIGHT, FORK_LEFT, ARRIVE, OTHER,
}

data class Maneuver(
    val kind: ManeuverKind,
    /** Text shown on screen, e.g. "Turn right onto MG Road." */
    val instruction: String,
    /** Spoken text for TTS ("Turn right onto MG Road"), falls back to [instruction]. */
    val verbal: String?,
    val street: String?,
    /** Index into [Route.points] where this maneuver happens. */
    val beginIndex: Int,
    /** Length of the stretch AFTER this maneuver, metres. */
    val lengthM: Double,
    val timeS: Double,
    /** For roundabouts: which exit to take (1-based), else null. */
    val exitNumber: Int? = null,
)

data class Route(
    val points: List<GeoPoint>,
    val maneuvers: List<Maneuver>,
    val lengthM: Double,
    val timeS: Double,
    val destination: Place,
)

/** A search result / destination. */
data class Place(val label: String, val detail: String?, val point: GeoPoint)

/** Live guidance numbers, recomputed on every GPS fix. */
data class NavProgress(
    /** Index into Route.maneuvers of the upcoming maneuver. */
    val nextManeuverIndex: Int,
    val distanceToNextM: Double,
    val remainingM: Double,
    val remainingS: Double,
    /** Position snapped onto the route line (for drawing the puck / trimming the line). */
    val snapped: GeoPoint,
    /** Index of the route segment the rider is on (points[i] -> points[i+1]). */
    val segmentIndex: Int,
    val offRoute: Boolean,
)

sealed interface NavState {
    data object Idle : NavState
    data class Routing(val destination: Place?, val query: String) : NavState
    data class Active(val route: Route, val progress: NavProgress) : NavState
    data class Arrived(val destination: Place) : NavState
    data class Error(val message: String) : NavState
}

/** OSM tag filters for the quick-destination chips (used with Photon's osm_tag parameter). */
object PlaceCategory {
    const val FUEL = "amenity:fuel"
    const val FOOD = "amenity:restaurant"
    const val HOSPITAL = "amenity:hospital"
}

/** Search port, implemented by the Photon client; UI calls it on whichever phone the user types. */
fun interface PlaceSearch {
    /** Best matches first. [near] biases results; [category] is an OSM tag filter like "amenity:fuel". */
    suspend fun search(query: String, near: GeoPoint?, category: String?): List<Place>
}
