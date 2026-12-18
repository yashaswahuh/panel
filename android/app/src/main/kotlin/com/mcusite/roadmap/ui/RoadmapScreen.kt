package com.mcusite.roadmap.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.mcusite.roadmap.ui.theme.ExpressiveMotion
import kotlin.math.abs
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import coil.compose.AsyncImage
import com.mcusite.roadmap.MarvelApi
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.Era
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ReadingGuide
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.estimateScope
import com.mcusite.roadmap.matchesMilestone
import kotlinx.coroutines.launch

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
    data class EraHeader(val era: Era, val indexNum: String, val doneCount: Int, val totalCount: Int) : RoadmapRow
    data class PosterPair(val left: Milestone, val right: Milestone?) : RoadmapRow
    data class CompactRow(val item: Milestone) : RoadmapRow
}

@OptIn(ExperimentalMaterial3Api::class)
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
    onSearchLiveDb: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val eraMap = remember(catalog) { catalog.eras.associateBy { it.id } }

    val activeTrack = catalog.tracks.find { it.id == selectedTrackId }
    val filtered = remember(catalog, readIds, savedIds, selectedTrackId, searchQuery, verdictMode, statusFilter) {
        catalog.roadmap.filter { item ->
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
    }

    val rows = remember(filtered, catalog, readIds, isGridView) {
        buildList<RoadmapRow> {
            val byEra = filtered.groupBy { it.era }
            catalog.eras.forEachIndexed { idx, era ->
                val items = byEra[era.id].orEmpty()
                if (items.isEmpty()) return@forEachIndexed
                val allInEra = catalog.roadmap.filter { it.era == era.id }
                val doneInEra = allInEra.count { readIds.contains(it.id) }
                add(RoadmapRow.EraHeader(era, (idx + 1).toString().padStart(2, '0'), doneInEra, allInEra.size))
                if (isGridView) {
                    items.chunked(2).forEach { pair ->
                        add(RoadmapRow.PosterPair(pair[0], pair.getOrNull(1)))
                    }
                } else {
                    items.forEach { add(RoadmapRow.CompactRow(it)) }
                }
            }
        }
    }

    val totalCount = catalog.roadmap.size
    val doneCount = catalog.roadmap.count { readIds.contains(it.id) }
    val pct = if (totalCount > 0) (doneCount * 100f / totalCount) else 0f
    val activeGuide = guides.find { it.id == selectedGuideId }
    val upNext = filtered.firstOrNull { !readIds.contains(it.id) }
        ?: catalog.roadmap.firstOrNull { !readIds.contains(it.id) }
        ?: catalog.roadmap.first()
    val activeFilterCount = (if (verdictMode != "all") 1 else 0) + (if (statusFilter != "all") 1 else 0)
    val headerOffset = 1
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
        item(key = "hero_and_bar") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Editorial Progress Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeGuide?.title ?: "Reading Roadmap",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (activeGuide != null) {
                            Text(
                                text = activeGuide.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ExpressiveProgressRingBadge(
                        progress = pct / 100f,
                        label = "$doneCount/$totalCount",
                    )
                }

                if (guides.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(guides, key = { it.id }) { guide ->
                            val selected = guide.id == selectedGuideId
                            val gTotal = guide.catalog.roadmap.size
                            val gDone = guide.catalog.roadmap.count { readIds.contains(it.id) }
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectGuide(guide.id) },
                                shape = CircleShape,
                                label = {
                                    Text(
                                        text = if (gDone > 0) "${guide.shortTitle} · $gDone/$gTotal" else guide.shortTitle,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                },
                            )
                        }
                    }
                }

                // Full-bleed Expressive Up Next Spotlight
                UpNextHeroCard(
                    item = upNext,
                    doneCount = doneCount,
                    totalCount = totalCount,
                    savedCount = savedIds.size,
                    pct = pct,
                    onOpenItem = { onOpenDetail(upNext) },
                    onOpenQuiz = onOpenQuiz,
                )

                // Interactive 3D-Tilt Iconic Covers Strip
                val iconicCovers = remember(catalog) {
                    catalog.roadmap.filter { !it.cover.isNullOrBlank() && it.verdict == "must" }.take(8)
                }
                if (iconicCovers.isNotEmpty() && searchQuery.isBlank() && selectedTrackId == "all") {
                    IconicCoversShowcase(
                        items = iconicCovers,
                        readIds = readIds,
                        onOpenItem = onOpenDetail,
                    )
                }

                // Search Pill + Filter Trigger + Connected View Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveSearchPill(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = "Search roadmap milestones",
                        modifier = Modifier.weight(1f),
                        onSearch = {
                            if (searchQuery.isNotBlank()) onSearchLiveDb(searchQuery)
                        },
                    )

                    Surface(
                        onClick = onOpenFilterSheet,
                        color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(50.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            BadgedBox(
                                badge = {
                                    if (activeFilterCount > 0) {
                                        Badge { Text("$activeFilterCount") }
                                    }
                                },
                            ) {
                                Icon(
                                    Icons.Filled.Tune,
                                    contentDescription = "Filters and era jump",
                                    tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onToggleGridView,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(50.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isGridView) Icons.AutoMirrored.Filled.FormatListBulleted else Icons.Filled.GridView,
                                contentDescription = if (isGridView) "Switch to list view" else "Switch to cover grid",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Track Pills Strip
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(catalog.tracks, key = { it.id }) { track ->
                        val selected = selectedTrackId == track.id
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTrack(track.id) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            label = {
                                Text(
                                    text = track.label.substringBefore(" ("),
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                        )
                    }
                }

                if (activeTrack != null && activeTrack.id != "all") {
                    ExpressiveGroupedCard(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .height(28.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = activeTrack.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${filtered.size} stops · ${rows.count { it is RoadmapRow.EraHeader }} eras",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (searchQuery.isNotBlank()) {
                        TextButton(onClick = { onSearchLiveDb(searchQuery) }) {
                            Text("Search \"$searchQuery\" in Live DB →", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (activeFilterCount > 0 || selectedTrackId != "all") {
                        TextButton(onClick = onResetFilters) {
                            Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        if (rows.isEmpty()) {
            item(key = "empty_roadmap") {
                ExpressiveGroupedCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("No stops match those filters.", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Search the live Marvel database for solo runs or recent issues.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (searchQuery.isNotBlank()) {
                                Button(onClick = { onSearchLiveDb(searchQuery) }, shape = CircleShape) {
                                    Text("Search Live DB →", fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(onClick = onResetFilters, shape = CircleShape) {
                                Text("Reset", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        } else {
            items(
                items = rows,
                key = { row ->
                    when (row) {
                        is RoadmapRow.EraHeader -> "era_${row.era.id}"
                        is RoadmapRow.PosterPair -> "pair_${row.left.id}"
                        is RoadmapRow.CompactRow -> "row_${row.item.id}"
                    }
                },
            ) { row ->
                when (row) {
                    is RoadmapRow.EraHeader -> EraChapterHeader(row)
                    is RoadmapRow.PosterPair -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PosterWallCard(
                            item = row.left,
                            isDone = readIds.contains(row.left.id),
                            isSaved = savedIds.contains(row.left.id),
                            onClick = { onOpenDetail(row.left) },
                            onQuickToggleRead = { onQuickToggleRead(row.left) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        if (row.right != null) {
                            PosterWallCard(
                                item = row.right,
                                isDone = readIds.contains(row.right.id),
                                isSaved = savedIds.contains(row.right.id),
                                onClick = { onOpenDetail(row.right) },
                                onQuickToggleRead = { onQuickToggleRead(row.right) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    is RoadmapRow.CompactRow -> CompactMilestoneRow(
                        item = row.item,
                        isDone = readIds.contains(row.item.id),
                        isSaved = savedIds.contains(row.item.id),
                        onClick = { onOpenDetail(row.item) },
                        onQuickToggleRead = { onQuickToggleRead(row.item) },
                    )
                }
            }
        }
        }

        ScrollToTopPill(
            visible = showScrollTop,
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 96.dp),
        )
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = onDismissFilterSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 6.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Filters & Jump to Era", style = MaterialTheme.typography.headlineSmall)

                ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                    Text("VERDICT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("all" to "All", "must" to "Must Read", "rec" to "Rec", "no-skip" to "No Skips").forEach { (code, lbl) ->
                            FilterChip(
                                selected = verdictMode == code,
                                onClick = { onVerdictChange(code) },
                                shape = CircleShape,
                                label = { Text(lbl, fontSize = 11.sp) },
                            )
                        }
                    }
                }

                ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                    Text("READING STATUS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("all" to "All", "unread" to "Unread", "done" to "Done", "saved" to "Saved").forEach { (code, lbl) ->
                            FilterChip(
                                selected = statusFilter == code,
                                onClick = { onStatusChange(code) },
                                shape = CircleShape,
                                label = { Text(lbl, fontSize = 11.sp) },
                            )
                        }
                    }
                }

                val eraHeaders = rows.filterIsInstance<RoadmapRow.EraHeader>()
                if (eraHeaders.isNotEmpty()) {
                    ExpressiveGroupedCard {
                        Text("JUMP TO ERA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        eraHeaders.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { hdr ->
                                    FilledTonalButton(
                                        onClick = {
                                            onDismissFilterSheet()
                                            val idx = rows.indexOf(hdr)
                                            if (idx >= 0) scope.launch { listState.animateScrollToItem(headerOffset + idx) }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            "${hdr.indexNum} · ${hdr.era.years.substringBefore("–")} (${hdr.doneCount}/${hdr.totalCount})",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = { onResetFilters(); onDismissFilterSheet() }) {
                        Text("Reset All")
                    }
                    Button(onClick = onDismissFilterSheet, shape = CircleShape) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
private fun UpNextHeroCard(
    item: Milestone,
    doneCount: Int,
    totalCount: Int,
    savedCount: Int,
    pct: Float,
    onOpenItem: () -> Unit,
    onOpenQuiz: () -> Unit,
) {
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val fallbackUrl = rememberMilestoneFallbackCover(item.id, item.wiki.ifBlank { item.title }, coverBitmap != null)
    val heroGlow = rememberDominantCoverColor(item.id, coverBitmap)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (coverBitmap != null) {
                Image(
                    bitmap = coverBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize().let {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) it.blur(26.dp).alpha(0.22f)
                        else it.alpha(0.14f)
                    },
                )
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
                            ),
                        ),
                    ),
            )

            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onOpenItem,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(2f / 3f),
                ) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap,
                            contentDescription = "${item.title} cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (fallbackUrl != null) {
                        AsyncImage(
                            model = fallbackUrl,
                            contentDescription = "${item.title} cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        FallbackPoster(item)
                    }
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                        ) {
                            Text(
                                "UP NEXT · ${item.year}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(
                        item.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ExpressiveWavyProgressBar(
                            progress = pct / 100f,
                            height = 7.dp,
                        )
                        Text(
                            "$doneCount/$totalCount read · $savedCount saved",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onOpenItem,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        FilledTonalButton(
                            onClick = onOpenQuiz,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Find Start", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EraChapterHeader(row: RoadmapRow.EraHeader) {
    val pct = if (row.totalCount > 0) row.doneCount.toFloat() / row.totalCount.toFloat() else 0f
    val completed = row.totalCount > 0 && row.doneCount == row.totalCount

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .semantics { heading() },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = row.indexNum,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            row.era.years,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            row.era.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ExpressiveStatPill(
                    text = "${row.doneCount}/${row.totalCount}",
                    containerColor = if (completed) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (completed) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ExpressiveWavyProgressBar(
                progress = pct,
                color = if (completed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                height = 6.dp,
            )
        }
    }
}

@Composable
private fun IconicCoversShowcase(
    items: List<Milestone>,
    readIds: Set<String>,
    onOpenItem: (Milestone) -> Unit,
) {
    val rowState = rememberLazyListState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "ICONIC EARTH-616 COVERS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
        ) {
            items(items, key = { "showcase_${it.id}" }) { m ->
                val bmp = remember(m.id) { decodeBase64Cover(m.id, m.cover) }
                val glow = rememberDominantCoverColor(m.id, bmp)
                val done = readIds.contains(m.id)

                val itemRatio by remember {
                    derivedStateOf {
                        val info = rowState.layoutInfo.visibleItemsInfo.find { it.key == "showcase_${m.id}" }
                        val viewportCenter = rowState.layoutInfo.viewportEndOffset / 2f
                        if (info == null || viewportCenter <= 0f) 0f
                        else ((info.offset + info.size / 2f) - viewportCenter) / viewportCenter
                    }
                }
                val tiltScale = (1f - abs(itemRatio) * 0.08f).coerceIn(0.88f, 1.02f)

                Surface(
                    onClick = { onOpenItem(m) },
                    shape = RoundedCornerShape(16.dp),
                    border = if (done) BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary) else null,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(96.dp)
                        .graphicsLayer {
                            scaleX = tiltScale
                            scaleY = tiltScale
                            rotationY = (-itemRatio * 14f).coerceIn(-16f, 16f)
                            cameraDistance = 12f * density
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f),
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = m.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            FallbackPoster(m)
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .align(Alignment.BottomCenter)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD08080C)))),
                        )
                        Text(
                            text = m.year,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                        if (done) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiary,
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(5.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Read",
                                    tint = MaterialTheme.colorScheme.onTertiary,
                                    modifier = Modifier.padding(3.dp).size(11.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterWallCard(
    item: Milestone,
    isDone: Boolean,
    isSaved: Boolean,
    onClick: () -> Unit,
    onQuickToggleRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val fallbackUrl = rememberMilestoneFallbackCover(item.id, item.wiki.ifBlank { item.title }, coverBitmap != null)
    val borderCol by animateColorAsState(
        targetValue = if (isDone) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        label = "posterBorder",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (isDone) 1.08f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "checkScale",
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderCol),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = "${item.title} cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (fallbackUrl != null) {
                    AsyncImage(
                        model = fallbackUrl,
                        contentDescription = "${item.title} cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    FallbackPoster(item)
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0A0A0F)))),
                )

                Surface(
                    color = Color(0xCC0A0A0F),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Text(
                        item.year,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSaved) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.Bookmark,
                                contentDescription = "Saved",
                                tint = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .graphicsLayer {
                                scaleX = checkScale
                                scaleY = checkScale
                            }
                            .clip(CircleShape)
                            .background(if (isDone) MaterialTheme.colorScheme.tertiary else Color(0xCC0A0A0F))
                            .then(
                                if (isDone) Modifier
                                else Modifier.border(1.dp, Color(0x66FFFFFF), CircleShape),
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onQuickToggleRead()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = if (isDone) "Mark unread" else "Quick mark read",
                            tint = if (isDone) MaterialTheme.colorScheme.onTertiary else Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            ExpressiveVerdictBadge(
                verdict = item.verdict,
                label = item.verdictLabel,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompactMilestoneRow(
    item: Milestone,
    isDone: Boolean,
    isSaved: Boolean,
    onClick: () -> Unit,
    onQuickToggleRead: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val fallbackUrl = rememberMilestoneFallbackCover(item.id, item.wiki.ifBlank { item.title }, coverBitmap != null)
    val accentColor = when {
        isDone -> MaterialTheme.colorScheme.tertiary
        item.verdict == "must" -> MaterialTheme.colorScheme.primary
        item.verdict == "rec" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (isDone) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(64.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f),
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap,
                        contentDescription = "${item.title} cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (fallbackUrl != null) {
                    AsyncImage(
                        model = fallbackUrl,
                        contentDescription = "${item.title} cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    FallbackPoster(item)
                }
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.year, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ExpressiveVerdictBadge(verdict = item.verdict, label = item.verdictLabel)
                }
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${estimateScope(item.issues)} · ${item.issues}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isSaved && !isDone) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CircleShape) {
                    Icon(
                        Icons.Filled.Bookmark,
                        contentDescription = "Saved",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(6.dp).size(16.dp),
                    )
                }
            }
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onQuickToggleRead()
                },
                color = if (isDone) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (isDone) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = CircleShape,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = if (isDone) "Mark unread" else "Quick mark read",
                    tint = if (isDone) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(7.dp).size(16.dp),
                )
            }
        }
    }
}

@Composable
fun FallbackPoster(item: Milestone) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF33151E), Color(0xFF14141D))))
            .padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            item.issueBadge ?: item.year,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            color = Color(0xFFFFB4BE),
        )
        Text(
            item.title,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Tap to open", fontSize = 9.sp, color = Color(0xFFA8A6B4))
    }
}
