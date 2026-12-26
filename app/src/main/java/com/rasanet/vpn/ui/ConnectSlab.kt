package com.rasanet.vpn.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import com.rasanet.vpn.AppAppearance
import com.rasanet.vpn.Sculpt
import kotlin.math.sin

/**
 * The connect control of the third design.
 *
 * The two previous versions both put a circle in the middle of this screen: a
 * prism dial with a halo, pulse rings and a rotating arc. This replaces it with
 * a wide slab — the shape of a physical switch, not a gauge — because the
 * question the screen answers is binary and the control should look binary.
 *
 * What it draws, and why each part exists:
 *
 *  - **The frame.** A 22dp rounded rectangle in the palette's surface colour,
 *    with a 1.5dp border that carries the state: hairline grey when idle, the
 *    brand accent while connecting, mint once connected, amber when degraded,
 *    red on failure. The border is the only thing that changes colour, so the
 *    state is readable at a glance without a legend.
 *  - **The rail.** A 3dp vertical bar inside the start edge, in the state
 *    colour. It is the visual anchor that stops the slab reading as a plain
 *    button, and it costs nothing.
 *  - **The headline and its line.** The state word at 19sp and, under it, one
 *    muted line of detail — protocol, timer, or the reason for a failure. Both
 *    come from providers, so the slab never owns state that the activity also
 *    owns; there is exactly one source of truth and it is [MainActivity].
 *  - **The glyph.** A 44dp rounded square at the end edge holding a power
 *    symbol (arc plus stem) while not connected, and a filled stop square once
 *    connected — the action the tap will perform, drawn as the icon.
 *  - **The sweep.** While connecting, a short bar travels along the bottom edge
 *    on a 1.6s loop. It is the only motion in the idle-to-connected transition
 *    besides the border, which is the point: a moving bar says "working" without
 *    a spinner's ambiguity, and it cannot be mistaken for progress that will
 *    finish.
 *
 * Nothing here animates while the tunnel is simply connected except a very slow
 * border breathe, and nothing animates at all when the view is off screen.
 */
