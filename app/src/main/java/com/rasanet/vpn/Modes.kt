package com.rasanet.vpn

import android.content.Context

/**
 * The six connection modes, their ladders, and every setting each one pins.
 *
 * A mode is not a new transport and not a new screen: it is a **profile** —
 * `Profiles` already gives every profile its own `SharedPreferences`
 * namespace — seeded with a complete preset, plus an ordered ladder of the
 * transports that mode should try.
 *
 * Why this shape:
 *
 *  - **Nothing is hidden.** Every value below is a key the rest of the app
 *    already reads (`CoreConfig`, the service, the MTU scanner, the scan-mode
 *    reader). A mode can be inspected in Settings, changed by hand, and the
 *    change sticks: the preset only seeds a profile that has never been used
 *    ([seedIfEmpty]), exactly like a fresh install.
 *  - **Every knob, not just the protocol.** The user's instruction was explicit:
 *    a mode must pin *all* of the settings that matter, not only which transport
 *    runs. So each preset carries the scan mode, the IP family, the WARP
 *    endpoint scanner, MTU policy, the performance and obfuscation profiles, the
 *    three anti-DPI switches, DNS, the kill switch, auto-reconnect, the two
 *    routing bypasses and the mode's exit policy.
 *  - **Profiles are already the isolation boundary.** Switching a mode is
 *    `Profiles.switch`, which is a pointer flip, so a mode's tuning cannot leak
 *    into another mode's tunnel.
 *
 * The ladder is the part that only becomes live in the next phase: today the
 * selected protocol is still what the service raises. [ladder] is declared here
 * so the escalation engine has a single source of truth when it lands, and so a
 * mode's intent is readable in one place.
 */
object Modes {

    /** One mode. [index] is its profile index in [Profiles]. */
    data class Mode(
        /** Profile index. Stored, not derived: a chip must know its own index. */
        val index: Int,
        /** English label; also the key in [Strings]. */
        val enLabel: String,
        /** The one line under the chip that says who this mode is for. */
        val enTagline: String,
        /** Transports this mode tries, in order, by `Protocol.coreName`. */
        val ladder: List<String>,
        /** Every setting this mode pins, written into its own profile. */
        val preset: Map<String, Any>,
        /** How long the ladder may spend before it gives up and reports failure. */
        val scanBudgetMs: Long,
        /**
         * When true the rung only counts as a success if the exit address is
         * outside Iran. This is the AI-agent mode's hard rule: an Iranian exit
         * is not a slower tunnel, it is a tunnel that defeats the purpose.
         */
        val requireExitOutsideIran: Boolean = false,
        /** Exit countries this mode prefers, best first. Empty means "any". */
        val preferredExits: List<String> = emptyList(),
    ) {
        val label: String get() = Strings.t(enLabel)
        val tagline: String get() = Strings.t(enTagline)
    }

    // Preference keys. Duplicated here as private constants on purpose: the
    // originals live in MainActivity's private companion and in the service, and
    // reaching into those from a preset table would tie this file to two classes
    // that are already 10 000 lines long. The names are asserted against the
    // real ones by tools/check-sources.py (see the mode-key check there).
    private const val P_PROTOCOL = "default_protocol"
    private const val P_SCAN_TARGET = "default_scan"
    private const val P_SCAN_MODE = "default_scan_mode"
    private const val P_SCANNER = "warp_scanner_mode"
    private const val P_MTU_AUTO = "mtu_automatic_scan"
    private const val P_PERF = "perf_profile"
    private const val P_OBFUSCATION = "obfuscation_profile"
    private const val P_H2_FRAG = "h2_fragmentation"
    private const val P_MIXED_SNI = "mixed_case_sni"
    private const val P_CURVE = "tls_curve_preset"
    private const val P_WG_CHECK = "wireguard_data_check"
    private const val P_DNS = "dns_servers"

