package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint

/** Google encoded-polyline decoder. Valhalla encodes shapes with precision 6 (1e6). */
object Polyline {
    fun decode(encoded: String, precision: Int = 6): List<GeoPoint> {
        val factor = Math.pow(10.0, precision.toDouble())
        val out = ArrayList<GeoPoint>(encoded.length / 4)
        var i = 0
        var lat = 0L
        var lng = 0L
        fun next(): Long {
            var result = 0L
            var shift = 0
            while (i < encoded.length) {
                val b = encoded[i++].code - 63
                result = result or ((b and 0x1f).toLong() shl shift)
                shift += 5
                if (b < 0x20) break
            }
            return if ((result and 1L) != 0L) (result shr 1).inv() else result shr 1
        }
        while (i < encoded.length) {
            lat += next()
            if (i >= encoded.length) break // truncated input: ignore the dangling coordinate
            lng += next()
            out += GeoPoint(lat / factor, lng / factor)
        }
        return out
    }
}
