package org.schabi.newpipe.addons.service

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.addons.Addon
import org.schabi.newpipe.addons.AddonRepository
import org.schabi.newpipe.addons.CatalogSpec
import org.schabi.newpipe.addons.Meta
import org.schabi.newpipe.addons.MetaPreview
import org.schabi.newpipe.addons.StreamSource
import org.schabi.newpipe.addons.Subtitle
import org.schabi.newpipe.addons.Video
import org.schabi.newpipe.addons.torrent.TorrentEngine
import org.schabi.newpipe.util.VideoStreamSelector
import org.schabi.newpipe.addons.torrent.TorrentSettings
import org.schabi.newpipe.addons.torrent.TorrentStreamServer
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.MultiInfoItemsCollector
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.StreamingService.ServiceInfo.MediaCapability
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.channel.ChannelTabExtractor
import org.schabi.newpipe.extractor.comments.CommentsExtractor
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.kiosk.KioskExtractor
import org.schabi.newpipe.extractor.kiosk.KioskList
import org.schabi.newpipe.extractor.linkhandler.LinkHandler
import org.schabi.newpipe.extractor.linkhandler.LinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItemExtractor
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.search.filter.Filter
import org.schabi.newpipe.extractor.search.filter.FilterItem
import org.schabi.newpipe.extractor.search.filter.SearchFiltersBase
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.extractor.subscription.SubscriptionExtractor
import org.schabi.newpipe.extractor.suggestion.SuggestionExtractor
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Stremio add-ons as a service next to YouTube, BiliBili and NicoNico, so they get the app's
 * search bar, filters, lists, video page and player. Titles and sources come from whatever
 * add-ons the user installed; the app itself serves nothing.
 *
 * Movies are streams (watch links), series are playlists of episodes (title links), and every
 * browsable add-on catalogue is a kiosk.
 */
class AddonService(id: Int, private val repo: AddonRepository, private val context: Context) :
    StreamingService(id, NAME, listOf(MediaCapability.VIDEO)) {

    override fun getBaseUrl(): String = Links.BASE
    override fun getStreamLHFactory(): LinkHandlerFactory = WatchLinks
    override fun getChannelLHFactory(): ListLinkHandlerFactory? = null
    override fun getChannelTabLHFactory(): ListLinkHandlerFactory? = null
    override fun getPlaylistLHFactory(): ListLinkHandlerFactory = TitleLinks
    override fun getSearchQHFactory(): SearchQueryHandlerFactory = SearchLinks
    override fun getCommentsLHFactory(): ListLinkHandlerFactory? = null

    override fun getSearchExtractor(queryHandler: SearchQueryHandler): SearchExtractor =
        AddonSearchExtractor(this, queryHandler, repo)

    override fun getSuggestionExtractor(): SuggestionExtractor = object : SuggestionExtractor(this) {
        override fun suggestionList(query: String): List<String> = emptyList()
    }

    override fun getSubscriptionExtractor(): SubscriptionExtractor? = null

    override fun getKioskList(): KioskList {
        val entries = kioskEntries()
        val list = KioskList(this)
        val factory = KioskList.KioskExtractorFactory { _, url, kioskId ->
            CatalogExtractor(this, KioskLinks.fromUrl(url), kioskId, entries[kioskId], repo)
        }
        entries.keys.forEach { list.addKioskEntry(factory, KioskLinks, it) }
        entries.keys.firstOrNull()?.let { list.setDefaultKiosk(it) }
        return list
    }

    /** Kiosk name → its catalogue, for every browsable catalogue of the installed add-ons. */
    fun kioskEntries(): LinkedHashMap<String, Pair<Addon, CatalogSpec>> {
        val out = LinkedHashMap<String, Pair<Addon, CatalogSpec>>()
        for (addon in repo.cachedAddons()) {
            for (c in addon.manifest.catalogs.filter { it.browsable }) {
                var name = "${c.name} · ${typeLabel(c.type)}"
                if (name in out) name += " · ${addon.manifest.name}"
                out[name] = addon to c
            }
        }
        return out
    }

    override fun getChannelExtractor(linkHandler: ListLinkHandler): ChannelExtractor =
        throw ExtractionException("Add-ons have no channels")

    override fun getChannelTabExtractor(linkHandler: ListLinkHandler): ChannelTabExtractor =
        throw ExtractionException("Add-ons have no channels")

    override fun getPlaylistExtractor(linkHandler: ListLinkHandler): PlaylistExtractor =
        TitleExtractor(this, linkHandler, repo)

    override fun getStreamExtractor(linkHandler: LinkHandler): StreamExtractor =
        WatchExtractor(this, linkHandler, repo, context)

    override fun getCommentsExtractor(linkHandler: ListLinkHandler): CommentsExtractor? = null

    companion object {
        const val NAME = "Libregeo"

        /** Below the plugins' dynamic range and clear of the built-in services. */
        const val SERVICE_ID = 900

        @JvmStatic
        fun register(context: Context) {
            val repo = AddonRepository.get(context)
            repo.warmUp()
            if (ServiceList.getById(SERVICE_ID) == null) {
                ServiceList.register(AddonService(SERVICE_ID, repo, context.applicationContext))
            }
        }

        @JvmStatic
        fun isAddonService(serviceId: Int) = serviceId == SERVICE_ID

        /** The id of the source the player should start with. */
        const val RECOMMENDED_STREAM_ID = "addon-0"

        /** The services as the app lists them: this one first, the rest in their own order. */
        @JvmStatic
        fun firstInList(services: List<StreamingService>): List<StreamingService> =
            services.sortedBy { if (it.serviceId == SERVICE_ID) 0 else 1 }

        fun typeLabel(type: String) = when (type) {
            "movie" -> "Movies"; "series" -> "Series"; "channel" -> "Channels"; "tv" -> "TV"
            else -> type.replaceFirstChar { it.uppercase() }
        }

        /** Types that are watched as they are; the others are opened as lists of videos. */
        fun isWatchedDirectly(type: String) = type == "movie" || type == "tv"
    }
}

