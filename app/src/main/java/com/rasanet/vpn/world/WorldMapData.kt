package com.rasanet.vpn.world

import android.content.Context
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The world coastlines the map draws, decoded once from `assets/world_map.bin`.
 *
 * ## Why an asset and not a drawable
 *
 * A VectorDrawable of the whole planet is a single path with ~5,000 points, and
 * Android re-tessellates it on every draw at every scale — that is a stutter
 * per frame on a mid-range phone, during an animation that repaints the map
 * continuously (the travelling dot). Here the points are plain floats, [build]
 * turns them into ONE [android.graphics.Path] per view size, and the animation
 * only redraws markers on top of a cached path.
 *
 * ## Format (`tools/build-world-map.py` writes it)
 *
 * ```
 * "RNMAP1"                    6 bytes
 * uint16 polylineCount        2
 * uint16 unitsPerDegree       2   (100 -> coordinates are degrees * 100)
 * polylineCount x { uint16 pointCount, pointCount x int16 lon, int16 lat }
 * ```
 *
 * Little-endian, pen-up polylines: each entry is one stroke, never closed. A
 * ring that crosses the antimeridian is already split in two by the generator,
 * so nothing here has to reason about ±180° again.
 */
object WorldMapData {

    private const val TAG = "WorldMapData"
    private const val ASSET = "world_map.bin"
    private const val CENTERS = "country_centers.tsv"

    /** Latitude window worth drawing: Antarctica's seam bands add nothing. */
    const val MIN_LAT = -58.0
    const val MAX_LAT = 78.0

    class World(
        /** Each entry is `lon0, lat0, lon1, lat1, ...` in degrees. */
        val polylines: List<FloatArray>,
        /** ISO-3166 alpha-2 -> centre of the country's largest polygon. */
        val centers: Map<String, GeoPoint>,
    )

    @Volatile
    private var cached: World? = null

    fun get(context: Context): World = cached ?: synchronized(this) {
        cached ?: load(context.applicationContext).also { cached = it }
    }

    private fun load(context: Context): World {
        val polylines = ArrayList<FloatArray>(160)
        var centers = emptyMap<String, GeoPoint>()
        try {
            context.assets.open(ASSET).use { stream ->
                val bytes = stream.readBytes()
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val magic = ByteArray(6).also { buffer.get(it) }
                require(String(magic, Charsets.US_ASCII) == "RNMAP1") { "bad map asset header" }
                val count = buffer.short.toInt() and 0xFFFF
                val units = buffer.short.toInt() and 0xFFFF
                val scale = if (units == 0) 100f else units.toFloat()
                for (index in 0 until count) {
                    val points = buffer.short.toInt() and 0xFFFF
                    val line = FloatArray(points * 2)
                    for (point in 0 until points) {
                        line[point * 2] = buffer.short / scale
                        line[point * 2 + 1] = buffer.short / scale
                    }
                    polylines.add(line)
                }
            }
        } catch (error: Throwable) {
            // A missing asset must degrade to "map without coastlines", never to a
            // crash on the home screen — the routes and markers still tell the story.
            Log.w(TAG, "world map asset unavailable: ${error.message}")
        }
        centers = try {
            context.assets.open(CENTERS).bufferedReader().useLines { lines ->
                lines.mapNotNull { line ->
                    if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
                    val parts = line.split('\t')
                    if (parts.size < 3) return@mapNotNull null
                    val code = parts[0].trim().uppercase()
                    val lat = parts[1].trim().toDoubleOrNull() ?: return@mapNotNull null
                    val lon = parts[2].trim().toDoubleOrNull() ?: return@mapNotNull null
                    code to GeoPoint(lat, lon, code, "")
                }.toMap()
            }
        } catch (error: Throwable) {
            Log.w(TAG, "country centres unavailable: ${error.message}")
            emptyMap()
        }
        return World(polylines, centers)
    }
}
