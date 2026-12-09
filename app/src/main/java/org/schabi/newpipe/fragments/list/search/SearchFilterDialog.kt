package org.schabi.newpipe.fragments.list.search

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceManager
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.filter.FilterGroup
import org.schabi.newpipe.extractor.search.filter.FilterItem
import org.schabi.newpipe.fragments.list.search.filter.SearchFilterFallback
import org.schabi.newpipe.util.ServiceHelper
import org.schabi.newpipe.util.ThemeHelper

class SearchFilterDialog : DialogFragment() {

    interface Callback {
        fun onSearchFilterSelected(
            serviceId: Int,
            contentFilterId: Int,
            sortFilterIds: ArrayList<Int>
        )
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return Dialog(requireContext(), theme)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val serviceIds = requireArguments().getIntegerArrayList(ARG_SERVICE_IDS) ?: arrayListOf()
        val selectedServiceId = requireArguments().getInt(ARG_SELECTED_SERVICE_ID)
        val selectedContentFilterId = requireArguments().getInt(ARG_SELECTED_CONTENT_FILTER_ID)
        val selectedSortFilterIds = requireArguments()
            .getIntegerArrayList(ARG_SELECTED_SORT_FILTER_IDS) ?: arrayListOf()
        val searchQuery = requireArguments().getString(ARG_SEARCH_QUERY).orEmpty()
        val callback = parentFragment as? Callback ?: activity as? Callback
        val context = requireContext()

        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                SearchFilterTheme(context) {
                    FilterCard(
                        serviceIds = serviceIds,
                        initialServiceId = selectedServiceId,
                        initialContentFilterId = selectedContentFilterId,
                        initialSortFilterIds = selectedSortFilterIds,
                        searchQuery = searchQuery,
                        context = context,
                        onApply = { serviceId, contentFilterId, sortFilterIds ->
                            callback?.onSearchFilterSelected(
                                serviceId,
                                contentFilterId,
                                ArrayList(sortFilterIds)
                            )
                            dismiss()
                        },
                        onDismiss = { dismiss() }
                    )
                }
            }
        }
    }

    companion object {
        const val TAG = "SearchFilterDialog"
        const val YOUTUBE_MUSIC_SERVICE_ID = -100
        const val YOUTUBE_MUSIC_SERVICE_NAME = "YouTube Music"
        private const val ARG_SERVICE_IDS = "service_ids"
        private const val ARG_SELECTED_SERVICE_ID = "selected_service_id"
        private const val ARG_SELECTED_CONTENT_FILTER_ID = "selected_content_filter_id"
        private const val ARG_SELECTED_SORT_FILTER_IDS = "selected_sort_filter_ids"
        private const val ARG_SEARCH_QUERY = "search_query"

        @JvmStatic
        fun newInstance(
            serviceIds: ArrayList<Int>,
            selectedServiceId: Int,
            selectedContentFilterId: Int,
            selectedSortFilterIds: ArrayList<Int>,
            searchQuery: String
        ): SearchFilterDialog {
            return SearchFilterDialog().apply {
                arguments = Bundle().apply {
                    putIntegerArrayList(ARG_SERVICE_IDS, serviceIds)
                    putInt(ARG_SELECTED_SERVICE_ID, selectedServiceId)
                    putInt(ARG_SELECTED_CONTENT_FILTER_ID, selectedContentFilterId)
                    putIntegerArrayList(ARG_SELECTED_SORT_FILTER_IDS, selectedSortFilterIds)
                    putString(ARG_SEARCH_QUERY, searchQuery)
                }
            }
        }
    }
}

@Composable
private fun SearchFilterTheme(
    context: Context,
    content: @Composable () -> Unit
) = org.schabi.newpipe.ui.theme.PlaYtTheme(context, content)

private data class FilterUiState(
    val serviceId: Int,
    val contentFilters: List<FilterItem>,
    val selectedContentFilterId: Int,
    val sortGroups: List<FilterGroup>,
    val selectedSortFilterIds: Set<Int>
)

private data class PersistedFilterSelection(
    val contentFilterId: Int,
    val sortFilterIds: Set<Int>
)

