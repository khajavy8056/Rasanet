package com.rasanet.vpn.world

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.rasanet.vpn.AppAppearance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * The world map, drawn by hand — the centrepiece of the new layout.
 *
 * Before the tunnel exists it shows one marker: the user's own address, as the
 * internet sees it. Once a session is up it shows two, joined by a great-circle
 * route with a small traveller running out to the exit and back, over and over,
 * so the screen says "your traffic is going *there*" without a single word.
 *
 * ## Why Canvas and not a drawable or a WebView
 *
 * A WebView would mean shipping a map library and its tile licence; a
 * VectorDrawable of the planet retessellates every frame at every scale. This
 * view decodes 5,000 coastline points once ([WorldMapData]), converts them into
 * a single [Path] **once per projection**, and then the animation only repaints
 * markers, the route and the traveller on top of that cached path. Steady state
 * is a handful of circles per frame.
 *
 * ## Projection
 *
 * Web-Mercator in y, linear in x — the shape everyone recognises as "the world
 * map", so a marker's position is believable at a glance. `MIN_LAT`/`MAX_LAT`
 * trim Antarctica's stretched band and the empty Arctic cap, which is where
 * Mercator wastes the most space.
 *
 * Two framings: [Mode.WORLD] fits the whole planet (the home-screen card), and
 * [Mode.ROUTE] zooms to the route's own bounding box with generous padding (the
 * map tab), which is the only way a Tehran→Frankfurt hop is readable at all.
 */
