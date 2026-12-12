package org.schabi.newpipe.addons.torrent

import android.content.Context
import android.util.Log
import org.libtorrent4j.AlertListener
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.ListenFailedAlert
import org.libtorrent4j.alerts.TrackerErrorAlert
import org.libtorrent4j.alerts.TrackerReplyAlert
import org.libtorrent4j.swig.settings_pack
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Streams files out of torrents with libtorrent (through libtorrent4j), the way Stremio's
 * streaming server and LibreTorrent do it: only the chosen file is downloaded, and the pieces
 * right after where the player is reading get deadlines so they arrive first.
 *
 * Nothing runs until a torrent is played. Downloaded data lives in the cache folder and is
 * deleted when nobody has read from the torrent for a while; the session stops when none is left.
 */
class TorrentEngine private constructor(context: Context) {

    /** A file of a torrent being streamed. */
    class Stream(
        val hash: String,
        val handle: TorrentHandle,
        val info: TorrentInfo,
        val fileIndex: Int,
        val file: File,
        /** Where the file starts in the torrent's data. */
        val offsetInTorrent: Long,
        val length: Long,
        val name: String
    ) {
        @Volatile var readers = 0
        @Volatile var lastRead = System.currentTimeMillis()
        /** First and last piece of the file. */
        val firstPiece = (offsetInTorrent / info.pieceLength()).toInt()
        val lastPiece = ((offsetInTorrent + length - 1) / info.pieceLength()).toInt()
        /** Where the download window starts; -1 until the player first reads. */
        @Volatile var windowStart = -1
        /** The piece the read-ahead deadlines were last set from. */
        @Volatile var deadlinesFrom = -1
        /** False once the player moved to another torrent: this one stops at once. */
        @Volatile var focused = true
    }

    private val cacheDir = File(context.cacheDir, "torrents")
    private val session = SessionManager(false)
    private val pieceLock = Object()
    private val streams = HashMap<String, Stream>()
    private val opening = HashMap<String, Any>()
    private val janitor = Executors.newSingleThreadScheduledExecutor { Thread(it, "torrent-janitor").apply { isDaemon = true } }
    private var cleanup: ScheduledFuture<*>? = null

    private val listener = object : AlertListener {
        override fun types() = intArrayOf(
            AlertType.PIECE_FINISHED.swig(), AlertType.TRACKER_REPLY.swig(), AlertType.TRACKER_ERROR.swig(),
            AlertType.LISTEN_FAILED.swig()
        )
        override fun alert(alert: Alert<*>) {
            when (alert) {
                is TrackerReplyAlert -> Log.i(TAG, "tracker replied with ${alert.numPeers()} peers")
                is TrackerErrorAlert -> Log.i(TAG, "tracker failed: ${alert.error().message}")
                is ListenFailedAlert -> Log.w(TAG, "can't listen for peers: ${alert.error().message}")
                else -> synchronized(pieceLock) { pieceLock.notifyAll() }
            }
        }
    }

    @Synchronized
    private fun ensureStarted() {
        if (session.isRunning) return
        cacheDir.deleteRecursively() // leftovers from a run that ended abruptly
        cacheDir.mkdirs()
        val settings = SettingsPack()
            .activeDownloads(4)
            .connectionsLimit(200)
            .uploadRateLimit(UPLOAD_LIMIT_BYTES)
        // fast start, as streaming clients (Stremio's server, TorrServer) tune it: every tracker at
        // once, quick connects, slow peers dropped early
        settings.flag(settings_pack.bool_types.announce_to_all_trackers, true)
        settings.flag(settings_pack.bool_types.announce_to_all_tiers, true)
        settings.flag(settings_pack.bool_types.smooth_connects, false)
        settings.number(settings_pack.int_types.connection_speed, 100)
        settings.number(settings_pack.int_types.torrent_connect_boost, 60)
        settings.number(settings_pack.int_types.peer_connect_timeout, 7)
        settings.number(settings_pack.int_types.request_timeout, 10)
        settings.number(settings_pack.int_types.piece_timeout, 10)
        settings.number(settings_pack.int_types.max_out_request_queue, 1000)
        // a phone: no router port mapping or local network discovery waking the radio
        settings.flag(settings_pack.bool_types.enable_upnp, false)
        settings.flag(settings_pack.bool_types.enable_natpmp, false)
        settings.flag(settings_pack.bool_types.enable_lsd, false)
        // the routers WebTorrent and Stremio's server start from, so peers turn up without trackers
        settings.setEnableDht(true)
        settings.setDhtBootstrapNodes(
            "router.bittorrent.com:6881,router.utorrent.com:6881,dht.transmissionbt.com:6881,dht.libtorrent.org:25401"
        )
        session.addListener(listener)
        session.start(SessionParams(settings))
        cleanup = janitor.scheduleWithFixedDelay(::dropIdle, 30, 30, TimeUnit.SECONDS)
        Log.i(TAG, "torrent session started")
    }