// ---- links ----

object Links {
    const val BASE = "https://addons.invalid"

    fun watch(type: String, videoId: String) = "$BASE/watch/$type/${enc(videoId)}"
    fun title(type: String, metaId: String) = "$BASE/title/$type/${enc(metaId)}"
    fun item(type: String, id: String) = if (AddonService.isWatchedDirectly(type)) watch(type, id) else title(type, id)

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

    /** (type, id) from a link id "type/encodedId". */
    fun split(id: String): Pair<String, String> {
        val type = id.substringBefore('/')
        return type to dec(id.substringAfter('/'))
    }
}

object WatchLinks : LinkHandlerFactory() {
    private const val PREFIX = "${Links.BASE}/watch/"
    override fun getId(url: String): String = url.removePrefix(PREFIX)
    override fun getUrl(id: String): String = PREFIX + id
    override fun onAcceptUrl(url: String): Boolean = url.startsWith(PREFIX)
}

object TitleLinks : ListLinkHandlerFactory() {
    private const val PREFIX = "${Links.BASE}/title/"
    override fun getId(url: String): String = url.removePrefix(PREFIX)
    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String = PREFIX + id
    override fun onAcceptUrl(url: String): Boolean = url.startsWith(PREFIX)
}

object KioskLinks : ListLinkHandlerFactory() {
    private const val PREFIX = "${Links.BASE}/catalog/"
    override fun getId(url: String): String = Links.dec(url.removePrefix(PREFIX))
    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String =
        PREFIX + Links.enc(id)
    override fun onAcceptUrl(url: String): Boolean = url.startsWith(PREFIX)
}

object SearchLinks : SearchQueryHandlerFactory() {
    private val filters = AddonFilters()

    override fun getUrl(query: String, selectedContentFilter: List<FilterItem>?, selectedSortFilter: List<FilterItem>?): String =
        "${Links.BASE}/search?q=${Links.enc(query)}" +
            "&type=" + ((selectedContentFilter?.firstOrNull() as? AddonFilters.ContentItem)?.type ?: "all") +
            "&sort=" + ((selectedSortFilter?.firstOrNull() as? AddonFilters.SortItem)?.key ?: "relevance")

    override fun getAvailableContentFilter(): Filter = filters.contentFilters
    override fun getAvailableSortFilter(): Filter = filters.sortFilters
    override fun getFilterItem(filterId: Int): FilterItem = filters.getFilterItem(filterId)
    override fun getContentFilterSortFilterVariant(contentFilterId: Int): Filter? =
        filters.getContentFilterSortFilterVariant(contentFilterId)
}

