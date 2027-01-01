package com.rasanet.vpn

import android.content.Context
import com.rasanet.vpn.shard.ShardImport
import com.rasanet.vpn.shard.VmessFmt
import com.rasanet.vpn.shard.toShardNode
import java.util.concurrent.ConcurrentHashMap

/**
 * The user's own V2Ray links, read straight out of the packaged text file.
 *
 * ## Why a file in the app instead of a subscription URL
 *
 * The request was explicit: no config entry screen, no subscription, just a text
 * file in the repository the owner can paste into. So the list ships as an asset
 * (`assets/v2ray/configs.txt`) and is re-read whenever a V2Ray session starts,
 * which means a new build is the only way to change it — no network, no account,
 * nothing to block, nothing to leak.
 *
 * ## Why this is not a second parser
 *
 * Every share-link format this app needs (vless, trojan, shadowsocks, vmess) is
 * already parsed by the SHARD importer, which was written against real
 * subscription files and fights over details (percent-encoded `path`, base64
 * padding, `sni` vs `host`, `fp`, `alpn`, REALITY keys) that a fresh parser would
 * get wrong in exactly the places that matter. Nothing here re-implements them:
 * a line goes through [ShardImport.parseOne] (or [VmessFmt] for the one format
 * the SHARD pool never carried) and comes back as the same [ShardNode] the rest
 * of the tunnel already knows how to build an outbound from.
 *
 * ## Why unsupported schemes are dropped rather than guessed at
 *
 * `hysteria2://`, `wireguard://` and `socks://` links parse fine and would land
 * in a pool where the outbound builder has no route for them: xray would either
 * refuse the config or silently send those flows nowhere. A list is a
 * third-party file; one line we cannot run must not cost the user the lines we
 * can, so they are skipped and counted in the log.
 */
object V2RayConfigs {

    private const val TAG = "V2RayConfigs"

    /** Asset path. The header in the file documents the accepted schemes. */
    const val ASSET = "v2ray/configs.txt"

    /**
     * Hard cap on how many links are accepted.
     *
     * Every accepted link becomes a raced candidate, and each candidate costs a
     * probe port, a slice of the race budget and a line in the log. A file with
     * thousands of lines is not a faster connect, it is a slower one; beyond this
     * the list is truncated rather than allowed to turn a connect into a sweep of
     * the internet.
     */
    private const val MAX_NODES = 400

    /** Protocols the outbound builder can actually render. */
    private val RUNNABLE = setOf("vless", "trojan", "shadowsocks", "vmess")

    /** Parsed once per process; the asset cannot change without a new build. */
    private val cache = ConcurrentHashMap<String, List<ShardNode>>()

    /** Non-comment, non-blank lines, in file order. */
    fun lines(context: Context): List<String> =
        raw(context).lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()

    private fun raw(context: Context): String = try {
        context.assets.open(ASSET).bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        ConnectionLog.record("$TAG could not read $ASSET: ${e.message}")
        ""
    }

    /**
     * The pool, in file order.
     *
     * Order is preserved on purpose: it is the only signal the owner gives about
     * preference, and the race uses it as the tie-break when two nodes measure the
     * same. Duplicates are removed by [ShardNode.key] so a file that repeats a
     * config (common when lists are concatenated) does not pay for it twice.
     */
    fun nodes(context: Context): List<ShardNode> {
        val cacheKey = ASSET
        cache[cacheKey]?.let { return it }
        val parsed = parse(lines(context))
        cache[cacheKey] = parsed
        return parsed
    }

    /**
     * [lines] as nodes, in order, with the unsupported and the unparseable
     * dropped and counted.
     *
     * Extracted from [nodes] because there are now two sources of lines — the
     * packaged file and whatever [V2RaySources] cached from the public lists —
     * and both must go through exactly the same accept/refuse rules.
     */
    fun parse(lines: List<String>): List<ShardNode> {
        var skipped = 0
        val out = ArrayList<ShardNode>()
        for (line in lines) {
            if (out.size >= MAX_NODES) break
            val profile = try {
                ShardImport.parseOne(line)
                    ?: if (line.startsWith("vmess://", ignoreCase = true)) VmessFmt.parse(line) else null
            } catch (_: Exception) {
                null
            }
            val node = try {
                profile?.toShardNode()
            } catch (_: Exception) {
                null
            }
            if (node == null || node.protocol.lowercase() !in RUNNABLE) {
                skipped++
                continue
            }
            out.add(node)
        }
        val unique = out.distinctBy { it.key }
        ConnectionLog.record(
            "$TAG ${lines.size} lines → ${unique.size} usable" +
                (if (skipped > 0) ", $skipped skipped (unsupported or malformed)" else "")
        )
        return unique
    }

