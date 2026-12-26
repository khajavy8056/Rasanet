package com.rasanet.vpn.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.rasanet.vpn.AppAppearance
import com.rasanet.vpn.AppLanguage
import com.rasanet.vpn.BrandProfile
import com.rasanet.vpn.R
import com.rasanet.vpn.Strings

/**
 * درباره — the page that turns an installer into a person.
 *
 * Four beats, top to bottom, and the order is the argument: who I am (hero), what
 * I do (bio and tags), how to reach me (three rows, one tap each), and where the
 * rest of the app lives (support, version, data credit). Somebody who is only
 * curious stops after the hero; somebody who wants to hire reads the middle;
 * somebody who wants to hire *now* taps a row. Nothing is more than two screens
 * away and no row needs a keyboard.
 *
 * All content comes from [BrandProfile] — this class is layout only, so replacing
 * the placeholders there updates the whole page.
 */
class AboutScreen(
    private val host: Activity,
    initialPalette: AppAppearance.Palette,
    private val onBack: () -> Unit,
    private val onSupport: () -> Unit,
) : FrameLayout(host) {

    private var palette = initialPalette
    private val density = host.resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).toInt()

    private var bottomInset: Int = 0

    init {
        setBackgroundColor(palette.canvas)
        addView(buildContent())
    }

    /** Room for the bottom bar, so the last row is not hidden behind it. */
    fun setBottomInset(px: Int) {
        if (bottomInset == px) return
        bottomInset = px
        val scroll = getChildAt(0) as? ScrollView ?: return
        val content = scroll.getChildAt(0) ?: return
        content.setPadding(0, 0, 0, px + dp(28f))
    }

    private fun buildContent(): View {
        val scroll = ScrollView(host).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val column = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), 0, dp(20f), dp(28f))
        }
        scroll.addView(column, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        column.addView(buildTopBar())
        column.addView(buildHero(), margin(top = 18f))
        column.addView(sectionTitle(Strings.t("About the developer")), margin(top = 26f))
        column.addView(buildBio(), margin(top = 10f))
        column.addView(sectionTitle(Strings.t("Skills")), margin(top = 22f))
        column.addView(buildSkills(), margin(top = 10f))
        column.addView(sectionTitle(Strings.t("Say hello")), margin(top = 24f))
        column.addView(buildContactRow(R.drawable.ic_contact_telegram, "Telegram", "@" + BrandProfile.handle, BrandProfile.telegramUrl), margin(top = 10f))
        column.addView(buildContactRow(R.drawable.ic_contact_mail, Strings.t("Email"), BrandProfile.email, BrandProfile.emailUrl), margin(top = 10f))
        column.addView(buildContactRow(R.drawable.ic_github, "GitHub", "@" + BrandProfile.githubUser, BrandProfile.githubUrl), margin(top = 10f))
        column.addView(buildFreelanceCard(), margin(top = 20f))
        column.addView(buildSupportRow(), margin(top = 14f))
        column.addView(buildFootprint(), margin(top = 24f))
        return scroll
    }

    // ------------------------------------------------------------------ top bar

    private fun buildTopBar(): View {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(18f), 0, dp(6f))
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
            label(Strings.t("About"), 17f, palette.ink, bold = true).apply {
                letterSpacing = 0.02f
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) },
        )
        return row
    }

    // --------------------------------------------------------------------- hero

    private fun buildHero(): View {
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    withAlpha(palette.primary, if (isLight) 26 else 40),
                    withAlpha(palette.primary, if (isLight) 10 else 10),
                ),
            ).apply {
                cornerRadius = dp(26f).toFloat()
                setStroke(dp(1f), withAlpha(palette.primary, if (isLight) 66 else 54))
            }
            setPadding(dp(20f), dp(22f), dp(20f), dp(20f))
        }

        // Monogram: initials in the middle of a lit disc — the cheapest honest
        // portrait there is, and it never goes stale like a photo would.
        val monogram = FrameLayout(host).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(withAlpha(palette.primary, 220), withAlpha(palette.primary, 140)),
            ).apply {
                shape = GradientDrawable.OVAL
            }
            addView(
                label(initials(), 22f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER),
            )
        }
        card.addView(monogram, LinearLayout.LayoutParams(dp(64f), dp(64f)))

        card.addView(
            label(BrandProfile.displayName, 24f, palette.ink, bold = true).apply {
                letterSpacing = -0.01f
            },
            margin(top = 16f),
        )
        card.addView(
            label(BrandProfile.headlineFor(), 13f, palette.muted).apply {
                setLineSpacing(dp(4f).toFloat(), 1f)
            },
            margin(top = 6f),
        )

        val pill = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20f).toFloat()
                setColor(withAlpha(palette.connected, if (isLight) 30 else 40))
                setStroke(dp(1f), withAlpha(palette.connected, 90))
            }
            setPadding(dp(11f), dp(6f), dp(13f), dp(6f))
            addView(
                View(host).apply { background = circle(palette.connected, dp(3f)) },
                LinearLayout.LayoutParams(dp(6f), dp(6f)).apply { rightMargin = dp(8f) },
            )
            addView(label(Strings.t("Open to freelance work"), 11.5f, palette.connectedText, bold = true))
        }
        card.addView(pill, margin(top = 16f))
        return card
    }

    private fun initials(): String {
        val words = BrandProfile.displayName.split(' ', '-', '.', '_')
            .map { it.trim() }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return "RN"
        if (words.size == 1) return words[0].take(1).uppercase()
        return (words[0].take(1) + words[1].take(1)).uppercase()
    }

    // ---------------------------------------------------------------------- bio

    private fun buildBio(): View = label(
        BrandProfile.bioFor(AppLanguage.current()),
        13.5f,
        withAlpha(palette.ink, 232),
    ).apply {
        setLineSpacing(dp(6f).toFloat(), 1f)
        textDirection = if (AppLanguage.current() == "fa") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LOCALE
    }

    private fun buildSkills(): View {
        val strip = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        BrandProfile.skills.forEach { skill ->
            row.addView(
                label(skill, 11.5f, withAlpha(palette.ink, 220)).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10f).toFloat()
                        setColor(withAlpha(palette.ink, if (isLight) 12 else 20))
                        setStroke(dp(1f), withAlpha(palette.ink, if (isLight) 30 else 26))
                    }
                    setPadding(dp(11f), dp(6f), dp(11f), dp(6f))
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(8f) },
            )
        }
        strip.addView(row)
        return strip
    }

    // ------------------------------------------------------------------ contacts

    private fun buildContactRow(iconRes: Int, title: String, value: String, url: String): View {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(palette.surface)
                setStroke(dp(1f), withAlpha(palette.ink, if (isLight) 22 else 20))
            }
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            isFocusable = true
            contentDescription = "$title $value"
            setOnClickListener { open(url) }
            setOnLongClickListener {
                copy(value)
                true
            }
        }
        row.addView(
            FrameLayout(host).apply {
                background = circle(withAlpha(palette.primary, if (isLight) 26 else 38), dp(19f))
                addView(
                    ImageView(host).apply {
                        setImageResource(iconRes)
                        imageTintList = ColorStateList.valueOf(palette.primaryText)
                    },
                    FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER),
                )
            },
            LinearLayout.LayoutParams(dp(38f), dp(38f)),
        )
        val texts = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(title, 13f, palette.ink, bold = true))
            addView(label(value, 12f, palette.muted), margin(top = 2f))
        }
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12f) })
        row.addView(
            TextView(host).apply {
                text = "›"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(withAlpha(palette.muted, 200))
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        return row
    }

    private fun buildFreelanceCard(): View {
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20f).toFloat()
                setColor(palette.surfaceVariant)
                setStroke(dp(1f), withAlpha(palette.primary, if (isLight) 54 else 46))
            }
            setPadding(dp(16f), dp(16f), dp(16f), dp(16f))
        }
        card.addView(label(Strings.t("Open to freelance work"), 14f, palette.ink, bold = true))
        card.addView(
            label(
                if (AppLanguage.current() == "fa") {
                    "پروژهٔ اندروید، لایهٔ شبکه یا رابط کاربری دارید؟ پیام بدهید؛ معمولاً همان روز جواب می‌دهم."
                } else {
                    "Got an Android, networking or interface project? Send a message — I usually answer the same day."
                },
                12.5f,
                palette.muted,
            ).apply { setLineSpacing(dp(5f).toFloat(), 1f) },
            margin(top = 8f),
        )
        card.addView(
            TextView(host).apply {
                text = Strings.t("Say hello")
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(palette.primaryContainer)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(14f).toFloat()
                    setColor(palette.primary)
                }
                setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
                isClickable = true
                setOnClickListener { open(BrandProfile.telegramUrl) }
            },
            margin(top = 14f),
        )
        return card
    }

    private fun buildSupportRow(): View {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(withAlpha(palette.amber, if (isLight) 20 else 26))
            }
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            setOnClickListener { onSupport() }
        }
        row.addView(
            ImageView(host).apply {
                setImageResource(R.drawable.ic_heart)
                imageTintList = ColorStateList.valueOf(palette.amberText)
            },
            LinearLayout.LayoutParams(dp(20f), dp(20f)),
        )
        row.addView(
            label(Strings.t("Support the project"), 12.5f, palette.amberText, bold = true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(10f) },
        )
        return row
    }

    private fun buildFootprint(): View {
        val column = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        column.addView(label("RasaNet  ·  v${versionName()}", 11f, withAlpha(palette.muted, 210)))
        column.addView(
            label(
                if (AppLanguage.current() == "fa") {
                    "خطوط ساحلی از Natural Earth — مالکیت عمومی."
                } else {
                    "Coastlines from Natural Earth — public domain."
                },
                10.5f,
                withAlpha(palette.faint, 230),
            ),
            margin(top = 6f),
        )
        if (BrandProfile.placeholders && isDebuggable()) {
            // A test build must never be mistaken for the finished page: until the
            // real handle, address and profile are in BrandProfile, say so plainly.
            column.addView(
                label("placeholder contacts — edit BrandProfile.kt", 10f, withAlpha(palette.danger, 190)),
                margin(top = 8f),
            )
        }
        return column
    }

    // -------------------------------------------------------------------- plumbing

    private fun open(url: String) {
        try {
            host.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            Toast.makeText(host, url, Toast.LENGTH_LONG).show()
        }
    }

    private fun copy(value: String) {
        try {
            val manager = host.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("RasaNet", value))
            Toast.makeText(host, Strings.t("Copied"), Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            // A clipboard-less environment is not worth an error dialog.
        }
    }

    private fun versionName(): String = try {
        host.packageManager.getPackageInfo(host.packageName, 0).versionName ?: "1.0.0"
    } catch (_: Throwable) {
        "1.0.0"
    }

    private fun isDebuggable(): Boolean =
        (host.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(host).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            includeFontPadding = false
            if (bold) typeface = Typeface.DEFAULT_BOLD
            textDirection = if (AppLanguage.current() == "fa") View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LOCALE
        }

    private fun sectionTitle(text: String): TextView =
        label(text, 11.5f, withAlpha(palette.muted, 230), bold = true).apply {
            letterSpacing = 0.14f
        }

    private fun margin(top: Float): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(top) }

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