/** Search filters: what to look for (all, movies, series) and how to order it. */
class AddonFilters : SearchFiltersBase() {
    class ContentItem(name: String, val type: String?) : FilterItem(Filter.ITEM_IDENTIFIER_UNKNOWN, name)
    class SortItem(name: String, val key: String) : FilterItem(Filter.ITEM_IDENTIFIER_UNKNOWN, name)

    init {
        init()
        build()
    }

    override fun init() {
        val all = builder.addFilterItem(ContentItem("all", null))
        val movies = builder.addFilterItem(ContentItem("Movies", "movie"))
        val series = builder.addFilterItem(ContentItem("Series", "series"))
        defaultContentFilterId = all
        addContentFilter(builder.createSortGroup(null, true,
            arrayOf(builder.getFilterForId(all), builder.getFilterForId(movies), builder.getFilterForId(series))))

        val sorts = listOf(
            SortItem("sort_relevance", "relevance"),
            SortItem("sort_popular", "popular"),
            SortItem("Newest", "newest"),
            SortItem("sort_rating", "rating"),
            SortItem("A–Z", "name")
        ).map { builder.addSortItem(it) }
        fun sortFilter() = Filter.Builder(arrayOf(
            builder.createSortGroup("sortby", true, sorts.map { builder.getFilterForId(it) }.toTypedArray())
        )).build()
        addContentFilterSortVariant(-1, sortFilter())
        listOf(all, movies, series).forEach { addContentFilterSortVariant(it, sortFilter()) }
    }
}

// ---- items ----

private fun subtitleLine(m: MetaPreview): String = listOfNotNull(
    when (m.type) { "movie" -> null; "series" -> "Series"; "channel" -> "Channel"; "tv" -> "TV"; else -> AddonService.typeLabel(m.type) },
    m.releaseInfo,
    m.rating?.let { "★ $it" }
).joinToString(" · ")

/** A movie (or anything watched directly) in a list. */
class MetaStreamItem(private val m: MetaPreview) : StreamInfoItemExtractor {
    override fun getName(): String = m.name
    override fun getUrl(): String = Links.watch(m.type, m.id)
    override fun getThumbnailUrl(): String = m.poster ?: ""
    override fun getStreamType(): StreamType = StreamType.VIDEO_STREAM
    override fun getDuration(): Long = -1
    override fun getViewCount(): Long = -1
    override fun getUploaderName(): String = subtitleLine(m)
    override fun getUploaderUrl(): String? = null
    override fun getTextualUploadDate(): String? = null
    override fun getUploadDate(): DateWrapper? = null
    override fun getShortDescription(): String? = m.description
}

/** A series (or channel) in a list: opens as a playlist of its episodes. */
class MetaTitleItem(private val m: MetaPreview) : PlaylistInfoItemExtractor {
    override fun getName(): String = m.name
    override fun getUrl(): String = Links.title(m.type, m.id)
    override fun getThumbnailUrl(): String = m.poster ?: ""
    override fun getUploaderName(): String = subtitleLine(m)
    override fun getStreamCount(): Long = -1 // ListExtractor.ITEM_COUNT_UNKNOWN
}

/** An episode in a series' list. */
class EpisodeItem(private val meta: Meta, private val v: Video) : StreamInfoItemExtractor {
    override fun getName(): String = if (v.season > 0 || v.episode > 0) "${v.label} · ${v.title}" else v.title
    override fun getUrl(): String = Links.watch(meta.type, v.id)
    override fun getThumbnailUrl(): String = v.thumbnail ?: meta.background ?: meta.poster ?: ""
    override fun getStreamType(): StreamType = StreamType.VIDEO_STREAM
    override fun getDuration(): Long = -1
    override fun getViewCount(): Long = -1
    override fun getUploaderName(): String = meta.name
    override fun getUploaderUrl(): String? = null
    override fun getTextualUploadDate(): String? = v.released?.take(10)
    override fun getUploadDate(): DateWrapper? = null
    override fun getShortDescription(): String? = v.overview
}

private fun MultiInfoItemsCollector.add(m: MetaPreview) {
    if (AddonService.isWatchedDirectly(m.type)) commit(MetaStreamItem(m)) else commit(MetaTitleItem(m))
}

// ---- kiosks: add-on catalogues ----