    private val prefetcher = Executors.newSingleThreadExecutor { Thread(it, "torrent-prefetch").apply { isDaemon = true } }

    /**
     * Starts on a torrent the player is likely to ask for, while its page is still loading:
     * metadata, peers, and the start and end of the file. Dropped like any other when unused.
     */
    fun prefetch(hash: String, fileIdx: Int?, trackers: List<String>) {
        synchronized(streams) { if (streams.containsKey(hash)) return }
        prefetcher.execute { runCatching { open(hash, fileIdx, trackers, warm = true) } }
    }

    /**
     * Opens [fileIdx] of the torrent (or its biggest video file), fetching its metadata first.
     * A [warm] open (before the user pressed play) only finds peers and the file list: no
     * video is downloaded until the player reads.
     */
    fun open(hash: String, fileIdx: Int?, trackers: List<String>, warm: Boolean = false): Stream {
        synchronized(streams) { streams[hash]?.let { return it } }
        // one fetch per torrent even when the player opens several connections at once
        val gate = synchronized(opening) { opening.getOrPut(hash) { Any() } }
        synchronized(gate) {
            synchronized(streams) { streams[hash]?.let { return it } }
            ensureStarted()
            val magnet = buildString {
                append("magnet:?xt=urn:btih:").append(hash)
                (trackers + DEFAULT_TRACKERS).distinct().forEach { append("&tr=").append(URLEncoder.encode(it, "UTF-8")) }
            }
            // Added once and kept: the peers found while fetching the metadata then send the data.
            // (Not in upload mode: seeders hang up on peers that want nothing.)
            val sha1 = Sha1Hash.parseHex(hash)
            session.download(magnet, cacheDir, TorrentFlags.SEQUENTIAL_DOWNLOAD)
            val handle = waitFor(5_000) { session.find(sha1)?.takeIf { it.isValid } }
                ?: throw IOException("The torrent couldn't be started")
            // ours to start and stop: the session's queue mustn't hold it back or resume it
            handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
            handle.resume()
            val info = try {
                val started = System.currentTimeMillis()
                waitFor(METADATA_TIMEOUT_MS, report = { logProgress(handle) }) {
                    // a swarm nobody is in: give up early, the player then tries the next source
                    if (System.currentTimeMillis() - started > NO_PEERS_GIVE_UP_MS && handle.status().listPeers() == 0) {
                        throw IOException("No peers for this torrent")
                    }
                    handle.takeIf { it.status().hasMetadata() }?.torrentFile()?.also { info ->
                        // at once, before it starts on the other files
                        handle.prioritizeFiles(Array(info.numFiles()) { Priority.IGNORE })
                    }
                } ?: throw IOException("No peers answered for this torrent")
            } catch (e: Exception) {
                runCatching { session.remove(handle, SessionHandle.DELETE_FILES) }
                synchronized(opening) { opening.remove(hash) }
                throw e
            }
            val index = fileIdx?.takeIf { it in 0 until info.numFiles() } ?: biggestVideo(info)
            val files = info.files()
            val stream = Stream(
                hash, handle, info, index,
                File(cacheDir, files.filePath(index)),
                files.fileOffset(index), files.fileSize(index), files.fileName(index)
            )
            // the player reads the start, and often the end (an MP4's index, an MKV's cues), first
            val pieceLength = info.pieceLength().toLong()
            val head = (HEAD_BYTES / pieceLength).toInt().coerceAtLeast(1)
            val tail = (TAIL_BYTES / pieceLength).toInt().coerceAtLeast(1)
            val wanted = (stream.firstPiece until stream.firstPiece + head) + (stream.lastPiece - tail + 1..stream.lastPiece)
            // The chosen file stays wanted as a file: pieces of unwanted files go to a hidden
            // ".parts" file instead of the file the server reads. The window is per piece.
            handle.prioritizeFiles(Array(info.numFiles()) { if (it == index) Priority.DEFAULT else Priority.IGNORE })
            handle.prioritizePieces(Array(info.numPieces()) { Priority.IGNORE }.also { p ->
                if (!warm) wanted.filter { it in stream.firstPiece..stream.lastPiece }.forEach { p[it] = Priority.TOP_PRIORITY }
            })
            if (!warm) wanted.filter { it in stream.firstPiece..stream.lastPiece }.forEachIndexed { i, piece ->
                handle.setPieceDeadline(piece, 300 + i * 100)
            }
            synchronized(streams) { streams[hash] = stream }
            synchronized(opening) { opening.remove(hash) }
            Log.i(TAG, "streaming file $index of ${info.numFiles()} (${stream.length / 1_000_000} MB)")
            return stream
        }
    }

