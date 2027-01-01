package com.rasanet.vpn

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Reusable Prism surfaces. Everything here is deliberately view-based and hand
 * built: the app ships no Compose runtime and no Material components, and a 49MB
 * APK is already mostly native libraries.
 */

private fun Context.px(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

private fun Context.orbitLabel(
    text: String,
    size: Float,
    color: Int,
    medium: Boolean = false,
    mono: Boolean = false,
    spacing: Float = 0f,
): TextView = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
    letterSpacing = if (AppLanguage.current() != "en") 0f else spacing
    typeface = when {
        mono -> Typefaces.mono(context)
        medium -> Typefaces.medium(context)
        else -> Typefaces.regular(context)
    }
    if (AppLanguage.current() != "en") {
        setLineSpacing(0f, Typefaces.lineHeightMult())
    }
}

/**
 * One at-a-glance counter with a sparkline floor.
 *
 * Each tile owns its own accent — mint for DOWN, violet for UP, amber for SPEED,
 * exactly as the approved mock. All three used to share `palette.primary`, which
 * is why every bar row looked identical and flat. The caption takes the accent
 * too, and the bars fade from the accent to a neighbouring hue across the row.
 */
class MetricTile(
    context: Context,
    private val palette: AppAppearance.Palette,
    keyText: String,
    private val accent: Int,
    private val accentSecondary: Int = accent,
    /**
     * The readable sibling of [accent], used for the key label only.
     *
     * Defaults to [accent] so the dark palette and any existing call site are
     * unchanged; the light palette passes a darkened value.
     */
    private val accentText: Int = accent,
    onClick: () -> Unit,
) : LinearLayout(context) {

    private val row: LinearLayout
    private val valueView: TextView
    private val unitView: TextView
    private val bars: MicroBarsView

    init {
        orientation = VERTICAL
        val fill = Sculpt.blend(palette.surface, palette.ink, 0.03f)
        background = Sculpt.sculptedRipple(
            resources.displayMetrics.density, fill, 20, accent,
            accent = Sculpt.withAlpha(accent, 0.18f),
        )
        setPadding(context.px(13), context.px(11), context.px(13), 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }

        // Caption in the tile's own accent: the mock coloured .k per tile.
        // accentText, not accent: this is 8.5sp bold lettering, the strictest
        // contrast case in the app. On the light palette the vivid accent sits at
        // 3.4:1 (fine for the bars below, not for letters); accentText is 6:1.
        // The sparkline keeps `accent`, which is where the colour identity lives.
        addView(context.orbitLabel(keyText, 8.5f, Sculpt.withAlpha(accentText, 0.92f), medium = true, spacing = 0.13f))

        row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        valueView = context.orbitLabel("0", 21f, palette.ink, medium = true, mono = true)
        unitView = context.orbitLabel("B", 9f, Sculpt.withAlpha(palette.faint, 0.95f), medium = true, spacing = 0.08f)
        row.addView(valueView)
        row.addView(unitView, LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = context.px(3); bottomMargin = context.px(3) })
        addView(row, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = context.px(1) })

        bars = MicroBarsView(context, accent, accentSecondary).apply { seed() }
        addView(bars, LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.px(16),
        ).apply { topMargin = context.px(5); bottomMargin = context.px(9) })
    }

    private companion object {
        /** Number size as designed; anything that already fits stays exactly here. */
        const val VALUE_MAX_SP = 21f

        /** Floor for the shrink in [fitValueView] — still readable in motion. */
        const val VALUE_MIN_SP = 11f
        const val VALUE_STEP_SP = 1f
    }

    /** [value] is pre-scaled for display; [unit] is its suffix, e.g. "GB". */
    fun setValue(value: String, unit: String) {
        valueView.text = value
        unitView.text = unit
        fitValueView()
    }

    /**
     * Shrinks the number until it and its unit share the row.
     *
     * The number is 21sp inside a tile one third of the screen wide. Past four
     * digits — any session past ~12 MB reads `12288`-style values — or on a
     * narrow screen with a raised system font scale (sp grows with it), the
     * digits fill the row, push the unit off the tile and the overflow gets
     * clipped by the tile background. Values that already fit keep the exact
     * 21sp they had; longer ones step down 1sp at a time to the smallest size
     * that fits both texts, never below 11sp. Measured with Paint.measureText
     * of the real mono typeface against the real row width, so density, font
     * scale and the localized letter spacing all resolve themselves.
     */
    private fun fitValueView() {
        row.post {
            val rowWidth = row.width
            if (rowWidth <= 0) return@post
            val gap = (unitView.layoutParams as? LinearLayout.LayoutParams)?.leftMargin ?: 0
            val unitWidth = if (unitView.width > 0) unitView.width
                else unitView.paint.measureText(unitView.text.toString()).toInt()
            val available = rowWidth - unitWidth - gap -
                valueView.paddingLeft - valueView.paddingRight
            var size = VALUE_MAX_SP
            while (size >= VALUE_MIN_SP) {
                valueView.textSize = size
                val needed = valueView.paint.measureText(valueView.text.toString()).toInt()
                if (needed <= available) break
                size -= VALUE_STEP_SP
            }
        }
    }

    fun push(sample: Float) = bars.push(sample)

    fun resetBars() = bars.reset()

    fun dim(active: Boolean) {
        alpha = if (active) 1f else 0.55f
    }
}

