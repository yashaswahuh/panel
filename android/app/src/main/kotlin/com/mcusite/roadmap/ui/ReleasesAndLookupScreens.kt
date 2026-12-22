package com.mcusite.roadmap.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.ComicSource
import com.mcusite.roadmap.FEATURED_COMIC_RUNS
import com.mcusite.roadmap.FeaturedComicRun
import com.mcusite.roadmap.LookupItem
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ReleaseItem
import com.mcusite.roadmap.openOrDownloadSourceUrl
import com.mcusite.roadmap.openUrl
import com.mcusite.roadmap.triggerComicSource
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

private val SUPPORTED_PUBLISHERS = listOf("marvel", "dc", "dark_horse", "image")

// ---------------------------------------------------------------------------
// STAGE 3: RELEASES
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ReleasesScreen(
    sources: List<ComicSource>,
    favoritePublishers: Set<String> = SUPPORTED_PUBLISHERS.toSet(),
    readIds: Set<String> = emptySet(),
    onOpenIssueDetail: (ReleaseItem) -> Unit,
    onAddToPullList: (ReleaseItem) -> Unit = {},
    onToggleMarkRead: (ReleaseItem) -> Unit = {},
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val cal = remember { Calendar.getInstance() }
    val currentYear = remember { cal.get(Calendar.YEAR) }
    val currentMonth = remember { cal.get(Calendar.MONTH) }
    var year by remember { mutableIntStateOf(currentYear) }
    var monthIndex by remember { mutableIntStateOf(currentMonth) }

    var formatFilter by remember { mutableStateOf("all") } // all | single | collection
    var selectedPublishers by remember {
        val init = favoritePublishers.filter { it in SUPPORTED_PUBLISHERS }.toSet()
        mutableStateOf(if (init.isEmpty()) SUPPORTED_PUBLISHERS.toSet() else init)
    }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var titleFilter by remember { mutableStateOf("") }
    var quickActionTarget by remember { mutableStateOf<ReleaseItem?>(null) }

    var items by remember { mutableStateOf<List<ReleaseItem>>(emptyList()) }
    var continueToken by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val activeFilterCount = (if (formatFilter != "all") 1 else 0) +
        (if (selectedPublishers.size < SUPPORTED_PUBLISHERS.size) 1 else 0)

    fun load(append: Boolean) {
        scope.launch {
            loading = true
            error = null
            try {
                val (list, next) = MarvelApi.fetchMonthlyReleases(
                    year = year,
                    monthIndex = monthIndex,
                    continueToken = if (append) continueToken else null,
                    favoritePublishers = selectedPublishers.ifEmpty { SUPPORTED_PUBLISHERS.toSet() },
                )
                items = if (append) items + list else list
                continueToken = next
            } catch (e: Exception) {
                error = e.message ?: "Failed to load releases"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(year, monthIndex, selectedPublishers) {
        load(append = false)
    }

    val colRegex = remember { Regex("\\b(TPB|HC|Omnibus|Epic Collection|Compendium)\\b", RegexOption.IGNORE_CASE) }
    val dlSource = remember(sources) { sources.firstOrNull { it.enabled && it.isDirectDownload } ?: sources.firstOrNull { it.enabled } }
    val filtered = remember(items, titleFilter, formatFilter, selectedPublishers) {
        val q = titleFilter.trim().lowercase()
        items.filter { rel ->
            val isCol = colRegex.containsMatchIn(rel.title)
            val fmtOk = when (formatFilter) {
                "single" -> !isCol
                "collection" -> isCol
                else -> true
            }
            val pubOk = selectedPublishers.isEmpty() || rel.publisherId in selectedPublishers
            val qOk = q.isEmpty() || rel.title.lowercase().contains(q)
            fmtOk && pubOk && qOk
        }
    }

    val listState = rememberLazyListState()
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    Column(modifier = Modifier.fillMaxSize()) {
        // Slim sticky header
        Surface(
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PanelSpacing.sm, vertical = PanelSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (monthIndex == 0) { monthIndex = 11; year -= 1 } else { monthIndex -= 1 }
                        },
                        modifier = Modifier.size(PanelSpacing.touchTarget),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Previous month",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${MarvelApi.MONTHS[monthIndex]} $year",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Pull list: ${filtered.size} titles",
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            if (year != currentYear || monthIndex != currentMonth) {
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        year = currentYear
                                        monthIndex = currentMonth
                                    },
                                    shape = PanelShapes.chip,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "Today",
                                        fontFamily = MonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (monthIndex == 11) { monthIndex = 0; year += 1 } else { monthIndex += 1 }
                        },
                        modifier = Modifier.size(PanelSpacing.touchTarget),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Next month",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    IconButton(
                        onClick = { showFilterSheet = true },
                        modifier = Modifier.size(PanelSpacing.touchTarget),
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
                                Icons.Filled.FilterList,
                                contentDescription = "Filter releases",
                                tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            showSearch = !showSearch
                            if (!showSearch) titleFilter = ""
                        },
                        modifier = Modifier.size(PanelSpacing.touchTarget),
                    ) {
                        Icon(
                            if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = if (showSearch) "Close search" else "Search releases",
                            tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showSearch,
                    enter = fadeIn(PanelMotion.easeOutFast(reduceMotion)) + expandVertically(PanelMotion.easeOutFast(reduceMotion)),
                    exit = fadeOut(PanelMotion.easeOutFast(reduceMotion)) + shrinkVertically(PanelMotion.easeOutFast(reduceMotion)),
                ) {
                    ExpressiveSearchPill(
                        value = titleFilter,
                        onValueChange = { titleFilter = it },
                        placeholder = "Filter this month's releases",
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PanelSpacing.screenPadding, vertical = PanelSpacing.sm),
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PanelSpacing.screenPadding,
                    end = PanelSpacing.screenPadding,
                    top = PanelSpacing.md,
                    bottom = 88.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            ) {
                when {
                    loading && items.isEmpty() -> {
                        items(3, key = { "sk_row_$it" }) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                repeat(3) {
                                    PanelCoverSkeleton(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    error != null && items.isEmpty() -> {
                        item(key = "rel_error") {
                            PanelErrorState(
                                message = error!!,
                                onRetry = { load(append = false) },
                                secondaryLabel = "Calendar ↗",
                                onSecondary = { openUrl(context, "https://www.marvel.com/comics/calendar") },
                            )
                        }
                    }
                    filtered.isEmpty() -> {
                        item(key = "rel_empty") {
                            PanelEmptyState(
                                icon = Icons.Filled.Search,
                                title = "No matching releases",
                                message = "Try clearing your search or enabling more publishers in Filters.",
                                primaryLabel = "Reset Filters",
                                onPrimary = {
                                    formatFilter = "all"
                                    titleFilter = ""
                                    selectedPublishers = SUPPORTED_PUBLISHERS.toSet()
                                },
                            )
                        }
                    }
                    else -> {
                        val rows = filtered.chunked(3)
                        items(rows, key = { it.first().let { r -> "${r.publisherId}_${r.title}" } }) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowItems.forEach { rel ->
                                    val isCol = colRegex.containsMatchIn(rel.title)
                                    val relKey = "rel:${rel.publisherId}:${rel.title}"
                                    val isRead = relKey in readIds
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(PanelShapes.card)
                                            .combinedClickable(
                                                onClick = { onOpenIssueDetail(rel) },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    quickActionTarget = rel
                                                },
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(2f / 3f)
                                                .clip(PanelShapes.card)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                        ) {
                                            if (!rel.thumb.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = rel.thumb,
                                                    contentDescription = rel.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                            // Small corner badge (dot + compact label)
                                            Surface(
                                                color = Color(0xCC0E0E11),
                                                shape = PanelShapes.thumb,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(5.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(PanelColors.publisherColor(rel.publisherId)),
                                                    )
                                                    Text(
                                                        text = if (isCol) "TPB" else "SINGLE",
                                                        fontFamily = MonoFontFamily,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                            if (isRead) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(5.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.primary),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = "Read",
                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = rel.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            minLines = 2,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        if (continueToken != null && titleFilter.isBlank()) {
                            item(key = "rel_load_more") {
                                PanelSecondaryButton(
                                    text = if (loading) "Loading…" else "Load More",
                                    onClick = { load(append = true) },
                                    enabled = !loading,
                                    modifier = Modifier.fillMaxWidth(),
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
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = PanelShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PanelSpacing.screenPadding)
                    .padding(bottom = PanelSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.lg),
            ) {
                Text("Filter Releases", style = MaterialTheme.typography.titleLarge)

                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text("Type", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    ) {
                        listOf("all" to "All", "single" to "Singles", "collection" to "Collections").forEach { (code, label) ->
                            PanelChip(
                                label = label,
                                selected = formatFilter == code,
                                onClick = { formatFilter = code },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text("Publishers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    ) {
                        SUPPORTED_PUBLISHERS.forEach { pubId ->
                            val selected = pubId in selectedPublishers
                            PanelChip(
                                label = PanelColors.publisherLabel(pubId),
                                selected = selected,
                                leadingDotColor = PanelColors.publisherColor(pubId),
                                onClick = {
                                    selectedPublishers = if (selected && selectedPublishers.size > 1) {
                                        selectedPublishers - pubId
                                    } else {
                                        selectedPublishers + pubId
                                    }
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                ) {
                    PanelSecondaryButton(
                        text = "Reset",
                        onClick = {
                            formatFilter = "all"
                            selectedPublishers = SUPPORTED_PUBLISHERS.toSet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PanelPrimaryButton(
                        text = "Done",
                        onClick = { showFilterSheet = false },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    quickActionTarget?.let { rel ->
        val relKey = "rel:${rel.publisherId}:${rel.title}"
        val isRead = relKey in readIds
        ModalBottomSheet(
            onDismissRequest = { quickActionTarget = null },
            shape = PanelShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PanelSpacing.screenPadding)
                    .padding(bottom = PanelSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
            ) {
                Text(
                    text = rel.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = PanelSpacing.sm),
                )
                QuickActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to Pull List") {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAddToPullList(rel)
                    quickActionTarget = null
                }
                QuickActionRow(Icons.Filled.Download, "Find & Download") {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    quickActionTarget = null
                    if (dlSource != null) {
                        if (dlSource.id == "getcomics" || dlSource.id == "comics_codes") {
                            scope.launch {
                                onFeedback(if (dlSource.id == "getcomics") "Finding GetComics direct download…" else "Finding ${dlSource.name} page…")
                                val resolved = MarvelApi.resolveSourcePageUrl(dlSource, rel.title, null)
                                openOrDownloadSourceUrl(context, dlSource, rel.title, resolved, onFeedback)
                            }
                        } else {
                            triggerComicSource(context, dlSource, rel.title, onFeedback)
                        }
                    } else {
                        onOpenIssueDetail(rel)
                    }
                }
                QuickActionRow(Icons.Filled.Check, if (isRead) "Mark as unread" else "Mark as read") {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleMarkRead(rel)
                    quickActionTarget = null
                }
            }
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        shape = PanelShapes.card,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PanelSpacing.touchTarget),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PanelSpacing.md, vertical = PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

// ---------------------------------------------------------------------------
// STAGE 4: SEARCH
// ---------------------------------------------------------------------------

private data class SearchSourceOption(val id: String, val label: String, val publisherId: String?)

private val SEARCH_SOURCES = listOf(
    SearchSourceOption("fandom", "Marvel", "marvel"),
    SearchSourceOption("dc", "DC DB", "dc"),
    SearchSourceOption("image", "Image", "image"),
    SearchSourceOption("dark_horse", "Dark Horse", "dark_horse"),
    SearchSourceOption("wiki", "Wiki", null),
)

@Composable
fun LookupScreen(
    catalog: Catalog,
    favoritePublishers: Set<String> = SUPPORTED_PUBLISHERS.toSet(),
    query: String,
    source: String,
    results: List<LookupItem>,
    loading: Boolean,
    error: String?,
    suggestedQueries: List<String>,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onSourceChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onOpenMilestone: (Milestone) -> Unit,
    onOpenFeaturedRun: (FeaturedComicRun) -> Unit = {},
    onOpenIssueDetail: (LookupItem) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }
    var showSourceMenu by remember { mutableStateOf(false) }

    val activeSourceOption = remember(source) {
        SEARCH_SOURCES.find { it.id == source } ?: SEARCH_SOURCES.first()
    }

    // Debounced live search (300ms)
    LaunchedEffect(query, source) {
        val trimmed = query.trim()
        if (trimmed.length >= 2) {
            delay(300)
            onSearch(trimmed)
        }
    }

    // Filter Iconic Runs strictly to the selected source/publisher
    val exploreFeaturedRuns = remember(source, favoritePublishers) {
        val targetPub = activeSourceOption.publisherId
        if (targetPub != null) {
            FEATURED_COMIC_RUNS.filter { it.publisherId == targetPub }
        } else {
            val chosen = FEATURED_COMIC_RUNS.filter { it.publisherId in favoritePublishers }
            chosen.ifEmpty { FEATURED_COMIC_RUNS }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PanelSpacing.screenPadding,
                end = PanelSpacing.screenPadding,
                top = PanelSpacing.sm,
                bottom = 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            item(key = "lookup_bar") {
                ExpressiveSearchPill(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = "Search issues, series, or characters",
                    onSearch = { if (query.isNotBlank()) onSearch(query) },
                    modifier = Modifier.fillMaxWidth(),
                    trailingContent = {
                        Box {
                            Surface(
                                onClick = { showSourceMenu = true },
                                shape = PanelShapes.chip,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.heightIn(min = 34.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (activeSourceOption.publisherId != null) {
                                        Box(
                                            Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(PanelColors.publisherColor(activeSourceOption.publisherId)),
                                        )
                                    }
                                    Text(
                                        text = activeSourceOption.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = "Choose source",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSourceMenu,
                                onDismissRequest = { showSourceMenu = false },
                            ) {
                                SEARCH_SOURCES.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                            ) {
                                                if (opt.publisherId != null) {
                                                    Box(
                                                        Modifier
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(PanelColors.publisherColor(opt.publisherId)),
                                                    )
                                                }
                                                Text(
                                                    opt.label,
                                                    fontWeight = if (opt.id == source) FontWeight.SemiBold else FontWeight.Normal,
                                                )
                                            }
                                        },
                                        onClick = {
                                            showSourceMenu = false
                                            onSourceChange(opt.id)
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
            }

            // Hide suggested chips once user types
            if (query.isBlank()) {
                if (recentSearches.isNotEmpty()) {
                    item(key = "recent_searches") {
                        Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Recent",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = onClearRecentSearches,
                                    contentPadding = PaddingValues(horizontal = PanelSpacing.sm, vertical = 0.dp),
                                ) {
                                    Text("Clear", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                items(recentSearches, key = { "rec_$it" }) { item ->
                                    PanelChip(
                                        label = item,
                                        selected = false,
                                        onClick = {
                                            onQueryChange(item)
                                            onSearch(item)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (suggestedQueries.isNotEmpty()) {
                    item(key = "suggested_queries") {
                        Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs)) {
                            Text(
                                "Suggested",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                items(suggestedQueries, key = { "sug_$it" }) { chip ->
                                    PanelChip(
                                        label = chip,
                                        selected = false,
                                        onClick = {
                                            onQueryChange(chip)
                                            onSearch(chip)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (exploreFeaturedRuns.isNotEmpty()) {
                    item(key = "explore_runs_hdr") {
                        PanelSectionHeader(
                            title = "Explore Iconic Runs",
                            modifier = Modifier.padding(top = PanelSpacing.sm),
                        )
                    }
                    items(exploreFeaturedRuns.chunked(3), key = { "explore_${it.first().id}" }) { rowRuns ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowRuns.forEach { run ->
                                PanelCoverCard(
                                    title = run.title,
                                    coverUrl = run.coverUrl,
                                    badgeText = PanelColors.publisherLabel(run.publisherId).uppercase(),
                                    publisherId = run.publisherId,
                                    onClick = { onOpenFeaturedRun(run) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(3 - rowRuns.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                // Active query states
                when {
                    loading -> {
                        items(6, key = { "search_sk_$it" }) {
                            PanelRowSkeleton()
                        }
                    }
                    error != null -> {
                        item(key = "search_error") {
                            PanelErrorState(
                                message = error,
                                onRetry = { onSearch(query) },
                            )
                        }
                    }
                    results.isEmpty() -> {
                        item(key = "search_empty") {
                            Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                                PanelEmptyState(
                                    icon = Icons.Filled.Search,
                                    title = "No results for \"$query\"",
                                    message = "Try a shorter title, another publisher database, or one of the suggestions below.",
                                )
                                if (suggestedQueries.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                        items(suggestedQueries.take(6), key = { "esug_$it" }) { chip ->
                                            PanelChip(
                                                label = chip,
                                                selected = false,
                                                onClick = {
                                                    onQueryChange(chip)
                                                    onSearch(chip)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        items(results, key = { "${it.sourceName}_${it.title}_${it.url}" }) { item ->
                            val isWikiDb = item.sourceName != "Wikipedia"
                            Surface(
                                onClick = {
                                    if (isWikiDb) onOpenIssueDetail(item)
                                    else openUrl(context, item.url)
                                },
                                color = MaterialTheme.colorScheme.surface,
                                shape = PanelShapes.card,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(PanelSpacing.md),
                                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(56.dp)
                                            .aspectRatio(2f / 3f)
                                            .clip(PanelShapes.thumb)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        if (!item.thumb.isNullOrBlank()) {
                                            AsyncImage(
                                                model = item.thumb,
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
                                    ) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (item.publisherId.isNotBlank()) {
                                                Box(
                                                    Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(PanelColors.publisherColor(item.publisherId)),
                                                )
                                            }
                                            Text(
                                                text = item.sourceName,
                                                fontFamily = MonoFontFamily,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                        Text(
                                            text = item.extract,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isWikiDb) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = if (isWikiDb) "Open details" else "Open in browser",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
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
}
