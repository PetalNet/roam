package dev.petalnet.roam.geo

/** What happens when a route reaches its last waypoint. */
enum class RouteMode {
    /** Stop at the last waypoint and keep reporting it. */
    ONCE,

    /** Travel back to the first waypoint and start again. */
    LOOP,

    /** Turn around and walk the waypoints in reverse, then forward again. */
    BACK_AND_FORTH,
}

/** Where the route puts you after travelling some distance. */
data class RoutePosition(val point: LatLon, val bearing: Double, val finished: Boolean)

/** A polyline walked at constant speed. Distances are in metres along the path. */
class Route(val waypoints: List<LatLon>, val mode: RouteMode) {
    init {
        require(waypoints.size >= 2) { "a route needs at least two waypoints" }
    }

    // A loop closes the path with a leg from the last waypoint back to the first.
    private val path = if (mode == RouteMode.LOOP && waypoints.first() != waypoints.last()) waypoints + waypoints.first() else waypoints
    private val legs = path.zipWithNext { a, b -> Geo.distance(a, b) }
    private val starts = legs.runningFold(0.0) { acc, d -> acc + d }

    /** Length of one pass, including a loop's closing leg. */
    val length: Double = starts.last()

    /** The position after [travelled] metres from the first waypoint. */
    fun positionAt(travelled: Double): RoutePosition {
        require(travelled >= 0)
        if (length == 0.0) return RoutePosition(path.first(), 0.0, mode == RouteMode.ONCE)
        return when (mode) {
            RouteMode.ONCE ->
                if (travelled >= length) RoutePosition(path.last(), bearingOfLeg(legs.lastIndex, reverse = false), true)
                else along(travelled, reverse = false)
            RouteMode.LOOP -> along(travelled % length, reverse = false)
            RouteMode.BACK_AND_FORTH -> {
                val d = travelled % (2 * length)
                if (d <= length) along(d, reverse = false) else along(2 * length - d, reverse = true)
            }
        }
    }

    private fun along(d: Double, reverse: Boolean): RoutePosition {
        // Last leg whose start is at or before d; zero-length legs are skipped naturally.
        var i = starts.indexOfLast { it <= d }.coerceIn(0, legs.lastIndex)
        while (i > 0 && legs[i] == 0.0) i--
        val fraction = if (legs[i] == 0.0) 0.0 else ((d - starts[i]) / legs[i]).coerceIn(0.0, 1.0)
        val point = Geo.interpolate(path[i], path[i + 1], fraction)
        return RoutePosition(point, bearingOfLeg(i, reverse), false)
    }

    private fun bearingOfLeg(i: Int, reverse: Boolean): Double {
        val b = Geo.bearing(path[i], path[i + 1])
        return if (reverse) Geo.normalizeBearing(b + 180) else b
    }
}

/** Common speeds, in metres per second. */
enum class SpeedPreset(val label: String, val metersPerSecond: Double) {
    WALK("Walk", 5 / 3.6),
    RUN("Run", 10 / 3.6),
    BIKE("Bike", 18 / 3.6),
    CAR("Car", 50 / 3.6),
}
