package dev.petalnet.roam.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParseTest {
    private val chicago = LatLon(41.8781, -87.6298)

    @Test
    fun pastedCoordinates() {
        for (s in listOf(
            "41.8781, -87.6298",
            " 41.8781 -87.6298 ",
            "41.8781;-87.6298",
            "geo:41.8781,-87.6298?z=14",
            "41.8781° N, 87.6298° W",
            "https://www.google.com/maps/@41.8781,-87.6298,15z",
            "https://maps.google.com/?q=41.8781,-87.6298",
            "https://www.openstreetmap.org/?mlat=41.8781&mlon=-87.6298#map=15/41.8781/-87.6298",
            "https://www.openstreetmap.org/#map=15/41.8781/-87.6298",
        )) assertEquals(s, chicago, Coordinates.parse(s))
        assertEquals(LatLon(-33.8688, 151.2093), Coordinates.parse("33.8688 S, 151.2093 E"))
    }

    @Test
    fun rejectsNonCoordinates() {
        assertNull(Coordinates.parse("Chicago"))
        assertNull(Coordinates.parse("91, 10")) // latitude out of range
        assertNull(Coordinates.parse("1600 Pennsylvania Ave"))
    }

    @Test
    fun gpxPrefersTrackPointsInOrder() {
        val gpx = """<?xml version="1.0"?>
            <gpx xmlns="http://www.topografix.com/GPX/1/1" version="1.1">
              <wpt lat="1" lon="1"/>
              <rte><rtept lat="2" lon="2"/><rtept lat="3" lon="3"/></rte>
              <trk><trkseg>
                <trkpt lat="41.1" lon="-87.1"><ele>180</ele></trkpt>
                <trkpt lat="41.2" lon="-87.2"/>
              </trkseg><trkseg><trkpt lat="41.3" lon="-87.3"/></trkseg></trk>
            </gpx>"""
        assertEquals(listOf(LatLon(41.1, -87.1), LatLon(41.2, -87.2), LatLon(41.3, -87.3)), Gpx.parse(gpx.byteInputStream()))
        val route = """<gpx><rte><rtept lat="2" lon="2"/><rtept lat="3" lon="3"/></rte></gpx>"""
        assertEquals(listOf(LatLon(2.0, 2.0), LatLon(3.0, 3.0)), Gpx.parse(route.byteInputStream()))
    }
}
