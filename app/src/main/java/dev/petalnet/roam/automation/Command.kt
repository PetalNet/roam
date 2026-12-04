package dev.petalnet.roam.automation

import dev.petalnet.roam.geo.LatLon

/** One automation request, from a plain broadcast or a Tasker/Locale action bundle. */
sealed interface Command {
    data class SetLocation(val point: LatLon) : Command
    data class SetPlace(val name: String) : Command
    data class StartRoute(val name: String) : Command
    data object JoystickStart : Command
    data object JoystickStop : Command
    data object Stop : Command
}

/**
 * Shared vocabulary of the broadcast API and the Tasker plugin. A plugin bundle carries the
 * action name in [EXTRA_COMMAND] and the same parameter extras as the broadcast.
 */
object Automation {
    private const val P = "dev.petalnet.roam"
    const val PERMISSION = "$P.permission.CONTROL"

    const val SET_LOCATION = "$P.action.SET_LOCATION"
    const val START_ROUTE = "$P.action.START_ROUTE"
    const val JOYSTICK_START = "$P.action.JOYSTICK_START"
    const val JOYSTICK_STOP = "$P.action.JOYSTICK_STOP"
    const val STOP = "$P.action.STOP"
    val ACTIONS = listOf(SET_LOCATION, START_ROUTE, JOYSTICK_START, JOYSTICK_STOP, STOP)

    const val EXTRA_COMMAND = "$P.extra.COMMAND"
    const val EXTRA_LAT = "lat"
    const val EXTRA_LON = "lon"
    const val EXTRA_PLACE = "place"
    const val EXTRA_ROUTE = "route"

    /**
     * Parses [action] with its extras, read through [extra]. Numbers may arrive as doubles,
     * floats, ints or strings, because Tasker substitutes variables into strings.
     * Returns the command, or an error message suitable for Tasker's %errmsg.
     */
    fun parse(action: String?, extra: (String) -> Any?): Result<Command> = runCatching {
        when (action) {
            SET_LOCATION -> {
                val place = text(extra(EXTRA_PLACE))
                val lat = number(extra(EXTRA_LAT), EXTRA_LAT)
                val lon = number(extra(EXTRA_LON), EXTRA_LON)
                when {
                    lat != null && lon != null ->
                        Command.SetLocation(runCatching { LatLon(lat, lon) }.getOrElse { error("lat/lon out of range: $lat, $lon") })
                    lat != null || lon != null -> error("give both lat and lon")
                    place != null -> Command.SetPlace(place)
                    else -> error("give lat and lon, or place")
                }
            }
            START_ROUTE -> Command.StartRoute(text(extra(EXTRA_ROUTE)) ?: error("give route"))
            JOYSTICK_START -> Command.JoystickStart
            JOYSTICK_STOP -> Command.JoystickStop
            STOP -> Command.Stop
            else -> error("unknown action: $action")
        }
    }

    private fun text(v: Any?) = (v as? String)?.trim()?.takeIf { it.isNotEmpty() && !isUnsetVariable(it) }

    private fun number(v: Any?, name: String): Double? = when (v) {
        null -> null
        is Number -> v.toDouble()
        is String -> text(v)?.let { it.toDoubleOrNull() ?: error("$name is not a number: $it") }
        else -> error("$name is not a number")
    }

    // Tasker leaves an unset variable as its literal name, such as "%lat".
    private fun isUnsetVariable(s: String) = Regex("""%\w+""").matches(s)
}