    /**
     * Fake-SNI domain fronting for the V2Ray pool. Read by [CoreConfig.frontingEnabled].
     *
     * Only the harsh-conditions mode turns it on: it exists for a filter that is
     * already blocking the honest handshake, and it costs pool size everywhere
     * else.
     */
    private const val P_FRONTING = "domain_fronting"
    private const val P_KILL_SWITCH = "kill_switch"
    private const val P_AUTO_RECONNECT = "auto_reconnect"
    private const val P_IRAN_BYPASS = "iran_bypass"
    private const val P_LAN_BYPASS = "lan_bypass"
    private const val P_CHAIN = "chain_armed"
    private const val P_MTU_MASQUE = "mtu_masque"
    private const val P_MTU_WIREGUARD = "mtu_wireguard"
    private const val P_MTU_WOW = "mtu_wow"
    private const val P_EXIT_COUNTRY = "warp_exit_country"

    /** Values shared by every mode that has no opinion of its own. */
    private val SAFE_DEFAULTS: Map<String, Any> = mapOf(
        // OFF, which is also the app's own default. A mode that armed it would
        // block every other app the moment one rung failed — turning "try the next
        // method" into "the phone has no internet while it tries".
        P_KILL_SWITCH to false,
        P_AUTO_RECONNECT to true,
        P_IRAN_BYPASS to true,
        P_LAN_BYPASS to false,
        P_WG_CHECK to true,
        P_MTU_AUTO to true,
        P_CURVE to "chrome",
        P_SCANNER to "ptech-ipv4",
        // ON, which is also the app's own default (MainActivity's h2Fragmentation()
        // falls back to ON). A mode that turned this off would be less likely to
        // connect than the stock app on exactly the networks this app exists for —
        // the ones where a fragmented ClientHello is what gets through.
        P_H2_FRAG to "on",
        P_CHAIN to false,
        // "Whichever edge answers first" — the AI mode overrides this to GB.
        P_EXIT_COUNTRY to "auto",
    )