class CatalogExtractor(
    service: StreamingService,
    linkHandler: ListLinkHandler,
    kioskId: String,
    private val entry: Pair<Addon, CatalogSpec>?,
    private val repo: AddonRepository
) : KioskExtractor<InfoItem>(service, linkHandler, kioskId) {

    override fun onFetchPage(downloader: Downloader) = Unit
    override fun getName(): String = id

    override fun getInitialPage(): InfoItemsPage<InfoItem> = page(0)
    override fun getPage(page: Page): InfoItemsPage<InfoItem> = page(page.id?.toIntOrNull() ?: 0)

    private fun page(skip: Int): InfoItemsPage<InfoItem> {
        val (addon, catalog) = entry ?: throw ContentNotAvailableException("This catalogue is no longer installed")
        val items = runBlocking { repo.catalog(addon, catalog, skip = skip) }
        val collector = MultiInfoItemsCollector(serviceId)
        items.forEach { collector.add(it.copy(type = it.type.ifEmpty { catalog.type })) }
        val next = if (catalog.pageable && items.isNotEmpty()) Page(url, (skip + items.size).toString()) else null
        return InfoItemsPage(collector, next)
    }
}

// ---- search ----

class AddonSearchExtractor(
    service: StreamingService,
    queryHandler: SearchQueryHandler,
    private val repo: AddonRepository
) : SearchExtractor(service, queryHandler) {

    override fun onFetchPage(downloader: Downloader) = Unit
    override fun getSearchSuggestion(): String = ""
    override fun isCorrectedSearch(): Boolean = false
    override fun getMetaInfo(): List<org.schabi.newpipe.extractor.MetaInfo> = emptyList()

    override fun getInitialPageInternal(): InfoItemsPage<InfoItem> {
        val query = searchString
        val type = (linkHandler.contentFilters?.firstOrNull() as? AddonFilters.ContentItem)?.type
        val sort = (linkHandler.sortFilter?.firstOrNull() as? AddonFilters.SortItem)?.key ?: "relevance"
        val catalogs = repo.cachedAddons().flatMap { a ->
            a.manifest.catalogs.filter { it.searchable && (type == null || it.type == type) }.map { a to it }
        }
        val lists = runBlocking {
            coroutineScope {
                catalogs.map { (a, c) ->
                    async {
                        withTimeoutOrNull(20_000) {
                            runCatching { repo.catalog(a, c, search = query) }.getOrNull()
                        }.orEmpty().map { it.copy(type = it.type.ifEmpty { c.type }) }
                    }
                }.awaitAll()
            }
        }
        val collector = MultiInfoItemsCollector(serviceId)
        rank(interleave(lists), query, sort).forEach { collector.add(it) }
        return InfoItemsPage(collector, null)
    }

    override fun getPageInternal(page: Page): InfoItemsPage<InfoItem> = InfoItemsPage.emptyPage()

    companion object {
        /** Takes turns between add-ons so each one's best matches come first; drops repeats. */
        fun interleave(lists: List<List<MetaPreview>>): List<MetaPreview> {
            val seen = HashSet<String>()
            val out = ArrayList<MetaPreview>()
            val longest = lists.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) for (l in lists) {
                val m = l.getOrNull(i) ?: continue
                if (seen.add(m.type + ":" + m.id)) out += m
            }
            return out
        }

        fun rank(items: List<MetaPreview>, query: String, sort: String): List<MetaPreview> = when (sort) {
            "popular" -> items
            "newest" -> items.sortedByDescending { it.year ?: 0 }
            "rating" -> items.sortedByDescending { it.rating ?: 0.0 }
            "name" -> items.sortedBy { it.name.lowercase() }
            else -> items.sortedByDescending { matchScore(it.name, query) } // stable: ties keep add-on order
        }

        /** Exact title first, then titles starting with the query, then containing it. */
        private fun matchScore(name: String, query: String): Int {
            val n = name.lowercase().trim()
            val q = query.lowercase().trim()
            return when {
                n == q -> 3
                n.startsWith(q) -> 2
                q.split(' ').all { it in n } -> 1
                else -> 0
            }
        }
    }
}

// ---- series: a playlist of episodes ----

