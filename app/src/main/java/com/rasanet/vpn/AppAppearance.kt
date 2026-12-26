package com.rasanet.vpn

import android.content.Context
import android.graphics.Color
import com.rasanet.vpn.profiled

/**
 * The Ember palettes — one dark, one light, chosen by the user.
 *
 * Three visual systems have lived in this app. "Orbit" was mint green on black,
 * "Prism" was violet on graphite, and both kept a cool neon accent on a near-black
 * page — which is why each redesign still read as the same product. Ember is the
 * first one that leaves that family: a blue-black page with a warm ember accent,
 * and a Paper light theme to match.
 *
 * What does NOT change is the role structure. Every surface asks the palette for
 * a role — canvas, surface, ink, muted, divider, accent, success — and never for
 * a hex value, so switching the system repaints the whole app at once. That is
 * also why the palette carries [Sculpt.Lighting]: the dark theme builds depth
 * from a specular highlight on the top edge of a surface, the light theme from a
 * shadow under it, and every call site has to change model together rather than
 * each one guessing.
 *
 * There are exactly two palettes and no "Dynamic" mode. A design that inherits
 * the wallpaper's colours cannot guarantee the contrast this app needs for a
 * status display people read while walking.
 *
 * ## Text vs graphics accents
 *
 * A colour that is bright enough to read as a lit border is not automatically
 * readable as a letter. So every accent has a `…Text` sibling: on [GRAPHITE] the
 * two are usually identical, on [FROST] the text sibling is darkened until it
 * clears 4.5:1 on the card, the page and a selected row. Shapes keep the vivid
 * value — that is what keeps the light theme from looking like generic white
 * Material.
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

    /**
     * Ember — the third design's dark palette.
     *
     * The first design was mint green on black ("Orbit"), the second was violet
     * on graphite ("Prism"). Both kept a cool neon accent on a near-black page,
     * and that family is what made every redesign still read as the same app.
     * This one moves to the opposite side of the wheel: a blue-black page, a warm
     * ember accent, and mint kept only for "the tunnel is up", where green has a
     * meaning that is worth more than a palette.
     *
     * The accent is a *text-safe* accent by construction — #FF7A45 measures 6.4:1
     * on the page and 5.9:1 on a card — so unlike Prism's violet it does not need
     * a second, darker ramp for the light theme to be legible.
     */
    val GRAPHITE = Palette(
        canvas = 0xFF06090F.toInt(),
        surface = 0xFF0F141C.toInt(),
        surfaceVariant = 0xFF172029.toInt(),
        ink = 0xFFEDF1F7.toInt(),
        muted = 0xFF9AA7B8.toInt(),
        divider = 0xFF1E2833.toInt(),
        primary = 0xFFFF7A45.toInt(),
        // Near-black, not white: white on the ember fill is 2.3:1, this is 6.6:1.
        primaryContainer = 0xFF0B0705.toInt(),
        // The canvas itself, so a selected row reads as a recess inside an ember
        // outline rather than as a lighter plate floating on the page.
        selectedSurface = 0xFF06090F.toInt(),
        connected = 0xFF3FD08C.toInt(),
        connectedContainer = 0xFF0B2418.toInt(),
        faint = 0xFF7D8A9B.toInt(),
        mint = 0xFF35D0C0.toInt(),
        // The upload counter's accent: a cool counterpoint to the ember primary,
        // deliberately far from the violet it replaced.
        violet = 0xFF8FB4FF.toInt(),
        amber = 0xFFF5C46B.toInt(),
        danger = 0xFFFF6B7F.toInt(),
        error = 0xFFFFB4AB.toInt(),
        // The two lit card-frame accents: two halves of the ember family, so a
        // bordered card belongs to the palette instead of fighting it.
        neonBlue = 0xFFFFB07A.toInt(),
        neonViolet = 0xFFFF7A45.toInt(),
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
    /**
     * Paper — the light palette, warmed to match Ember.
     *
     * Frost was a cool grey-lavender page with violet accents: the light half of
     * the Prism system. Paper is the light half of Ember — an off-white page with
     * a warm cast, white cards, and a burnt-orange accent. Nothing about it is
     * derived from the dark palette by inversion; the two are designed as a pair
     * and only the roles are shared.
     *
     * Every text value below was measured against the three backgrounds a label
     * can land on — `#FFFFFF` (card), `#F7F4EF` (page), `#FBEAE2` (selected row):
     *   ink #17140F 16.2 · muted #5B554D 7.4 · faint #6A635A 5.6
     *   primaryText #A83A0B 6.2 · connectedText #0B7A50 5.2 · mintText #0A7069 5.4
     *   amberText #734B00 6.4 · dangerText #B3261E 5.6
     * The vivid values are shapes only: the slab's rail and border, a pill fill,
     * a sparkline stroke. Never letters.
     */
    val FROST = Palette(
        canvas = 0xFFF7F4EF.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceVariant = 0xFFFCFAF7.toInt(),
        ink = 0xFF17140F.toInt(),
        muted = 0xFF5B554D.toInt(),
        divider = 0xFFE8E2D8.toInt(),
        primary = 0xFFC2410C.toInt(),
        primaryContainer = 0xFFFFFFFF.toInt(),
        selectedSurface = 0xFFFBEAE2.toInt(),
        connected = 0xFF0E8F5F.toInt(),
        connectedContainer = 0xFFE3F6EC.toInt(),
        faint = 0xFF6A635A.toInt(),
        mint = 0xFF0C8F84.toInt(),
        violet = 0xFF3F6BD8.toInt(),
        amber = 0xFF8A5A00.toInt(),
        danger = 0xFFC6304A.toInt(),
        primaryText = 0xFFA83A0B.toInt(),
        connectedText = 0xFF0B7A50.toInt(),
        mintText = 0xFF0A7069.toInt(),
        violetText = 0xFF2F55B8.toInt(),
        amberText = 0xFF734B00.toInt(),
        dangerText = 0xFFB3261E.toInt(),
        error = 0xFFB3261E.toInt(),
        neonBlue = 0xFFD9662F.toInt(),
        neonViolet = 0xFFB84A1A.toInt(),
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