    val ALL: List<Mode> = listOf(
        // ── 1. General ─────────────────────────────────────────────────────
        Mode(
            index = 0,
            enLabel = "General",
            enTagline = "Just connect. The app picks what works.",
            // WireGuard either works immediately or fails immediately, which is
            // the right first move for someone who does not know these words.
            // The five methods the app ships: WireGuard, WARP, Psiphon, Tor and
            // Lantern. WARP expands to its own two layers inside the ladder, so a
            // mode only ever names it once.
            ladder = listOf("wireguard", "warp", "psiphon", "lantern", "v2ray"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "wireguard",
                P_SCAN_TARGET to "both",
                P_SCAN_MODE to "balanced",
                P_PERF to "auto",
                P_OBFUSCATION to "balanced",
                P_MIXED_SNI to false,
                P_DNS to "",
            ),
            scanBudgetMs = 45_000L,
        ),

        // ── 2. Speed ───────────────────────────────────────────────────────
        Mode(
            index = 1,
            enLabel = "Speed",
            enTagline = "Instagram, YouTube, browsing. Most throughput.",
            // Lantern joins the end of the ladder only once it is built in; until
            // then the last rung is the one that survives a blocked WireGuard.
            ladder = listOf("wireguard", "warp", "lantern", "psiphon", "v2ray"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "wireguard",
                P_SCAN_TARGET to "both",
                // Turbo: the first verified route wins, which is a throughput
                // decision — a deeper scan buys latency this mode does not use.
                P_SCAN_MODE to "turbo",
                P_PERF to "high",
                // Balanced, not off. Padding does cost bandwidth, but a fast mode
                // that cannot establish is worth nothing, and "off" here made this
                // mode the one most likely to fail where the stock app works.
                P_OBFUSCATION to "balanced",
                P_MIXED_SNI to false,
                // DoH for the streaming CDNs: plain UDP DNS is the first thing a
                // carrier poisons, and one poisoned answer stalls a video start.
                P_DNS to "https://1.1.1.1/dns-query, https://8.8.8.8/dns-query",
                P_MTU_WIREGUARD to 1420,
                P_MTU_MASQUE to 1304,
            ),
            scanBudgetMs = 45_000L,
        ),

        // ── 3. Gaming ──────────────────────────────────────────────────────
        Mode(
            index = 2,
            enLabel = "Gaming",
            enTagline = "Lowest ping and the least jitter. Nothing switches mid-match.",
            // MASQUE first: QUIC carries a lost packet without blocking the ones
            // behind it, which is what jitter actually is.
            ladder = listOf("warp", "wireguard"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "masque",
                // v4 only: an IPv6 path that looks faster in a scan is also the
                // path most likely to re-route mid-session.
                P_SCAN_TARGET to "v4",
                // Thorough, once. The extra seconds are paid at connect time and
                // buy the lowest-latency endpoint for the whole session.
                P_SCAN_MODE to "thorough",
                P_PERF to "high",
                // Padding is latency. A game is the one workload that feels every
                // millisecond of it, so this mode never obfuscates unless the
                // ladder has to fall back.
                P_OBFUSCATION to "balanced",
                P_MIXED_SNI to false,
                // Fixed MTUs: a re-negotiated path mid-match is a stall, and
                // 1280/1304 are the values that never fragment on mobile links.
                P_MTU_AUTO to false,
                P_MTU_WIREGUARD to 1280,
                P_MTU_MASQUE to 1304,
                P_MTU_WOW to 1280,
                P_DNS to "1.1.1.1, 8.8.8.8",
                P_LAN_BYPASS to true,
            ),
            scanBudgetMs = 60_000L,
        ),

        // ── 4. Extreme ─────────────────────────────────────────────────────
        Mode(
            index = 3,
            enLabel = "Extreme",
            enTagline = "Heavy filtering. Getting through is the only goal.",
            // WoW first: two WARP layers survive a carrier that fingerprints the
            // single-layer handshake. Tor last, because it always connects and is
            // always slowest.
            // Lantern before Foxy on purpose: this mode's only goal is to get out,
            // and Radiance needs no account, no endpoint and no settings to do it.
            // Lantern first: this mode exists for networks that drop everything
            // else, and Radiance needs no account, no endpoint and no settings.
            ladder = listOf("lantern", "psiphon", "tor", "warp", "v2ray"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "masque",
                P_SCAN_TARGET to "both",
                // Stealth probes quietly; a loud scan is itself the fingerprint
                // that gets this mode blocked.
                P_SCAN_MODE to "stealth",
                P_PERF to "medium",
                P_OBFUSCATION to "aggressive",
                P_H2_FRAG to "on",
                P_MIXED_SNI to true,
                // Compatibility curves: the Chrome ordering is the one DPI boxes
                // this mode targets have learned to expect from itself.
                P_CURVE to "compatibility",
                // DNS left to the transport: a DoH endpoint is the first casualty
                // on a network that blocks by SNI.
                P_DNS to "",
                P_MTU_MASQUE to 1240,
                P_MTU_WOW to 1240,
                // Deliberately OFF. A kill switch here blocks the very traffic the
                // next rung needs to find a way out — it turns "one rung failed"
                // into "the device is offline".
                P_KILL_SWITCH to false,
            ),
            scanBudgetMs = 90_000L,
        ),

        // ── 5. Tor ─────────────────────────────────────────────────────────
        Mode(
            index = 4,
            enLabel = "Tor",
            enTagline = "Onion routing. Privacy first, speed second.",
            ladder = listOf("tor"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "tor",
                // v4 only: an IPv6 path is an extra way to correlate this device.
                P_SCAN_TARGET to "v4",
                P_SCAN_MODE to "balanced",
                P_PERF to "auto",
                P_OBFUSCATION to "balanced",
                P_MIXED_SNI to false,
                // No custom resolver: DNS must resolve inside the circuit, or the
                // lookup itself announces every site before it is visited.
                P_DNS to "",
                // Iranian ranges must NOT bypass the tunnel here. Bypassing them
                // keeps local destinations on the carrier link, which is exactly
                // the correlation this mode exists to prevent.
                P_IRAN_BYPASS to false,
                P_MTU_AUTO to false,
            ),
            scanBudgetMs = 120_000L,
        ),

        // ── 6. AI agents ───────────────────────────────────────────────────
        Mode(
            index = 5,
            enLabel = "AI agents",
            enTagline = "A foreign, clean exit IP for AI services and agents.",
            // WARP first (its exits are Cloudflare edges, never in Iran), then
            // SHARD, then Psiphon pinned to a European country, then Tor with the
            // warning that several AI services refuse Tor exits.
            ladder = listOf("warp", "lantern", "psiphon", "tor", "v2ray"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "masque",
                P_SCAN_TARGET to "both",
                P_SCAN_MODE to "balanced",
                P_PERF to "medium",
                P_OBFUSCATION to "balanced",
                P_MIXED_SNI to false,
                // Public DoH only. The point of this mode is that no resolver, and
                // no exit, is inside Iran.
                P_DNS to "https://1.1.1.1/dns-query, https://dns.google/dns-query",
                // The verification the mode is named for, plus the exit pin the
                // service's own AI-exit walk reads.
                P_WG_CHECK to true,
                P_EXIT_COUNTRY to "GB",
            ),
            scanBudgetMs = 60_000L,
            requireExitOutsideIran = true,
            // GB/US/IT, not a wish list: the service already carries an AI-exit
            // path that seeds, pins and rotates the WARP exit across exactly those
            // three countries (RasaNetVpnService.AI_COUNTRIES), and a mode asking
            // for a different set would fight it. All three open the services this
            // mode exists for, and none of them is Iran.
            preferredExits = listOf("GB", "US", "IT"),
        ),

        // ── 7. Custom ──────────────────────────────────────────────────────
        Mode(
            index = 6,
            enLabel = "Custom",
            enTagline = "Your own settings. Nothing is overwritten.",
            ladder = emptyList(),
            preset = emptyMap(),
            scanBudgetMs = 60_000L,
        ),

        // ── 8. Shiro Khorshid ─────────────────────────────────────────────
        //
        // Named after the community Psiphon client that circulates in Iran, and
        // built the way that client behaves: Psiphon first, obfuscated hard,
        // because a carrier that fingerprints everything else still lets a
        // well-fronted Psiphon handshake through. After it, Lantern, then the
        // owner's own V2Ray list, then WARP.
        //
        // What this is not: a port of that client. It is a full Psiphon Android
        // fork — 158 MB of C and Java — and importing it would mean shipping the
        // same psiphon-tunnel-core this app already runs, twice. What a mode can
        // honestly carry over is the *policy*: which transport to lead with on a
        // hostile carrier, and how hard to obfuscate while doing it. Adding it
        // last rather than renumbering keeps Custom on its own profile index, so
        // nobody's custom settings move house.
        Mode(
            index = 7,
            enLabel = "Shiro Khorshid",
            enTagline = "Psiphon first, obfuscated hard, the way that client is tuned.",
            ladder = listOf("psiphon", "lantern", "v2ray", "warp"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "psiphon",
                P_SCAN_TARGET to "both",
                P_SCAN_MODE to "balanced",
                P_PERF to "auto",
                P_OBFUSCATION to "aggressive",
                P_MIXED_SNI to true,
                // Empty means "resolve through the tunnel": on the networks this
                // mode is for, the resolver in the config is the leak.
                P_DNS to "",
            ),
            scanBudgetMs = 90_000L,
        ),

        // ── 9. Harsh conditions ───────────────────────────────────────────
        //
        // For a filter that has stopped bothering with domain names: SNI-based
        // blocking, protocol fingerprinting, and — on the bad days — nothing
        // foreign answering at all. The order is the opposite of General's, and
        // deliberately so. WireGuard and WARP go last because both need to reach a
        // specific foreign endpoint that such a filter drops outright; the three
        // that lead are the three that carry their own way through:
        //
        //  * Lantern's Radiance core negotiates a transport per host — its
        //    domainfront transport is what survives when direct TLS does not, and a
        //    field log from this app shows it connecting while every direct dial
        //    times out.
        //  * Psiphon picks between fronted and obfuscated strategies by itself.
        //  * Tor with a bridge rides whatever the client last succeeded with.
        //
        // V2Ray closes the ladder because with domain fronting on, a config whose
        // host is behind an allowed CDN gets a variant that presents that CDN's own
        // name and keeps the real one in the Host header.
        Mode(
            index = 8,
            enLabel = "Harsh conditions",
            enTagline = "When everything normal is blocked: fronted transports first.",
            ladder = listOf("lantern", "psiphon", "tor", "warp", "v2ray"),
            preset = SAFE_DEFAULTS + mapOf(
                P_PROTOCOL to "lantern",
                P_SCAN_TARGET to "both",
                P_SCAN_MODE to "thorough",
                P_PERF to "auto",
                P_OBFUSCATION to "aggressive",
                P_MIXED_SNI to true,
                P_DNS to "",
                P_FRONTING to true,
            ),
            scanBudgetMs = 120_000L,
        ),
    )

