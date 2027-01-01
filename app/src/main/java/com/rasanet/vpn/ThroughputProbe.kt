package com.rasanet.vpn

import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * How fast a candidate actually moves bytes, measured through its own SOCKS port.
 *
 * ## Why latency is not enough
 *
 * A probe that reads an HTTP status line answers one question — "does a round
 * trip complete" — and on a congested node the answer is yes while the node is
 * useless: on a measured session, two candidates both answered in ~200 ms and
 * moved 2.1 Mbit/s and 40 kbit/s. Ranking by latency picks the second one half
 * the time, and the user's complaint ("the app connects but it is slow") is what
 * that looks like from the outside.
 *
 * ## Why this is a real download and not a synthetic burst
 *
 * The measurement is one HTTPS GET of [WANT] bytes through the same SOCKS port
 * tun2socks dials, timed from the first body byte to the last. That keeps
 * handshake cost out of the number (it is a *throughput* figure, not a
 * time-to-first-byte) and keeps the path identical to the one the user's traffic
 * will take — same tunnel, same exit, same congestion.
 *
 * ## Why it is safe to fail
 *
 * Every failure path returns 0, which the caller reads as "no measurement" and
 * handles by falling back to latency. A probe that cannot reach the endpoint
 * must never be the reason a working node is rejected.
 */
object ThroughputProbe {

    private const val TAG = "Throughput"

    /** Endpoint and size. Cloudflare's speed endpoint takes the size as a query. */
    private const val HOST = "speed.cloudflare.com"
    private const val WANT = 196_608
    private const val PATH = "/__down?bytes=$WANT"

    /** Below this the download did not really start, and the number would be noise. */
    private const val MIN_BYTES = 8 * 1024

    /**
     * Kilobits per second through [socksPort], or 0 when it could not be measured.
     *
     * Blocking. Callers run it on a worker, never on the main thread.
     */
    fun kbps(socksPort: Int, timeoutMs: Int = 7_000): Int {
        var raw: Socket? = null
        var tls: SSLSocket? = null
        try {
            raw = Socket()
            raw.tcpNoDelay = true
            raw.soTimeout = timeoutMs
            raw.connect(InetSocketAddress("127.0.0.1", socksPort), timeoutMs)
            val out = raw.getOutputStream()
            val input = raw.getInputStream()

            // SOCKS5, no auth.
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val greeting = ByteArray(2)
            if (readFully(input, greeting) == null || greeting[1].toInt() != 0) return 0

            // CONNECT by name, so the exit resolves it — the app must not leak DNS.
            val hostBytes = HOST.toByteArray(Charsets.US_ASCII)
            val request = ByteArray(7 + hostBytes.size)
            request[0] = 0x05
            request[1] = 0x01
            request[2] = 0x00
            request[3] = 0x03
            request[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, request, 5, hostBytes.size)
            request[5 + hostBytes.size] = (443 shr 8).toByte()
            request[6 + hostBytes.size] = (443 and 0xFF).toByte()
            out.write(request)
            out.flush()
            val reply = ByteArray(4)
            if (readFully(input, reply) == null || reply[1].toInt() != 0) return 0
            val addressLength = when (reply[3].toInt() and 0xFF) {
                0x01 -> 4
                0x04 -> 16
                0x03 -> {
                    val length = ByteArray(1)
                    if (readFully(input, length) == null) return 0
                    length[0].toInt() and 0xFF
                }
                else -> return 0
            }
            if (readFully(input, ByteArray(addressLength + 2)) == null) return 0

            // SSLSocketFactory, not SocketFactory: the layered createSocket overload
            // is only declared on the former, and the default factory is typed as
            // the latter.
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            tls = factory.createSocket(raw, HOST, 443, true) as SSLSocket
            tls.soTimeout = timeoutMs
            val params = tls.sslParameters
            params.serverNames = listOf(SNIHostName(HOST))
            tls.sslParameters = params
            tls.startHandshake()

            val header = "GET $PATH HTTP/1.1\r\n" +
                "Host: $HOST\r\n" +
                "User-Agent: RasaNet\r\n" +
                "Accept: */*\r\n" +
                "Connection: close\r\n\r\n"
            val tlsOut = tls.getOutputStream()
            tlsOut.write(header.toByteArray(Charsets.US_ASCII))
            tlsOut.flush()
            val tlsIn = tls.getInputStream()

            // Skip the response headers: they are not throughput.
            if (!skipHeaders(tlsIn)) return 0

            val started = System.nanoTime()
            var total = 0
            val buffer = ByteArray(16 * 1024)
            while (total < WANT) {
                val read = tlsIn.read(buffer)
                if (read <= 0) break
                total += read
            }
            val elapsed = System.nanoTime() - started
            if (total < MIN_BYTES || elapsed <= 0L) return 0
            // bytes → bits → kilobits, over nanoseconds.
            val kbps = (total.toLong() * 8L * 1_000_000L) / elapsed
            ConnectionLog.record("$TAG measured ${kbps}kbit/s (${total / 1024}KB in ${elapsed / 1_000_000L}ms)")
            return kbps.toInt()
        } catch (_: Exception) {
            return 0
        } finally {
            runCatching { tls?.close() }
            runCatching { raw?.close() }
        }
    }

    /** Reads past `\r\n\r\n`. False on EOF or a read that never completes. */
    private fun skipHeaders(input: InputStream): Boolean {
        var a = 0
        var b = 0
        var c = 0
        val one = ByteArray(1)
        while (true) {
            if (readFully(input, one) == null) return false
            val d = one[0].toInt() and 0xFF
            if (a == 13 && b == 10 && c == 13 && d == 10) return true
            a = b
            b = c
            c = d
        }
    }

    /** Fills [target] or returns null on EOF. */
    private fun readFully(input: InputStream, target: ByteArray): ByteArray? {
        var offset = 0
        while (offset < target.size) {
            val read = try {
                input.read(target, offset, target.size - offset)
            } catch (_: Exception) {
                return null
            }
            if (read <= 0) return null
            offset += read
        }
        return target
    }
}