/**
 * Segmented transport picker with a lit thumb that slides between cells.
 *
 * The thumb is a sibling view positioned by translation rather than a background
 * on the selected cell, so the movement is animatable and the cells stay dumb
 * text views. Each cell also gets its own sculpted press state — tapping
 * WireGuard used to give no visual feedback at all because the cells were bare
 * TextViews with no background.
 *
 * ## Why it grids instead of staying one row
 *
 * At five transports the row was already tight; SHARD made six, and six cells of
 * 10.5sp across a phone's width truncates every label to about four characters
 * ("WIRE…", "PSIP…"). A picker whose labels cannot be read is not a picker.
 *
 * So the rail lays out as a grid of [perRow] columns and as many rows as that
 * needs, and the thumb moves in both axes. With six entries at the default of
 * three per row that is two rows of three — each cell twice as wide as before,
 * so nothing is ellipsised, and the control still reads as one object rather
 * than two separate pickers.
 *
 * The caller passes labels only; the grid shape is derived. [rowCount] is public
 * so the screen can size the view without duplicating the arithmetic.
 */
/**
 * The transport keys: one 3D key per connection method, [perRow] to a row.
 *
 * ## Why keys and not a segmented control
 *
 * This replaced a recessed rail with a sliding thumb, and the thumb was the
 * problem: it told the eye where the selection *was* without ever saying that a
 * cell is something you press. A key does both. It is a lit face floating 3dp
 * above its own slab when idle, and the face drops onto the slab when chosen, so
 * the selected method looks pressed down rather than underlined — which is the
 * one piece of state this control has to communicate, because what it changes is
 * which tunnel the next connect will raise.
 *
 * The drop is 3dp and never a size change, so pressing a key cannot reflow the
 * grid. Every cell is the same width by construction ([perRow] weighted weights),
 * including a short last row, whose missing cells are weighted spacers.
 */
