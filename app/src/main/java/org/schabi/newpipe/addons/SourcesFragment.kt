package org.schabi.newpipe.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.addons.service.SourceLists
import org.schabi.newpipe.fragments.detail.VideoDetailFragment
import org.schabi.newpipe.ui.theme.AppTheme
import org.schabi.newpipe.util.external_communication.ShareUtils

/**
 * The video page's Sources tab for add-on titles: every source every add-on gave, grouped by
 * add-on, with what each add-on says about it. Built only from the add-on protocol, so it looks
 * the same whatever the add-on; an add-on with settings gets a Configure link on its group.
 */
class SourcesFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val url = requireArguments().getString(ARG_URL).orEmpty()
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppTheme(requireContext()) {
                    Surface(color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
                        SourcesList(url) { parentFragment as? VideoDetailFragment }
                    }
                }
            }
        }
    }

    companion object {
        private const val ARG_URL = "url"

        @JvmStatic
        fun newInstance(url: String) = SourcesFragment().apply { arguments = Bundle().apply { putString(ARG_URL, url) } }
    }
}

private const val ALL = "all"
private const val BEST = "best"
/** How many the Recommended filter shows. */
private const val BEST_COUNT = 5
private const val DIRECT = "direct"
private const val P2P = "p2p"

private fun bucket(q: Int?): String = when {
    q == null -> "Other"
    q >= 2160 -> "4K"
    q >= 1080 -> "1080p"
    q >= 720 -> "720p"
    else -> "SD"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesList(url: String, page: () -> VideoDetailFragment?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // live: slower add-ons' sources join as they answer
    val state by SourceLists.flow(url).collectAsState()
    val entries = state.entries
    var playing by remember { mutableStateOf<String?>(null) }
    var waitingFor by remember { mutableStateOf<String?>(null) }
    // only while the tab is on screen
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(url, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                playing = page()?.playingSourceLabel()
                delay(1500)
            }
        }
    }
    var filter by rememberSaveable { mutableStateOf(BEST) }
    // the best picks across every add-on, late ones included, by speed (seeders, leechers),
    // quality and size: the first is what the player starts with
    val best = entries.filter { it.blocked == null }.sortedByDescending { it.score }.take(BEST_COUNT)
    val recommended = best.firstOrNull()?.key

    fun pick(e: SourceLists.Entry) {
        if (e.blocked != null) {
            Toast.makeText(context, e.blocked, Toast.LENGTH_LONG).show()
            return
        }
        val p = page() ?: return
        SourceLists.prefer(url, e.key) // also the first pick when the title is opened again
        val label = e.label
        if (label == null) {
            // arrived after the title started: the player doesn't have it, so load the title
            // again (instant, from the add-ons' cache) with this source first
            waitingFor = e.key
            p.reloadAndPlay()
            return
        }
        if (p.playSource(label)) return
        // not playing yet: start the player, then switch to this source once it knows them
        waitingFor = e.key
        p.startPlayer()
        scope.launch {
            repeat(60) {
                delay(250)
                if (page()?.playSource(label) == true) { waitingFor = null; return@launch }
            }
            waitingFor = null
        }
    }

    val buckets = entries.map { bucket(it.quality) }.distinct()
    val kinds = entries.map { it.source.kind == StreamSource.Kind.TORRENT }.distinct()
    val filters = buildList {
        if (best.isNotEmpty()) add(BEST to "Recommended")
        add(ALL to "All · ${entries.size}")
        if (buckets.size > 1) buckets.forEach { add(it to it) }
        if (kinds.size > 1) { add(DIRECT to "Direct"); add(P2P to "P2P") }
    }
    val shown = if (filter == BEST && best.isNotEmpty()) best else entries.filter {
        when (filter) {
            ALL, BEST -> true
            DIRECT -> it.source.kind != StreamSource.Kind.TORRENT
            P2P -> it.source.kind == StreamSource.Kind.TORRENT
            else -> bucket(it.quality) == filter
        }
    }
    // grouped by add-on, in the order of each add-on's best source; Recommended in rank order
    val groups = if (filter == BEST && best.isNotEmpty()) mapOf("Recommended for you" to shown)
        else shown.groupBy { it.addonName }

    LazyColumn(
        Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection()),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (state.waitingFor.isNotEmpty()) item(key = "waiting") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Still asking " + state.waitingFor.joinToString(", ") + "…",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (entries.isEmpty() && state.waitingFor.isEmpty()) {
            item {
                Text("No sources", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
        }
        if (filters.size > 1) item {
            // wrapped, not a sideways strip: sideways swipes here turn the page's tabs
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { (key, text) ->
                    FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(text) })
                }
            }
        }
        groups.forEach { (addon, list) ->
            item(key = "h-$addon") {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(addon, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f))
                    Text("${list.size}", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    list.first().configureUrl?.takeIf { filter != BEST }?.let { configure ->
                        TextButton(onClick = { ShareUtils.openUrlInBrowser(context, configure, false) }) {
                            Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Configure")
                        }
                    }
                }
            }
            itemsIndexed(list, key = { i, e -> e.key + "#" + i }) { _, e ->
                SourceRow(e, playing = e.label != null && e.label == playing, waiting = e.key == waitingFor,
                    recommended = e.key == recommended) { pick(e) }
            }
        }
    }
}

@Composable
private fun SourceRow(e: SourceLists.Entry, playing: Boolean, waiting: Boolean, recommended: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val torrent = e.source.kind == StreamSource.Kind.TORRENT
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (playing) colors.secondaryContainer else colors.surfaceContainerLow)
            .clickable(onClick = onClick)
            .alpha(if (e.blocked != null) 0.55f else 1f)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier.widthIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
                .background(if (playing) colors.primary else colors.surfaceContainerHighest)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(bucket(e.quality), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                color = if (playing) colors.onPrimary else colors.onSurface)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // what the add-on calls the source, then what it says about it, as it wrote it
            Text(e.source.name.replace('\n', ' ').trim(), style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = e.source.title.trim().ifEmpty { e.source.filename.orEmpty() }
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            Text(
                listOfNotNull(if (torrent) "P2P" else "Direct", e.size, "Recommended".takeIf { recommended }).joinToString(" · ") +
                    when {
                        playing -> " · Playing"
                        waiting -> " · Starting…"
                        else -> ""
                    },
                style = MaterialTheme.typography.labelSmall, color = if (playing) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            e.blocked?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = colors.error, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            when {
                playing -> Icons.Rounded.GraphicEq
                torrent -> Icons.Rounded.Hub
                else -> Icons.Rounded.Cloud
            },
            contentDescription = if (torrent) "P2P" else "Direct",
            tint = if (playing) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
