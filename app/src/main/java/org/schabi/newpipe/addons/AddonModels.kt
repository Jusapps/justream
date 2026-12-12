package org.schabi.newpipe.addons

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.json.JSONArray
import org.json.JSONObject

/*
 * The Stremio add-on protocol (https://github.com/Stremio/stremio-addon-sdk/tree/master/docs):
 * an add-on is a web address serving manifest.json plus catalog, meta, stream and subtitles
 * resources as JSON. The app is only a client: it ships no add-ons that serve streams.
 */

data class ResourceSpec(val name: String, val types: List<String>?, val idPrefixes: List<String>?)

data class ExtraSpec(val name: String, val isRequired: Boolean, val options: List<String> = emptyList())

data class CatalogSpec(val type: String, val id: String, val name: String, val extra: List<ExtraSpec>) {
    val searchable get() = extra.any { it.name == "search" }

    /** Catalogs that need an argument (search only, a required genre) can't be browsed. */
    val browsable get() = extra.none { it.isRequired }

    /** Genres this catalogue can be filtered by, when the filter is optional. */
    val genres: List<String> get() = extra.firstOrNull { it.name == "genre" && !it.isRequired }?.options.orEmpty()

    val pageable get() = extra.any { it.name == "skip" }
}

data class AddonListSpec(val type: String, val id: String, val name: String)

/** An add-on offered in an add-on list, not installed. */
data class ListedAddon(val transportUrl: String, val manifest: Manifest)

data class Manifest(
    val id: String,
    val version: String,
    val name: String,
    val description: String,
    val logo: String?,
    val types: List<String>,
    val idPrefixes: List<String>?,
    val resources: List<ResourceSpec>,
    val catalogs: List<CatalogSpec>,
    /** Lists of other add-ons this one offers (Stremio's "addon_catalog" resource). */
    val addonCatalogs: List<AddonListSpec>,
    val configurable: Boolean,
    val configurationRequired: Boolean
) {
    companion object {
        fun parse(o: JSONObject): Manifest {
            val types = o.optJSONArray("types").strings()
            val prefixes = o.optJSONArray("idPrefixes")?.strings()
            val resources = o.optJSONArray("resources").map { item ->
                when (item) {
                    is String -> ResourceSpec(item, null, null)
                    is JSONObject -> ResourceSpec(
                        item.getString("name"),
                        item.optJSONArray("types")?.strings(),
                        item.optJSONArray("idPrefixes")?.strings()
                    )
                    else -> null
                }
            }
            val catalogs = o.optJSONArray("catalogs").map { item ->
                (item as? JSONObject)?.let { c ->
                    val extra = c.optJSONArray("extra").map { e ->
                        (e as? JSONObject)?.let { ExtraSpec(it.getString("name"), it.optBoolean("isRequired"), it.optJSONArray("options").strings()) }
                    }.toMutableList()
                    // the older form: extraSupported / extraRequired lists of names
                    val required = c.optJSONArray("extraRequired").strings()
                    c.optJSONArray("extraSupported").strings().forEach { name ->
                        if (extra.none { it.name == name }) extra += ExtraSpec(name, name in required)
                    }
                    CatalogSpec(c.getString("type"), c.getString("id"), c.optString("name", c.getString("id")), extra)
                }
            }
            val addonCatalogs = o.optJSONArray("addonCatalogs").map { item ->
                (item as? JSONObject)?.let { c ->
                    AddonListSpec(c.getString("type"), c.getString("id"), c.optString("name", c.getString("id")))
                }
            }
            val hints = o.optJSONObject("behaviorHints")
            return Manifest(
                id = o.getString("id"),
                version = o.optString("version"),
                name = o.getString("name"),
                description = o.optString("description"),
                logo = o.optStringOrNull("logo"),
                types = types,
                idPrefixes = prefixes,
                resources = resources,
                catalogs = catalogs,
                addonCatalogs = addonCatalogs,
                configurable = hints?.optBoolean("configurable") == true,
                configurationRequired = hints?.optBoolean("configurationRequired") == true
            )
        }
    }
}

/** An installed add-on. [transportUrl] may carry the user's settings or keys: never log it. */
data class Addon(val transportUrl: String, val manifest: Manifest, val builtIn: Boolean) {
    val baseUrl: String get() = transportUrl.removeSuffix("/manifest.json")

    fun serves(resource: String, type: String, id: String?): Boolean {
        val spec = manifest.resources.firstOrNull { it.name == resource } ?: return false
        val types = spec.types ?: manifest.types
        if (type !in types) return false
        val prefixes = spec.idPrefixes ?: manifest.idPrefixes
        return id == null || prefixes == null || prefixes.any { id.startsWith(it) }
    }
}

data class MetaPreview(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val landscape: Boolean,
    val releaseInfo: String?,
    val rating: Double? = null,
    val description: String? = null
) {
    /** The first year in releaseInfo ("2008-2013" gives 2008), for sorting. */
    val year: Int? get() = releaseInfo?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }

    companion object {
        fun parse(o: JSONObject) = MetaPreview(
            id = o.getString("id"),
            type = o.optString("type"),
            name = o.optString("name"),
            poster = o.optStringOrNull("poster"),
            landscape = o.optString("posterShape") == "landscape",
            releaseInfo = o.optStringOrNull("releaseInfo") ?: o.optStringOrNull("year"),
            rating = o.optStringOrNull("imdbRating")?.toDoubleOrNull(),
            description = o.optStringOrNull("description")
        )
    }
}

