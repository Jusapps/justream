package org.schabi.newpipe.addons

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Installed add-ons and the calls to them.
 *
 * The list lives in the app's no-backup folder: configured add-on addresses often hold the
 * user's keys (debrid services and the like), so they must not travel in cloud backups.
 * For the same reason addresses never go into logs or error messages.
 */
class AddonRepository private constructor(context: Context) {

    private val file = File(context.noBackupFilesDir, "addons.json")
    private val lock = Mutex()
    private var cache: List<Addon>? = null

    // the add-ons' own cache headers decide what is kept (catalogues and details usually are)
    private val http = OkHttpClient.Builder()
        .cache(okhttp3.Cache(File(context.cacheDir, "addon-http"), 32L * 1024 * 1024))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Answers kept for a while, so opening a title again (or the next episode) is instant. */
    private class Memo<T>(private val ttlMs: Long) {
        private val map = object : LinkedHashMap<String, Pair<Long, T>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, T>>) = size > 64
        }
        @Synchronized fun get(key: String): T? = map[key]?.takeIf { System.currentTimeMillis() - it.first < ttlMs }?.second
        @Synchronized fun put(key: String, value: T) { map[key] = System.currentTimeMillis() to value }
    }
    private val metaMemo = Memo<Meta>(60 * 60_000L)
    private val streamMemo = Memo<List<StreamSource>>(10 * 60_000L)
    private val subtitleMemo = Memo<List<Subtitle>>(30 * 60_000L)

    class AddonException(message: String) : IOException(message)

    private val _changes = MutableStateFlow(0)

    /** Goes up whenever an add-on is added or removed. */
    val changes: StateFlow<Int> get() = _changes

    suspend fun addons(): List<Addon> = lock.withLock {
        cache ?: withContext(Dispatchers.IO) { load() }.also { cache = it }
    }

    /**
     * The installed add-ons without waiting on the network, for callers that can't suspend.
     * On the very first start the built-ins are still being fetched: empty until they are.
     */
    fun cachedAddons(): List<Addon> {
        cache?.let { return it }
        if (!file.exists()) {
            warmUp()
            return emptyList()
        }
        return runBlocking { addons() }
    }

    /** Loads the list in the background, fetching the built-ins on the first start. */
    fun warmUp() {
        if (cache != null) return
        thread(name = "addons-warm-up") {
            runBlocking { runCatching { addons() } }
            _changes.value++
        }
    }

    private suspend fun load(): List<Addon> {
        if (!file.exists()) {
            // first start: the built-in metadata and subtitle add-ons, saved once they answer
            val builtIns = BUILT_IN.mapNotNull { url ->
                runCatching { Addon(url, fetchManifest(url), builtIn = true) }.getOrNull()
            }
            if (builtIns.size == BUILT_IN.size) save(builtIns)
            return builtIns
        }
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                Addon(o.getString("transportUrl"), Manifest.parse(o.getJSONObject("manifest")),
                    o.optBoolean("builtIn"))
            }.getOrNull()
        }
    }

    private fun save(list: List<Addon>) {
        val array = JSONArray()
        list.forEach { a ->
            array.put(JSONObject().put("transportUrl", a.transportUrl).put("builtIn", a.builtIn)
                .put("manifest", rawManifests[a.transportUrl] ?: JSONObject()
                    .put("id", a.manifest.id).put("name", a.manifest.name)))
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }

    /** Manifests as the add-ons sent them, so saving keeps every field. */
    private val rawManifests = mutableMapOf<String, JSONObject>()

    /** Accepts a manifest address, an add-on's base address, or a stremio:// install link. */
    fun normalize(input: String): String {
        var url = input.trim()
        if (url.startsWith("stremio://")) url = "https://" + url.removePrefix("stremio://")
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        url = url.substringBefore('#')
        if (!url.endsWith("/manifest.json")) url = url.trimEnd('/') + "/manifest.json"
        return url
    }

    suspend fun fetchManifest(transportUrl: String): Manifest = withContext(Dispatchers.IO) {
        val json = getJson(transportUrl)
        val manifest = runCatching { Manifest.parse(json) }
            .getOrElse { throw AddonException("This address isn't a Stremio add-on") }
        rawManifests[transportUrl] = json
        manifest
    }

    suspend fun install(input: String): Addon {
        val url = normalize(input)
        val manifest = fetchManifest(url)
        if (manifest.configurationRequired) {
            throw AddonException("${manifest.name} needs to be configured first")
        }
        val addon = Addon(url, manifest, builtIn = false)
        lock.withLock {
            val list = (cache ?: withContext(Dispatchers.IO) { load() })
                .filterNot { it.manifest.id == manifest.id } + addon
            withContext(Dispatchers.IO) { loadRawForSave(list); save(list) }
            cache = list
        }
        _changes.value++
        return addon
    }

    suspend fun remove(addon: Addon) = lock.withLock {
        val list = (cache ?: withContext(Dispatchers.IO) { load() }).filterNot { it.transportUrl == addon.transportUrl }
        withContext(Dispatchers.IO) { loadRawForSave(list); save(list) }
        cache = list
        _changes.value++
    }

    /** Fills [rawManifests] from the saved file for add-ons this run hasn't fetched. */
    private fun loadRawForSave(list: List<Addon>) {
        if (!file.exists()) return
        val array = runCatching { JSONArray(file.readText()) }.getOrNull() ?: return
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val url = o.optString("transportUrl")
            if (url !in rawManifests && list.any { it.transportUrl == url }) {
                o.optJSONObject("manifest")?.let { rawManifests[url] = it }
            }
        }
    }

    // ---- resources ----

    suspend fun catalog(
        addon: Addon, catalog: CatalogSpec, search: String? = null, skip: Int = 0, genre: String? = null
    ): List<MetaPreview> {
        val extras = buildList {
            if (genre != null) add("genre=" + encode(genre))
            if (search != null) add("search=" + encode(search))
            if (skip > 0) add("skip=$skip")
        }
        val path = "/catalog/${catalog.type}/${encode(catalog.id)}" +
            (if (extras.isEmpty()) "" else "/" + extras.joinToString("&")) + ".json"
        val json = withContext(Dispatchers.IO) { getJson(addon.baseUrl + path) }
        return json.optJSONArray("metas").map { o -> (o as? JSONObject)?.let { runCatching { MetaPreview.parse(it) }.getOrNull() } }
    }

    /** The add-ons [list] of [addon] offers; ones only reachable on a computer are left out. */
    suspend fun addonList(addon: Addon, list: AddonListSpec): List<ListedAddon> {
        val json = withContext(Dispatchers.IO) {
            getJson("${addon.baseUrl}/addon_catalog/${list.type}/${encode(list.id)}.json")
        }
        return json.optJSONArray("addons").map { o ->
            (o as? JSONObject)?.let { a ->
                runCatching {
                    val raw = a.getString("transportUrl")
                    val url = normalize(raw)
                    val host = url.toHttpUrlOrNull()?.host
                    // the older add-on protocol (no manifest.json) isn't supported
                    if (!raw.substringBefore('?').endsWith("/manifest.json")) null
                    else if (host == null || host == "127.0.0.1" || host == "localhost") null
                    else ListedAddon(url, Manifest.parse(a.getJSONObject("manifest")))
                }.getOrNull()
            }
        }
    }

    /** The first add-on that knows this title answers. */
    suspend fun meta(type: String, id: String): Meta {
        metaMemo.get("$type|$id")?.let { return it }
        var last: Exception? = null
        for (addon in addons().filter { it.serves("meta", type, id) }) {
            try {
                val json = withContext(Dispatchers.IO) { getJson("${addon.baseUrl}/meta/$type/${encode(id)}.json") }
                json.optJSONObject("meta")?.let { return Meta.parse(it).also { m -> metaMemo.put("$type|$id", m) } }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: AddonException("No add-on has details for this title")
    }

    /** Streams from one add-on, or an empty list when it fails. */
    suspend fun streams(addon: Addon, type: String, id: String): List<StreamSource> {
        val key = "${addon.transportUrl}|$type|$id"
        streamMemo.get(key)?.let { return it }
        return runCatching {
            val json = withContext(Dispatchers.IO) { getJson("${addon.baseUrl}/stream/$type/${encode(id)}.json") }
            json.optJSONArray("streams").map { o ->
                (o as? JSONObject)?.let { runCatching { StreamSource.parse(addon.manifest.name, it) }.getOrNull() }
            }.also { if (it.isNotEmpty()) streamMemo.put(key, it) }
        }.getOrElse { emptyList() }
    }

    /** Subtitles from every subtitle add-on; gives up after [timeoutMs] on slow ones. */
    suspend fun subtitles(type: String, id: String, timeoutMs: Long = 5000): List<Subtitle> {
        subtitleMemo.get("$type|$id")?.let { return it }
        return fetchSubtitles(type, id, timeoutMs).also { if (it.isNotEmpty()) subtitleMemo.put("$type|$id", it) }
    }

    private suspend fun fetchSubtitles(type: String, id: String, timeoutMs: Long): List<Subtitle> = coroutineScope {
        addons().filter { it.serves("subtitles", type, id) }.map { addon ->
            async {
                withTimeoutOrNull(timeoutMs) {
                    runCatching {
                        val json = withContext(Dispatchers.IO) {
                            getJson("${addon.baseUrl}/subtitles/$type/${encode(id)}.json")
                        }
                        json.optJSONArray("subtitles").map { (it as? JSONObject)?.let(Subtitle::parse) }
                    }.getOrNull()
                } ?: emptyList()
            }
        }.awaitAll().flatten()
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw AddonException("The add-on answered ${response.code}")
            val body = response.body.string()
            return runCatching { JSONObject(body) }.getOrElse { throw AddonException("The add-on sent something unreadable") }
        }
    }

    companion object {
        /** Built in, removable: titles, posters and episode lists; subtitles. No streams. */
        val BUILT_IN = listOf(
            "https://v3-cinemeta.strem.io/manifest.json",
            "https://opensubtitles-v3.strem.io/manifest.json"
        )

        @Volatile private var instance: AddonRepository? = null

        fun get(context: Context): AddonRepository =
            instance ?: synchronized(this) {
                instance ?: AddonRepository(context.applicationContext).also { instance = it }
            }

        /** Percent-encodes a path segment the way Stremio clients do; ':' stays (tt123:1:2). */
        fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20").replace("%3A", ":")
    }
}
