package org.schabi.newpipe.cast

import android.util.Base64
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A tiny HTTP relay on the phone that a TV or Chromecast on the same Wi-Fi plays from.
 *
 * YouTube's media links only work from the address that asked for them (the phone, possibly
 * behind a VPN), so the TV can't fetch them itself. The relay fetches for it: HLS playlists are
 * rewritten so every playlist and segment they point at goes through the relay too, and plain
 * files are passed through with range requests. A random token in every path keeps other
 * devices on the network from using it.
 */
object HlsRelay {
    private const val TAG = "HlsRelay"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val pool = Executors.newCachedThreadPool()
    private val token = UUID.randomUUID().toString().replace("-", "").take(16)

    @Volatile private var server: ServerSocket? = null
    @Volatile private var base: String = ""

    /**
     * Start (or keep) the relay, reachable at the phone's address on the network of [target].
     *
     * @return false when the phone has no address the TV could reach
     */
    @Synchronized
    fun start(target: InetAddress?): Boolean {
        val ip = lanAddressFor(target) ?: return false
        val s = server ?: ServerSocket(0).also { srv ->
            server = srv
            pool.execute { acceptLoop(srv) }
        }
        base = "http://${ip.hostAddress}:${s.localPort}/$token"
        Log.d(TAG, "relay at $base")
        return true
    }

    @Synchronized
    fun stop() {
        try {
            server?.close()
        } catch (_: Exception) {
        }
        server = null
    }

    fun playlistUrl(upstream: String) = "$base/m/${encode(upstream)}/index.m3u8"

    /** A file link that keeps the upstream file name: players pick the format by extension. */
    fun fileUrl(upstream: String): String {
        val name = upstream.substringBefore('?').substringAfterLast('/')
            .takeIf { it.contains('.') && it.length <= 40 && it.all { c -> c.isLetterOrDigit() || c in "._-" } }
            ?: "seg.ts"
        return "$base/s/${encode(upstream)}/$name"
    }

    // ------------------------------------------------------------------ server

    private fun acceptLoop(srv: ServerSocket) {
        while (!srv.isClosed) {
            val socket = try {
                srv.accept()
            } catch (_: Exception) {
                break
            }
            pool.execute { serve(socket) }
        }
    }

