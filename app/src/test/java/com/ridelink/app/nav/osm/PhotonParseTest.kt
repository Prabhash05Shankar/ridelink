package com.ridelink.app.nav.osm

import com.ridelink.app.core.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotonParseTest {
    // Shape of a real https://photon.komoot.io/api/?include=osm.amenity.fuel&lat=26.85&lon=75.80 answer.
    private val json = """
        {"type":"FeatureCollection","features":[
         {"type":"Feature","properties":{"osm_key":"amenity","osm_value":"fuel","name":"Indian Oil","street":"VT Road",
           "district":"Gopalpura","state":"Rajasthan","country":"India"},
          "geometry":{"type":"Point","coordinates":[75.7647718,26.8613433]}},
         {"type":"Feature","properties":{"osm_key":"amenity","osm_value":"fuel","name":"Bharat Petroleum","street":"Motidungri Marg",
           "locality":"Lalkothi","district":"Bapu Nagar","city":"Jaipur","state":"Rajasthan"},
          "geometry":{"type":"Point","coordinates":[75.8010,26.8510]}},
         {"type":"Feature","properties":{"osm_key":"highway","street":"Tonk Road","housenumber":"12","city":"Jaipur","state":"Rajasthan"},
          "geometry":{"type":"Point","coordinates":[75.81,26.87]}},
         {"type":"Feature","properties":{"name":"Broken"},"geometry":{"type":"Point","coordinates":[]}}
        ]}
    """.trimIndent()
    private val near = GeoPoint(26.85, 75.80)

    @Test fun keepsPhotonOrderAndSwapsLonLat() {
        val r = parsePhoton(json, near, sortByDistance = false)
        assertEquals(listOf("Indian Oil", "Bharat Petroleum", "Tonk Road 12"), r.map { it.label })
        assertEquals(GeoPoint(26.8613433, 75.7647718), r[0].point)
        assertEquals("VT Road, Gopalpura, Rajasthan", r[0].detail)
        assertEquals("Motidungri Marg, Bapu Nagar, Jaipur, Rajasthan", r[1].detail)
    }

    @Test fun sortsByDistanceForCategorySearch() {
        val r = parsePhoton(json, near, sortByDistance = true)
        assertEquals("Bharat Petroleum", r.first().label)
    }

    @Test fun categoryFilterSyntax() = assertEquals("osm.amenity.fuel", includeFilter("amenity:fuel"))

    @Test fun dedupeMergesSameNamedPlacesCloseTogether() {
        val station = com.ridelink.app.core.Place("Railway Station", "Bani Park", com.ridelink.app.core.GeoPoint(26.9196, 75.7878))
        val sameSite = station.copy(point = com.ridelink.app.core.GeoPoint(26.9200, 75.7881)) // ~50 m away
        val otherCity = station.copy(point = com.ridelink.app.core.GeoPoint(27.2000, 75.9000))
        val gandhiNagar = com.ridelink.app.core.Place("Gandhi Nagar Railway Station", null, com.ridelink.app.core.GeoPoint(26.8800, 75.8000))
        val out = dedupe(listOf(station, sameSite, otherCity, gandhiNagar))
        org.junit.Assert.assertEquals(listOf(station, otherCity, gandhiNagar), out)
    }
}
