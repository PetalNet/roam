package dev.petalnet.roam.geo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A WGS84 position in degrees. */
data class LatLon(val lat: Double, val lon: Double) {
    init {
        require(lat in -90.0..90.0 && lon in -180.0..180.0) { "out of range: $lat, $lon" }
    }

    override fun toString() = "%.6f, %.6f".format(java.util.Locale.ROOT, lat, lon)
}

/** Spherical-earth helpers; accurate to well under a metre over the distances a route covers. */
object Geo {
    const val EARTH_RADIUS_M = 6_371_008.8

    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    /** Great-circle (haversine) distance in metres. */
    fun distance(a: LatLon, b: LatLon): Double {
        val dLat = rad(b.lat - a.lat)
        val dLon = rad(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } +
            cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing from [a] to [b], degrees clockwise from north in [0, 360). */
    fun bearing(a: LatLon, b: LatLon): Double {
        val φ1 = rad(a.lat)
        val φ2 = rad(b.lat)
        val dλ = rad(b.lon - a.lon)
        val y = sin(dλ) * cos(φ2)
        val x = cos(φ1) * sin(φ2) - sin(φ1) * cos(φ2) * cos(dλ)
        return normalizeBearing(deg(atan2(y, x)))
    }

    /** The point [meters] from [from] along [bearingDeg]. */
    fun destination(from: LatLon, bearingDeg: Double, meters: Double): LatLon {
        val δ = meters / EARTH_RADIUS_M
        val θ = rad(bearingDeg)
        val φ1 = rad(from.lat)
        val λ1 = rad(from.lon)
        val φ2 = asin((sin(φ1) * cos(δ) + cos(φ1) * sin(δ) * cos(θ)).coerceIn(-1.0, 1.0))
        val λ2 = λ1 + atan2(sin(θ) * sin(δ) * cos(φ1), cos(δ) - sin(φ1) * sin(φ2))
        return LatLon(deg(φ2).coerceIn(-90.0, 90.0), normalizeLon(deg(λ2)))
    }

    /** The great-circle point at [fraction] (0..1) of the way from [a] to [b]. */
    fun interpolate(a: LatLon, b: LatLon, fraction: Double): LatLon {
        val d = distance(a, b)
        if (d == 0.0) return a
        return destination(a, bearing(a, b), d * fraction)
    }

    fun normalizeBearing(deg: Double) = ((deg % 360) + 360) % 360

    fun normalizeLon(deg: Double) = ((deg + 540) % 360) - 180
}