private fun getPersistedFilterSelection(
    context: Context,
    serviceId: Int
): PersistedFilterSelection {
    return PersistedFilterSelection(
        contentFilterId = SearchFragment.getPersistedSearchContentFilterId(context, serviceId, -1),
        sortFilterIds = SearchFragment.getPersistedSearchSortFilterIds(context, serviceId).toSet()
    )
}

private fun createState(
    serviceId: Int,
    selectedContentFilterId: Int,
    selectedSortFilterIds: Set<Int>
): FilterUiState {
    val actualServiceId = resolveActualServiceId(serviceId)
    val service = NewPipe.getService(actualServiceId)
    val contentFilters = SearchFilterFallback.contentFilterGroups(
        service.searchQHFactory.availableContentFilter
    )
        .flatMap { it.filterItems.asList() }
        .filter {
            when {
                isYouTubeMusicService(serviceId) -> isYouTubeMusicFilter(it)
                actualServiceId == ServiceList.YouTube.serviceId -> !isYouTubeMusicFilter(it)
                else -> true
            }
        }
    val fallbackContentFilterId = contentFilters.firstOrNull()?.identifier ?: -1
    val currentContentFilterId = contentFilters.firstOrNull {
        it.identifier == selectedContentFilterId
    }?.identifier ?: fallbackContentFilterId
    val sortGroups = service.searchQHFactory
        .getContentFilterSortFilterVariant(currentContentFilterId)
        ?.filterGroups
        ?.toList()
        ?: emptyList()
    return FilterUiState(
        serviceId = serviceId,
        contentFilters = contentFilters,
        selectedContentFilterId = currentContentFilterId,
        sortGroups = sortGroups,
        selectedSortFilterIds = normalizeSortSelection(sortGroups, selectedSortFilterIds)
    )
}

private fun normalizeSortSelection(
    sortGroups: List<FilterGroup>,
    selectedSortFilterIds: Set<Int>
): Set<Int> {
    val validIds = sortGroups.flatMap { it.filterItems.asList() }.map { it.identifier }.toSet()
    val normalized = selectedSortFilterIds.filterTo(mutableSetOf()) { validIds.contains(it) }
    sortGroups.filter { it.onlyOneCheckable && it.filterItems.isNotEmpty() }.forEach { group ->
        val selected = group.filterItems.firstOrNull { normalized.contains(it.identifier) }
        if (selected == null) {
            normalized.add(group.filterItems.first().identifier)
        } else {
            group.filterItems.filter { it.identifier != selected.identifier }.forEach {
                normalized.remove(it.identifier)
            }
        }
    }
    return normalized
}

