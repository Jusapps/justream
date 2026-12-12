package org.schabi.newpipe.addons.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.schabi.newpipe.addons.StreamSource

/**
 * The sources found for the titles opened lately, for the video page's Sources tab. The
 * player only knows the sources that had arrived when the title started, by [Entry.label];
 * the tab shows the rest too, including what slower add-ons send afterwards.
 */
object SourceLists {
    data class Entry(
        /** What the player calls it (its quality label), or null when the player doesn't have it. */
        val label: String?,
        val source: StreamSource,
        val addonName: String,
        /** The add-on's own settings page, when it has one. */
        val configureUrl: String?,
        val quality: Int?,
        val size: String?,
        /** Why it can't play right now. */
        val blocked: String?,
        /** Arrived after the title started: playing it reloads the title. */
        val late: Boolean = false,
        /** How good a pick it is (quality, seeders and leechers, size): higher is better. */
        val score: Double = 0.0
    ) {
        /** The same source on every load of the title. */
        val key: String get() = keyOf(addonName, source)
    }

    data class State(val entries: List<Entry>, val waitingFor: List<String>)

    fun keyOf(addonName: String, s: StreamSource): String =
        listOf(addonName, s.infoHash, s.fileIdx?.toString(), s.url, s.name, s.title).joinToString("|")

    private const val KEEP = 16
    private val lists = object : LinkedHashMap<String, MutableStateFlow<State>>(KEEP, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableStateFlow<State>>) = size > KEEP
    }
    private val preferred = HashMap<String, String>()

    @Synchronized
    fun flow(url: String): StateFlow<State> = lists.getOrPut(url) { MutableStateFlow(State(emptyList(), emptyList())) }

    fun put(url: String, entries: List<Entry>, waitingFor: List<String>) {
        (flow(url) as MutableStateFlow).value = State(entries, waitingFor)
    }

    fun get(url: String): List<Entry>? = flow(url).value.entries.ifEmpty { null }

    /** The source the user picked for this title: it goes first when the title loads again. */
    @Synchronized fun prefer(url: String, key: String) { preferred[url] = key }
    @Synchronized fun preferred(url: String): String? = preferred[url]
}
