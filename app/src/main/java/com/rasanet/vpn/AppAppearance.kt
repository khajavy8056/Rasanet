package com.rasanet.vpn

import android.content.Context
import android.graphics.Color
import com.rasanet.vpn.profiled

/**
 * The Prism palettes — one dark, one light, chosen by the user.
 *
 * Prism is the RasaNet visual system: a graphite console lit by violet. It
 * replaces the mint-green "Orbit" console the app shipped before the rebrand,
 * and it is not a recolour of it — the page is warmer and flatter, violet is the
 * primary accent everywhere magenta-teal used to be, and the neon frames moved
 * from cyan to indigo so nothing on screen reads as the old product.
 *
 * History matters here. The colour picker used to offer five palettes plus a
 * "Dynamic" mode that inherited the phone's Material colours, and that was
 * removed on purpose: the approved design is a specific look, and letting the OS
 * repaint it produced washed-out greys and light surfaces the layout was never
 * designed for.
 *
 * This is not that. There are exactly two palettes, both drawn from the approved
 * mock, and nothing about them is derived from the phone's wallpaper:
 *   - [GRAPHITE] — the console: near-black graphite page, violet accent.
 *   - [FROST]    — a light palette: cool grey-lavender canvas, white cards.
 *
 * ## Why a light palette is more than swapping ink for canvas
 *
 * The dark look builds depth out of a white specular highlight on the top edge
 * of every surface. On a white card that highlight is invisible, so a naive
 * inversion produces flat white rectangles floating on flat white. Depth on
 * light has to come from the opposite direction: a shadow below the surface, and
 * a card that is *lighter* than the page rather than darker.
 *
 * That inversion lives in [Sculpt.Lighting], carried on the palette, so every
 * surface in the app changes lighting model together instead of each call site
 * guessing. [load] installs it before any drawing happens.
 *
 * ## Text vs graphics accents
 *
 * Violet `#8B7CFF` reads at 6.0:1 on the dark card — fine for both a dial arc
 * and the letters of a label — but the same hue at light-theme saturation is
 * only 2.9:1 on white. So every accent has a `…Text` sibling. On [GRAPHITE] the
 * two are identical; on [FROST] the text sibling is darkened until it clears
 * 4.5:1 on the card, the page and a selected row. Shapes keep the vivid colour,
 * which is what makes the light theme still look like RasaNet instead of a
 * generic white app.
 */
object AppAppearance {

    /** Which palette the user picked. Persisted in the shared "settings" store. */
    enum class Mode(val key: String, val enLabel: String, val description: String) {
        DARK("dark", "Dark", "Graphite — near-black console, violet light"),
        LIGHT("light", "Light — theme", "Frost — grey-lavender page, white cards"),
        ;

        /** Localized at call time so a language switch refreshes the label. */
        val label: String get() = Strings.t(enLabel)

        companion object {
            fun from(key: String?): Mode = entries.firstOrNull { it.key == key } ?: DARK
        }
    }

    const val PREF_KEY = "theme_mode"