private fun resetSortSelection(sortGroups: List<FilterGroup>): Set<Int> {
    val reset = mutableSetOf<Int>()
    sortGroups.filter { it.onlyOneCheckable && it.filterItems.isNotEmpty() }.forEach { group ->
        reset.add(group.filterItems.first().identifier)
    }
    return reset
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterCard(
    serviceIds: List<Int>,
    initialServiceId: Int,
    initialContentFilterId: Int,
    initialSortFilterIds: List<Int>,
    searchQuery: String,
    context: android.content.Context,
    onApply: (Int, Int, Set<Int>) -> Unit,
    onDismiss: () -> Unit
) {
    var state by remember {
        mutableStateOf(
            createState(
                initialServiceId,
                initialContentFilterId,
                initialSortFilterIds.toSet()
            )
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slide the sheet away first, then act, so closing is animated like opening.
    val closeThen: (() -> Unit) -> Unit = { action ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { action() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            IntegratedServiceHeader(
                serviceIds = serviceIds,
                selectedServiceId = state.serviceId,
                onServiceChange = { serviceId ->
                    val persistedSelection = getPersistedFilterSelection(context, serviceId)
                    state = createState(
                        serviceId,
                        persistedSelection.contentFilterId,
                        persistedSelection.sortFilterIds
                    )
                }
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                FilterContent(
                    state = state,
                    context = context,
                    onContentFilterChange = { filterId ->
                        state = createState(state.serviceId, filterId, emptySet())
                    },
                    onSortFilterToggle = { filterGroup, filterItem ->
                        val selected = state.selectedSortFilterIds.toMutableSet()
                        if (filterGroup.onlyOneCheckable) {
                            filterGroup.filterItems.forEach { selected.remove(it.identifier) }
                            selected.add(filterItem.identifier)
                        } else if (selected.contains(filterItem.identifier)) {
                            selected.remove(filterItem.identifier)
                        } else {
                            selected.add(filterItem.identifier)
                        }
                        state = state.copy(
                            selectedSortFilterIds = normalizeSortSelection(
                                state.sortGroups,
                                selected
                            )
                        )
                    }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    state = state.copy(
                        selectedSortFilterIds = resetSortSelection(state.sortGroups)
                    )
                }) {
                    Text(stringResource(R.string.playback_reset))
                }
                Button(
                    onClick = {
                        closeThen {
                            onApply(
                                state.serviceId,
                                state.selectedContentFilterId,
                                state.selectedSortFilterIds
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Text(
                        stringResource(
                            if (searchQuery.isEmpty()) R.string.done else R.string.perform_search
                        ),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun IntegratedServiceHeader(
    serviceIds: List<Int>,
    selectedServiceId: Int,
    onServiceChange: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var headerWidthPx by remember { mutableStateOf(0) }
    val selectedServiceName = remember(selectedServiceId) {
        getServiceDisplayName(selectedServiceId)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { headerWidthPx = it.size.width }
                    .clickable { expanded = !expanded },
                color = Color.Transparent
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (if (serviceIds.size > 1) 28 else 0).dp)
                    ) {
                        Text(
                            text = selectedServiceName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        if (serviceIds.size > 1) {
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .rotate(if (expanded) 180f else 0f)
                                    .width(24.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(with(density) { headerWidthPx.toDp() })
            ) {
                serviceIds.forEach { serviceId ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = getServiceDisplayName(serviceId),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        onClick = {
                            onServiceChange(serviceId)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

private fun getServiceDisplayName(serviceId: Int): String {
    if (isYouTubeMusicService(serviceId)) {
        return SearchFilterDialog.YOUTUBE_MUSIC_SERVICE_NAME
    }
    return NewPipe.getService(serviceId).serviceInfo.name
}

private fun resolveActualServiceId(serviceId: Int): Int {
    return if (isYouTubeMusicService(serviceId)) ServiceList.YouTube.serviceId else serviceId
}

private fun isYouTubeMusicService(serviceId: Int): Boolean {
    return serviceId == SearchFilterDialog.YOUTUBE_MUSIC_SERVICE_ID
}

private fun isYouTubeMusicFilter(filterItem: FilterItem): Boolean {
    return filterItem.name.startsWith("music_")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterContent(
    state: FilterUiState,
    context: android.content.Context,
    onContentFilterChange: (Int) -> Unit,
    onSortFilterToggle: (FilterGroup, FilterItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        FilterSectionTitle(stringResource(R.string.search_type))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.contentFilters.forEach { contentFilter ->
                PlaytChip(
                    label = ServiceHelper.getTranslatedFilterString(contentFilter.name, context),
                    selected = state.selectedContentFilterId == contentFilter.identifier,
                    onClick = { onContentFilterChange(contentFilter.identifier) }
                )
            }
        }

        state.sortGroups.forEach { filterGroup ->
            val groupName = filterGroup.groupName ?: return@forEach
            Spacer(modifier = Modifier.height(20.dp))
            FilterSectionTitle(ServiceHelper.getTranslatedFilterString(groupName, context))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterGroup.filterItems.forEach { filterItem ->
                    PlaytChip(
                        label = ServiceHelper.getTranslatedFilterString(filterItem.name, context),
                        selected = state.selectedSortFilterIds.contains(filterItem.identifier),
                        onClick = { onSortFilterToggle(filterGroup, filterItem) }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 10.dp, start = 2.dp)
    )
}

/** Rounded-square chip; selected ones fill with the accent and show a check. */
@Composable
private fun PlaytChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = label, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                )
            }
        } else {
            null
        },
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = Modifier.height(40.dp)
    )
}
