package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint
import com.ridelink.app.core.Place
import com.ridelink.app.core.PlaceSearch
import com.ridelink.app.nav.Geo
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Place search on Photon (komoot's OSM geocoder).
 *
 * Category searches ("nearest fuel pump") use Photon's `include=osm.<key>.<value>` filter with no
 * `q`: Photon then returns the closest matching POIs around lat/lon. (`q=fuel&osm_tag=amenity:fuel`
 * only matches POIs *named* "fuel", anywhere on the planet.) The query text is ignored for those.
 */
class PhotonSearch(private val baseUrl: String = "https://photon.komoot.io") : PlaceSearch {

    override suspend fun search(query: String, near: GeoPoint?, category: String?): List<Place> {
        val q = query.trim()
        if (q.isEmpty() && category == null) return emptyList()
        val nearParams = near?.let { "&lat=${it.lat}&lon=${it.lng}" }.orEmpty()
        val base = baseUrl.trimEnd('/') + "/api/?limit=6&lang=en$nearParams"

        if (category == null) return parsePhoton(Http.get("$base&q=${enc(q)}"), near, sortByDistance = false)

        val results = parsePhoton(Http.get("$base&include=${enc(includeFilter(category))}"), near, sortByDistance = true)
        if (results.isNotEmpty()) return results
        // Fallback for Photon servers without category support: name search restricted by tag.
        val text = q.ifEmpty { category.substringAfter(':') }
        return parsePhoton(Http.get("$base&q=${enc(text)}&osm_tag=${enc(category)}"), near, sortByDistance = true)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}

/** "amenity:fuel" -> "osm.amenity.fuel" (Photon category syntax). */
internal fun includeFilter(osmTag: String): String = "osm." + osmTag.replace(':', '.')

/** Parses Photon GeoJSON. Coordinates are [lon, lat]. */
internal fun parsePhoton(json: String, near: GeoPoint?, sortByDistance: Boolean): List<Place> {
    val features = JSONObject(json).optJSONArray("features") ?: return emptyList()
    val places = (0 until features.length()).mapNotNull { i ->
        val f = features.getJSONObject(i)
        val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: return@mapNotNull null
        if (coords.length() < 2) return@mapNotNull null
        val point = GeoPoint(lat = coords.getDouble(1), lng = coords.getDouble(0))
        val p = f.optJSONObject("properties") ?: JSONObject()
        fun str(key: String): String? = p.optString(key, "").trim().takeIf { it.isNotEmpty() }

        val streetLine = listOfNotNull(str("street"), str("housenumber")).joinToString(" ").ifEmpty { null }
        val label = str("name") ?: streetLine ?: str("city") ?: return@mapNotNull null
        val detail = listOfNotNull(str("street"), str("district") ?: str("locality"), str("city"), str("state"))
            .distinct()
            .filter { it != label }
            .joinToString(", ")
            .ifEmpty { null }
        Place(label, detail, point)
    }
    val ordered = if (sortByDistance && near != null) places.sortedBy { Geo.distanceM(near, it.point) } else places
    return dedupe(ordered)
}

/**
 * OSM often maps one place several times (a node, the building outline, the site area), so Photon
 * returns near-identical rows. Keep the first of any same-named results within [radiusM] of each other.
 */
internal fun dedupe(places: List<Place>, radiusM: Double = 200.0): List<Place> {
    val kept = mutableListOf<Place>()
    for (p in places) {
        val dup = kept.any { it.label.equals(p.label, ignoreCase = true) && Geo.distanceM(it.point, p.point) < radiusM }
        if (!dup) kept += p
    }
    return kept
}
