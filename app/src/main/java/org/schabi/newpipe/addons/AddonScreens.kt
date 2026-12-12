package org.schabi.newpipe.addons

import androidx.compose.foundation.shape.CircleShape
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.addons.service.AddonSearchExtractor
import org.schabi.newpipe.addons.service.AddonService
import org.schabi.newpipe.util.PicassoHelper
import org.schabi.newpipe.util.external_communication.ShareUtils

/*
 * The add-ons service's own pages (its tabs): Discover, Categories and Settings. Search uses
 * the app's search bar like every other service.
 */

/** What the pages ask of their host: open a title, or a whole catalogue. */
interface AddonNavigator {
    fun openTitle(m: MetaPreview)
    fun openWatched(url: String, title: String)
    fun openCatalog(kioskId: String)
}

private val BOTTOM_SPACE = 110.dp // room for the floating bottom bar
private val TOP_SPACE = 62.dp // room for the floating search pill

// ---- Discover ----

@Composable
fun DiscoverScreen(nav: AddonNavigator) {
    val context = LocalContext.current
    val repo = remember { AddonRepository.get(context) }
    val version by repo.changes.collectAsState()
    val addons by produceState<List<Addon>?>(null, version) { value = runCatching { repo.addons() }.getOrElse { emptyList() } }
    var removed by remember { mutableStateOf(0) }
    val recent by produceState<List<RecentItem>>(emptyList(), version, removed) { value = recentlyWatched(context) }
    val scope = rememberCoroutineScope()
    val list = addons ?: return Loading()
    val rows = remember(list) { kioskRows(list) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = TOP_SPACE, bottom = BOTTOM_SPACE)) {
        if (recent.isNotEmpty()) item(key = "recent") {
            RecentRow(recent, nav, onRemove = { r ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { NewPipeDatabase.getInstance(context).streamHistoryDAO().deleteStreamHistories(r.streamIds) }
                    }
                    removed++
                }
            })
        }
        // only add-ons with catalogues fill this page; without one it is as blank as other services' empty pages
        if (rows.isEmpty() && recent.isEmpty()) item {
            Empty(context.getString(R.string.empty_subscription_feed_subtitle),
                "Add an add-on with catalogues under Add-ons.", kaomoji = true)
        }
        items(rows, key = { it.kioskId }) { row -> CatalogRow(row, nav) }
    }
}

/** A catalogue row, named the way the service names its kiosks. */
data class KioskRow(val kioskId: String, val addon: Addon, val catalog: CatalogSpec)

fun kioskRows(addons: List<Addon>): List<KioskRow> {
    val out = LinkedHashMap<String, KioskRow>()
    for (a in addons) for (c in a.manifest.catalogs.filter { it.browsable }) {
        var name = "${c.name} · ${AddonService.typeLabel(c.type)}"
        if (name in out) name += " · ${a.manifest.name}"
        out[name] = KioskRow(name, a, c)
    }
    return out.values.toList()
}

@Composable
private fun CatalogRow(row: KioskRow, nav: AddonNavigator) {
    val context = LocalContext.current
    val repo = remember { AddonRepository.get(context) }
    val result by produceState<Result<List<MetaPreview>>?>(null, row.addon.transportUrl, row.catalog) {
        value = runCatching { repo.catalog(row.addon, row.catalog) }
    }
    val items = result?.getOrNull()
    if (result != null && items.isNullOrEmpty()) return // failed or empty rows are left out
    Column(Modifier.padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().clickable { nav.openCatalog(row.kioskId) }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(row.kioskId.substringBeforeLast(" · ${row.addon.manifest.name}"), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f, fill = false))
            Text("  ${row.addon.manifest.name}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "See all", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (items == null) {
                items(6) { PosterPlaceholder(110.dp) }
            } else {
                items(items, key = { it.type + it.id }) { m ->
                    val meta = m.copy(type = m.type.ifEmpty { row.catalog.type })
                    PosterCard(meta, 110.dp) { nav.openTitle(meta) }
                }
            }
        }
    }
}

data class RecentItem(val url: String, val title: String, val thumbnail: String?, val subtitle: String,
    /** Every watched stream of this title (all its episodes): removing it clears them all. */
    val streamIds: List<Long> = emptyList())