class TransportRail(
    context: Context,
    private val palette: AppAppearance.Palette,
    private val labels: List<String>,
    private val perRow: Int = 3,
    private val onPick: (Int) -> Unit,
) : LinearLayout(context) {

    private val cells = mutableListOf<TextView>()
    private val density = context.resources.displayMetrics.density

    /** How many rows the labels need. At least one, so an empty rail still has height. */
    val rowCount: Int = if (labels.isEmpty()) 1 else (labels.size + perRow - 1) / perRow

    init {
        orientation = VERTICAL
        // Nothing is drawn by this view itself any more: every edge on screen
        // belongs to a key's own background.
        setWillNotDraw(true)
        val gap = (8 * density).roundToInt()
        labels.chunked(perRow).forEachIndexed { rowIndex, rowLabels ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL }
            rowLabels.forEachIndexed { columnIndex, label ->
                val index = rowIndex * perRow + columnIndex
                val cell = keyCell(index, label)
                cells.add(cell)
                row.addView(
                    cell,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (columnIndex > 0) marginStart = gap
                    },
                )
            }
            repeat(perRow - rowLabels.size) {
                row.addView(
                    View(context),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
                )
            }
            addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    if (rowIndex > 0) topMargin = gap
                },
            )
        }
    }

    private fun keyCell(index: Int, label: String): TextView = TextView(context).apply {
        text = label
        textSize = 12.5f
        gravity = Gravity.CENTER
        typeface = Typefaces.medium(context)
        // Same localisation behaviour the rail had: Latin labels are one line and
        // ellipsised, Persian/CJK wrap to two because their line boxes are taller.
        if (AppLanguage.current() == "en") {
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        } else {
            setLineSpacing(0f, Typefaces.lineHeightMult())
            maxLines = 2
            ellipsize = null
        }
        isClickable = true
        isFocusable = true
        background = keyBackground(selected = false)
        setTextColor(palette.faint)
        setOnClickListener {
            if (!isEnabled) return@setOnClickListener
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            select(index, animate = true)
            onPick(index)
        }
    }

    /**
     * One key: a lit face floating above its own slab.
     *
     * Which edge the face is inset from is the whole trick. Idle, the face stops
     * 3dp above the bottom and the slab shows through underneath as a lit edge —
     * raised. Selected, the same 3dp moves to the top, so the face sits down on
     * the slab and the shadow appears above it — exactly how a physical key looks
     * when it is held down.
     */
    private fun keyBackground(selected: Boolean): android.graphics.drawable.Drawable {
        val lip = (3 * density).roundToInt()
        val baseColor = if (selected) {
            Sculpt.darken(palette.primary, 0.45f)
        } else {
            Sculpt.darken(palette.surface, 0.42f)
        }
        val topColor = if (selected) {
            Sculpt.lighten(palette.primary, 0.20f)
        } else {
            Sculpt.lighten(palette.surface, 0.12f)
        }
        val bottomColor = if (selected) palette.primary else palette.surface
        val base = android.graphics.drawable.GradientDrawable().apply {
            setColor(baseColor)
            cornerRadius = 16 * density
        }
        val face = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(topColor, bottomColor),
        ).apply {
            cornerRadius = 13 * density
            setStroke(
                (1 * density).roundToInt(),
                if (selected) {
                    Sculpt.withAlpha(palette.primary, 0.90f)
                } else {
                    Sculpt.withAlpha(palette.faint, 0.55f)
                },
            )
        }
        val layers = android.graphics.drawable.LayerDrawable(arrayOf(base, face))
        if (selected) {
            layers.setLayerInset(1, 0, lip, 0, 0)
        } else {
            layers.setLayerInset(1, 0, 0, 0, lip)
        }
        return layers
    }

    fun select(index: Int, animate: Boolean) {
        if (index !in cells.indices) return
        cells.forEachIndexed { i, cell ->
            val selected = i == index
            cell.background = keyBackground(selected)
            cell.setTextColor(if (selected) palette.ink else palette.faint)
            cell.alpha = if (isEnabled) 1f else 0.45f
        }
        val picked = cells[index]
        picked.animate().cancel()
        if (animate) {
            // The key is already down by the time this runs, and a 3dp drop is
            // easy to miss under a thumb, so the pulse is what acknowledges the
            // press.
            picked.alpha = 0.6f
            picked.animate()
                .alpha(1f)
                .setDuration(190)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        } else {
            picked.alpha = if (isEnabled) 1f else 0.45f
        }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        cells.forEach {
            it.isEnabled = enabled
            it.alpha = if (enabled) 1f else 0.45f
        }
    }
}


/** Neon letter-spacing scatters Persian's joined letters — clamp for Persian. */
private fun spacing(v: Float): Float = if (AppLanguage.current() != "en") 0f else v
