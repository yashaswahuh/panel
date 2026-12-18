package com.mcusite.roadmap.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.ComicSource
import com.mcusite.roadmap.FEATURED_COMIC_RUNS
import com.mcusite.roadmap.FeaturedComicRun
import com.mcusite.roadmap.LookupItem
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ReleaseItem
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.openOrDownloadSourceUrl
import com.mcusite.roadmap.openUrl
import com.mcusite.roadmap.triggerComicSource
import kotlinx.coroutines.launch
import java.util.Calendar

@Composable
fun ReleasesScreen(
    sources: List<ComicSource>,
    favoritePublishers: Set<String> = setOf("marvel", "dc", "dark_horse", "image"),
    onOpenIssueDetail: (ReleaseItem) -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cal = remember { Calendar.getInstance() }
    var year by remember { mutableIntStateOf(cal.get(Calendar.YEAR)) }
    var monthIndex by remember { mutableIntStateOf(cal.get(Calendar.MONTH)) }
    var formatFilter by remember { mutableStateOf("all") } // all | single | collection
    var pubFilter by remember { mutableStateOf("all") }
    var titleFilter by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<ReleaseItem>>(emptyList()) }
    var continueToken by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val publisherMap = remember { COMIC_PUBLISHERS.associateBy { it.id } }
    val activeReleasePubs = remember(favoritePublishers) {
        val supported = setOf("marvel", "dc", "image", "dark_horse")
        favoritePublishers.filter { it in supported }.ifEmpty { listOf("marvel") }
    }

    fun load(append: Boolean) {
        scope.launch {
            loading = true
            error = null
            try {
                val (list, next) = MarvelApi.fetchMonthlyReleases(
                    year = year,
                    monthIndex = monthIndex,
                    continueToken = if (append) continueToken else null,
                    favoritePublishers = activeReleasePubs.toSet(),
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

    LaunchedEffect(year, monthIndex, activeReleasePubs) {
        load(append = false)
    }

    val colRegex = remember { Regex("\\b(TPB|HC|Omnibus|Epic Collection|Compendium)\\b", RegexOption.IGNORE_CASE) }
    val dlSource = remember(sources) { sources.firstOrNull { it.enabled && it.isDirectDownload } }
    val filtered = remember(items, titleFilter, formatFilter, pubFilter) {
        val q = titleFilter.trim().lowercase()
        items.filter { rel ->
            val isCol = colRegex.containsMatchIn(rel.title)
            val fmtOk = when (formatFilter) {
                "single" -> !isCol
                "collection" -> isCol
                else -> true
            }
            val pubOk = pubFilter == "all" || rel.publisherId == pubFilter
            val qOk = q.isEmpty() || rel.title.lowercase().contains(q)
            fmtOk && pubOk && qOk
        }
    }

    val listState = rememberLazyListState()
    val showScrollTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 3 } }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item(key = "rel_controls") {
            ExpressiveGroupedCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            if (monthIndex == 0) { monthIndex = 11; year -= 1 } else { monthIndex -= 1 }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous month", modifier = Modifier.size(18.dp))
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "PULL LIST · ${filtered.size} TITLES",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("${MarvelApi.MONTHS[monthIndex]} $year", style = MaterialTheme.typography.headlineSmall)
                    }

                    Surface(
                        onClick = {
                            if (monthIndex == 11) { monthIndex = 0; year += 1 } else { monthIndex += 1 }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next month", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                ExpressiveConnectedButtonGroup(
                    items = listOf("all", "single", "collection"),
                    selectedItem = formatFilter,
                    onSelect = { formatFilter = it },
                    label = { code ->
                        when (code) {
                            "single" -> "Singles"
                            "collection" -> "Collections"
                            else -> "All"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                ExpressiveSearchPill(
                    value = titleFilter,
                    onValueChange = { titleFilter = it },
                    placeholder = "Filter this month's releases",
                    modifier = Modifier.fillMaxWidth(),
                )

                if (activeReleasePubs.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = pubFilter == "all",
                                onClick = { pubFilter = "all" },
                                shape = CircleShape,
                                label = { Text("All Publishers", fontSize = 11.sp) },
                            )
                        }
                        items(activeReleasePubs, key = { it }) { pubId ->
                            val pub = publisherMap[pubId]
                            FilterChip(
                                selected = pubFilter == pubId,
                                onClick = { pubFilter = pubId },
                                shape = CircleShape,
                                label = { Text(pub?.shortName ?: pubId.uppercase(), fontSize = 11.sp) },
                            )
                        }
                    }
                }
            }
        }

        if (loading && items.isEmpty()) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(size = 52.dp)
                }
            }
        } else if (error != null && items.isEmpty()) {
            item {
                ExpressiveGroupedCard {
                    Text("Could not reach Marvel Database: $error", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { openUrl(context, "https://www.marvel.com/comics/calendar") }, shape = CircleShape) {
                        Text("Open Marvel.com Calendar ↗", fontSize = 12.sp)
                    }
                }
            }
        } else {
            val pairs = filtered.chunked(2)
            items(pairs, key = { it.first().title }) { pair ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { rel ->
                        val isCollection = colRegex.containsMatchIn(rel.title)
                        Surface(
                            onClick = { onOpenIssueDetail(rel) },
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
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
                                    if (rel.thumb != null) {
                                        AsyncImage(
                                            model = rel.thumb,
                                            contentDescription = rel.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Text(
                                            "No Cover",
                                            fontSize = 11.sp,
                                            modifier = Modifier.align(Alignment.Center),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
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
                                        val pubShort = publisherMap[rel.publisherId]?.shortName
                                        Text(
                                            text = listOfNotNull(pubShort, if (isCollection) "TPB" else "SINGLE").joinToString(" · "),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCollection) MaterialTheme.colorScheme.secondary else Color.White,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }

                                    if (dlSource != null) {
                                        Surface(
                                            onClick = {
                                                if (dlSource.id == "getcomics" || dlSource.id == "comics_codes") {
                                                    scope.launch {
                                                        onFeedback("Finding ${dlSource.name} page…")
                                                        val resolved = MarvelApi.resolveSourcePageUrl(dlSource, rel.title, null)
                                                        openOrDownloadSourceUrl(context, dlSource, rel.title, resolved, onFeedback)
                                                    }
                                                } else {
                                                    triggerComicSource(context, dlSource, rel.title, onFeedback)
                                                }
                                            },
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = "Download from ${dlSource.name}",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier
                                                    .padding(6.dp)
                                                    .size(14.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    rel.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    minLines = 2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            if (continueToken != null && titleFilter.isBlank()) {
                item {
                    FilledTonalButton(
                        onClick = { load(append = true) },
                        enabled = !loading,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (loading) "Loading…" else "Load More Releases", fontWeight = FontWeight.Bold)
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
                .padding(end = 16.dp, bottom = 96.dp),
        )
    }
}

@Composable
fun LookupScreen(
    catalog: Catalog,
    favoritePublishers: Set<String> = setOf("marvel", "dc", "dark_horse", "image"),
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
    val publisherMap = remember { COMIC_PUBLISHERS.associateBy { it.id } }
    val exploreFeaturedRuns = remember(favoritePublishers) {
        val chosen = FEATURED_COMIC_RUNS.filter { it.publisherId in favoritePublishers }
        (if (chosen.isNotEmpty()) chosen else FEATURED_COMIC_RUNS).take(8)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item(key = "lookup_controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Search",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                ExpressiveConnectedButtonGroup(
                    items = listOf("fandom", "dc", "image", "wiki"),
                    selectedItem = source,
                    onSelect = onSourceChange,
                    label = {
                        when (it) {
                            "fandom" -> "Marvel"
                            "dc" -> "DC DB"
                            "image" -> "Image"
                            else -> "Wiki"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveSearchPill(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = "Search issues, characters, or events",
                        modifier = Modifier.weight(1f),
                        onSearch = { onSearch(query) },
                    )
                    Button(
                        onClick = { onSearch(query) },
                        shape = CircleShape,
                        modifier = Modifier.height(50.dp),
                    ) {
                        Text("Go", fontWeight = FontWeight.ExtraBold)
                    }
                }

                if (suggestedQueries.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Suggested:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(suggestedQueries) { chip ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onQueryChange(chip)
                                        onSearch(chip)
                                    },
                                    shape = CircleShape,
                                    label = { Text(chip, fontSize = 11.sp) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (loading) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveLoadingIndicator(size = 52.dp)
                }
            }
        } else if (error != null) {
            item {
                ExpressiveGroupedCard {
                    Text("Lookup error: $error", style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else if (results.isEmpty()) {
            if (recentSearches.isNotEmpty()) {
                item(key = "recent_searches") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Recent",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = onClearRecentSearches) {
                                Text("Clear", fontSize = 12.sp)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(recentSearches) { item ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onQueryChange(item)
                                        onSearch(item)
                                    },
                                    shape = CircleShape,
                                    label = { Text(item, fontSize = 11.sp) },
                                )
                            }
                        }
                    }
                }
            }

            if (exploreFeaturedRuns.isNotEmpty()) {
                item(key = "explore_runs_hdr") {
                    Text(
                        "Explore Iconic Runs",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(exploreFeaturedRuns.chunked(2), key = { "explore_${it.first().id}" }) { pair ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { run ->
                            val pub = publisherMap[run.publisherId]
                            Surface(
                                onClick = { onOpenFeaturedRun(run) },
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(9.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    ) {
                                        if (!run.coverUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = run.coverUrl,
                                                contentDescription = run.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        if (pub != null) {
                                            Surface(
                                                color = Color(pub.accentHex).copy(alpha = 0.9f),
                                                shape = CircleShape,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(6.dp),
                                            ) {
                                                Text(
                                                    pub.shortName,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        run.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(results, key = { "${it.sourceName}_${it.title}" }) { item ->
                val isWikiDb = item.sourceName != "Wikipedia"
                Surface(
                    onClick = {
                        if (isWikiDb) onOpenIssueDetail(item)
                        else openUrl(context, item.url)
                    },
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .width(78.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        ) {
                            if (item.thumb != null) {
                                AsyncImage(
                                    model = item.thumb,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    item.sourceName,
                                    fontSize = 10.sp,
                                    modifier = Modifier.align(Alignment.Center),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                item.extract,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isWikiDb) {
                                    Button(
                                        onClick = { onOpenIssueDetail(item) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    ) {
                                        Text("More", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { openUrl(context, item.url) },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text("${item.sourceName} ↗", fontSize = 11.sp)
                                }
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
                .padding(end = 16.dp, bottom = 96.dp),
        )
    }
}
