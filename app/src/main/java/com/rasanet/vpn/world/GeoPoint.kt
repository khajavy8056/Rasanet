package com.rasanet.vpn.world

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One place on the map: where it is, and what to call it.
 *
 * [country] is an ISO-3166 alpha-2 code, always uppercase when non-empty.
 * [city] is whatever the lookup returned and is often empty — every consumer has
 * to work without it, because the country centre fallback has no city at all.
 */
data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val country: String = "",
    val city: String = "",
) {
    val hasCountry: Boolean get() = country.length == 2

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0

        /** Great-circle distance in kilometres, rounded — the map's route length. */
        fun distanceKm(from: GeoPoint, to: GeoPoint): Int {
            val phi1 = Math.toRadians(from.lat)
            val phi2 = Math.toRadians(to.lat)
            val dPhi = phi2 - phi1
            val dLambda = Math.toRadians(to.lon - from.lon)
            val a = sin(dPhi / 2) * sin(dPhi / 2) +
                cos(phi1) * cos(phi2) * sin(dLambda / 2) * sin(dLambda / 2)
            return (2 * EARTH_RADIUS_KM * asin(sqrt(a.coerceIn(0.0, 1.0)))).roundToInt()
        }

        /**
         * Point [fraction] of the way from [from] to [to] along the great circle.
         *
         * Spherical interpolation rather than a lerp of lat/lon: a line from
         * Tehran to Los Angeles drawn as a lerp dives through the Atlantic and
         * looks like a bug, while the great circle goes over the Arctic — which
         * is both correct and the shape a route on a map is expected to have.
         */
        fun interpolate(from: GeoPoint, to: GeoPoint, fraction: Float): GeoPoint {
            val phi1 = Math.toRadians(from.lat)
            val lambda1 = Math.toRadians(from.lon)
            val phi2 = Math.toRadians(to.lat)
            val lambda2 = Math.toRadians(to.lon)
            val dPhi = phi2 - phi1
            val dLambda = lambda2 - lambda1
            val a = sin(dPhi / 2) * sin(dPhi / 2) +
                cos(phi1) * cos(phi2) * sin(dLambda / 2) * sin(dLambda / 2)
            val delta = 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
            if (delta < 1e-6) return from
            val t = fraction.toDouble()
            val a2 = sin((1 - t) * delta) / sin(delta)
            val b2 = sin(t * delta) / sin(delta)
            val x = a2 * cos(phi1) * cos(lambda1) + b2 * cos(phi2) * cos(lambda2)
            val y = a2 * cos(phi1) * sin(lambda1) + b2 * cos(phi2) * sin(lambda2)
            val z = a2 * sin(phi1) + b2 * sin(phi2)
            val lat = Math.toDegrees(kotlin.math.atan2(z, sqrt(x * x + y * y)))
            val lon = Math.toDegrees(kotlin.math.atan2(y, x))
            return GeoPoint(lat, lon, "", "")
        }
    }
}