    /** How many profiles the app now needs: one per mode. */
    val COUNT: Int get() = ALL.size

    /** The mode for a profile index, clamped: never throws on a bad index. */
    fun at(index: Int): Mode = ALL[index.coerceIn(0, ALL.lastIndex)]

    /** The mode the app is currently using. */
    fun active(context: Context): Mode = at(Profiles.active(context))

    /**
     * Write [mode]'s preset into its own profile — but only if that profile has
     * never been touched.
     *
     * "Never been touched" is [Profiles.profiledKeyCount] == 0, which is a
     * stronger statement than "equals the defaults": a user who deliberately set
     * the kill switch off in a mode must not have it flipped back on by the next
     * mode switch. The preset is a starting point, not a policy that re-asserts
     * itself.
     *
     * Returns true when it wrote anything, so the caller can tell the user why
     * the screen changed underneath them.
     */
    fun seedIfEmpty(context: Context, index: Int): Boolean {
        if (index !in ALL.indices) return false
        val mode = ALL[index]
        if (mode.preset.isEmpty()) return false
        if (Profiles.profiledKeyCount(context, index) > 0) return false
        write(context, mode.preset)
        return true
    }

    /** Re-apply a mode's recommended preset over whatever is there now. */
    fun resetToRecommended(context: Context, index: Int) {
        if (index !in ALL.indices) return
        write(context, ALL[index].preset)
    }

    /**
     * Write a preset map into the *active* profile.
     *
     * Typed on purpose: these keys are read with `getBoolean`, `getString` and
     * `getInt` in three different files, and storing an Int where a Boolean is
     * read does not throw — it silently returns the fallback, which would look
     * exactly like the mode not working.
     */
    private fun write(context: Context, values: Map<String, Any>) {
        if (values.isEmpty()) return
        val editor = context.profiled().edit()
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                else -> editor.putString(key, value.toString())
            }
        }
        editor.apply()
    }

    /**
     * The ladder for a mode, in the order the escalation engine will try it.
     *
     * "lantern" is listed for Speed but is not a `Protocol` entry yet: the
     * sidecar is a separate port (see docs/modes-plan.md). Everything that reads
     * this list must skip a transport the build does not have rather than fail —
     * the rungs are names, not guarantees.
     */
    fun ladderOf(mode: Mode): List<String> = mode.ladder
}