class TitleExtractor(
    service: StreamingService,
    linkHandler: ListLinkHandler,
    private val repo: AddonRepository
) : PlaylistExtractor(service, linkHandler) {
    private lateinit var meta: Meta

    override fun onFetchPage(downloader: Downloader) {
        val (type, id) = Links.split(this.id)
        meta = runBlocking { repo.meta(type, id) }
    }

    override fun getName(): String = meta.name
    override fun getThumbnailUrl(): String = meta.poster ?: meta.background ?: ""
    override fun getBannerUrl(): String = meta.background ?: ""
    override fun getUploaderUrl(): String = ""
    override fun getUploaderName(): String =
        listOfNotNull(meta.releaseInfo, meta.genres.take(3).joinToString(", ").ifEmpty { null }).joinToString(" · ")
    override fun getUploaderAvatarUrl(): String = ""
    override fun isUploaderVerified(): Boolean = false
    override fun getStreamCount(): Long = meta.videos.size.toLong().coerceAtLeast(1)

    override fun getInitialPage(): InfoItemsPage<org.schabi.newpipe.extractor.stream.StreamInfoItem> {
        val collector = StreamInfoItemsCollector(serviceId)
        if (meta.videos.isEmpty()) {
            collector.commit(EpisodeItem(meta, Video(meta.id, meta.name, 0, 0, meta.background, meta.description, null)))
        } else {
            meta.videos.forEach { collector.commit(EpisodeItem(meta, it)) }
        }
        return InfoItemsPage(collector, null)
    }

    override fun getPage(page: Page): InfoItemsPage<org.schabi.newpipe.extractor.stream.StreamInfoItem> =
        InfoItemsPage.emptyPage()
}

// ---- watching: sources from every add-on ----