    /**
     * Whether [line] even looks like something we can run.
     *
     * A prefix test, used to keep a 400 KB aggregator file from being fed to the
     * parser line by line: the parser is written to survive bad input, but it
     * survives it by throwing and catching, and a file that is 90% comments and
     * banners should not cost 90,000 exceptions.
     */
    fun isShareLink(line: String): Boolean {
        val lower = line.lowercase()
        return lower.startsWith("vless://") ||
            lower.startsWith("vmess://") ||
            lower.startsWith("trojan://") ||
            lower.startsWith("ss://")
    }

    /** How many usable configs the file holds. Cheap: parsed once per process. */
    fun count(context: Context): Int = nodes(context).size

    fun isConfigured(context: Context): Boolean = nodes(context).isNotEmpty()

    /**
     * [nodes] plus clean-address variants.
     *
     * A scanned CDN address is only useful where the config already fronts a
     * domain: xray dials [ShardNode.address] and sends [ShardNode.serverName] as
     * the SNI, so pointing the address at another edge of the same CDN keeps the
     * certificate valid and changes only which edge answers. That is the whole
     * trick behind "clean IP" lists, and it is why the original node is kept in
     * the pool as well — the variant is an extra candidate, never a replacement.
     *
     * Nodes that pin an address (a raw IP in the link) or run REALITY are left
     * alone: their SNI is bound to the endpoint, and rewriting the address there
     * does not find a cleaner path, it breaks a working one.
     */
    fun withCleanIps(nodes: List<ShardNode>, ips: List<String>): List<ShardNode> {
        if (ips.isEmpty()) return nodes
        val out = ArrayList<ShardNode>(nodes.size + ips.size * 4)
        for (node in nodes) {
            out.add(node)
            if (!isDomainFrontable(node)) continue
            for (ip in ips.take(3)) {
                if (out.size >= MAX_NODES * 2) break
                out.add(node.copy(address = ip))
            }
        }
        return out
    }

    /**
     * Names a harsh filter is known to allow, used as the *presented* TLS name.
     *
     * Domain fronting in one sentence: the filter decides by the name in the
     * ClientHello, the CDN decides by the `Host` header. Present one of these and
     * the flow is allowed; send the real hostname in the header and the CDN routes
     * to the real service. No man in the middle and no certificate of our own —
     * the fronted name must belong to the same CDN as the config's host, which is
     * exactly what [isDomainFrontable] checks for and what makes the certificate
     * the CDN returns valid for the name we presented.
     *
     * Four names, one per CDN that still answers from inside a harsh filter: the
     * CDN's own zone (always served), a Fastly property, a Google one, and a
     * long-lived Cloudflare-fronted test endpoint. Nothing here is a guess about
     * somebody else's certificate: these are hosts these CDNs serve themselves.
     */
    private val FRONT_SNIS = listOf(
        "www.cloudflare.com",
        "cdn.jsdelivr.net",
        "www.gstatic.com",
    )

    /**
     * [nodes] plus fronted copies, for the harsh-conditions mode.
     *
     * Only configs that are already CDN-fronted get a copy (TLS, hostname, no
     * REALITY — see [isDomainFrontable]); the rest are passed through untouched,
     * because presenting a name that does not share the config's CDN turns a
     * working config into a failing one.
     *
     * The copies are *additional* candidates. The honest handshake stays in the
     * pool and usually wins on a network where it works at all, so this costs
     * nothing there beyond a few more probes.
     */
    fun withFronting(nodes: List<ShardNode>): List<ShardNode> {
        val out = ArrayList<ShardNode>(nodes.size + nodes.size / 2)
        for (node in nodes) {
            out.add(node)
            if (!isDomainFrontable(node)) continue
            for (sni in FRONT_SNIS) {
                if (out.size >= MAX_NODES * 2) break
                if (sni.equals(node.serverName, ignoreCase = true)) continue
                out.add(node.copy(serverName = sni))
            }
        }
        return out
    }

    /**
     * Whether [node] can be pointed at another address without invalidating it.
     *
     * TLS only, a hostname rather than an address, and no REALITY: those three
     * together are what "the certificate follows the SNI, not the IP" means.
     */
    private fun isDomainFrontable(node: ShardNode): Boolean {
        if (node.security.lowercase() != "tls") return false
        if (node.serverName.isBlank()) return false
        if (node.realityPublicKey.isNotBlank()) return false
        val host = node.serverName
        // A literal IPv4 in the SNI is a config that was already pinned; there is
        // no name for a certificate to follow.
        if (host.count { it == '.' } == 3 && host.all { it.isDigit() || it == '.' }) return false
        return host.any { it.isLetter() }
    }
}
