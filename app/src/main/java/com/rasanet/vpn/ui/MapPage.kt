package com.rasanet.vpn.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.rasanet.vpn.AppAppearance
import com.rasanet.vpn.R
import com.rasanet.vpn.Strings
import com.rasanet.vpn.world.GeoPoint
import com.rasanet.vpn.world.WorldMapView
import java.util.Locale

/**
 * نقشه — the whole-screen version of the home map, plus the facts behind it.
 *
 * The home card answers "where does my traffic come out?" in one glance; this page
 * is for the second question, "how far is that, and what is it doing right now".
 * So the map gets the top two thirds at [WorldMapView.Mode.ROUTE] (zoomed to the
 * actual corridor, which is the only way a two-city route is legible), and the
 * bottom third is the route written out: origin, exit, great-circle distance,
 * measured latency and the live rates, all from the same real sources as home.
 */
class MapPage(
    private val host: Activity,
    initialPalette: AppAppearance.Palette,
    private val onBack: () -> Unit,
) : FrameLayout(host) {

    private var palette = initialPalette
    private val density = host.resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).toInt()

    private val map = WorldMapView(host, palette).apply { setMode(WorldMapView.Mode.ROUTE) }
    private val statusPill = TextView(host)
    private val originChip = TextView(host)
    private val exitChip = TextView(host)
    private val originValue = TextView(host)
    private val exitValue = TextView(host)
    private val distanceValue = TextView(host)
    private val latencyValue = TextView(host)
    private val downValue = TextView(host)
    private val upValue = TextView(host)
    private val routeHint = TextView(host)

    private var origin: GeoPoint? = null
    private var exit: GeoPoint? = null
    private var live = false
    /**
     * The state [paintChrome] last drew for.
     *
     * update() is called on every traffic broadcast — once a second while a
     * tunnel is up — and paintChrome builds three GradientDrawables. Repainting
     * chrome that cannot have changed was a steady allocation every second on a
     * screen that also animates a map.
     */
    private var chromeLive: Boolean? = null

    init {
        setBackgroundColor(palette.canvas)
        build()
    }

    fun setBottomInset(px: Int) {
        val root = getChildAt(0) as? LinearLayout ?: return
        root.setPadding(0, 0, 0, px)
    }

    fun setPalette(value: AppAppearance.Palette) {
        palette = value
        setBackgroundColor(palette.canvas)
        map.setPalette(value)
        // A new palette repaints chrome even though the tunnel state did not
        // change, which is what the guard in paintChrome compares — so clear it.
        chromeLive = null
        paintChrome()
    }

    /** Same contract as the home card's map: everything here is a real measurement. */
    fun update(
        start: GeoPoint?,
        destination: GeoPoint?,
        isLive: Boolean,
        latencyMs: Int,
        downBps: Long,
        upBps: Long,
    ) {
        origin = start
        exit = destination
        live = isLive
        map.setRoute(start, destination, isLive)

        originChip.text = chipText(start, Strings.t("Your location"))
        exitChip.text = chipText(destination, Strings.t("Exit location"))
        originValue.text = placeText(start)
        exitValue.text = placeText(destination)
        if (start != null && destination != null) {
            val km = GeoPoint.distanceKm(start, destination)
            distanceValue.text = "${grouped(km)} km"
        } else {
            distanceValue.text = "—"
        }
        latencyValue.text = if (latencyMs > 0) "$latencyMs ms" else "—"
        downValue.text = rate(downBps)
        upValue.text = rate(upBps)
        routeHint.visibility = if (destination == null) View.VISIBLE else View.GONE
        paintChrome()
    }

    // -------------------------------------------------------------------- layout

    private fun build() {
        val column = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        column.addView(buildTopBar())
        column.addView(buildMapCard(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1.45f,
        ).apply { leftMargin = dp(16f); rightMargin = dp(16f) })
        column.addView(buildRouteCard(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT,
        ).apply {
            leftMargin = dp(16f)
            rightMargin = dp(16f)
            topMargin = dp(12f)
            bottomMargin = dp(14f)
        })
        paintChrome()
    }

    private fun buildTopBar(): View {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(6f))
        }
        val back = FrameLayout(host).apply {
            background = circle(withAlpha(palette.ink, if (isLight) 14 else 18), dp(19f))
            isClickable = true
            contentDescription = Strings.t("Back")
            setOnClickListener { onBack() }
            addView(
                ImageView(host).apply {
                    setImageResource(R.drawable.ic_back)
                    imageTintList = ColorStateList.valueOf(palette.ink)
                },
                FrameLayout.LayoutParams(dp(17f), dp(17f), Gravity.CENTER),
            )
        }
        row.addView(back, LinearLayout.LayoutParams(dp(38f), dp(38f)))
        row.addView(
            TextView(host).apply {
                text = Strings.t("Route")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTextColor(palette.ink)
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) },
        )
        statusPill.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
        }
        row.addView(statusPill, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        return row
    }

    private fun buildMapCard(): View {
        val card = FrameLayout(host).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(24f).toFloat()
                setColor(palette.surface)
                setStroke(dp(1f), withAlpha(palette.primary, if (isLight) 46 else 40))
            }
            clipToOutline = true
        }
        card.addView(map, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))

        styleChip(originChip)
        styleChip(exitChip)
        card.addView(originChip, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START,
        ).apply {
            leftMargin = dp(12f)
            topMargin = dp(12f)
        })
        card.addView(exitChip, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END,
        ).apply {
            rightMargin = dp(12f)
            topMargin = dp(12f)
        })

        routeHint.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(withAlpha(palette.ink, 220))
            text = Strings.t("Connect to trace the route")
            includeFontPadding = false
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dp(10f).toFloat()
                setColor(withAlpha(palette.canvas, if (isLight) 210 else 180))
            }
        }
        card.addView(routeHint, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply { bottomMargin = dp(12f) })
        return card
    }

    private fun buildRouteCard(): View {
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(22f).toFloat()
                setColor(palette.surface)
                setStroke(dp(1f), withAlpha(palette.ink, if (isLight) 24 else 20))
            }
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }

        val originRow = endpointRow(originValue, palette.primary, filled = false)
        val exitRow = endpointRow(exitValue, palette.connected, filled = true)
        card.addView(originRow)
        card.addView(spine())
        card.addView(exitRow)

        val metrics = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14f), 0, 0)
        }
        metrics.addView(metric(Strings.t("Distance"), distanceValue, palette.ink))
        metrics.addView(metric(Strings.t("Ping"), latencyValue, palette.amberText))
        metrics.addView(metric(Strings.t("Live speed"), downValue, palette.mintText).apply {
            // the down rate carries the arrow; the up rate is a quiet suffix
            downValue.text = "—"
        })
        card.addView(metrics)

        val upRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10f), 0, 0)
        }
        upRow.addView(
            TextView(host).apply {
                text = "↑"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(palette.violetText)
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6f) },
        )
        upRow.addView(upValue.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(withAlpha(palette.ink, 220))
            includeFontPadding = false
        })
        card.addView(upRow)
        return card
    }

    private fun endpointRow(value: TextView, accent: Int, filled: Boolean): View {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
        }
        val dot = View(host).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                if (filled) {
                    setColor(accent)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1.8f), accent)
                }
            }
        }
        row.addView(dot, LinearLayout.LayoutParams(dp(11f), dp(11f)))
        row.addView(value.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(palette.ink)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) })
        return row
    }

    /** The dashed line between the two endpoint dots. */
    private fun spine(): View = View(host).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(1f).toFloat()
            setColor(withAlpha(palette.ink, if (isLight) 40 else 34))
        }
        layoutParams = LinearLayout.LayoutParams(dp(1f), dp(18f)).apply { leftMargin = dp(5f) }
    }

    private fun metric(title: String, value: TextView, accent: Int): View {
        val cell = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }
        cell.addView(TextView(host).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTextColor(withAlpha(palette.muted, 220))
            includeFontPadding = false
            letterSpacing = 0.06f
        })
        cell.addView(value.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(5f) })
        return cell.also {
            cell.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
    }

    // ------------------------------------------------------------------- chrome

    private fun paintChrome() {
        if (chromeLive == live) return
        chromeLive = live
        statusPill.text = Strings.t(if (live) "Live" else "Disconnected")
        statusPill.setTextColor(if (live) palette.connectedText else palette.muted)
        statusPill.background = GradientDrawable().apply {
            cornerRadius = dp(20f).toFloat()
            setColor(withAlpha(if (live) palette.connected else palette.muted, if (live) 40 else 26))
            setStroke(dp(1f), withAlpha(if (live) palette.connected else palette.muted, 80))
        }
        originChip.setTextColor(withAlpha(palette.ink, 230))
        exitChip.setTextColor(withAlpha(palette.ink, 230))
    }

    private fun styleChip(chip: TextView) {
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        chip.typeface = Typeface.DEFAULT_BOLD
        chip.includeFontPadding = false
        chip.setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
        chip.letterSpacing = 0.04f
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(9f).toFloat()
            setColor(withAlpha(palette.canvas, if (isLight) 200 else 175))
            setStroke(dp(1f), withAlpha(palette.ink, 24))
        }
    }

    private fun chipText(point: GeoPoint?, fallback: String): String =
        if (point == null || !point.hasCountry) fallback else point.country

    private fun placeText(point: GeoPoint?): String {
        if (point == null) return Strings.t("No route yet")
        val country = if (point.hasCountry) point.country else Strings.t("Location unknown")
        return if (point.city.isNotEmpty()) "$country · ${point.city}" else country
    }

    private fun rate(bytesPerSecond: Long): String = when {
        bytesPerSecond <= 0L -> "0 KB/s"
        bytesPerSecond < 1_024L -> "$bytesPerSecond B/s"
        bytesPerSecond < 1_048_576L -> "${bytesPerSecond / 1_024} KB/s"
        else -> String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1_048_576.0)
    }

    private fun grouped(value: Int): String = String.format(Locale.US, "%,d", value)

    private fun circle(color: Int, size: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setSize(size, size)
    }

    private val isLight: Boolean get() = luminance(palette.canvas) > 0.5

    private fun luminance(color: Int): Double {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