/** Add-on titles from the app's watch history, newest first, one per title. */
private suspend fun recentlyWatched(context: Context): List<RecentItem> = withContext(Dispatchers.IO) {
    runCatching {
        val watched = NewPipeDatabase.getInstance(context).streamHistoryDAO().history.blockingFirst()
            .map { it.streamEntity }
            .filter { it.serviceId == AddonService.SERVICE_ID }
        val byTitle = watched.groupBy { it.uploader.ifEmpty { it.url } }
        watched.distinctBy { it.uploader.ifEmpty { it.url } }
            .take(20)
            .map { e ->
                RecentItem(e.url, e.title, e.thumbnailUrl, e.uploader,
                    byTitle[e.uploader.ifEmpty { e.url }].orEmpty().map { it.uid }.distinct())
            }
    }.getOrElse { emptyList() }
}

@Composable
private fun RecentRow(items: List<RecentItem>, nav: AddonNavigator, onRemove: (RecentItem) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        Text("Continue watching", style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items, key = { it.url }) { r ->
                Column(Modifier.width(180.dp).clip(RoundedCornerShape(10.dp)).clickable { nav.openWatched(r.url, r.title) }) {
                    Box {
                        NetImage(r.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)), widthPx = 480)
                        // remove from Continue watching (its watch history)
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(28.dp).clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f)).clickable { onRemove(r) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, "Remove from Continue watching", Modifier.size(16.dp), tint = Color.White)
                        }
                    }
                    Text(r.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

// ---- Categories: type, genre and sort, across every add-on ----

private val SORTS = listOf("popular" to "Popular", "newest" to "Newest", "rating" to "Top rated", "name" to "A–Z")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(nav: AddonNavigator) {
    val context = LocalContext.current
    val repo = remember { AddonRepository.get(context) }
    val version by repo.changes.collectAsState()
    val addons by produceState<List<Addon>?>(null, version) { value = runCatching { repo.addons() }.getOrElse { emptyList() } }
    val list = addons ?: return Loading()

    // catalogues that can be filtered by genre, per type
    val byType = remember(list) {
        list.flatMap { a -> a.manifest.catalogs.filter { it.browsable && it.genres.isNotEmpty() }.map { a to it } }
            .groupBy { it.second.type }
    }
    if (byType.isEmpty()) return Empty("No categories", "None of your add-ons sorts its titles into genres.")
    var type by rememberSaveable { mutableStateOf(byType.keys.first()) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf("popular") }
    val catalogs = byType[type].orEmpty()
    val genres = remember(type, list) { catalogs.flatMap { it.second.genres }.distinct() }

    val results by produceState<List<MetaPreview>?>(null, type, genre, sort, version) {
        value = null
        val g = genre ?: return@produceState
        val lists = coroutineScope {
            catalogs.filter { g in it.second.genres }.map { (a, c) ->
                async { runCatching { repo.catalog(a, c, genre = g) }.getOrElse { emptyList() }.map { it.copy(type = it.type.ifEmpty { c.type }) } }
            }.awaitAll()
        }
        value = AddonSearchExtractor.rank(AddonSearchExtractor.interleave(lists), "", sort)
    }

    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = TOP_SPACE, bottom = BOTTOM_SPACE),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                ChipRow(byType.keys.map { it to AddonService.typeLabel(it) }, type) { type = it; genre = null }
                if (genre != null) {
                    ChipRow(listOf("" to "All genres") + listOf(genre!! to genre!!), genre!!) { if (it.isEmpty()) genre = null }
                    ChipRow(SORTS, sort) { sort = it }
                }
            }
        }
        if (genre == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    genres.forEach { g ->
                        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { genre = g }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(g, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        } else {
            val r = results
            if (r == null) {
                item(span = { GridItemSpan(maxLineSpan) }) { Loading() }
            } else if (r.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Empty("Nothing in $genre", "") }
            } else {
                items(r, key = { it.type + it.id }) { m -> PosterCard(m, null) { nav.openTitle(m) } }
            }
        }
    }
}

@Composable
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(options, key = { it.first }) { (key, label) ->
            FilterChip(selected = key == selected, onClick = { onSelect(key) }, label = { Text(label) })
        }
    }
}

// ---- Settings: the installed add-ons ----

/**
 * The Add-ons page: find add-ons in the lists your add-ons offer (Stremio's official and
 * community lists come with the built-in Cinemeta), add one from a link, and manage yours.
 */
