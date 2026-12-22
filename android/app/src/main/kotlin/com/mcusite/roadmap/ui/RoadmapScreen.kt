package com.mcusite.roadmap.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.Era
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ReadingGuide
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.estimateScope
import com.mcusite.roadmap.matchesMilestone
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

private val milestoneFallbackCoverCache = ConcurrentHashMap<String, String>()

@Composable
private fun rememberMilestoneFallbackCover(
    itemId: String,
    query: String,
    hasBundledCover: Boolean,
): String? {
    if (hasBundledCover) return null
    var url by remember(itemId) { mutableStateOf(milestoneFallbackCoverCache[itemId]) }
    LaunchedEffect(itemId) {
        if (url != null) return@LaunchedEffect
        val fetched = runCatching { MarvelApi.fetchFallbackCover(query) }.getOrNull()
        if (!fetched.isNullOrBlank()) {
            milestoneFallbackCoverCache[itemId] = fetched
            url = fetched
        }
    }
    return url
}

sealed interface RoadmapRow {
    data class EraHeader(
        val era: Era,
        val indexNum: String,
        val doneCount: Int,
        val totalCount: Int,
        val collapsed: Boolean,
    ) : RoadmapRow

    data class TimelineStop(
        val item: Milestone,
        val isFirstInEra: Boolean,
        val isLastInEra: Boolean,
        val isUpNext: Boolean,
    ) : RoadmapRow
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RoadmapScreen(
    catalog: Catalog,
    guides: List<ReadingGuide> = emptyList(),
    selectedGuideId: String = "marvel_616",
    onSelectGuide: (String) -> Unit = {},
    readIds: Set<String>,
    savedIds: Set<String>,
    selectedTrackId: String,
    searchQuery: String,
    verdictMode: String,
    statusFilter: String,
    isGridView: Boolean,
    showFilterSheet: Boolean,
    onDismissFilterSheet: () -> Unit,
    onOpenFilterSheet: () -> Unit,
    onOpenQuiz: () -> Unit,
    onSelectTrack: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onVerdictChange: (String) -> Unit,
    onStatusChange: (String) -> Unit,
    onToggleGridView: () -> Unit,
    onResetFilters: () -> Unit,
    onOpenDetail: (Milestone) -> Unit,
    onQuickToggleRead: (Milestone) -> Unit,
    onQuickToggleSave: (Milestone) -> Unit = {},
    onEraCompleted: (Era) -> Unit = {},
    onSearchLiveDb: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val listState = rememberLazyListState()
    val eraMap = remember(catalog) { catalog.eras.associateBy { it.id } }

    var sortMode by remember { mutableStateOf("order") } // order | year_asc | year_desc | unread_first
    var collapsedEras by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTrackMenu by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var celebratingEraId by remember { mutableStateOf<String?>(null) }

    val activeTrack = catalog.tracks.find { it.id == selectedTrackId } ?: catalog.tracks.firstOrNull()
    val filtered = remember(catalog, readIds, savedIds, selectedTrackId, searchQuery, verdictMode, statusFilter, sortMode) {
        val base = catalog.roadmap.filter { item ->
            val inTrack = activeTrack?.ids?.contains(item.id) ?: true
            val inVerdict = when (verdictMode) {
                "must" -> item.verdict == "must"
                "rec" -> item.verdict == "rec"
                "no-skip" -> item.verdict != "skip"
                else -> true
            }
            val inStatus = when (statusFilter) {
                "unread" -> !readIds.contains(item.id)
                "done" -> readIds.contains(item.id)
                "saved" -> savedIds.contains(item.id)
                else -> true
            }
            val inSearch = matchesMilestone(item, eraMap[item.era], catalog.searchMeta[item.id], searchQuery)
            inTrack && inVerdict && inStatus && inSearch
        }
        when (sortMode) {
            "year_asc" -> base.sortedBy { it.year.filter { c -> c.isDigit() }.toIntOrNull() ?: 9999 }
            "year_desc" -> base.sortedByDescending { it.year.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
            "unread_first" -> base.sortedBy { if (it.id in readIds) 1 else 0 }
            else -> base
        }
    }

    val upNext = remember(filtered, catalog, readIds) {
        filtered.firstOrNull { !readIds.contains(it.id) }
            ?: catalog.roadmap.firstOrNull { !readIds.contains(it.id) }
            ?: catalog.roadmap.firstOrNull()
    }

    val rows = remember(filtered, catalog, readIds, collapsedEras, upNext) {
        buildList<RoadmapRow> {
            val byEra = filtered.groupBy { it.era }
            catalog.eras.forEachIndexed { idx, era ->
                val items = byEra[era.id].orEmpty()
                if (items.isEmpty()) return@forEachIndexed
                val allInEra = catalog.roadmap.filter { it.era == era.id }
                val doneInEra = allInEra.count { readIds.contains(it.id) }
                val isCollapsed = era.id in collapsedEras
                add(
                    RoadmapRow.EraHeader(
                        era = era,
                        indexNum = (idx + 1).toString().padStart(2, '0'),
                        doneCount = doneInEra,
                        totalCount = allInEra.size,
                        collapsed = isCollapsed,
                    ),
                )
                if (!isCollapsed) {
                    items.forEachIndexed { i, m ->
                        add(
                            RoadmapRow.TimelineStop(
                                item = m,
                                isFirstInEra = i == 0,
                                isLastInEra = i == items.lastIndex,
                                isUpNext = m.id == upNext?.id,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun handleToggleRead(m: Milestone) {
        val wasDone = m.id in readIds
        val era = eraMap[m.era]
        if (!wasDone && era != null) {
            val allInEra = catalog.roadmap.filter { it.era == era.id }
            val doneBefore = allInEra.count { it.id in readIds }
            if (doneBefore + 1 == allInEra.size && allInEra.isNotEmpty()) {
                celebratingEraId = era.id
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onEraCompleted(era)
                scope.launch {
                    delay(900)
                    if (celebratingEraId == era.id) celebratingEraId = null
                }
            }
        }
        onQuickToggleRead(m)
    }

    val totalCount = catalog.roadmap.size
    val doneCount = catalog.roadmap.count { readIds.contains(it.id) }
    val pct = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else 0f
    val activeFilterCount = (if (verdictMode != "all") 1 else 0) +
        (if (statusFilter != "all") 1 else 0) +
        (if (sortMode != "order") 1 else 0)
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 4 } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PanelSpacing.screenPadding,
                end = PanelSpacing.screenPadding,
                top = PanelSpacing.xs,
                bottom = 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
        ) {
            item(key = "guide_header") {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                    // Universe selector as slim horizontal underline tabs
                    if (guides.size > 1) {
                        Column {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.lg)) {
                                items(guides, key = { it.id }) { guide ->
                                    val selected = guide.id == selectedGuideId
                                    Column(
                                        modifier = Modifier
                                            .clickable { onSelectGuide(guide.id) }
                                            .padding(vertical = PanelSpacing.sm),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = guide.shortTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        Box(
                                            modifier = Modifier
                                                .width(28.dp)
                                                .height(2.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary
                                                    else Color.Transparent,
                                                ),
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    // Progress ring + Path preset dropdown + Filter/Sort & Search icons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    ) {
                        ExpressiveProgressRingBadge(
                            progress = pct,
                            label = "$doneCount/$totalCount",
                            ringSize = 26.dp,
                        )

                        Spacer(Modifier.width(PanelSpacing.xs))

                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                onClick = { showTrackMenu = true },
                                shape = PanelShapes.chip,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.heightIn(min = 38.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = PanelSpacing.md, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = activeTrack?.label?.substringBefore(" (") ?: "Full Spine",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = "Choose reading path",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showTrackMenu,
                                onDismissRequest = { showTrackMenu = false },
                            ) {
                                catalog.tracks.forEach { track ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = track.label.substringBefore(" ("),
                                                    fontWeight = if (track.id == selectedTrackId) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                                Text(
                                                    text = track.note,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        },
                                        onClick = {
                                            showTrackMenu = false
                                            onSelectTrack(track.id)
                                        },
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch && searchQuery.isNotBlank()) onSearchChange("")
                            },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search guide",
                                tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        IconButton(
                            onClick = onOpenFilterSheet,
                            modifier = Modifier.size(44.dp),
                        ) {
                            BadgedBox(
                                badge = {
                                    if (activeFilterCount > 0) {
                                        Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                            Text("$activeFilterCount", fontSize = 10.sp)
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "Filter and sort",
                                    tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showSearch,
                        enter = fadeIn(PanelMotion.easeOutFast(reduceMotion)) + expandVertically(PanelMotion.easeOutFast(reduceMotion)),
                        exit = fadeOut(PanelMotion.easeOutFast(reduceMotion)) + shrinkVertically(PanelMotion.easeOutFast(reduceMotion)),
                    ) {
                        ExpressiveSearchPill(
                            value = searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = "Search stops, years, or characters",
                            onSearch = { if (searchQuery.isNotBlank()) onSearchLiveDb(searchQuery) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // Single compact Up Next card
                    if (upNext != null) {
                        UpNextCompactCard(
                            item = upNext,
                            onOpen = { onOpenDetail(upNext) },
                        )
                    }
                }
            }

            if (rows.isEmpty()) {
                item(key = "empty_roadmap") {
                    PanelEmptyState(
                        icon = Icons.Filled.Search,
                        title = "No stops match those filters",
                        message = "Try resetting filters or searching the live comic database.",
                        primaryLabel = "Reset",
                        onPrimary = onResetFilters,
                        secondaryLabel = if (searchQuery.isNotBlank()) "Search DB" else null,
                        onSecondary = if (searchQuery.isNotBlank()) ({ onSearchLiveDb(searchQuery) }) else null,
                    )
                }
            } else {
                items(
                    items = rows,
                    key = { row ->
                        when (row) {
                            is RoadmapRow.EraHeader -> "era_${row.era.id}"
                            is RoadmapRow.TimelineStop -> "stop_${row.item.id}"
                        }
                    },
                ) { row ->
                    when (row) {
                        is RoadmapRow.EraHeader -> {
                            CollapsibleEraHeader(
                                row = row,
                                celebrating = row.era.id == celebratingEraId,
                                onToggle = {
                                    collapsedEras = if (row.era.id in collapsedEras) collapsedEras - row.era.id
                                    else collapsedEras + row.era.id
                                },
                            )
                        }
                        is RoadmapRow.TimelineStop -> {
                            TimelineStopRow(
                                item = row.item,
                                isDone = row.item.id in readIds,
                                isSaved = row.item.id in savedIds,
                                isUpNext = row.isUpNext,
                                isFirst = row.isFirstInEra,
                                isLast = row.isLastInEra,
                                onClick = { onOpenDetail(row.item) },
                                onSwipeRead = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    handleToggleRead(row.item)
                                },
                                onSwipeSave = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onQuickToggleSave(row.item)
                                },
                            )
                        }
                    }
                }
            }
        }

        ScrollToTopPill(
            visible = showScrollTop,
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = PanelSpacing.lg, bottom = 80.dp),
        )
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = onDismissFilterSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = PanelShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PanelSpacing.screenPadding)
                    .padding(bottom = PanelSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.lg),
            ) {
                Text("Filter & Sort", style = MaterialTheme.typography.titleLarge)

                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text("Verdict", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                        listOf("all" to "All", "must" to "Must Read", "rec" to "Rec", "no-skip" to "No Skips").forEach { (code, lbl) ->
                            PanelChip(label = lbl, selected = verdictMode == code, onClick = { onVerdictChange(code) })
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text("Status", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                        listOf("all" to "All", "unread" to "Unread", "done" to "Done", "saved" to "Saved").forEach { (code, lbl) ->
                            PanelChip(label = lbl, selected = statusFilter == code, onClick = { onStatusChange(code) })
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text("Sort", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                        listOf("order" to "Reading Order", "year_asc" to "Year ↑", "year_desc" to "Year ↓", "unread_first" to "Unread First").forEach { (code, lbl) ->
                            PanelChip(label = lbl, selected = sortMode == code, onClick = { sortMode = code })
                        }
                    }
                }

                val eraHeaders = rows.filterIsInstance<RoadmapRow.EraHeader>()
                if (eraHeaders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                        Text("Jump to Era", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                            eraHeaders.forEach { hdr ->
                                PanelChip(
                                    label = "${hdr.indexNum} · ${hdr.era.years.substringBefore("–")}",
                                    selected = false,
                                    onClick = {
                                        onDismissFilterSheet()
                                        collapsedEras = collapsedEras - hdr.era.id
                                        val idx = rows.indexOf(hdr)
                                        if (idx >= 0) scope.launch { listState.animateScrollToItem(1 + idx) }
                                    },
                                )
                            }
                        }
                    }
                }

                PanelSecondaryButton(
                    text = "Find my starting point",
                    icon = Icons.Filled.AutoAwesome,
                    onClick = {
                        onDismissFilterSheet()
                        onOpenQuiz()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md), modifier = Modifier.fillMaxWidth()) {
                    PanelSecondaryButton(
                        text = "Reset",
                        onClick = {
                            sortMode = "order"
                            onResetFilters()
                            onDismissFilterSheet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PanelPrimaryButton(
                        text = "Done",
                        onClick = onDismissFilterSheet,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun UpNextCompactCard(
    item: Milestone,
    onOpen: () -> Unit,
) {
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val fallbackUrl = rememberMilestoneFallbackCover(item.id, item.wiki.ifBlank { item.title }, coverBitmap != null)

    Surface(
        onClick = onOpen,
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(PanelSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .aspectRatio(2f / 3f)
                    .clip(PanelShapes.thumb)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                when {
                    coverBitmap != null -> Image(
                        bitmap = coverBitmap,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    fallbackUrl != null -> AsyncImage(
                        model = fallbackUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> FallbackPoster(item)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "UP NEXT · ${item.year}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = estimateScope(item.issues),
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Button(
                onClick = onOpen,
                shape = PanelShapes.chip,
                contentPadding = PaddingValues(horizontal = PanelSpacing.lg, vertical = PanelSpacing.sm),
            ) {
                Text("Open", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun CollapsibleEraHeader(
    row: RoadmapRow.EraHeader,
    celebrating: Boolean,
    onToggle: () -> Unit,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val pct = if (row.totalCount > 0) row.doneCount.toFloat() / row.totalCount.toFloat() else 0f
    val completed = row.totalCount > 0 && row.doneCount == row.totalCount
    val scale by animateFloatAsState(
        targetValue = if (celebrating && !reduceMotion) 1.03f else 1f,
        animationSpec = PanelMotion.easeOutFast(reduceMotion),
        label = "eraCelebrateScale",
    )

    Surface(
        onClick = onToggle,
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = if (celebrating) BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = PanelSpacing.md)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics { heading() },
    ) {
        Column(
            modifier = Modifier.padding(PanelSpacing.md),
            verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(PanelShapes.thumb)
                        .background(if (completed) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (completed) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Era completed",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Text(
                            text = row.indexNum,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = row.era.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = row.era.years,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "${row.doneCount}/${row.totalCount}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = if (completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = if (row.collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                    contentDescription = if (row.collapsed) "Expand era" else "Collapse era",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            PanelProgressBar(
                progress = pct,
                color = if (completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                height = 3.dp,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimelineStopRow(
    item: Milestone,
    isDone: Boolean,
    isSaved: Boolean,
    isUpNext: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onSwipeRead: () -> Unit,
    onSwipeSave: () -> Unit,
) {
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val fallbackUrl = rememberMilestoneFallbackCover(item.id, item.wiki.ifBlank { item.title }, coverBitmap != null)

    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
        when (dismissState.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> {
                onSwipeRead()
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.EndToStart -> {
                onSwipeSave()
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
            SwipeToDismissBoxValue.Settled -> {}
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val isStart = dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd
            val isEnd = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
            val bg = when {
                isStart -> MaterialTheme.colorScheme.tertiaryContainer
                isEnd -> MaterialTheme.colorScheme.surfaceVariant
                else -> Color.Transparent
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(PanelShapes.card)
                    .background(bg)
                    .padding(horizontal = PanelSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isStart) Arrangement.Start else Arrangement.End,
            ) {
                if (isStart) {
                    Icon(Icons.Filled.Check, contentDescription = "Toggle read", tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isDone) "Unread" else "Mark Read", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                } else if (isEnd) {
                    Text(if (isSaved) "Unsave" else "Save", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = "Toggle save",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Vertical timeline rail + node
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(82.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(modifier = Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .weight(1f)
                            .background(if (isFirst) Color.Transparent else MaterialTheme.colorScheme.outlineVariant),
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .weight(1f)
                            .background(if (isLast) Color.Transparent else MaterialTheme.colorScheme.outlineVariant),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .then(
                            when {
                                isDone -> Modifier.background(MaterialTheme.colorScheme.primary)
                                isUpNext -> Modifier
                                    .background(MaterialTheme.colorScheme.background)
                                    .border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                isSaved -> Modifier.background(MaterialTheme.colorScheme.secondary)
                                else -> Modifier
                                    .background(MaterialTheme.colorScheme.background)
                                    .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDone) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Done",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(9.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(PanelSpacing.sm))

            Surface(
                onClick = onClick,
                shape = PanelShapes.card,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 3.dp),
            ) {
                Row(
                    modifier = Modifier.padding(PanelSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .aspectRatio(2f / 3f)
                            .clip(PanelShapes.thumb)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        when {
                            coverBitmap != null -> Image(
                                bitmap = coverBitmap,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            fallbackUrl != null -> AsyncImage(
                                model = fallbackUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> FallbackPoster(item)
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.year,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (item.verdict == "must") {
                                Box(
                                    Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                                Text(
                                    text = "Key",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = estimateScope(item.issues),
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }

                    val statusLabel = when {
                        isDone -> "Done"
                        isUpNext -> "Next"
                        isSaved -> "Saved"
                        else -> "Unread"
                    }
                    val statusColor = when {
                        isDone -> MaterialTheme.colorScheme.tertiary
                        isUpNext -> MaterialTheme.colorScheme.primary
                        isSaved -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = statusLabel,
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                    )
                }
            }
        }
    }
}

@Composable
fun FallbackPoster(item: Milestone) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF282026), Color(0xFF141418))))
            .padding(6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            item.issueBadge ?: item.year,
            fontFamily = MonoFontFamily,
            fontSize = 9.sp,
            color = Color(0xFFD6D3DC),
            maxLines = 1,
        )
        Text(
            item.title,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
