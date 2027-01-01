package com.rasanet.vpn

import android.content.Context
import org.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Finds CDN addresses that answer from this network, so a domain-fronted config
 * can be pointed at one that does.
 *
 * ## What this is, in one paragraph
 *
 * A censored network does not block a CDN, it blocks *parts* of it: some edge
 * addresses inside `104.16.0.0/12` answer in 40 ms while others are blackholed,
 * and which ones are which changes per carrier, per city and per week. The
 * catalogue shipped in `assets/clean_ip/cdn_catalog.json` says where each CDN
 * keeps addresses; this scanner dials a sample of them with a TLS handshake
 * carrying the CDN's own name as SNI and keeps the ones that complete quickly.
 * Those addresses are then handed to [V2RayConfigs.withCleanIps], which applies
 * them to the user's domain-fronted configs as *additional* candidates.
 *
 * ## Why a real TLS handshake and not a ping
 *
 * ICMP proves nothing here — carriers answer pings from equipment that then
 * drops the TCP flow, and a bare TCP connect proves even less because the reset
 * usually arrives after the handshake. A completed TLS handshake with the right
 * SNI is the first point at which the path has demonstrably carried a censored
 * protocol's bytes, which is the only thing the tunnel needs from the address.
 *
 * ## Why the measurement is bounded
 *
 * This runs on the connect path, before the user is online, so it is not allowed
 * to be thorough. It gets a time budget ([DEFAULT_BUDGET_MS]), samples at most
 * [MAX_PROBES] addresses across every catalogue range, and returns whatever it
 * has when the budget expires. The result is cached for [CACHE_MS]: the right
 * answer does not change between two connects ten minutes apart, and the second
 * connect should not pay for the first one's scan.
 */
object CleanIpScanner {

    private const val TAG = "CleanIp"

    private const val ASSET = "clean_ip/cdn_catalog.json"
    private const val PREFS = "rasanet_clean_ip"
    private const val PREF_BEST = "best"          // newline-separated, best first
    private const val PREF_AT = "scanned_at"

    /** Budget for the automatic scan on the connect path. */
    const val DEFAULT_BUDGET_MS = 7_000L

    /** How long a scan stays valid. */
    private const val CACHE_MS = 6 * 60 * 60 * 1000L

    /** Upper bound on dialled addresses, so a big catalogue cannot stall a connect. */
    private const val MAX_PROBES = 200

    /** Parallel dials. Enough to sweep the sample inside the budget, few enough to be polite. */
    private const val THREADS = 24

    /** Per-dial ceiling; a slower edge is not worth waiting for. */
    private const val DIAL_TIMEOUT_MS = 2_500

    /** How many surviving addresses are kept. */
    private const val KEEP = 5

