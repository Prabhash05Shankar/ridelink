package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToLong

/** Reference encoder (Google polyline algorithm), used to build fixtures. */
internal fun encodePolyline(points: List<GeoPoint>, precision: Int = 6): String {
    val factor = Math.pow(10.0, precision.toDouble())
    val sb = StringBuilder()
    fun put(v: Long) {
        var x = if (v < 0) (v shl 1).inv() else v shl 1
        while (x >= 0x20) { sb.append(((0x20 or (x and 0x1f).toInt()) + 63).toChar()); x = x shr 5 }
        sb.append((x + 63).toInt().toChar())
    }
    var pLat = 0L; var pLng = 0L
    for (p in points) {
        val lat = (p.lat * factor).roundToLong(); val lng = (p.lng * factor).roundToLong()
        put(lat - pLat); put(lng - pLng); pLat = lat; pLng = lng
    }
    return sb.toString()
}

class PolylineTest {
    @Test fun decodesGoogleReferenceSampleAtPrecision5() {
        val pts = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", precision = 5)
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-9); assertEquals(-120.2, pts[0].lng, 1e-9)
        assertEquals(40.7, pts[1].lat, 1e-9); assertEquals(-120.95, pts[1].lng, 1e-9)
        assertEquals(43.252, pts[2].lat, 1e-9); assertEquals(-126.453, pts[2].lng, 1e-9)
    }

    @Test fun roundTripsPrecision6() {
        val src = listOf(GeoPoint(26.85, 75.8), GeoPoint(26.849905, 75.800642), GeoPoint(26.860865, 75.811066), GeoPoint(-33.9, -151.2))
        val out = Polyline.decode(encodePolyline(src))
        assertEquals(src.size, out.size)
        src.zip(out).forEach { (a, b) -> assertEquals(a.lat, b.lat, 1e-7); assertEquals(a.lng, b.lng, 1e-7) }
    }

    @Test fun emptyInput() = assertEquals(emptyList<GeoPoint>(), Polyline.decode(""))
}
