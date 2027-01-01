package com.rasanet.vpn

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Public config lists, fetched in the background and used as extra candidates.
 *
 * ## Why fetch at all, when the owner already has a file
 *
 * The packaged file is the list the owner controls, and it is the one that must
 * always work. These are the lists *nobody* controls: aggregators that rebuild
 * every few hours and therefore carry configs that are alive today and were not
 * yesterday. Used together, a dead packaged entry no longer costs a session,
 * because the aggregators' fresher lines are raced in the same pool.
 *
 * ## Why "bounded" is the whole design
 *
 * A public aggregator can serve a 40 MB file with 90,000 lines. Downloading that
 * on a phone, in Iran, on a metered link, to parse it into memory, is how this
 * feature would turn into a crash report. So:
 *
 *  * [MAX_BYTES_PER_SOURCE] caps what is read from one source, enforced while
 *    reading — the connection is closed after that many bytes, never buffered
 *    whole first;
 *  * [MAX_TOTAL_BYTES] caps the whole refresh across all sources;
 *  * [MAX_LINES] caps the cached result on disk, so the next connect reads a
 *    bounded file;
 *  * every accepted line still goes through [V2RayConfigs.parse], which caps the
 *    pool at its own [MAX_NODES];
 *  * nothing here throws: a source that times out, returns 404 or serves
 *    garbage is skipped and logged, and an empty result leaves the previous
 *    cache untouched.
 *
 * ## Why the refresh is deferred rather than blocking a connect
 *
 * Fetching four URLs takes seconds and a connect should take one. So a connect
 * uses whatever is cached and asks for a refresh *behind* the tunnel, exactly
 * the way the censored-network policy refresh already works: the next connect
 * benefits, this one never waits. The single exception is a first run with no
 * usable configs anywhere, where waiting is better than failing — see
 * [refreshIfDue].
 */
object V2RaySources {

    private const val TAG = "V2RaySources"

    private const val PREFS = "rasanet_v2ray_sources"
    private const val PREF_AT = "refreshed_at"
    private const val PREF_ATTEMPT = "attempted_at"
    private const val PREF_COUNT = "count"
    private const val CACHE_FILE = "v2ray-remote.txt"

    /** Six hours: the aggregators rebuild faster than that, and this is a phone. */
    private const val REFRESH_MS = 6 * 60 * 60 * 1000L

    /** Floor between attempts when the lists are empty and something needs them now. */
    private const val RETRY_FLOOR_MS = 30 * 60 * 1000L

    private const val MAX_BYTES_PER_SOURCE = 400 * 1024
    private const val MAX_TOTAL_BYTES = 900 * 1024
    private const val MAX_LINES = 400

    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000

