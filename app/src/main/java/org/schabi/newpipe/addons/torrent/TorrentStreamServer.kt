package org.schabi.newpipe.addons.torrent

import android.content.Context
import android.util.Log
import java.io.BufferedInputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * A small HTTP server on 127.0.0.1 that gives the app's player a plain web address for a file
 * inside a torrent, with range requests so seeking works. Only this device can reach it.
 *
 * Addresses look like http://127.0.0.1:PORT/t/INFOHASH/FILEINDEX?tr=TRACKER&tr=… where
 * FILEINDEX is -1 for "the biggest video file".
 */
class TorrentStreamServer private constructor(private val context: Context) {
    private val engine get() = TorrentEngine.get(context)
    private var server: ServerSocket? = null

    val port: Int
        @Synchronized get() = (server ?: ServerSocket(0, 16, InetAddress.getByName(HOST)).also {
            server = it
            thread(name = "torrent-http", isDaemon = true) { accept(it) }
        }).localPort

    fun url(hash: String, fileIdx: Int?, trackers: List<String>): String =
        "http://$HOST:$port/t/$hash/${fileIdx ?: -1}" +
            trackers.joinToString("&", prefix = if (trackers.isEmpty()) "" else "?") { "tr=" + URLEncoder.encode(it, "UTF-8") }

    private fun accept(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: continue
            thread(name = "torrent-http-client", isDaemon = true) { client.use { serve(it) } }
        }
    }

    private fun serve(client: Socket) {
        val input = BufferedInputStream(client.getInputStream())
        val out = client.getOutputStream()
        val requestLine = readLine(input) ?: return
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val parts = requestLine.split(' ')
        val method = parts.getOrNull(0) ?: return
        val target = parts.getOrNull(1) ?: return
        val match = PATH.matchEntire(target.substringBefore('?'))
        if (match == null || (method != "GET" && method != "HEAD")) return status(out, 404, "Not Found")
        val hash = match.groupValues[1].lowercase()
        val fileIdx = match.groupValues[2].toInt().takeIf { it >= 0 }
        val trackers = target.substringAfter('?', "").split('&')
            .filter { it.startsWith("tr=") }.map { URLDecoder.decode(it.removePrefix("tr="), "UTF-8") }

        val stream = try {
            engine.open(hash, fileIdx, trackers)
        } catch (e: Exception) {
            Log.w(TAG, "couldn't open torrent: ${e.message}")
            return status(out, 503, "Service Unavailable")
        }

        // Range: bytes=start-[end]
        val total = stream.length
        var start = 0L
        var end = total - 1
        val range = headers["range"]?.let { RANGE.matchEntire(it) }
        if (range != null) {
            start = range.groupValues[1].toLong()
            range.groupValues[2].toLongOrNull()?.let { end = minOf(it, total - 1) }
            if (start >= total) return status(out, 416, "Range Not Satisfiable", "Content-Range: bytes */$total\r\n")
        }
        val length = end - start + 1
        val head = buildString {
            append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ").append(mimeOf(stream.name)).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: ").append(length).append("\r\n")
            if (range != null) append("Content-Range: bytes $start-$end/$total\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        if (method == "HEAD") return out.flush()

        engine.focus(stream)
        if (start > 0) engine.seek(stream)
        engine.reading(stream, +1)
        try {
            copy(stream, start, length, out)
        } catch (e: IOException) {
            // the player closed the connection (seeking, pausing, leaving): normal
        } finally {
            engine.reading(stream, -1)
        }
    }

    private fun copy(stream: TorrentEngine.Stream, start: Long, length: Long, out: OutputStream) {
        val buffer = ByteArray(CHUNK)
        var position = start
        var left = length
        var file: RandomAccessFile? = null
        try {
            while (left > 0) {
                val n = minOf(CHUNK.toLong(), left).toInt()
                engine.awaitRange(stream, position, n)
                val f = file ?: RandomAccessFile(stream.file, "r").also { file = it }
                f.seek(position)
                val read = f.read(buffer, 0, n)
                if (read <= 0) throw IOException("short read")
                out.write(buffer, 0, read)
                position += read
                left -= read
            }
            out.flush()
        } finally {
            file?.close()
        }
    }

    private fun status(out: OutputStream, code: Int, text: String, extra: String = "") {
        out.write("HTTP/1.1 $code $text\r\n${extra}Content-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }

    companion object {
        private const val TAG = "TorrentStreamServer"
        const val HOST = "127.0.0.1"

        /** Sent with torrent sources so the player waits for slow pieces instead of giving up. */
        const val LOCAL_STREAM_HEADER = "X-Local-Stream"

        private const val CHUNK = 256 * 1024
        private val PATH = Regex("""/t/([0-9a-fA-F]{40})/(-?\d+)""")
        private val RANGE = Regex("""bytes=(\d+)-(\d*)""")

        fun mimeOf(name: String): String = when (name.substringAfterLast('.').lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts" -> "video/mp2t"
            else -> "application/octet-stream"
        }

        @Volatile private var instance: TorrentStreamServer? = null

        fun get(context: Context): TorrentStreamServer = instance ?: synchronized(this) {
            instance ?: TorrentStreamServer(context.applicationContext).also { instance = it }
        }
    }
}