class ConnectSlab(
    context: Context,
    private val palette: AppAppearance.Palette,
) : View(context) {

    enum class State { IDLE, CONNECTING, CONNECTED, DEGRADED, FAILED }

    /** Where the state is read from — the activity's own `visualState`. */
    var stateProvider: (() -> State)? = null

    /** The headline. Localised in the activity, never here. */
    var titleProvider: (() -> String)? = null

    /** The muted line under the headline. */
    var detailProvider: (() -> String)? = null

    private val density = resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val rail = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphBox = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)

    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = sp(19f)
        isAntiAlias = true
    }
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11.5f)
        isAntiAlias = true
    }

    private val box = RectF()
    private val inner = RectF()
    private val power = Path()

    private var state = State.IDLE
    /** Marks when the current state began, for the breathing and sweep phases. */
    private var stateSince = SystemClock.elapsedRealtime()

    private val ticker = object : Runnable {
        override fun run() {
            val next = stateProvider?.invoke() ?: State.IDLE
            if (next != state) {
                state = next
                stateSince = SystemClock.elapsedRealtime()
            }
            if (isShown) invalidate()
            val delay = when (state) {
                State.CONNECTING -> TICK_ANIMATED_MS
                State.CONNECTED, State.DEGRADED -> TICK_BREATHE_MS
                else -> TICK_IDLE_MS
            }
            postDelayed(this, delay)
        }
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = null
    }

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private fun dp(value: Float): Float = value * density

    private val isRtl: Boolean
        get() = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    /** The colour the state paints with. */
    private val stateColor: Int
        get() = when (state) {
            State.IDLE -> palette.muted
            State.CONNECTING -> palette.primary
            State.CONNECTED -> palette.connected
            State.DEGRADED -> palette.amber
            State.FAILED -> palette.danger
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun setPressed(pressed: Boolean) {
        if (pressed != isPressed) invalidate()
        super.setPressed(pressed)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val accent = stateColor
        val inset = border.strokeWidth / 2f
        box.set(inset, inset, w - inset, h - inset)

        // Frame.
        fill.style = Paint.Style.FILL
        fill.color = if (isPressed) palette.surfaceVariant else palette.surface
        canvas.drawRoundRect(box, dp(22f), dp(22f), fill)

        val breathe = when (state) {
            State.CONNECTED -> 0.55f + 0.12f * sin(phase(2600L).toFloat() * (2f * Math.PI.toFloat()))
            State.CONNECTING -> 0.5f + 0.25f * sin(phase(900L).toFloat() * (2f * Math.PI.toFloat()))
            State.IDLE -> 0.26f
            else -> 0.6f
        }
        border.color = Sculpt.withAlpha(accent, breathe.coerceIn(0.18f, 0.95f))
        canvas.drawRoundRect(box, dp(22f), dp(22f), border)

        // The rail inside the start edge.
        val railW = dp(3f)
        val railH = h * 0.42f
        val railX = if (isRtl) w - dp(14f) - railW else dp(14f)
        rail.color = accent
        canvas.drawRoundRect(
            railX, (h - railH) / 2f, railX + railW, (h + railH) / 2f, railW / 2f, railW / 2f, rail,
        )

        // The glyph, at the end edge.
        val boxSide = dp(44f)
        val boxTop = (h - boxSide) / 2f
        val boxLeft = if (isRtl) dp(16f) else w - dp(16f) - boxSide
        inner.set(boxLeft, boxTop, boxLeft + boxSide, boxTop + boxSide)
        fill.color = Sculpt.withAlpha(accent, if (state == State.IDLE) 0.10f else 0.16f)
        canvas.drawRoundRect(inner, dp(14f), dp(14f), fill)
        glyphBox.color = Sculpt.withAlpha(accent, if (state == State.IDLE) 0.20f else 0.45f)
        canvas.drawRoundRect(inner, dp(14f), dp(14f), glyphBox)
        drawGlyph(canvas, inner, accent)

        // Text block between the rail and the glyph. In RTL the rail is on the
        // right and the glyph on the left, so the region is the same rectangle
        // mirrored — the draw helper right-aligns in that case.
        val railInner = if (isRtl) railX else railX + railW
        val glyphInner = if (isRtl) boxLeft + boxSide else boxLeft
        val textLeft = if (isRtl) glyphInner + dp(14f) else railInner + dp(14f)
        val textRight = if (isRtl) railInner - dp(10f) else glyphInner - dp(12f)
        val titleBaseline = h / 2f - dp(3f)
        drawLine(
            canvas, titleProvider?.invoke() ?: "", title, accent, titleBaseline,
            textLeft, textRight,
        )
        drawLine(
            canvas, detailProvider?.invoke() ?: "", detail, Sculpt.withAlpha(palette.muted, 0.95f),
            titleBaseline + dp(17f), textLeft, textRight,
        )

        // The sweep, while connecting only.
        if (state == State.CONNECTING) {
            val travel = w - dp(24f)
            val barW = dp(64f)
            val p = phase(1600L).toFloat()
            val x = if (isRtl) w - dp(12f) - barW - p * (travel - barW) else dp(12f) + p * (travel - barW)
            sweep.color = Sculpt.withAlpha(accent, 0.85f)
            canvas.drawRoundRect(
                x, h - dp(6f), x + barW, h - dp(4f), dp(1f), dp(1f), sweep,
            )
        }
    }

    private fun drawGlyph(canvas: Canvas, area: RectF, accent: Int) {
        val cx = area.centerX()
        val cy = area.centerY()
        if (state == State.CONNECTED) {
            // A stop square: the action a tap performs.
            val side = dp(11f)
            glyph.color = accent
            glyph.style = Paint.Style.FILL
            canvas.drawRoundRect(
                cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f, dp(2.5f), dp(2.5f), glyph,
            )
            return
        }
        // A power symbol: a broken ring with a stem through the gap.
        val radius = dp(7.5f)
        glyph.style = Paint.Style.STROKE
        glyph.strokeWidth = dp(2f)
        glyph.strokeCap = Paint.Cap.ROUND
        glyph.color = accent
        val gap = 62f
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, 90f + gap / 2f, 360f - gap, false, glyph)
        power.reset()
        power.moveTo(cx, cy - dp(9f))
        power.lineTo(cx, cy + dp(1f))
        canvas.drawPath(power, glyph)
        glyph.strokeCap = Paint.Cap.BUTT
    }

    private fun drawLine(
        canvas: Canvas,
        text: String,
        paint: Paint,
        color: Int,
        baseline: Float,
        start: Float,
        end: Float,
    ) {
        if (text.isEmpty()) return
        paint.color = color
        paint.textAlign = Paint.Align.LEFT
        val available = (end - start).coerceAtLeast(1f)
        // Ellipsise rather than bleed into the glyph box; the caller's strings are
        // short, but a long failure reason is not something this control can wrap.
        val shown = if (paint.measureText(text) <= available) {
            text
        } else {
            val ellipsis = "…"
            var cut = text.length
            while (cut > 0 && paint.measureText(text.substring(0, cut) + ellipsis) > available) cut--
            text.substring(0, cut) + ellipsis
        }
        val x = if (isRtl) end - paint.measureText(shown) else start
        canvas.drawText(shown, x, baseline, paint)
    }

    /** 0..1 progress through a loop of [periodMs], from the start of this state. */
    private fun phase(periodMs: Long): Float {
        val elapsed = SystemClock.elapsedRealtime() - stateSince
        return ((elapsed % periodMs).toFloat() / periodMs.toFloat())
    }

    private companion object {
        const val TICK_ANIMATED_MS = 48L
        const val TICK_BREATHE_MS = 260L
        const val TICK_IDLE_MS = 500L
    }
}