    /** Cached best addresses, best first. Empty when never scanned. */
    fun cached(context: Context): List<String> {
        val raw = prefs(context).getString(PREF_BEST, "").orEmpty()
        return raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    private fun scannedAt(context: Context): Long = prefs(context).getLong(PREF_AT, 0L)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The addresses to use for this connect: the cache when it is fresh, a fresh
     * scan otherwise.
     *
     * Never throws and never blocks longer than [budgetMs] plus a tick: a scan
     * that fails must leave the tunnel exactly as it would have been without this
     * feature, which is why an empty answer is a normal outcome, not an error.
     */
    fun automatic(context: Context, budgetMs: Long = DEFAULT_BUDGET_MS): List<String> {
        val fresh = cached(context)
        val age = System.currentTimeMillis() - scannedAt(context)
        if (fresh.isNotEmpty() && age in 0 until CACHE_MS) {
            ConnectionLog.record("$TAG using ${fresh.size} cached addresses (${age / 60_000}m old)")
            return fresh
        }
        val found = scan(context, budgetMs)
        if (found.isEmpty()) {
            ConnectionLog.record("$TAG scan found nothing — keeping ${fresh.size} cached addresses")
            return fresh
        }
        save(context, found)
        return found
    }

    private fun save(context: Context, ips: List<String>) {
        prefs(context).edit()
            .putString(PREF_BEST, ips.joinToString("\n"))
            .putLong(PREF_AT, System.currentTimeMillis())
            .apply()
    }

    /** Forces a scan regardless of cache age. For the settings row. */
    fun rescan(context: Context, budgetMs: Long = DEFAULT_BUDGET_MS): List<String> {
        val found = scan(context, budgetMs)
        if (found.isNotEmpty()) save(context, found)
        return found
    }

    /**
     * One scan, bounded by [budgetMs]. Returns the fastest addresses, best first.
     *
     * Both the dialling and the waiting are bounded, and the executor is shut
     * down with [shutdownNow] so a scan that hit its budget does not leave two
     * dozen threads dialling addresses nobody is going to use.
     */
    fun scan(context: Context, budgetMs: Long = DEFAULT_BUDGET_MS): List<String> {
        val catalogue = catalogue(context)
        if (catalogue.isEmpty()) {
            ConnectionLog.record("$TAG catalogue missing or unreadable")
            return emptyList()
        }
        val candidates = sample(catalogue)
        if (candidates.isEmpty()) return emptyList()
        ConnectionLog.record("$TAG dialling ${candidates.size} addresses with a TLS handshake, ${budgetMs}ms budget")

        val pool = Executors.newFixedThreadPool(THREADS)
        val started = System.currentTimeMillis()
        val results = ArrayList<Pair<String, Int>>()
        try {
            val tasks = candidates.map { (ip, sni) ->
                Callable {
                    val ms = probe(ip, sni)
                    if (ms != null) synchronized(results) { results.add(ip to ms) }
                    ms
                }
            }
            val futures = pool.invokeAll(tasks, budgetMs, TimeUnit.MILLISECONDS)
            // Cancelled futures are addresses that were still dialling when the
            // budget ran out. Their measurements never arrive, which is the same
            // answer as a timeout: not usable on this network right now.
            futures.forEach { runCatching { it.isCancelled } }
        } catch (e: Exception) {
            ConnectionLog.record("$TAG scan aborted: ${e.message}")
        } finally {
            pool.shutdownNow()
        }

        val sorted = synchronized(results) {
            results.distinctBy { it.first }.sortedBy { it.second }
        }
        val elapsed = System.currentTimeMillis() - started
        ConnectionLog.record(
            "$TAG ${sorted.size}/${candidates.size} answered in ${elapsed}ms" +
                if (sorted.isEmpty()) "" else " — best ${sorted.take(3).joinToString(", ") { "${it.first} ${it.second}ms" }}"
        )
        return sorted.take(KEEP).map { it.first }
    }

    /**
     * One TLS handshake to [ip] with [sni], returning the handshake time in ms.
     *
     * Hostname verification is deliberately not performed: the certificate on a
     * CDN edge is for the name we already sent as SNI, and the question here is
     * whether the path carries the handshake at all, not whether the edge is the
     * one we hoped for. The tunnel's own TLS does the verifying, with the config's
     * certificate rules, once a config actually uses this address.
     */
    private fun probe(ip: String, sni: String): Int? {
        var socket: SSLSocket? = null
        val started = System.nanoTime()
        return try {
            socket = SSLSocketFactory.getDefault().createSocket() as SSLSocket
            socket.soTimeout = DIAL_TIMEOUT_MS
            socket.connect(InetSocketAddress(ip, 443), DIAL_TIMEOUT_MS)
            val params = socket.sslParameters
            params.serverNames = listOf(SNIHostName(sni))
            socket.sslParameters = params
            socket.startHandshake()
            ((System.nanoTime() - started) / 1_000_000L).toInt()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    /** A CIDR range from the catalogue, split into what a probe needs. */
    private data class Range(val prefix: String, val snis: List<String>)

    private fun catalogue(context: Context): List<Range> {
        val text = try {
            context.assets.open(ASSET).bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            return emptyList()
        }
        return try {
            val cdns = JSONObject(text).optJSONObject("cdns") ?: return emptyList()
            val out = ArrayList<Range>()
            for (key in cdns.keys()) {
                val cdn = cdns.optJSONObject(key) ?: continue
                val snis = cdn.optJSONArray("snis")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                if (snis.isEmpty()) continue
                val ranges = cdn.optJSONArray("ranges")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                }.orEmpty()
                for (cidr in ranges) {
                    val prefix = cidr.substringBefore('/').split('.').take(3).joinToString(".")
                    if (prefix.count { it == '.' } == 2) out.add(Range(prefix, snis))
                }
            }
            out
        } catch (e: Exception) {
            ConnectionLog.record("$TAG catalogue parse failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Sample addresses from [ranges], round-robin so one CDN cannot fill the list.
     *
     * Two per range: IANA reserves .0/.255 and CDN edges are not uniformly spread
     * inside a /24, so a single random draw per range is a coin flip on a whole
     * range; two make it a tolerable one while keeping the total bounded.
     */
    private fun sample(ranges: List<Range>): List<Pair<String, String>> {
        if (ranges.isEmpty()) return emptyList()
        val rnd = Random((System.currentTimeMillis() and 0xFFFF).toInt())
        val out = ArrayList<Pair<String, String>>(MAX_PROBES)
        var round = 0
        while (out.size < MAX_PROBES && round < 4) {
            for (range in ranges) {
                if (out.size >= MAX_PROBES) break
                val host = 2 + rnd.nextInt(252)
                val ip = "${range.prefix}.$host"
                val sni = range.snis[rnd.nextInt(range.snis.size)]
                if (out.none { it.first == ip }) out.add(ip to sni)
            }
            round++
        }
        return out
    }
}
