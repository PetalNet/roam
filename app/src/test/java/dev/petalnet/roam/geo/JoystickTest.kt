package dev.petalnet.roam.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class JoystickTest {
    @Test
    fun screenDirectionsMapToCompassBearings() {
        assertEquals(0.0, Joystick.read(0f, -100f, 100f).bearing, 1e-9) // up = north
        assertEquals(90.0, Joystick.read(100f, 0f, 100f).bearing, 1e-9) // right = east
        assertEquals(180.0, Joystick.read(0f, 100f, 100f).bearing, 1e-9) // down = south
        assertEquals(270.0, Joystick.read(-100f, 0f, 100f).bearing, 1e-9) // left = west
        assertEquals(315.0, Joystick.read(-50f, -50f, 100f).bearing, 1e-9)
        assertEquals(30.0, Joystick.read(50f, -86.60254f, 100f).bearing, 1e-4)
    }

    @Test
    fun throttleHasDeadZoneRisesLinearlyAndClampsAtRim() {
        assertSame(Stick.IDLE, Joystick.read(10f, 0f, 100f))
        assertSame(Stick.IDLE, Joystick.read(0f, 12f, 100f))
        // Halfway between the dead zone and the rim is half throttle.
        val mid = (Joystick.DEAD_ZONE + 1) / 2 * 100
        assertEquals(0.5, Joystick.read(0f, -mid.toFloat(), 100f).throttle, 1e-6)
        assertEquals(1.0, Joystick.read(300f, 400f, 100f).throttle, 1e-9)
        assertEquals(1.0, Joystick.read(0f, 100f, 100f).throttle, 1e-9)
    }

    @Test
    fun stepMovesThrottleTimesSpeedTimesTime() {
        val start = LatLon(41.8781, -87.6298)
        // Full throttle east at 5 m/s for 2 s is 10 m.
        val moved = Joystick.step(start, Stick(90.0, 1.0), 5.0, 2.0)
        assertEquals(10.0, Geo.distance(start, moved), 1e-6)
        assertEquals(start.lat, moved.lat, 1e-6)
        assertTrue(moved.lon > start.lon)
        // Quarter throttle north for 4 s at 10 m/s is 10 m north.
        val north = Joystick.step(start, Stick(0.0, 0.25), 10.0, 4.0)
        assertEquals(10.0, Geo.distance(start, north), 1e-6)
        assertEquals(start.lon, north.lon, 1e-9)
        assertSame(start, Joystick.step(start, Stick.IDLE, 10.0, 1.0))
    }
}
