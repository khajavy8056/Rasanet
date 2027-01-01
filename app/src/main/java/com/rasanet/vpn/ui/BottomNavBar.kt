package com.rasanet.vpn.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.rasanet.vpn.AppAppearance

/**
 * The four-tab bar at the bottom of the app: خانه · نقشه · تنظیمات · درباره.
 *
 * This is the structural spine of the new layout. The old screen was one endless
 * console with a dial at the top and a stack of cards below it, and every
 * secondary page was a sheet that slid over it; here the app is four places you
 * move between, and the bar is the thing that makes that true rather than
 * decorative — it stays put, it remembers, and it is always one tap from
 * anywhere.
 *
 * Kept deliberately dumb: it knows nothing about which page is open, it just
 * reports taps. [select] repaints the highlight without firing the callback, so
 * the owner can drive it from whatever the user actually did (a back press, a
 * deep link) instead of only from taps on the bar.
 */
class BottomNavBar(
    context: Context,
    initialPalette: AppAppearance.Palette,
    private val items: List<Item>,
    private val onSelect: (Int) -> Unit,
) : LinearLayout(context) {

    data class Item(val label: String, val iconRes: Int)

    private class Cell(
        val root: LinearLayout,
        val frame: FrameLayout,
        val icon: ImageView,
        val label: TextView,
    )

    private var palette = initialPalette
    private val cells = ArrayList<Cell>(items.size)
    private val hairline = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private var selectedIndex = 0

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).toInt()

    /** Space the system navigation bar needs; the owner passes it in. */
    var bottomInset: Int = 0
        set(value) {
            if (field == value) return
            field = value
            // A floating island sits above the navigation bar, it does not
            // contain it: the inset is the gap under the island, so it becomes a
            // bottom margin instead of padding. Padding would have stretched the
            // rounded background down behind the system bar.
            (layoutParams as? FrameLayout.LayoutParams)?.let { params ->
                params.bottomMargin = value + dp(10f)
                layoutParams = params
            }
            requestLayout()
        }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setWillNotDraw(false)
        minimumHeight = dp(58f)
        hairline.style = Paint.Style.STROKE
        hairline.strokeWidth = dp(1f).toFloat().coerceAtLeast(1f)

        items.forEachIndexed { index, item ->
            val label = TextView(context).apply {
                text = item.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, dp(3f), 0, 0)
                maxLines = 1
            }
            val icon = ImageView(context).apply {
                setImageResource(item.iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val frame = FrameLayout(context).apply {
                addView(
                    icon,
                    FrameLayout.LayoutParams(dp(20f), dp(20f), Gravity.CENTER),
                )
            }
            val stack = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                addView(frame, LinearLayout.LayoutParams(dp(46f), dp(26f)))
                addView(label, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                isClickable = true
                isFocusable = true
                contentDescription = item.label
                setOnClickListener {
                    performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    select(index)
                    onSelect(index)
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(withAlpha(palette.primary, 46)),
                    null,
                    null,
                )
            }
            addView(
                stack,
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    topMargin = dp(9f)
                    bottomMargin = dp(8f)
                },
            )
            cells.add(Cell(stack, frame, icon, label))
        }
        paintSelection()
    }

    fun setPalette(value: AppAppearance.Palette) {
        palette = value
        cells.forEach { cell ->
            cell.root.background = RippleDrawable(
                ColorStateList.valueOf(withAlpha(palette.primary, 46)),
                null,
                null,
            )
        }
        paintSelection()
        invalidate()
    }

    /** Highlight [index] without notifying the owner. */
    fun select(index: Int) {
        val safe = index.coerceIn(0, items.lastIndex)
        if (safe == selectedIndex) {
            paintSelection()
            return
        }
        selectedIndex = safe
        paintSelection()
    }

    fun selected(): Int = selectedIndex

    private fun paintSelection() {
        cells.forEachIndexed { index, cell ->
            val active = index == selectedIndex
            val tint = if (active) palette.primaryText else palette.muted
            cell.icon.imageTintList = ColorStateList.valueOf(if (active) palette.primary else palette.muted)
            cell.label.setTextColor(tint)
            cell.label.typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            cell.root.isSelected = active
            cell.frame.background = if (active) {
                GradientDrawable().apply {
                    cornerRadius = dp(11f).toFloat()
                    setColor(withAlpha(palette.primary, if (isLight) 28 else 44))
                }
            } else {
                null
            }
        }
    }

    /**
     * A floating island, not a full-width strip.
     *
     * The bar used to be a slab welded to the bottom edge with a hairline across
     * its top. That is the single most conventional piece of Android furniture
     * there is, and it was the first thing that made a redesigned screen still
     * look like the old one. It is now an island with 20dp corners that the page
     * scrolls underneath — the owner passes the side and bottom margins.
     */
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = dp(20f).toFloat()
        body.color = withAlpha(palette.surface, if (isLight) 252 else 250)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, body)
        val inset = dp(1f).toFloat().coerceAtLeast(1f) / 2f
        hairline.color = withAlpha(palette.ink, if (isLight) 30 else 24)
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, hairline)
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

    /** Convenience for the owner: a bar sized for its content plus the inset. */
    fun desiredHeight(): Int = dp(58f) + bottomInset

    companion object {
        fun height(context: Context): Int =
            (58 * context.resources.displayMetrics.density).toInt()
    }
}

/**
 * A [FrameLayout] that reports child changes.
 *
 * The bottom bar has to know whether a full-screen page is currently covering
 * the home screen (in which case the bar steps aside) and it must not be buried
 * under a page that was added after it. Both facts are "what is inside this
 * container", so the container is the honest place to ask. Hooking every call
 * site that adds or removes a page would have been twenty edits and one
 * guaranteed miss.
 */
class PageHost(context: Context) : FrameLayout(context) {
    /** Called with the child that was added or removed. */
    var onChildrenChanged: ((View) -> Unit)? = null

    override fun onViewAdded(child: View) {
        super.onViewAdded(child)
        onChildrenChanged?.invoke(child)
    }

    override fun onViewRemoved(child: View) {
        super.onViewRemoved(child)
        onChildrenChanged?.invoke(child)
    }
}