@Composable
fun AddonsScreen(pendingInstall: String? = null, onPendingHandled: () -> Unit = {}) {
    val context = LocalContext.current
    val repo = remember { AddonRepository.get(context) }
    val scope = rememberCoroutineScope()
    val version by repo.changes.collectAsState()
    val addons by produceState<List<Addon>?>(null, version) { value = runCatching { repo.addons() }.getOrElse { emptyList() } }
    var query by rememberSaveable { mutableStateOf("") }
    var linkOpen by rememberSaveable { mutableStateOf(false) }
    var url by rememberSaveable { mutableStateOf("") }
    var installing by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<Addon?>(null) }
    val pending = installing ?: pendingInstall

    // the lists: one per add-on and list id, preferring its "all types" variant
    val lists = addons.orEmpty().flatMap { a ->
        a.manifest.addonCatalogs.groupBy { it.id }.values.map { same -> a to (same.firstOrNull { it.type == "all" } ?: same.first()) }
    }
    var tab by rememberSaveable { mutableStateOf(INSTALLED) }
    val chosen = lists.firstOrNull { (a, l) -> listKey(a, l) == tab }
    val listed by produceState<Result<List<ListedAddon>>?>(null, chosen?.let { listKey(it.first, it.second) }) {
        value = null
        value = chosen?.let { (a, l) -> runCatching { repo.addonList(a, l) } }
    }
    val installedIds = addons.orEmpty().map { it.manifest.id }.toSet()
    fun matches(m: Manifest) = query.isBlank() || listOf(m.name, m.description, m.types.joinToString(" ")).any {
        it.contains(query.trim(), ignoreCase = true)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = TOP_SPACE, bottom = BOTTOM_SPACE),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Find add-ons") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent))
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(onClick = { linkOpen = !linkOpen }) { Icon(Icons.Rounded.Link, "Add from a link") }
            }
        }
        if (linkOpen) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp)) {
                Text("Add from a link", style = MaterialTheme.typography.titleMedium)
                Text("Paste the add-on's address, usually ending in manifest.json. Install links (stremio://) " +
                    "open here too. Add-ons are run by other people: add only ones you trust.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(url, { url = it }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("https://…/manifest.json") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (url.isNotBlank()) installing = url }),
                        shape = RoundedCornerShape(10.dp),
                        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent))
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = { installing = url }, enabled = url.isNotBlank()) { Text("Add") }
                }
            }
        }
        item {
            ChipRow(listOf(INSTALLED to "Yours" + (addons?.let { " · ${it.size}" } ?: "")) +
                lists.map { (a, l) -> listKey(a, l) to (l.name + if (lists.count { it.second.name == l.name } > 1) " · ${a.manifest.name}" else "") },
                tab) { tab = it }
        }
        if (chosen == null) {
            val list = addons
            if (list == null) item { Loading() }
            else items(list.filter { matches(it.manifest) }, key = { it.transportUrl }) { a ->
                AddonRow(a.manifest, a.builtIn) {
                    if (a.manifest.configurable) {
                        TextButton(onClick = { ShareUtils.openUrlInBrowser(context, a.baseUrl + "/configure", false) }) { Text("Configure") }
                    }
                    TextButton(onClick = { removing = a }) { Text("Remove") }
                }
            }
        } else {
            val r = listed
            when {
                r == null -> item { Loading() }
                r.isFailure -> item { Empty("Couldn't load this list", r.exceptionOrNull()?.message ?: "") }
                else -> {
                    val shown = r.getOrThrow().filter { matches(it.manifest) }
                    if (shown.isEmpty()) item { Empty("Nothing found", "No add-on in this list matches.") }
                    items(shown, key = { it.transportUrl }) { l ->
                        AddonRow(l.manifest, false) {
                            when {
                                l.manifest.id in installedIds -> TextButton(onClick = {}, enabled = false) { Text("Added") }
                                l.manifest.configurationRequired -> TextButton(onClick = {
                                    ShareUtils.openUrlInBrowser(context, l.transportUrl.removeSuffix("/manifest.json") + "/configure", false)
                                }) { Text("Configure") }
                                else -> TextButton(onClick = { installing = l.transportUrl }) { Text("Add") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pending != null) {
        InstallDialog(pending) { installing = null; onPendingHandled() }
    }
    removing?.let { a ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${a.manifest.name}?") },
            text = { Text(if (a.builtIn) "It's built in: to get it back later, add it by its address." else "You can add it again later.") },
            confirmButton = {
                TextButton(onClick = { removing = null; scope.launch { repo.remove(a) } }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}

private const val INSTALLED = "installed"

private fun listKey(a: Addon, l: AddonListSpec) = a.manifest.id + "/" + l.id

@Composable
private fun AddonRow(m: Manifest, builtIn: Boolean, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp)) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Extension, null, tint = MaterialTheme.colorScheme.primary)
            if (m.logo != null) NetImage(m.logo, Modifier.fillMaxSize(), ContentScale.Fit, transparent = true)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.titleMedium)
            Text(listOfNotNull("v" + m.version, "built in".takeIf { builtIn }, provides(m)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (m.description.isNotBlank()) {
                Text(m.description, style = MaterialTheme.typography.bodySmall, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
            Row(Modifier.padding(top = 6.dp)) { actions() }
        }
    }
}

fun provides(m: Manifest): String = m.resources.map { it.name }.distinct().joinToString(", ") { r ->
    when (r) {
        "catalog" -> "catalogues"; "meta" -> "details"; "stream" -> "sources"; "subtitles" -> "subtitles"
        "addon_catalog" -> "add-on lists"; else -> r
    }
}

@Composable
private fun InstallDialog(input: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { AddonRepository.get(context) }
    val scope = rememberCoroutineScope()
    val preview by produceState<Result<Manifest>?>(null, input) {
        value = runCatching { repo.fetchManifest(repo.normalize(input)) }
    }
    var busy by remember { mutableStateOf(false) }
    val m = preview?.getOrNull()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(m?.let { "Add ${it.name}?" } ?: "Add add-on") },
        text = {
            val p = preview
            when {
                p == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp)); Text("Asking the add-on…")
                }
                m == null -> Text(p.exceptionOrNull()?.message ?: "Couldn't reach this add-on.")
                else -> Column {
                    if (m.description.isNotBlank()) Text(m.description)
                    Text("Gives: ${provides(m)} for ${m.types.joinToString(", ") { AddonService.typeLabel(it) }}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                    if (m.configurationRequired) {
                        Text("It must be configured first. Open its settings page, then use the install link it gives you.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (m != null && m.configurationRequired) {
                TextButton(onClick = {
                    ShareUtils.openUrlInBrowser(context, repo.normalize(input).removeSuffix("/manifest.json") + "/configure", false)
                    onDone()
                }) { Text("Configure") }
            } else {
                TextButton(enabled = m != null && !busy, onClick = {
                    busy = true
                    scope.launch {
                        val r = runCatching { repo.install(input) }
                        busy = false
                        onDone()
                        Toast.makeText(context, r.fold({ "${it.manifest.name} added" }, { it.message ?: "Couldn't add it" }),
                            Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Add") }
            }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } }
    )
}

// ---- shared bits ----

@Composable
private fun PosterCard(m: MetaPreview, width: Dp?, onClick: () -> Unit) {
    val base = if (width != null) Modifier.width(if (m.landscape) width * 1.6f else width) else Modifier.fillMaxWidth()
    Column(base.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)) {
        NetImage(m.poster, Modifier.fillMaxWidth().aspectRatio(if (m.landscape) 16f / 9f else 2f / 3f).clip(RoundedCornerShape(10.dp)))
        Text(m.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun PosterPlaceholder(width: Dp) {
    Box(Modifier.width(width).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh))
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(42.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
private fun Empty(title: String, body: String, kaomoji: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 42.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (kaomoji) Text("¯\\_(ツ)_/¯", style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A web image through the app's Picasso (its cache and image settings). */
@Composable
private fun NetImage(
    url: String?, modifier: Modifier, scale: ContentScale = ContentScale.Crop, widthPx: Int = 360, transparent: Boolean = false
) {
    val bitmap by produceState<ImageBitmap?>(null, url) {
        if (url.isNullOrBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { PicassoHelper.loadOrigin(url).resize(widthPx, 0).onlyScaleDown().get()?.asImageBitmap() }.getOrNull()
        }
    }
    Box(if (transparent) modifier else modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = scale) }
    }
}