    private fun <T> waitFor(timeoutMs: Long, report: (() -> Unit)? = null, get: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        var nextReport = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end) {
            get()?.let { return it }
            if (report != null && System.currentTimeMillis() > nextReport) {
                report(); nextReport += 10_000
            }
            Thread.sleep(250)
        }
        return get()
    }

    /** Counts only: never addresses. */
    private fun logProgress(handle: TorrentHandle) {
        val st = handle.status()
        Log.i(TAG, "waiting for metadata: known peers ${st.listPeers()}, connected ${st.numConnections()}, " +
            "candidates ${st.connectCandidates()}, DHT nodes ${session.dhtNodes()}")
    }

    /**
     * Blocks until the bytes [position, position + length) of the file are downloaded, after
     * moving the pieces from [position] on to the front of the queue.
     */
    fun awaitRange(s: Stream, position: Long, length: Int) {
        val pieceLength = s.info.pieceLength().toLong()
        val first = ((s.offsetInTorrent + position) / pieceLength).toInt()
        val last = ((s.offsetInTorrent + position + length - 1) / pieceLength).toInt()
            .coerceAtMost(s.info.numPieces() - 1)
        if (s.windowStart < 0 || first < s.windowStart || first - s.windowStart > windowPieces(s) / 4) applyWindow(s, first)
        if (first != s.deadlinesFrom) {
            s.deadlinesFrom = first
            prioritize(s, first)
        }
        val deadline = System.currentTimeMillis() + PIECE_TIMEOUT_MS
        for (piece in first..last) {
            while (!s.handle.havePiece(piece)) {
                if (!s.focused) throw IOException("The player moved to another source")
                if (!s.handle.isValid) throw IOException("The torrent was stopped")
                if (System.currentTimeMillis() > deadline) throw IOException("The torrent is too slow right now")
                synchronized(pieceLock) { pieceLock.wait(500) }
            }
        }
        s.lastRead = System.currentTimeMillis()
    }

    private fun windowPieces(s: Stream) = (WINDOW_BYTES / s.info.pieceLength()).toInt().coerceAtLeast(8)

    /**
     * Downloads only a window ahead of where the player reads (plus the file's end), not the
     * whole file: no data or battery spent on what may never be watched.
     */
    private fun applyWindow(s: Stream, from: Int) {
        s.windowStart = from
        val to = (from + windowPieces(s)).coerceAtMost(s.lastPiece)
        val tail = (TAIL_BYTES / s.info.pieceLength()).toInt().coerceAtLeast(1)
        s.handle.prioritizePieces(Array(s.info.numPieces()) { p ->
            when {
                p < s.firstPiece || p > s.lastPiece -> Priority.IGNORE
                p in from..to || p > s.lastPiece - tail -> Priority.DEFAULT
                else -> Priority.IGNORE
            }
        })
    }

    /** Deadlines for the read-ahead window: the nearest piece first. */
    private fun prioritize(s: Stream, from: Int) {
        val window = (READ_AHEAD_BYTES / s.info.pieceLength()).toInt().coerceIn(4, 64)
        val to = (from + window).coerceAtMost(s.info.numPieces() - 1)
        for ((i, piece) in (from..to).withIndex()) {
            if (!s.handle.havePiece(piece)) {
                s.handle.piecePriority(piece, Priority.TOP_PRIORITY)
                s.handle.setPieceDeadline(piece, 200 + i * 150)
            }
        }
    }

    /**
     * The player reads from this torrent now: every other one is paused at once, so the old
     * source doesn't keep taking bandwidth (and its waiting reads end). Prefetched ones too.
     */
    fun focus(s: Stream) {
        val others = synchronized(streams) { streams.values.filter { it !== s } }
        others.forEach { o ->
            if (o.focused) {
                o.focused = false
                runCatching { o.handle.pause() }
            }
        }
        if (!s.focused) {
            s.focused = true
            runCatching { s.handle.resume() }
        }
        synchronized(pieceLock) { pieceLock.notifyAll() }
    }

    /** Where the player moved to: forget the old read-ahead. */
    fun seek(s: Stream) {
        s.handle.clearPieceDeadlines()
        s.deadlinesFrom = -1
    }

    fun reading(s: Stream, delta: Int) {
        synchronized(streams) { s.readers += delta }
        s.lastRead = System.currentTimeMillis()
    }

    /** Removes torrents nobody read from for a while, with their data; stops the idle session. */
    private fun dropIdle() {
        val now = System.currentTimeMillis()
        val idle = synchronized(streams) {
            streams.values.filter { it.readers == 0 && now - it.lastRead > IDLE_MS }
                .onEach { streams.remove(it.hash) }
        }
        idle.forEach { s ->
            runCatching { session.remove(s.handle, SessionHandle.DELETE_FILES) }
            Log.i(TAG, "torrent removed after idling")
        }
        val empty = synchronized(streams) { streams.isEmpty() } && synchronized(opening) { opening.isEmpty() }
        if (empty && session.isRunning) {
            synchronized(this) {
                session.stop()
                session.removeListener(listener)
                cleanup?.cancel(false)
                cacheDir.deleteRecursively()
            }
            Log.i(TAG, "torrent session stopped")
        }
    }

    companion object {
        private const val TAG = "TorrentEngine"
        private const val METADATA_TIMEOUT_MS = 60_000L
        private const val NO_PEERS_GIVE_UP_MS = 25_000L
        private const val PIECE_TIMEOUT_MS = 90_000L
        private const val IDLE_MS = 90_000L
        private const val READ_AHEAD_BYTES = 24L * 1024 * 1024
        private const val HEAD_BYTES = 6L * 1024 * 1024
        private const val TAIL_BYTES = 3L * 1024 * 1024
        /** How far ahead of the player to download. */
        private const val WINDOW_BYTES = 256L * 1024 * 1024
        private const val UPLOAD_LIMIT_BYTES = 256 * 1024

        /** Well-known public trackers, added to the add-on's own for more peers. */
        private val DEFAULT_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "udp://exodus.desync.com:6969/announce"
        )

        private val VIDEO = Regex("""(?i)\.(mkv|mp4|m4v|webm|avi|mov|ts|wmv|flv)$""")

        fun biggestVideo(info: TorrentInfo): Int {
            val files = info.files()
            val all = 0 until info.numFiles()
            return all.filter { VIDEO.containsMatchIn(files.fileName(it)) }.maxByOrNull { files.fileSize(it) }
                ?: all.maxBy { files.fileSize(it) }
        }

        @Volatile private var instance: TorrentEngine? = null

        fun get(context: Context): TorrentEngine = instance ?: synchronized(this) {
            instance ?: TorrentEngine(context.applicationContext).also { instance = it }
        }
    }
}

private fun SettingsPack.flag(key: settings_pack.bool_types, value: Boolean) = setBoolean(key.swigValue(), value)
private fun SettingsPack.number(key: settings_pack.int_types, value: Int) = setInteger(key.swigValue(), value)