    private fun serve(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 30_000
                val input = BufferedInputStream(s.getInputStream())
                val out = s.getOutputStream()
                val requestLine = readLine(input) ?: return
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] =
                            line.substring(colon + 1).trim()
                    }
                }
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1]
                if (method == "OPTIONS") {
                    respond(out, 204, "No Content", emptyMap(), null)
                    return
                }
                if (!path.startsWith("/$token/")) {
                    respond(out, 403, "Forbidden", emptyMap(), null)
                    return
                }
                // /<token>/<m|s>/<base64 url>/<file name>
                val segs = path.substringBefore('?').split('/')
                val kind = segs.getOrNull(2)
                val upstream = segs.getOrNull(3)?.let { decode(it) }
                if (upstream == null || !(upstream.startsWith("https://")
                            || upstream.startsWith("http://"))
                ) {
                    respond(out, 400, "Bad Request", emptyMap(), null)
                    return
                }
                when (kind) {
                    "m" -> servePlaylist(out, upstream, method)
                    "s" -> serveFile(out, upstream, method, headers["range"])
                    else -> respond(out, 404, "Not Found", emptyMap(), null)
                }
            } catch (e: Exception) {
                Log.d(TAG, "request failed: $e")
            }
        }
    }

    private fun servePlaylist(out: OutputStream, upstream: String, method: String) {
        client.newCall(Request.Builder().url(upstream).build()).execute().use { r ->
            if (!r.isSuccessful) {
                respond(out, r.code, "Upstream", emptyMap(), null)
                return
            }
            val body = rewrite(r.body.string(), upstream).toByteArray(Charsets.UTF_8)
            respond(
                out, 200, "OK",
                mapOf(
                    "Content-Type" to "application/vnd.apple.mpegurl",
                    "Content-Length" to body.size.toString(),
                    "Cache-Control" to "no-cache"
                ),
                if (method == "HEAD") null else body
            )
        }
    }

    private fun serveFile(out: OutputStream, upstream: String, method: String, range: String?) {
        val req = Request.Builder().url(upstream)
        if (range != null) req.header("Range", range)
        if (method == "HEAD") req.head()
        client.newCall(req.build()).execute().use { r ->
            val headers = LinkedHashMap<String, String>()
            r.header("Content-Type")?.let { headers["Content-Type"] = it }
            r.header("Content-Length")?.let { headers["Content-Length"] = it }
            r.header("Content-Range")?.let { headers["Content-Range"] = it }
            headers["Accept-Ranges"] = "bytes"
            writeHead(out, r.code, r.message.ifEmpty { "OK" }, headers)
            if (method != "HEAD") {
                r.body.byteStream().use { it.copyTo(out, 64 * 1024) }
            }
            out.flush()
        }
    }

    /**
     * Point every playlist and segment the playlist names at the relay. Only H.264 variants are
     * kept (in MPEG-TS, which every Cast receiver plays; YouTube's VP9 ones are not), and caption
     * tracks are left out: they point at YouTube's caption API, which TVs don't take.
     */
    internal fun rewrite(playlist: String, playlistUrl: String): String {
        val baseUri = URI(playlistUrl)
        val uriAttr = Regex("URI=\"([^\"]+)\"")
        val subtitlesAttr = Regex(",SUBTITLES=\"[^\"]*\"")
        val hasH264 = playlist.lineSequence()
            .any { it.startsWith("#EXT-X-STREAM-INF") && it.contains("avc1") }
        val out = StringBuilder()
        var skipNextUri = false
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=SUBTITLES") -> {}
                line.startsWith("#EXT-X-STREAM-INF") -> {
                    val codecs = Regex("CODECS=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
                    if (hasH264 && codecs != null && !codecs.contains("avc1")) {
                        skipNextUri = true
                    } else {
                        out.append(subtitlesAttr.replace(line, "")).append('\n')
                    }
                }
                line.startsWith("#") -> out.append(uriAttr.replace(line) { m ->
                    "URI=\"" + relayed(baseUri.resolve(m.groupValues[1]).toString()) + "\""
                }).append('\n')
                line.isEmpty() -> out.append('\n')
                skipNextUri -> skipNextUri = false
                else -> out.append(relayed(baseUri.resolve(line).toString())).append('\n')
            }
        }
        return out.toString()
    }

    private fun relayed(url: String): String =
        if (isPlaylist(url)) playlistUrl(url) else fileUrl(url)

    private fun isPlaylist(url: String): Boolean {
        val path = url.substringBefore('?')
        return path.endsWith(".m3u8") || url.contains("/api/manifest/")
    }

    // ------------------------------------------------------------------ http bits

    private fun respond(
        out: OutputStream, code: Int, message: String,
        headers: Map<String, String>, body: ByteArray?
    ) {
        val h = LinkedHashMap(headers)
        if (body != null && !h.containsKey("Content-Length")) {
            h["Content-Length"] = body.size.toString()
        }
        if (body == null && !h.containsKey("Content-Length")) h["Content-Length"] = "0"
        writeHead(out, code, message, h)
        if (body != null) out.write(body)
        out.flush()
    }

    private fun writeHead(out: OutputStream, code: Int, message: String, headers: Map<String, String>) {
        val sb = StringBuilder("HTTP/1.1 $code $message\r\n")
        // the Chromecast's web player fetches with XHR, so it needs CORS
        sb.append("Access-Control-Allow-Origin: *\r\n")
        sb.append("Access-Control-Allow-Headers: *\r\n")
        sb.append("Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n")
        sb.append("Access-Control-Expose-Headers: Content-Length, Content-Range\r\n")
        for ((k, v) in headers) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 16 * 1024) return null
        }
    }

    private fun encode(s: String): String =
        Base64.encodeToString(s.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun decode(s: String): String? = try {
        String(Base64.decode(s, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
    } catch (_: Exception) {
        null
    }

    /**
     * The phone's IPv4 address on the TV's network: same subnet as [target] when known,
     * otherwise the Wi-Fi interface. VPN tunnels are skipped, the TV can't reach them.
     */
    private fun lanAddressFor(target: InetAddress?): InetAddress? {
        val candidates = ArrayList<Pair<String, Inet4Address>>()
        for (nif in NetworkInterface.getNetworkInterfaces() ?: return null) {
            if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
            val name = nif.name.lowercase()
            if (name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("ipsec")) {
                continue
            }
            for (addr in nif.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress) candidates += name to addr
            }
        }
        if (target is Inet4Address) {
            val t = target.address
            candidates.firstOrNull { (_, a) ->
                val b = a.address
                b[0] == t[0] && b[1] == t[1] && b[2] == t[2]
            }?.let { return it.second }
        }
        return (candidates.firstOrNull { it.first.startsWith("wlan") }
            ?: candidates.firstOrNull { it.second.isSiteLocalAddress })?.second
    }
}
