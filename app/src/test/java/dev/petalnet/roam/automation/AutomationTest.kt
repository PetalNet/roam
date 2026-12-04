package dev.petalnet.roam.automation

import dev.petalnet.roam.automation.Automation.EXTRA_LAT
import dev.petalnet.roam.automation.Automation.EXTRA_LON
import dev.petalnet.roam.automation.Automation.EXTRA_PLACE
import dev.petalnet.roam.automation.Automation.EXTRA_ROUTE
import dev.petalnet.roam.geo.LatLon
import org.junit.Assert.assertEquals
import org.junit.Test

class AutomationTest {
    private fun parse(action: String?, vararg extras: Pair<String, Any?>) = Automation.parse(action) { mapOf(*extras)[it] }
    private fun error(action: String?, vararg extras: Pair<String, Any?>) = parse(action, *extras).exceptionOrNull()?.message

    @Test
    fun setLocationAcceptsNumbersOfAnyTypeAndStrings() {
        val want = Command.SetLocation(LatLon(41.5, -87.25))
        assertEquals(want, parse(Automation.SET_LOCATION, EXTRA_LAT to 41.5, EXTRA_LON to -87.25).getOrThrow())
        assertEquals(want, parse(Automation.SET_LOCATION, EXTRA_LAT to 41.5f, EXTRA_LON to "-87.25").getOrThrow())
        assertEquals(want, parse(Automation.SET_LOCATION, EXTRA_LAT to " 41.5 ", EXTRA_LON to "-87.25").getOrThrow())
        // Coordinates win over a place name when both are given.
        assertEquals(want, parse(Automation.SET_LOCATION, EXTRA_LAT to "41.5", EXTRA_LON to "-87.25", EXTRA_PLACE to "Home").getOrThrow())
    }

    @Test
    fun setLocationByPlaceIgnoresUnsetTaskerVariables() {
        assertEquals(Command.SetPlace("Home"), parse(Automation.SET_LOCATION, EXTRA_PLACE to " Home ").getOrThrow())
        assertEquals(Command.SetPlace("Home"), parse(Automation.SET_LOCATION, EXTRA_LAT to "%lat", EXTRA_LON to "%lon", EXTRA_PLACE to "Home").getOrThrow())
        assertEquals(Command.SetPlace("50% off"), parse(Automation.SET_LOCATION, EXTRA_PLACE to "50% off").getOrThrow())
    }

    @Test
    fun setLocationRejectsBadInput() {
        assertEquals("give lat and lon, or place", error(Automation.SET_LOCATION))
        assertEquals("give both lat and lon", error(Automation.SET_LOCATION, EXTRA_LAT to 41.0))
        assertEquals("lon is not a number: west", error(Automation.SET_LOCATION, EXTRA_LAT to "41", EXTRA_LON to "west"))
        assertEquals("lat/lon out of range: 95.0, 10.0", error(Automation.SET_LOCATION, EXTRA_LAT to 95, EXTRA_LON to 10))
    }

    @Test
    fun otherActions() {
        assertEquals(Command.StartRoute("Lap"), parse(Automation.START_ROUTE, EXTRA_ROUTE to "Lap").getOrThrow())
        assertEquals("give route", error(Automation.START_ROUTE, EXTRA_ROUTE to "%route"))
        assertEquals(Command.JoystickStart, parse(Automation.JOYSTICK_START).getOrThrow())
        assertEquals(Command.JoystickStop, parse(Automation.JOYSTICK_STOP).getOrThrow())
        assertEquals(Command.Stop, parse(Automation.STOP, EXTRA_LAT to "ignored").getOrThrow())
        assertEquals("unknown action: dev.petalnet.roam.action.TELEPORT", error("dev.petalnet.roam.action.TELEPORT"))
        assertEquals("unknown action: null", error(null))
    }
}
