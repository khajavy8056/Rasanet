package com.rasanet.vpn.world

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns an IP address into a place: country, city and coordinates.
 *
 * `ExitGeo` already answers "which country is this exit address in", and it stays
 * exactly as it is — the service uses it to decide whether a rotation is due and
 * its contract is just the code. The map needs more: a latitude and a longitude
 * to put a marker on, and a city to label it with. Both come from here.
 *
 * ## Rules this keeps
 *
 *  * **Never on the main thread.** Callers do the work on a worker thread; the
 *    methods here block for up to [TIMEOUT_MS] each.
 *  * **Keyless, HTTPS, Cloudflare-fronted.** Same reasoning as [ExitGeo]: these
 *    must answer from an Iranian carrier line before any tunnel exists, which is
 *    exactly when the user's origin marker is placed.
 *  * **A miss is a miss.** No guessing from the address's prefix: a wrong marker
 *    on the map is worse than no marker, and the country-centre fallback below
 *    only runs when the country code itself is known.
 *  * **Cached.** The same exit address is asked about once; the home screen and
 *    the map page both render it, and a session reconnects to it repeatedly.
 */
object GeoLocator {

    private const val TAG = "GeoLocator"
    private const val TIMEOUT_MS = 6_000

    /** `{ip}` is filled in. First that parses wins. */
    private val LOOKUPS = arrayOf(
        "https://ipwho.is/%s?fields=success,country_code,city,latitude,longitude",
        "https://get.geojs.io/v1/ip/geo/%s.json",
    )

    private val cache = ConcurrentHashMap<String, GeoPoint>()

    /**
     * Where [ip] is, or null when nothing answered.
     *
     * Returns a point with an empty country when the service answered with
     * coordinates but no code — a marker can still be placed, which is the point
     * of asking a second host when the first fails.
     */
    fun locate(ip: String): GeoPoint? {
        val address = ip.trim()
        if (address.isEmpty()) return null
        cache[address]?.let { return it }
        for (template in LOOKUPS) {
            val point = try {
                query(template.format(address))
            } catch (error: Throwable) {
                Log.d(TAG, "lookup failed on $template: ${error.message}")
                null
            }
            if (point != null) {
                cache[address] = point
                return point
            }
        }
        return null
    }

    /**
     * A marker for a country code alone, from the shipped country centres.
     *
     * Used when a lookup answered the code but not the coordinates (and by the
     * map before any address has been resolved), so the destination marker can
     * still land inside the right country.
     */
    fun centerOf(country: String, context: android.content.Context): GeoPoint? {
        val code = country.trim().uppercase()
        if (code.length != 2) return null
        return WorldMapData.get(context).centers[code]
    }

    private fun query(url: String): GeoPoint? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("User-Agent", "RasaNet")
        }
        try {
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return parse(body)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Reads either host's shape: ipwho.is uses `country_code`/`city`/`latitude`/
     * `longitude`, geojs uses `country_code`/`city`/`latitude`/`longitude` too but
     * as strings. Accepting both here keeps the two templates interchangeable.
     */
    private fun parse(body: String): GeoPoint? {
        val json = try {
            JSONObject(body)
        } catch (_: Throwable) {
            return null
        }
        if (!json.optBoolean("success", true)) return null
        val lat = json.optDouble("latitude", Double.NaN)
        val lon = json.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN() || lat < -90 || lat > 90 || lon < -180 || lon > 180) return null
        val country = json.optString("country_code").trim()
        val city = json.optString("city").trim()
        return GeoPoint(lat, lon, country.uppercase(), city)
    }
}
