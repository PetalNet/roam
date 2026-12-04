package dev.petalnet.roam.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    // On the equator one degree of longitude is 111.195 km for the mean radius.
    private val metersPerDegree = Geo.EARTH_RADIUS_M * Math.PI / 180
    private val a = LatLon(0.0, 0.0)
    private val b = LatLon(0.0, 0.01) // 1111.95 m east of a
    private val c = LatLon(0.01, 0.01) // 1111.95 m north of b
    private val leg = 0.01 * metersPerDegree

    private fun assertNear(expected: LatLon, actual: LatLon, toleranceM: Double = 0.01) =
        assertTrue("expected $expected, got $actual", Geo.distance(expected, actual) < toleranceM)

    @Test
    fun geoMatchesIndependentValues() {
        assertEquals(leg, Geo.distance(a, b), 1e-6)
        assertEquals(90.0, Geo.bearing(a, b), 1e-9)
        assertEquals(0.0, Geo.bearing(b, c), 1e-9)
        // Chicago Loop to O'Hare: 25 322.6 m from an independent Python haversine with the same radius.
        assertEquals(25_322.6, Geo.distance(LatLon(41.8781, -87.6298), LatLon(41.9742, -87.9073)), 0.5)
        assertNear(LatLon(0.0, -179.995), Geo.destination(LatLon(0.0, 179.995), 90.0, leg))
    }

    @Test
    fun onceWalksLegsInOrderAndStopsAtTheEnd() {
        val r = Route(listOf(a, b, c), RouteMode.ONCE)
        assertEquals(2 * leg, r.length, 1e-6)
        assertNear(LatLon(0.0, 0.0025), r.positionAt(leg / 4).point)
        val second = r.positionAt(leg * 1.5)
        assertNear(LatLon(0.005, 0.01), second.point)
        assertEquals(0.0, second.bearing, 1e-6)
        assertFalse(second.finished)
        val end = r.positionAt(leg * 5)
        assertNear(c, end.point)
        assertTrue(end.finished)
    }

    @Test
    fun loopIncludesTheClosingLeg() {
        val r = Route(listOf(a, b, c), RouteMode.LOOP)
        val closing = Geo.distance(c, a)
        assertEquals(2 * leg + closing, r.length, 1e-6)
        // Halfway along the closing leg, heading south-west back to the start.
        val p = r.positionAt(2 * leg + closing / 2)
        assertNear(Geo.interpolate(c, a, 0.5), p.point)
        assertEquals(225.0, p.bearing, 0.01)
        // One full lap later it is in the same place and never finishes.
        assertNear(r.positionAt(leg / 3).point, r.positionAt(r.length + leg / 3).point)
        assertFalse(r.positionAt(r.length * 7.5).finished)
    }

    @Test
    fun backAndForthReversesAtEachEnd() {
        val r = Route(listOf(a, b, c), RouteMode.BACK_AND_FORTH)
        assertEquals(2 * leg, r.length, 1e-6) // no closing leg
        // 2.5 legs in: turned around at c, halfway back down the b–c leg heading south.
        val back = r.positionAt(leg * 2.5)
        assertNear(LatLon(0.005, 0.01), back.point)
        assertEquals(180.0, back.bearing, 1e-6)
        // 3.5 legs: halfway along b→a heading west.
        val west = r.positionAt(leg * 3.5)
        assertNear(LatLon(0.0, 0.005), west.point)
        assertEquals(270.0, west.bearing, 1e-6)
        // 4.25 legs: forward again on a→b.
        val again = r.positionAt(leg * 4.25)
        assertNear(LatLon(0.0, 0.0025), again.point)
        assertEquals(90.0, again.bearing, 1e-6)
    }

    @Test
    fun repeatedWaypointsDoNotStall() {
        val r = Route(listOf(a, a, b, b, c), RouteMode.ONCE)
        assertEquals(2 * leg, r.length, 1e-6)
        assertNear(LatLon(0.0, 0.005), r.positionAt(leg / 2).point)
        assertEquals(0.0, r.positionAt(leg * 1.5).bearing, 1e-6)
    }

    @Test
    fun speedPresetsAreKilometresPerHour() {
        assertEquals(5.0, SpeedPreset.WALK.metersPerSecond * 3.6, 1e-9)
        assertEquals(50.0, SpeedPreset.CAR.metersPerSecond * 3.6, 1e-9)
    }
}