data class Video(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val thumbnail: String?,
    val overview: String?,
    val released: String?
) {
    val label: String get() = if (season > 0 || episode > 0) "S$season · E$episode" else title
}

data class Meta(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val description: String?,
    val releaseInfo: String?,
    val runtime: String?,
    val rating: String?,
    val genres: List<String>,
    val trailerYtId: String?,
    val videos: List<Video>
) {
    companion object {
        fun parse(o: JSONObject): Meta {
            val videos = o.optJSONArray("videos").map { v ->
                (v as? JSONObject)?.let {
                    Video(
                        id = it.getString("id"),
                        title = it.optStringOrNull("name") ?: it.optStringOrNull("title") ?: "",
                        season = it.optInt("season", 0),
                        episode = it.optInt("episode", it.optInt("number", 0)),
                        thumbnail = it.optStringOrNull("thumbnail"),
                        overview = it.optStringOrNull("overview") ?: it.optStringOrNull("description"),
                        released = it.optStringOrNull("released")
                    )
                }
            }.sortedWith(compareBy({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.episode }))
            val trailer = o.optJSONArray("trailerStreams").map { (it as? JSONObject)?.optStringOrNull("ytId") }
                .firstOrNull()
                ?: o.optJSONArray("trailers").map { t ->
                    (t as? JSONObject)?.takeIf { it.optString("type", "Trailer") == "Trailer" }?.optStringOrNull("source")
                }.firstOrNull()
            return Meta(
                id = o.getString("id"),
                type = o.optString("type"),
                name = o.optString("name"),
                poster = o.optStringOrNull("poster"),
                background = o.optStringOrNull("background"),
                description = o.optStringOrNull("description"),
                releaseInfo = o.optStringOrNull("releaseInfo") ?: o.optStringOrNull("year"),
                runtime = o.optStringOrNull("runtime"),
                rating = o.optStringOrNull("imdbRating"),
                genres = o.optJSONArray("genres").strings().ifEmpty { o.optJSONArray("genre").strings() },
                trailerYtId = trailer,
                videos = videos
            )
        }
    }
}

@Parcelize
data class Subtitle(val url: String, val lang: String) : Parcelable {
    companion object {
        fun parse(o: JSONObject): Subtitle? {
            val url = o.optStringOrNull("url") ?: return null
            return Subtitle(url, o.optStringOrNull("lang") ?: "und")
        }
    }
}

/** One playable source from an add-on's stream resource. */
data class StreamSource(
    val addonName: String,
    val name: String,
    val title: String,
    val url: String?,
    val infoHash: String?,
    val fileIdx: Int?,
    val ytId: String?,
    val externalUrl: String?,
    val trackers: List<String>,
    val headers: Map<String, String>,
    val subtitles: List<Subtitle>,
    val filename: String?,
    /** behaviorHints.videoSize, in bytes. */
    val videoSize: Long? = null
) {
    enum class Kind { DIRECT, TORRENT, YOUTUBE, WEB, UNKNOWN }

    val kind: Kind
        get() = when {
            url != null -> Kind.DIRECT
            infoHash != null -> Kind.TORRENT
            ytId != null -> Kind.YOUTUBE
            externalUrl != null -> Kind.WEB
            else -> Kind.UNKNOWN
        }

    companion object {
        fun parse(addonName: String, o: JSONObject): StreamSource {
            val hints = o.optJSONObject("behaviorHints")
            val headers = mutableMapOf<String, String>()
            hints?.optJSONObject("proxyHeaders")?.optJSONObject("request")?.let { h ->
                h.keys().forEach { k -> headers[k] = h.optString(k) }
            }
            return StreamSource(
                addonName = addonName,
                name = o.optStringOrNull("name") ?: addonName,
                title = o.optStringOrNull("title") ?: o.optStringOrNull("description") ?: "",
                url = o.optStringOrNull("url"),
                infoHash = o.optStringOrNull("infoHash")?.lowercase(),
                fileIdx = if (o.has("fileIdx") && !o.isNull("fileIdx")) o.optInt("fileIdx") else null,
                ytId = o.optStringOrNull("ytId"),
                externalUrl = o.optStringOrNull("externalUrl"),
                trackers = o.optJSONArray("sources").strings()
                    .map { it.removePrefix("tracker:") }.filter { !it.startsWith("dht:") },
                headers = headers,
                subtitles = o.optJSONArray("subtitles").map { (it as? JSONObject)?.let(Subtitle::parse) },
                filename = hints?.optStringOrNull("filename"),
                videoSize = hints?.optLong("videoSize")?.takeIf { it > 0 }
            )
        }
    }
}

internal fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

internal fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }

internal fun <T> JSONArray?.map(transform: (Any?) -> T?): List<T> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { transform(opt(it)) }