class WorldMapView @JvmOverloads constructor(
    context: Context,
    private var palette: AppAppearance.Palette,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    enum class Mode { WORLD, ROUTE }

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    private var origin: GeoPoint? = null
    private var exit: GeoPoint? = null
    private var live = false
    private var mode = Mode.WORLD

    private var world: WorldMapData.World? = null
    private var projection: Projection? = null
    private var coastPath: Path? = null
    private var gridPath: Path? = null
    private var routePath: Path? = null
    private var routeKey: String? = null

    private val coastPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.9f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.5f)
    }
    private val routeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(6f)
    }
    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(1.6f)
    }
    private val routeDonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(2.1f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }
    private val subLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
    }

    /** 0..2 ping-pong: 0 at the origin, 1 at the exit, back to 0. */
    private var clock = 0f
    private val traveller = ValueAnimator.ofFloat(0f, 2f).apply {
        duration = 6_200L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            clock = it.animatedValue as Float
            invalidate()
        }
    }

    private var reduceMotion = false

    init {
        reduceMotion = try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        } catch (_: Throwable) {
            false
        }
    }

    // ---------------------------------------------------------------- public API

    fun setPalette(value: AppAppearance.Palette) {
        palette = value
        coastPath = null
        gridPath = null
        routeKey = null
        invalidate()
    }

    fun setMode(value: Mode) {
        if (mode == value) return
        mode = value
        rebuildProjection()
        invalidate()
    }

    /**
     * [start] is the user's own location, [destination] the exit. Passing a null
     * [destination] tears the route down and leaves a single marker — the honest
     * picture while the tunnel is down.
     */
    fun setRoute(start: GeoPoint?, destination: GeoPoint?, isLive: Boolean) {
        // Called on every traffic broadcast, so an unchanged route must cost
        // nothing: a rebuild here would re-interpolate 96 great-circle points and
        // re-project the 5,000-point coastline path several times a second.
        if (origin == start && exit == destination && live == isLive) return
        origin = start
        exit = destination
        live = isLive
        routeKey = null
        routePath = null
        if (mode == Mode.ROUTE) rebuildProjection()
        syncAnimator()
        invalidate()
    }

    /** Redraw without touching state — used when traffic figures change. */
    fun refresh() = invalidate()

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        traveller.cancel()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimator()
    }

    private fun syncAnimator() {
        val wantsMotion = origin != null && exit != null && !reduceMotion
        if (wantsMotion && !traveller.isStarted) {
            traveller.start()
        } else if (!wantsMotion && traveller.isStarted) {
            traveller.cancel()
            clock = 0f
        }
    }

    // ------------------------------------------------------------------ geometry

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        coastPath = null
        gridPath = null
        routeKey = null
        projection = null
        if (w <= 0 || h <= 0) return
        rebuildProjection()
    }

    /** px per mercator radian plus the pixel of (0°, 0°). */
    private class Projection(val scale: Float, val cx: Float, val cy: Float) {
        fun x(lon: Double): Float = cx + Math.toRadians(lon).toFloat() * scale
        fun y(lat: Double): Float = cy - mercY(lat).toFloat() * scale
    }

    private fun rebuildProjection() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val mercTop = mercY(WorldMapData.MAX_LAT)
        val mercBottom = mercY(WorldMapData.MIN_LAT)
        val spanY = (mercTop - mercBottom).toFloat()
        val spanX = (2 * PI).toFloat()

        projection = when (mode) {
            Mode.WORLD -> {
                // Cover: fill the view, crop the excess vertically. A card is
                // wider than 360°:170° of Mercator, so this always crops the
                // poles rather than leaving bands of empty canvas.
                val scale = max(w / spanX, h / spanY)
                val midMerc = ((mercTop + mercBottom) / 2.0).toFloat()
                Projection(scale, w / 2f, h / 2f + midMerc * scale)
            }

            Mode.ROUTE -> {
                val a = origin
                val b = exit
                if (a == null || b == null) {
                    val scale = min(w / spanX, h / spanY)
                    val midMerc = ((mercTop + mercBottom) / 2.0).toFloat()
                    Projection(scale, w / 2f, h / 2f + midMerc * scale)
                } else {
                    val lonSpan = bboxLonSpan(a.lon, b.lon)
                    val topM = mercY(max(a.lat, b.lat))
                    val bottomM = mercY(min(a.lat, b.lat))
                    // A floor on the window keeps a 400 km hop from filling the
                    // screen with one coastline; a ceiling keeps two cities in the
                    // same country from looking like a planetary journey.
                    val windowLon = max(Math.toRadians(lonSpan), 0.55)
                    val windowLat = max(topM - bottomM, 0.42)
                    val padX = windowLon * 0.55
                    val padY = windowLat * 0.55
                    val needX = (windowLon + padX).toFloat()
                    val needY = (windowLat + padY).toFloat()
                    val scale = min(w / needX, h / needY)
                    val lonMid = Math.toRadians(midLon(a.lon, b.lon)).toFloat()
                    val mercMid = ((topM + bottomM) / 2).toFloat()
                    Projection(scale, w / 2f - lonMid * scale, h / 2f + mercMid * scale)
                }
            }
        }
        coastPath = null
        gridPath = null
        routeKey = null
    }

    /** Shortest longitude span between two points, i.e. across the seam if needed. */
    private fun bboxLonSpan(a: Double, b: Double): Double {
        val d = Math.abs(a - b)
        return min(d, 360.0 - d)
    }

    private fun midLon(a: Double, b: Double): Double {
        var d = b - a
        if (d > 180) d -= 360
        if (d < -180) d += 360
        var mid = a + d / 2
        if (mid > 180) mid -= 360
        if (mid < -180) mid += 360
        return mid
    }

    // -------------------------------------------------------------------- paths

    private fun ensureWorld(): WorldMapData.World = world ?: WorldMapData.get(context).also { world = it }

    private fun buildCoastPath(projection: Projection): Path {
        coastPath?.let { return it }
        val data = ensureWorld()
        val path = Path()
        for (line in data.polylines) {
            if (line.size < 4) continue
            path.moveTo(projection.x(line[0].toDouble()), projection.y(line[1].toDouble()))
            var index = 2
            while (index + 1 < line.size) {
                path.lineTo(projection.x(line[index].toDouble()), projection.y(line[index + 1].toDouble()))
                index += 2
            }
        }
        coastPath = path
        return path
    }

    private fun buildGridPath(projection: Projection): Path {
        gridPath?.let { return it }
        val path = Path()
        var lon = -180.0
        while (lon <= 180.0) {
            path.moveTo(projection.x(lon), projection.y(WorldMapData.MAX_LAT))
            path.lineTo(projection.x(lon), projection.y(WorldMapData.MIN_LAT))
            lon += 30.0
        }
        var lat = -60.0
        while (lat <= 80.0) {
            path.moveTo(projection.x(-180.0), projection.y(lat))
            path.lineTo(projection.x(180.0), projection.y(lat))
            lat += 30.0
        }
        gridPath = path
        return path
    }

    /** Sampled great circle from [from] to [to]; sampled, not a bezier, so it stays a real route. */
    private fun buildRoutePath(from: GeoPoint, to: GeoPoint, projection: Projection): Path {
        val key = "${from.lat},${from.lon},${to.lat},${to.lon},${projection.scale},${projection.cx},${projection.cy}"
        if (key == routeKey) routePath?.let { return it }
        val path = Path()
        val steps = 96
        for (index in 0..steps) {
            val point = GeoPoint.interpolate(from, to, index / steps.toFloat())
            val x = projection.x(point.lon)
            val y = projection.y(point.lat)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        routeKey = key
        routePath = path
        return path
    }

    // -------------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val proj = projection ?: return

        canvas.save()
        canvas.clipRect(0f, 0f, w, h)

        // 1. canvas wash — a violet bloom from the top-left, so the map sits in
        //    the page instead of being pasted onto it.
        fillPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(withAlpha(palette.primary, 26), withAlpha(palette.primary, 0), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        fillPaint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, w, h, fillPaint)
        fillPaint.shader = null

        // 2. graticule
        gridPaint.color = withAlpha(palette.ink, if (isLight) 22 else 16)
        canvas.drawPath(buildGridPath(proj), gridPaint)

        // 3. coastlines
        coastPaint.color = withAlpha(palette.ink, if (isLight) 96 else 84)
        canvas.drawPath(buildCoastPath(proj), coastPaint)

        // 4. the route
        val from = origin
        val to = exit
        if (from != null && to != null && (live || mode == Mode.ROUTE)) {
            val path = buildRoutePath(from, to, proj)
            val travel = travelProgress()
            routeGlowPaint.color = withAlpha(if (live) palette.connected else palette.primary, 40)
            canvas.drawPath(path, routeGlowPaint)
            routePaint.color = withAlpha(if (live) palette.connected else palette.muted, 120)
            canvas.drawPath(path, routePaint)
            // the part already covered by the traveller burns brighter, which is
            // what makes the direction of travel readable without an arrowhead
            drawTravelled(canvas, from, to, proj, travel)
            drawTrail(canvas, from, to, proj, travel)
            drawTraveller(canvas, from, to, proj, travel)
        }

        // 5. markers last, so a label is never buried under a coastline
        if (from != null) drawMarker(canvas, proj, from, pulsePhase = 0f, isExit = false)
        if (to != null) drawMarker(canvas, proj, to, pulsePhase = if (live) 0.5f else 0f, isExit = true)

        canvas.restore()
    }

    private val isLight: Boolean
        get() = luminance(palette.canvas) > 0.5

    private fun travelProgress(): Float {
        val phase = clock % 2f
        val raw = if (phase <= 1f) phase else 2f - phase
        // cosine ease: dwell at both cities, hurry through the ocean
        return (0.5f - 0.5f * cos(PI * raw)).toFloat()
    }

    private fun drawTravelled(
        canvas: Canvas,
        from: GeoPoint,
        to: GeoPoint,
        projection: Projection,
        travel: Float,
    ) {
        if (travel <= 0.001f) return
        val path = Path()
        val steps = max(6, (96 * travel).toInt())
        for (index in 0..steps) {
            val point = GeoPoint.interpolate(from, to, travel * index / steps)
            val x = projection.x(point.lon)
            val y = projection.y(point.lat)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        routeDonePaint.color = withAlpha(if (live) palette.connected else palette.primary, 235)
        canvas.drawPath(path, routeDonePaint)
    }

    private fun drawTrail(
        canvas: Canvas,
        from: GeoPoint,
        to: GeoPoint,
        projection: Projection,
        travel: Float,
    ) {
        if (travel <= 0.02f) return
        for (step in 1..7) {
            val behind = travel - step * 0.016f
            if (behind <= 0f) break
            val point = GeoPoint.interpolate(from, to, behind)
            fillPaint.shader = null
            fillPaint.style = Paint.Style.FILL
            fillPaint.color = withAlpha(if (live) palette.connected else palette.primary, 150 - step * 18)
            canvas.drawCircle(
                projection.x(point.lon),
                projection.y(point.lat),
                dp(2.6f) * (1f - step * 0.1f),
                fillPaint,
            )
        }
    }

    private fun drawTraveller(
        canvas: Canvas,
        from: GeoPoint,
        to: GeoPoint,
        projection: Projection,
        travel: Float,
    ) {
        val point = GeoPoint.interpolate(from, to, travel)
        val x = projection.x(point.lon)
        val y = projection.y(point.lat)
        val accent = if (live) palette.connected else palette.primary
        val pulse = (clock % 1f)
        haloPaint.shader = RadialGradient(
            x, y, dp(13f),
            intArrayOf(withAlpha(accent, 120), withAlpha(accent, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, dp(13f), haloPaint)
        haloPaint.shader = null
        fillPaint.shader = null
        fillPaint.color = Color.WHITE
        canvas.drawCircle(x, y, dp(2.4f), fillPaint)
        ringPaint.strokeWidth = dp(1.2f)
        ringPaint.color = withAlpha(accent, (200 * (1f - pulse)).toInt().coerceIn(0, 255))
        canvas.drawCircle(x, y, dp(3.4f) + dp(6f) * pulse, ringPaint)
    }

    private fun drawMarker(
        canvas: Canvas,
        projection: Projection,
        point: GeoPoint,
        pulsePhase: Float,
        isExit: Boolean,
    ) {
        val x = projection.x(point.lon)
        val y = projection.y(point.lat)
        val accent = if (isExit) (if (live) palette.connected else palette.primary) else palette.primary
        val pulse = ((clock % 2f) / 2f + pulsePhase) % 1f

        haloPaint.shader = RadialGradient(
            x, y, dp(18f),
            intArrayOf(withAlpha(accent, if (isExit) 105 else 70), withAlpha(accent, 0)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(x, y, dp(18f), haloPaint)
        haloPaint.shader = null

        if (isExit) {
            fillPaint.color = accent
            canvas.drawCircle(x, y, dp(4.6f), fillPaint)
            fillPaint.color = withAlpha(Color.WHITE, 235)
            canvas.drawCircle(x, y, dp(1.7f), fillPaint)
        } else {
            ringPaint.strokeWidth = dp(1.8f)
            ringPaint.color = accent
            canvas.drawCircle(x, y, dp(4.2f), ringPaint)
            fillPaint.color = withAlpha(accent, 200)
            canvas.drawCircle(x, y, dp(1.6f), fillPaint)
        }
        // expanding pulse ring, tied to the same clock so it never free-runs
        ringPaint.strokeWidth = dp(1f)
        ringPaint.color = withAlpha(accent, ((if (isExit) 150 else 90) * (1f - pulse)).toInt().coerceIn(0, 255))
        canvas.drawCircle(x, y, dp(5f) + dp(12f) * pulse, ringPaint)

        val code = point.country
        if (code.length == 2) {
            labelPaint.textSize = dp(8.5f)
            labelPaint.color = withAlpha(palette.ink, 235)
            val labelY = if (y > height * 0.72f) y - dp(13f) else y + dp(15f)
            canvas.drawText(code, x.coerceIn(dp(12f), width - dp(12f)), labelY, labelPaint)
            if (point.city.isNotEmpty()) {
                subLabelPaint.textSize = dp(7.5f)
                subLabelPaint.color = withAlpha(palette.muted, 220)
                val city = if (point.city.length > 14) point.city.take(13) + "…" else point.city
                canvas.drawText(
                    city,
                    x.coerceIn(dp(24f), width - dp(24f)),
                    labelY + dp(9f),
                    subLabelPaint,
                )
            }
        }
    }

    // -------------------------------------------------------------------- helpers

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun luminance(color: Int): Double {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private companion object {
        /** Mercator northing in radians; clamped so the poles cannot blow up. */
        fun mercY(lat: Double): Double {
            val clamped = lat.coerceIn(-85.0, 85.0)
            return ln(tan(PI / 4 + Math.toRadians(clamped) / 2))
        }
    }
}