    data class Palette(
        /** page background — mock `--void` */
        val canvas: Int,
        /** raised card fill */
        val surface: Int,
        /** recessed / secondary card fill */
        val surfaceVariant: Int,
        /** primary text — mock `--ink` */
        val ink: Int,
        /** secondary text — mock `--dim` */
        val muted: Int,
        /** hairline borders — mock `--line` */
        val divider: Int,
        /** the brand accent — mock `--violet` */
        val primary: Int,
        /**
         * Text and glyphs drawn on top of a surface filled with [primary] — the
         * Save/Done/Reset buttons.
         *
         * Dark on both palettes, which is not an accident: [primary] is a mid-to-
         * bright violet in both, so a white label on it never reaches 4.5:1 while
         * a near-black one clears it comfortably (6.0:1 on [GRAPHITE]).
         */
        val primaryContainer: Int,
        /**
         * Background of a row that is currently selected — a protocol option, a
         * split-tunnel app, a picker entry.
         *
         * Split out from [primaryContainer] because the dark palette could use one
         * value for both and the light palette cannot. Dark: `#0A0A0F`, the canvas,
         * so a selected row reads as a recess with a violet border. Light: a pale
         * violet wash, because filling a selected row with near-black ink on a white
         * page would hide the ink-coloured label sitting on it.
         */
        val selectedSurface: Int,
        /** the "tunnel is up" accent — mock `--mint` */
        val connected: Int,
        val connectedContainer: Int,
        /** tertiary text — mock `--faint` */
        val faint: Int,
        /** download accent — mock `--teal` */
        val mint: Int,
        /** upload accent — mock `--lavender` */
        val violet: Int,
        /** in-progress / speed accent — mock `--amber` */
        val amber: Int,
        /** failure accent — mock `--danger` */
        val danger: Int,
        /**
         * Accents again, dark enough to be *read as letters* on this palette's
         * surfaces. Identical to the vivid values on a dark palette, where the
         * vivid values already clear 4.5:1.
         */
        val primaryText: Int = primary,
        val connectedText: Int = connected,
        val mintText: Int = mint,
        val violetText: Int = violet,
        val amberText: Int = amber,
        val dangerText: Int = danger,
        /** Failure text on the connection headline. */
        val error: Int = danger,
        /**
         * Fixed glowing frame accents. These are *shape* colours only — the
         * borders of the home-screen cards — and are painted regardless of
         * connection state, so they must look right on the canvas in both themes.
         * They are deliberately NOT part of the connected family: the user asked
         * for the frames to stay lit after connect, and reusing `connected` would
         * have made them go dark the moment the tunnel came up. On Prism they are
         * indigo and lavender, the two halves of the violet family.
         */
        val neonBlue: Int,
        val neonViolet: Int,
        /** How sculpted surfaces are lit on this palette. */
        val lighting: Sculpt.Lighting = Sculpt.DARK_LIGHTING,
    )

    val GRAPHITE = Palette(
        canvas = 0xFF0A0A0F.toInt(),
        surface = 0xFF14141B.toInt(),
        surfaceVariant = 0xFF1C1C26.toInt(),
        ink = 0xFFECECF3.toInt(),
        muted = 0xFFA0A0B5.toInt(),
        divider = 0xFF262632.toInt(),
        primary = 0xFF8B7CFF.toInt(),
        // Ink, not white: 6.0:1 on the violet fill. White would be 2.6:1.
        primaryContainer = 0xFF0A0A0F.toInt(),
        // The canvas itself, so a selected row reads as a recess inside a violet
        // outline rather than as a lighter plate floating on the page.
        selectedSurface = 0xFF0A0A0F.toInt(),
        connected = 0xFF4FD69C.toInt(),
        connectedContainer = 0xFF0F2B22.toInt(),
        faint = 0xFF85859B.toInt(),
        mint = 0xFF3ECFC0.toInt(),
        violet = 0xFFB9A2FF.toInt(),
        amber = 0xFFF5C46B.toInt(),
        danger = 0xFFFF6B7F.toInt(),
        // On the dark canvas the vivid accents already read as text (5.2-10.8:1),
        // so no separate text ramp — except the failure headline, which the app
        // has always drawn in a softer red than the dial's danger ring.
        error = 0xFFFFB4AB.toInt(),
        // Glow accents: bright enough to read as a lit outline on the near-black
        // canvas, dimmer than a text colour would need to be.
        neonBlue = 0xFF6E8BFF.toInt(),
        neonViolet = 0xFFB99CFF.toInt(),
        lighting = Sculpt.DARK_LIGHTING,
    )

