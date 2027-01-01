package com.rasanet.vpn.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import com.rasanet.vpn.AppAppearance

/**
 * A live sparkline of tunnel throughput — the shape of the last minute.
 *
 * The numbers on the home screen say how fast *right now* is; this says whether
 * "right now" is normal. A single instantaneous figure cannot distinguish a
 * steady 4 MB/s line from one that keeps collapsing to zero, and that difference
 * is most of what a user actually wants to know about a proxy.
 *
 * Only real samples are plotted: [push] is called from the same receiver that
 * fills the traffic tiles, so an idle tunnel draws a flat line along the floor
 * rather than a decorative waveform.
 */
class SpeedSparkView @JvmOverloads constructor(
    context: Context,
    palette: AppAppearance.Palette,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var palette = palette
    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Float = value * density

    /** Number of samples kept — one per traffic broadcast, roughly 1/s. */
    private val capacity = 64
    private val down = FloatArray(capacity)
    private val up = FloatArray(capacity)
    private var filled = 0
    private var head = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.7f)
    }
    private val path = Path()
    private val area = Path()

    fun setPalette(value: AppAppearance.Palette) {
        palette = value
        invalidate()
    }

    /** Record one real sample. Values are bytes per second. */
    fun push(downBps: Long, upBps: Long) {
        down[head] = downBps.coerceAtLeast(0L).toFloat()
        up[head] = upBps.coerceAtLeast(0L).toFloat()
        head = (head + 1) % capacity
        if (filled < capacity) filled++
        invalidate()
    }

    fun clear() {
        filled = 0
        head = 0
        down.fill(0f)
        up.fill(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        base.color = withAlpha(palette.ink, 20)
        canvas.drawLine(0f, h - dp(0.5f), w, h - dp(0.5f), base)

        if (filled < 2) {
            // Nothing measured yet: a hairline mid-baseline reads as "flat", which
            // is the truth, and avoids an empty rectangle that looks broken.
            base.color = withAlpha(palette.muted, 60)
            canvas.drawLine(0f, h / 2f, w, h / 2f, base)
            return
        }

        // Scale to the peak of the window with a floor of 1 KB/s so an idle
        // tunnel does not amplify rounding noise into a mountain range.
        var peak = dp(1f)
        for (index in 0 until filled) {
            if (down[index] > peak) peak = down[index]
            if (up[index] > peak) peak = up[index]
        }
        peak = maxOf(peak, 1024f)

        val step = w / (capacity - 1).toFloat()
        drawSeries(canvas, down, step, h, peak, palette.mint, withFill = true)
        drawSeries(canvas, up, step, h, peak, palette.violet, withFill = false)
    }

    private fun drawSeries(
        canvas: Canvas,
        values: FloatArray,
        step: Float,
        h: Float,
        peak: Float,
        color: Int,
        // NOT `filled`: that name belongs to the sample counter above, and letting
        // this parameter reuse it turned the count into a Boolean (the compile
        // errors were nine lines of "none of the following candidates").
        withFill: Boolean,
    ) {
        path.reset()
        area.reset()
        // Oldest sample sits at x=0; with a partly-filled buffer the line starts at
        // the right edge and grows leftwards is wrong, so shift by the gap.
        val offset = (capacity - filled) * step
        var first = true
        for (index in 0 until filled) {
            val real = (head - filled + index + capacity) % capacity
            val x = offset + index * step
            val y = h - dp(1.5f) - (values[real] / peak) * (h - dp(4f))
            if (first) {
                path.moveTo(x, y)
                area.moveTo(x, h)
                area.lineTo(x, y)
                first = false
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(offset + (filled - 1) * step, h)
        area.close()

        if (withFill) {
            fill.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(withAlpha(color, 60), withAlpha(color, 0)),
                null,
                Shader.TileMode.CLAMP,
            )
            fill.style = Paint.Style.FILL
            canvas.drawPath(area, fill)
            fill.shader = null
        }
        stroke.color = withAlpha(color, 220)
        canvas.drawPath(path, stroke)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