class WatchExtractor(
    service: StreamingService,
    linkHandler: LinkHandler,
    private val repo: AddonRepository,
    private val context: Context
) : StreamExtractor(service, linkHandler) {
    /** Why torrent sources are left out, or null when they play. */
    private val torrentBlock: String? by lazy { TorrentSettings.blockedReason(context) }

    private fun playable(s: StreamSource) =
        s.kind == StreamSource.Kind.DIRECT || (s.kind == StreamSource.Kind.TORRENT && torrentBlock == null)

    private lateinit var type: String
    private lateinit var videoId: String
    private var meta: Meta? = null
    private var episode: Video? = null
    private var sources: List<StreamSource> = emptyList()
    private var subtitles: List<Subtitle> = emptyList()
    /** Every source, best first; the playable ones carry the label the player knows them by. */
    private var entries: List<SourceLists.Entry> = emptyList()

    override fun onFetchPage(downloader: Downloader) {
        val (t, v) = Links.split(id)
        type = t
        videoId = v
        runBlocking {
            // Requests run on their own scope: the page doesn't wait for the slowest add-on.
            // Whatever answers late still lands in the repository's cache for next time.
            val started = System.currentTimeMillis()
            val metaJob = BACKGROUND.async { findMeta() }
            val streamAddons = repo.addons().filter { it.serves("stream", type, videoId) }
            val streamJobs = streamAddons.map { addon ->
                BACKGROUND.async { addon to withTimeoutOrNull(STREAM_TIMEOUT_MS) { repo.streams(addon, type, videoId) }.orEmpty() }
            }
            val subsJob = BACKGROUND.async { runCatching { repo.subtitles(type, videoId) }.getOrElse { emptyList() } }
            // all answers, or the first playable answer plus a short grace for the others
            var firstPlayable: Long? = null
            while (streamJobs.any { it.isActive }) {
                val now = System.currentTimeMillis()
                if (firstPlayable == null && streamJobs.any { it.done()?.second?.any(::playable) == true }) firstPlayable = now
                if (firstPlayable != null && now - firstPlayable > STREAM_GRACE_MS) break
                if (now - started > STREAM_TIMEOUT_MS) break
                delay(50)
            }
            val byAddon = streamJobs.mapNotNull { it.done() }
            meta = withTimeoutOrNull(META_TIMEOUT_MS) { metaJob.await() }
            // subtitles: whatever has come by then, but at least a moment for them
            val subsBy = maxOf(started + SUBTITLE_WAIT_MS, System.currentTimeMillis() + 400)
            subtitles = withTimeoutOrNull((subsBy - System.currentTimeMillis()).coerceAtLeast(0)) { subsJob.await() }.orEmpty()
            sources = byAddon.flatMap { it.second }
            entries = buildEntries(byAddon)
            val pageUrl = url
            val pending = streamJobs.indices.filter { streamJobs[it].isActive }
            SourceLists.put(pageUrl, entries, pending.map { streamAddons[it].manifest.name })
            prefetchLikelyTorrent()
            // the slower add-ons: their sources join the Sources tab as they come
            if (pending.isNotEmpty()) BACKGROUND.launch {
                var shown = entries
                val waiting = pending.toMutableList()
                while (waiting.isNotEmpty()) {
                    kotlinx.coroutines.selects.select<Unit> {
                        waiting.forEach { i -> streamJobs[i].onAwait { } }
                    }
                    val done = waiting.filter { !streamJobs[it].isActive }
                    waiting.removeAll(done)
                    val late = buildEntries(done.mapNotNull { streamJobs[it].done() }, late = true)
                    shown = shown + late
                    SourceLists.put(pageUrl, shown, waiting.map { streamAddons[it].manifest.name })
                }
            }
        }
        episode = meta?.videos?.firstOrNull { it.id == videoId }
        if (sources.none { playable(it) }) {
            val torrents = sources.count { it.kind == StreamSource.Kind.TORRENT }
            throw ContentNotAvailableException(
                if (torrents > 0) "This title only has torrent sources ($torrents). $torrentBlock"
                else "None of your add-ons gave a source for this title. Add one under ${AddonService.NAME} → Add-ons."
            )
        }
    }

    /** Starts on the torrent the player will most likely open first, while the page shows. */
    private fun prefetchLikelyTorrent() {
        val first = entries.firstOrNull { it.label != null } ?: return
        val s = first.source
        if (s.kind == StreamSource.Kind.TORRENT) TorrentEngine.get(context).prefetch(s.infoHash!!, s.fileIdx, s.trackers)
    }

    /** The title's details; for an episode id (tt123:1:2) the series is looked up. */
    private suspend fun findMeta(): Meta? {
        var candidate = videoId
        repeat(3) {
            runCatching { return repo.meta(type, candidate) }
            if (!candidate.contains(':')) return null
            candidate = candidate.substringBeforeLast(':')
        }
        return null
    }

    override fun getName(): String {
        val m = meta ?: return videoId
        val ep = episode ?: return m.name
        return "${m.name} · ${ep.label}" + if (ep.title.isNotBlank()) " · ${ep.title}" else ""
    }

    override fun getThumbnailUrl(): String = episode?.thumbnail ?: meta?.background ?: meta?.poster ?: ""
    override fun getUploaderUrl(): String = ""
    override fun getUploaderName(): String {
        val m = meta ?: return AddonService.NAME
        return if (episode != null) m.name else listOfNotNull(m.releaseInfo, m.runtime).joinToString(" · ").ifEmpty { m.name }
    }
    override fun getUploaderAvatarUrl(): String = meta?.poster ?: ""

    override fun getDescription(): Description {
        val m = meta ?: return Description.EMPTY_DESCRIPTION
        val text = listOfNotNull(
            episode?.overview,
            m.description,
            m.genres.takeIf { it.isNotEmpty() }?.joinToString(" · "),
            m.rating?.let { "IMDb ★ $it" }
        ).joinToString("\n\n")
        return Description(text, Description.PLAIN_TEXT)
    }

    override fun getTextualUploadDate(): String? = episode?.released?.take(10) ?: meta?.releaseInfo
    override fun getLength(): Long = parseRuntime(meta?.runtime)

    /**
     * The sources in the order to try them; [late] ones (arrived after the title started) get
     * no player label: playing one reloads the title.
     */
    private fun buildEntries(byAddon: List<Pair<Addon, List<StreamSource>>>, late: Boolean = false): List<SourceLists.Entry> {
        val used = HashMap<String, Int>()
        val target = VideoStreamSelector.getDefaultResolutionHeight(context)
        val runtime = parseRuntime(meta?.runtime)
        val picked = SourceLists.preferred(url)
        // the user's own pick first, then the most promising: the player starts with the first
        return byAddon.flatMap { (addon, list) -> list.map { Triple(addon, it, score(it, target, runtime)) } }
            .sortedByDescending { (addon, s, score) ->
                if (picked != null && SourceLists.keyOf(addon.manifest.name, s) == picked) Double.MAX_VALUE else score
            }
            .map { (addon, s, score) ->
                val blocked = when (s.kind) {
                    StreamSource.Kind.DIRECT -> null
                    StreamSource.Kind.TORRENT -> torrentBlock
                    else -> "This kind of source opens outside the app and isn't supported yet."
                }
                val label = if (blocked != null || late) null else {
                    var l = (qualityOf(s)?.let { "${it}p" } ?: "Source") + " · " + s.addonName +
                        (sizeOf(s)?.let { " · $it" } ?: "") + (if (s.kind == StreamSource.Kind.TORRENT) " · P2P" else "")
                    val n = (used[l] ?: 0) + 1
                    used[l] = n
                    if (n > 1) l += " #$n"
                    l
                }
                SourceLists.Entry(
                    label = label, source = s, addonName = addon.manifest.name,
                    configureUrl = if (addon.manifest.configurable) addon.baseUrl + "/configure" else null,
                    quality = qualityOf(s), size = sizeOf(s), blocked = blocked, late = late,
                    score = if (blocked != null) Double.NEGATIVE_INFINITY else score
                )
            }
    }

    override fun getVideoStreams(): List<VideoStream> {
        val torrents = TorrentStreamServer.get(context)
        return entries.filter { it.label != null }
            .mapIndexed { i, e ->
                val s = e.source
                val label = e.label!!
                val torrent = s.kind == StreamSource.Kind.TORRENT
                val url = if (torrent) torrents.url(s.infoHash!!, s.fileIdx, s.trackers) else s.url!!
                val hls = !torrent && url.substringBefore('?').endsWith(".m3u8", true)
                val headers = if (torrent) mapOf(TorrentStreamServer.LOCAL_STREAM_HEADER to "1") else s.headers
                VideoStream.Builder()
                    .setId("addon-$i")
                    .setContent(url, true)
                    .setMediaFormat(formatOf(s.filename ?: url))
                    .setDeliveryMethod(if (hls) DeliveryMethod.HLS else DeliveryMethod.PROGRESSIVE_HTTP)
                    .setIsVideoOnly(false)
                    .setResolution(label)
                    .setRequestHeaders(headers.ifEmpty { null })
                    .build()
            }
    }

    override fun getAudioStreams(): List<AudioStream> = emptyList()
    override fun getVideoOnlyStreams(): List<VideoStream> = emptyList()
    override fun getStreamType(): StreamType = StreamType.VIDEO_STREAM

    override fun getSubtitlesDefault(): List<SubtitlesStream> {
        val all = sources.flatMap { it.subtitles } + subtitles
        return all.distinctBy { it.url }.mapIndexedNotNull { i, s ->
            runCatching {
                SubtitlesStream.Builder()
                    .setId("addon-sub-$i")
                    .setContent(s.url, true)
                    .setMediaFormat(if (s.url.substringBefore('?').endsWith(".vtt", true)) MediaFormat.VTT else MediaFormat.SRT)
                    .setLanguageCode(languageTag(s.lang))
                    .setAutoGenerated(false)
                    .build()
            }.getOrNull()
        }
    }

    /** For an episode: the episodes after it, so autoplay goes on to the next one. */
    override fun getRelatedItems(): MultiInfoItemsCollector? {
        val m = meta ?: return null
        val ep = episode ?: return null
        val index = m.videos.indexOf(ep)
        val collector = MultiInfoItemsCollector(serviceId)
        m.videos.drop(index + 1).take(20).forEach { collector.commit(EpisodeItem(m, it)) }
        return collector
    }

    companion object {
        private val QUALITY = Regex("""(?i)\b(2160|1440|1080|720|576|480|360|240)p\b|\b(4k|uhd)\b""")
        private val SIZE = Regex("""(?i)(\d+(?:[.,]\d+)?)\s?(GB|MB)\b""")

        fun qualityOf(s: StreamSource): Int? {
            val m = QUALITY.find(s.name + " " + s.title) ?: return null
            return m.groupValues[1].toIntOrNull() ?: 2160
        }

        private val SEEDERS = listOf(
            Regex("""👤\s*(\d+)"""), Regex("""🌱\s*(\d+)"""),
            Regex("""(?i)\bseed(?:er)?s?\s*[:=]?\s*(\d+)"""), Regex("""(?i)\bS\s*:\s*(\d+)""")
        )

        /** Seeders, when the add-on's text says (most torrent add-ons do, in one of these forms). */
        fun seedersOf(s: StreamSource): Int? {
            val text = s.name + "\n" + s.title
            return SEEDERS.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.toIntOrNull() }
        }

        private val LEECHERS = listOf(
            Regex("""⬇️?\s*(\d+)"""), Regex("""(?i)\bleech(?:er)?s?\s*[:=]?\s*(\d+)"""),
            Regex("""(?i)\bpeers?\s*[:=]?\s*(\d+)"""), Regex("""(?i)\bL\s*:\s*(\d+)""")
        )

        /** Leechers (downloaders, who also share), when the add-on's text says. */
        fun leechersOf(s: StreamSource): Int? {
            val text = s.name + "\n" + s.title
            return LEECHERS.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.toIntOrNull() }
        }

        private val SIZE_BYTES = Regex("""(?i)(\d+(?:[.,]\d+)?)\s*(GB|MB|GiB|MiB)""")

        private fun bytesOf(s: StreamSource): Long? = s.videoSize ?: SIZE_BYTES.find(s.title)?.let {
            val n = it.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@let null
            (n * if (it.groupValues[2].startsWith("G", true)) 1e9 else 1e6).toLong()
        }

        /**
         * How good a first pick a source is, from what any add-on can tell: the quality against
         * the user's default resolution, health (seeders), and a bitrate a phone can stream.
         * Direct links start at once, so they come before torrents.
         */
        fun score(s: StreamSource, targetHeight: Int?, runtimeSeconds: Long): Double {
            val target = (targetHeight ?: 2160).toDouble()
            val q = (qualityOf(s) ?: 720).toDouble()
            val quality = if (q <= target) 3 * Math.sqrt(q / target) else 1.0
            val direct = s.kind == StreamSource.Kind.DIRECT
            // a swarm's speed comes from its seeders; leechers share what they have too
            val health = if (direct) 3.0 else {
                val seeders = seedersOf(s)
                if (seeders == 0 && (leechersOf(s) ?: 0) == 0) -3.0 // nobody: it won't start
                else Math.log1p((seeders ?: 8) + 0.25 * (leechersOf(s) ?: 0))
            }
            val rate = bytesOf(s)?.takeIf { runtimeSeconds > 0 }?.let { it / runtimeSeconds.toDouble() / 1e6 } // MB/s
            val heavy = when {
                rate == null -> 0.0
                rate > 6 -> -4.0
                rate > 3 -> -2.0
                else -> 0.0
            }
            return 2 * quality + health + (if (direct) 4.0 else 0.0) + heavy
        }

        fun sizeOf(s: StreamSource): String? = s.videoSize?.let { bytes ->
            if (bytes >= 1_000_000_000) String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1e9)
            else "${bytes / 1_000_000} MB"
        } ?: SIZE.find(s.title)?.let { "${it.groupValues[1]} ${it.groupValues[2].uppercase()}" }

        fun formatOf(url: String): MediaFormat = when {
            url.substringBefore('?').endsWith(".webm", true) -> MediaFormat.WEBM
            else -> MediaFormat.MPEG_4 // the player sniffs the real container
        }

        /** Stremio uses ISO 639-2 codes (eng); the app wants a language tag. */
        fun languageTag(code: String): String {
            val locale = java.util.Locale.forLanguageTag(code)
            return if (locale.language.isNullOrEmpty()) "und" else locale.language
        }

        /** "14 min", "2h 10min", "130 min" to seconds; 0 when unknown. */
        fun parseRuntime(runtime: String?): Long {
            if (runtime == null) return 0
            val h = Regex("""(\d+)\s*h""").find(runtime)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            val m = Regex("""(\d+)\s*m""").find(runtime)?.groupValues?.get(1)?.toLongOrNull() ?: 0
            return h * 3600 + m * 60
        }
    }
}

/** The result of a finished request, or null while it runs (or when it failed). */
@OptIn(ExperimentalCoroutinesApi::class)
private fun <T> kotlinx.coroutines.Deferred<T>.done(): T? = if (isCompleted) runCatching { getCompleted() }.getOrNull() else null

/** Add-on requests that may outlive the page that asked (their answers go to the cache). */
private val BACKGROUND = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private const val STREAM_TIMEOUT_MS = 20_000L
/** After the first add-on with something playable answers, how long the others get. */
private const val STREAM_GRACE_MS = 1_500L
private const val META_TIMEOUT_MS = 8_000L
private const val SUBTITLE_WAIT_MS = 2_500L