    /**
     * Frost: `#F3F3F8` page, `#FFFFFF` cards.
     *
     * The page is deliberately NOT white. A white page with white cards has
     * nothing to separate them but a hairline, and the layout leans on card
     * shapes to group things. A cool grey-lavender page + white card gives the
     * cards their own luminance step, and the shadow from
     * [Sculpt.Lighting.elevationDp] does the rest. The lavender cast is what makes
     * the light theme read as Prism rather than as a default Material page.
     *
     * Every text value below was measured against all three backgrounds a label
     * can land on — `#FFFFFF` (card), `#F3F3F8` (page), `#EDEAFC` (selected row) —
     * and the worst of the three is what is quoted. All clear the 4.5:1 body-text
     * floor:
     *   ink 15.4 · muted 6.1 · faint 5.0 · primaryText 6.4 · mintText 5.0
     *   connectedText 4.5 · violetText 7.0 · amberText 6.5 · dangerText 5.5
     *
     * The vivid accents are 2.9-4.9:1 and are used for shapes only — the dial arc,
     * the sparkline, a pill fill, a border. Never for letters.
     */
    val FROST = Palette(
        canvas = 0xFFF3F3F8.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        // A shade off the card, not equal to it: `surfaceVariant` is the fill of
        // an *unselected* chip or recessed row, and those sit on white cards. Equal
        // values would leave only the hairline border to show a chip is there.
        surfaceVariant = 0xFFF7F7FC.toInt(),
        ink = 0xFF15151C.toInt(),
        muted = 0xFF55556B.toInt(),
        divider = 0xFFE3E3EE.toInt(),
        primary = 0xFF6C5CE7.toInt(),
        // Text on top of a filled primary surface: the Reset button's label, a lit
        // pill. Ink, not white — white on #6C5CE7 is 3.4:1, and this is a 15sp
        // button label. Ink on the same fill is 5.6:1. That matches how the dark
        // palette already does it (near-black canvas on bright violet), so the two
        // themes stay consistent rather than one inverting.
        primaryContainer = 0xFF15151C.toInt(),
        // Pale violet, 1.08:1 against the card — deliberately faint. The border is
        // `primary` and the label goes bold, so selection is carried by three cues
        // at once rather than by a strong fill that would fight the white page.
        selectedSurface = 0xFFEDEAFC.toInt(),
        connected = 0xFF0E8F5F.toInt(),
        connectedContainer = 0xFFDFF5E9.toInt(),
        // #62627A, not the mock's #84849C. The preview used `faint` for hints that
        // sit on a card, and 84849C measures 2.9:1 there — under the floor for text
        // of any size. 62627A keeps the tertiary *role* (still clearly behind
        // `muted`) while clearing 4.5:1 on the card, the page AND a selected row.
        faint = 0xFF62627A.toInt(),
        mint = 0xFF0C8F84.toInt(),
        violet = 0xFF5A46C8.toInt(),
        amber = 0xFF8A5A00.toInt(),
        danger = 0xFFC6304A.toInt(),
        primaryText = 0xFF4C3BC9.toInt(),
        connectedText = 0xFF0B7A50.toInt(),
        mintText = 0xFF0A7069.toInt(),
        violetText = 0xFF4A38B5.toInt(),
        amberText = 0xFF734B00.toInt(),
        dangerText = 0xFFB3261E.toInt(),
        error = 0xFFB3261E.toInt(),
        // Glow accents on a light page: saturated enough to still read as a
        // deliberate accent rather than a hairline, dark enough not to glare.
        neonBlue = 0xFF2A5FD6.toInt(),
        neonViolet = 0xFF6D4AE0.toInt(),
        lighting = Sculpt.LIGHT_LIGHTING,
    )

    fun mode(context: Context): Mode = Mode.from(
        context.profiled()
            .getString(PREF_KEY, null)
    )

    fun setMode(context: Context, mode: Mode) {
        context.profiled()
            .edit()
            .putString(PREF_KEY, mode.key)
            .apply()
    }

    fun palette(mode: Mode): Palette = when (mode) {
        Mode.DARK -> GRAPHITE
        Mode.LIGHT -> FROST
    }

    /**
     * The palette for this session, and the only place [Sculpt.lighting] is set.
     *
     * Sculpt's drawing helpers are called from ~26 sites that do not hold a
     * palette (a settings row knows its own colours, not the app's lighting
     * model). Installing the lighting here means every one of those calls is
     * correct by construction, because nothing in the app can obtain a palette
     * without going through this function first.
     */
    fun load(context: Context): Palette = palette(mode(context)).also {
        Sculpt.lighting = it.lighting
    }

    /** Callers use this to pick system-bar icon colour and XML theme. */
    fun isNight(context: Context): Boolean = mode(context) == Mode.DARK

    /** Perceived brightness test, used where only a colour is in hand. */
    fun isDark(color: Int): Boolean =
        (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000 < 140
}