    /**
     * The lists, in the order they are read.
     *
     * Chosen for cadence, not size: each one is rebuilt on a schedule of hours
     * and serves plain text, one share link per line. Everything is https and
     * every host here is a raw-file CDN, so no source can set cookies or run
     * anything — the only thing that crosses the boundary is bytes that either
     * parse as a share link or are dropped.
     */
    private val SOURCES = listOf(
        "https://raw.githubusercontent.com/barry-far/V2ray-Configs/main/All_Configs_Sub.txt",
        "https://raw.githubusercontent.com/Epodonios/v2ray-configs/main/All_Configs_Sub.txt",
        "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/Eternity.txt",
        "https://raw.githubusercontent.com/soroushmirzaei/telegram-configs-collector/main/splitted/mixed",
        // The MITM-domain-fronting project's own published list. Its configs are
        // built to survive a filter that blocks the honest handshake, which is the
        // case this app's harsh-conditions mode exists for.
        "https://raw.githubusercontent.com/patterniha/MITM-DomainFronting/refs/heads/main/Subscription/MITM-DomainFronting.json",
        "https://raw.githubusercontent.com/patterniha/Free-Configs/main/All_Configs_Sub.txt",
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun cacheFile(context: Context) = File(context.filesDir, CACHE_FILE)

    private fun refreshedAt(context: Context): Long = prefs(context).getLong(PREF_AT, 0L)

    /** How many configs the last refresh cached. Diagnostics only. */
    fun cachedCount(context: Context): Int = prefs(context).getInt(PREF_COUNT, 0)

    /**
     * Whether there is anything to race at all — the packaged file or a cache.
     *
     * Used by the ladder to decide whether the V2Ray rung is worth a slot, so it
     * must not read the cache file: this runs on the main thread while the rail is
     * being built.
     */
    fun hasAnything(context: Context): Boolean =
        V2RayConfigs.isConfigured(context) || cachedCount(context) > 0

    /** When a refresh was last *attempted*, successful or not. */
    private fun attemptedAt(context: Context): Long = prefs(context).getLong(PREF_ATTEMPT, 0L)

    /**
     * The pool this app should race: the packaged file first, then the cached
     * public lines.
     *
     * Order matters. The owner's own configs are tried first because they are the
     * ones with intent behind them — a specific server, a specific exit country —
     * and because a race that connects on the first success should connect on
     * something the owner chose when that something works.
     */
    fun pool(context: Context): List<ShardNode> {
        val local = V2RayConfigs.nodes(context)
        val remote = try {
            val file = cacheFile(context)
            if (!file.exists()) emptyList() else V2RayConfigs.parse(
                file.readLines().map { it.trim() }.filter { it.isNotEmpty() }
            )
        } catch (e: Exception) {
            ConnectionLog.record("$TAG cached list unreadable: ${e.message}")
            emptyList()
        }
        if (remote.isEmpty()) return local
        val seen = HashSet<String>(local.size * 2)
        local.forEach { seen.add(it.key) }
        val merged = ArrayList<ShardNode>(local.size + remote.size)
        merged.addAll(local)
        remote.forEach { if (seen.add(it.key)) merged.add(it) }
        ConnectionLog.record("$TAG pool ${merged.size} configs (${local.size} file + ${merged.size - local.size} public)")
        return merged
    }

    /**
     * Refreshes when the cache is stale, or when [required] and there is nothing
     * usable to connect with.
     *
     * [required] is the first-run case: no line in the packaged file and nothing
     * cached, so waiting is the only alternative to failing. Every other call
     * returns immediately and the fetch happens on the caller's own thread —
     * callers pass a background one.
     */
    fun refreshIfDue(context: Context, required: Boolean = false) {
        val now = System.currentTimeMillis()
        // The clock runs from whichever came last: a successful fetch, or the last
        // attempt. Without the attempt stamp, a network where all four sources are
        // unreachable would retry on every cold start — thirteen seconds of the
        // user's data, every time, to learn the same thing.
        val last = maxOf(refreshedAt(context), attemptedAt(context))
        val age = now - last
        val empty = V2RayConfigs.nodes(context).isEmpty() && cachedCount(context) == 0
        val due = last == 0L || age !in 0 until REFRESH_MS
        if (!due && !(required && empty && age > RETRY_FLOOR_MS)) return
        refresh(context)
    }

    /** Fetches every source, writes the cache, and never throws. */
    fun refresh(context: Context) {
        val started = System.currentTimeMillis()
        prefs(context).edit().putLong(PREF_ATTEMPT, started).apply()
        var budget = MAX_TOTAL_BYTES
        val accepted = LinkedHashSet<String>()

        for (url in SOURCES) {
            if (budget <= 0 || accepted.size >= MAX_LINES) break
            val text = fetch(url, minOf(budget, MAX_BYTES_PER_SOURCE)) ?: continue
            budget -= minOf(text.length, MAX_BYTES_PER_SOURCE)
            var taken = 0
            for (raw in text.lineSequence()) {
                if (accepted.size >= MAX_LINES) break
                val line = raw.trim()
                // Cheap shape test before the parser: one substring check per
                // line keeps a 400 KB file from costing 400 KB of exceptions.
                if (line.length < 12 || !line.contains("://")) continue
                if (!V2RayConfigs.isShareLink(line)) continue
                if (accepted.add(line)) taken++
            }
            ConnectionLog.record("$TAG ${url.substringAfterLast('/')} → $taken new lines")
        }

        if (accepted.isEmpty()) {
            ConnectionLog.record("$TAG refresh found nothing; keeping the previous cache")
            return
        }
        try {
            cacheFile(context).writeText(accepted.joinToString("\n"))
            prefs(context).edit()
                .putLong(PREF_AT, System.currentTimeMillis())
                .putInt(PREF_COUNT, accepted.size)
                .apply()
            ConnectionLog.record(
                "$TAG cached ${accepted.size} public lines in ${System.currentTimeMillis() - started}ms"
            )
        } catch (e: Exception) {
            ConnectionLog.record("$TAG could not write the cache: ${e.message}")
        }
    }

    /**
     * One source, read up to [limit] bytes.
     *
     * The cap is applied *while* reading, not after: `readText()` on a 40 MB file
     * has already allocated 40 MB by the time a length check could refuse it, and
     * that allocation is the crash this is protecting against.
     */
    private fun fetch(url: String, limit: Int): String? {
        var connection: HttpURLConnection? = null
        return try {
            val opened = URL(url).openConnection() as HttpURLConnection
            connection = opened
            opened.connectTimeout = CONNECT_TIMEOUT_MS
            opened.readTimeout = READ_TIMEOUT_MS
            opened.instanceFollowRedirects = true
            opened.setRequestProperty("User-Agent", "RasaNet")
            opened.setRequestProperty("Accept-Encoding", "identity")
            val code = opened.responseCode
            if (code !in 200..299) {
                ConnectionLog.record("$TAG HTTP $code from ${url.substringAfterLast('/')}")
                return null
            }
            val buffer = StringBuilder(minOf(limit, 64 * 1024))
            opened.inputStream.bufferedReader().use { reader ->
                val chunk = CharArray(8 * 1024)
                while (buffer.length < limit) {
                    val read = reader.read(chunk)
                    if (read <= 0) break
                    buffer.append(chunk, 0, minOf(read, limit - buffer.length))
                }
            }
            buffer.toString()
        } catch (e: Exception) {
            ConnectionLog.record("$TAG ${url.substringAfterLast('/')} failed: ${e.javaClass.simpleName}")
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }
}
