package dev.petalnet.roam.geo

import kotlin.math.atan2
import kotlin.math.hypot

/** Joystick input: [bearing] in degrees from north, [throttle] in 0..1. */
data class Stick(val bearing: Double, val throttle: Double) {
    companion object {
        val IDLE = Stick(0.0, 0.0)
    }
}

object Joystick {
    /** Below this fraction of the radius the stick reads as centred. */
    const val DEAD_ZONE = 0.12

    /**
     * Converts a knob offset in screen pixels (x right, y down) from the pad's centre into a
     * stick reading. The offset is clamped to [radius]; throttle rises linearly from the dead
     * zone to the rim, so a small nudge creeps instead of jumping to a minimum speed.
     */
    fun read(dx: Float, dy: Float, radius: Float): Stick {
        require(radius > 0)
        val r = hypot(dx.toDouble(), dy.toDouble()) / radius
        if (r <= DEAD_ZONE) return Stick.IDLE
        val throttle = ((r.coerceAtMost(1.0) - DEAD_ZONE) / (1 - DEAD_ZONE)).coerceIn(0.0, 1.0)
        // Screen up (negative y) is north; screen right is east.
        val bearing = Geo.normalizeBearing(Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())))
        return Stick(bearing, throttle)
    }

    /** Moves [from] for [seconds] at [stick] scaled to [maxSpeed] metres per second. */
    fun step(from: LatLon, stick: Stick, maxSpeed: Double, seconds: Double): LatLon {
        val meters = stick.throttle * maxSpeed * seconds
        return if (meters <= 0.0) from else Geo.destination(from, stick.bearing, meters)
    }
}
