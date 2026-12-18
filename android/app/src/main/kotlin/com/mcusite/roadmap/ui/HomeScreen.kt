package com.mcusite.roadmap.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.ComicLibraryEntry
import com.mcusite.roadmap.ComicPublisher
import com.mcusite.roadmap.FEATURED_COMIC_RUNS
import com.mcusite.roadmap.FeaturedComicRun
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.loadLocalCoverThumbnail
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

private val runCoverCache = ConcurrentHashMap<String, String>()

@Composable
private fun rememberRunCoverUrl(run: FeaturedComicRun): String? {
    var url by remember(run.id) { mutableStateOf(run.coverUrl ?: runCoverCache[run.id]) }
    LaunchedEffect(run.id) {
        if (!url.isNullOrBlank()) return@LaunchedEffect
        val fetched = runCatching { MarvelApi.fetchFallbackCover(run.wikiQuery) }.getOrNull()
        if (!fetched.isNullOrBlank()) {
            runCoverCache[run.id] = fetched
            url = fetched
        }
    }
    return url
}

@Composable
fun HomeScreen(
    profile: UserProfile,
    catalog: Catalog,
    readIds: Set<String>,
    library: List<ComicLibraryEntry>,
    onOpenFeaturedRun: (FeaturedComicRun) -> Unit,
    onOpenMilestone: (Milestone) -> Unit,
    onReadLocalComic: (ComicLibraryEntry) -> Unit,
    onNavigateGuide: () -> Unit,
    onNavigateReleases: () -> Unit,
    onSearchPublisher: (ComicPublisher) -> Unit,
) {
    var selectedPublisherId by remember { mutableStateOf("all") }

    val greeting = remember {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> "Good morning"
            hr < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val publisherMap = remember { COMIC_PUBLISHERS.associateBy { it.id } }

    val filteredRuns = remember(selectedPublisherId, profile.favoritePublishers) {
        val base = if (selectedPublisherId == "all") {
            FEATURED_COMIC_RUNS.sortedByDescending { it.publisherId in profile.favoritePublishers }
        } else {
            FEATURED_COMIC_RUNS.filter { it.publisherId == selectedPublisherId }
        }
        base
    }

    val heroRun = remember(filteredRuns) { filteredRuns.firstOrNull() ?: FEATURED_COMIC_RUNS.firstOrNull() }
    val heroCoverUrl = heroRun?.let { rememberRunCoverUrl(it) }
    val heroPublisher = heroRun?.let { publisherMap[it.publisherId] }

    val dcRuns = remember { FEATURED_COMIC_RUNS.filter { it.publisherId == "dc" } }
    val indieRuns = remember { FEATURED_COMIC_RUNS.filter { it.publisherId in setOf("dark_horse", "image", "idw", "boom") } }
    val upNextMilestones = remember(catalog, readIds) {
        catalog.roadmap.filterNot { it.id in readIds }.take(10)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Greeting + Publisher Chips
        item(key = "home_greeting") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$greeting, ${profile.displayName}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedPublisherId == "all",
                            onClick = { selectedPublisherId = "all" },
                            shape = CircleShape,
                            label = { Text("All Publishers", fontSize = 12.sp) },
                        )
                    }
                    items(COMIC_PUBLISHERS, key = { it.id }) { pub ->
                        FilterChip(
                            selected = selectedPublisherId == pub.id,
                            onClick = { selectedPublisherId = pub.id },
                            shape = CircleShape,
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(pub.accentHex)),
                                )
                            },
                            label = { Text(pub.shortName, fontSize = 12.sp) },
                        )
                    }
                }
            }
        }

        // Cinematic Hero Spotlight
        if (heroRun != null) {
        item(key = "home_hero") {
            Surface(
                onClick = { onOpenFeaturedRun(heroRun) },
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(236.dp),
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (heroCoverUrl != null) {
                        AsyncImage(
                            model = heroCoverUrl,
                            contentDescription = heroRun.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(heroPublisher?.accentHex ?: 0xFFE62429).copy(alpha = 0.45f),
                                            MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ),
                                    ),
                                ),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x22000000),
                                        Color(0xCC0C0C10),
                                        Color(0xF20C0C10),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (heroPublisher != null) {
                            Surface(
                                shape = CircleShape,
                                color = Color(heroPublisher.accentHex),
                            ) {
                                Text(
                                    text = "${heroPublisher.shortName} · ${heroRun.year}",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Text(
                            text = heroRun.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${heroRun.creator} · ${heroRun.issues}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD4D4D8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Button(
                                onClick = { onOpenFeaturedRun(heroRun) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Read Info", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            FilledTonalButton(
                                onClick = onNavigateReleases,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text("New Pull List", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        }

        // Continue Reading Shelf (local library)
        if (library.isNotEmpty()) {
            item(key = "home_continue") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeSectionHeader(title = "Continue Reading")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(library.take(8), key = { it.id }) { entry ->
                            HomeLocalContinueCard(
                                entry = entry,
                                onClick = { onReadLocalComic(entry) },
                            )
                        }
                    }
                }
            }
        }

        // Featured Runs Carousel (filtered or personalized)
        item(key = "home_featured_runs") {
            val sectionTitle = if (selectedPublisherId == "all") "Essential Series Across Publishers"
            else "${publisherMap[selectedPublisherId]?.name ?: "Featured"} Spotlight"
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeSectionHeader(title = sectionTitle)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(filteredRuns, key = { it.id }) { run ->
                        HomeFeaturedRunCard(
                            run = run,
                            publisher = publisherMap[run.publisherId],
                            onClick = { onOpenFeaturedRun(run) },
                        )
                    }
                }
            }
        }

        // Browse by Publisher Rail
        item(key = "home_publishers") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeSectionHeader(title = "Browse Publishers")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(COMIC_PUBLISHERS, key = { "pub_${it.id}" }) { pub ->
                        Surface(
                            onClick = { onSearchPublisher(pub) },
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.width(154.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    Modifier
                                        .width(28.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color(pub.accentHex)),
                                )
                                Text(pub.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    pub.tagline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // DC Spotlight (when viewing All)
        if (selectedPublisherId == "all") {
            item(key = "home_dc_row") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeSectionHeader(
                        title = "DC Comics Essentials",
                        actionLabel = "Search DC",
                        onAction = { publisherMap["dc"]?.let(onSearchPublisher) },
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(dcRuns, key = { "dc_${it.id}" }) { run ->
                            HomeFeaturedRunCard(
                                run = run,
                                publisher = publisherMap[run.publisherId],
                                onClick = { onOpenFeaturedRun(run) },
                            )
                        }
                    }
                }
            }

            item(key = "home_indie_row") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeSectionHeader(title = "Dark Horse, Image & Indie Icons")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(indieRuns, key = { "indie_${it.id}" }) { run ->
                            HomeFeaturedRunCard(
                                run = run,
                                publisher = publisherMap[run.publisherId],
                                onClick = { onOpenFeaturedRun(run) },
                            )
                        }
                    }
                }
            }
        }

        // Marvel Guide Up Next Carousel
        if (upNextMilestones.isNotEmpty() && (selectedPublisherId == "all" || selectedPublisherId == "marvel")) {
            item(key = "home_guide_row") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeSectionHeader(
                        title = "Marvel Guide · Up Next",
                        actionLabel = "Full Guide",
                        onAction = onNavigateGuide,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(upNextMilestones, key = { "guide_${it.id}" }) { m ->
                            val bmp = remember(m.id) { decodeBase64Cover(m.id, m.cover) }
                            Surface(
                                onClick = { onOpenMilestone(m) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.width(126.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    ) {
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = m.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Text(
                                        m.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontSize = 12.sp,
                                        minLines = 2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(2.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun HomeFeaturedRunCard(
    run: FeaturedComicRun,
    publisher: ComicPublisher?,
    onClick: () -> Unit,
) {
    val coverUrl = rememberRunCoverUrl(run)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.width(132.dp),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (coverUrl != null) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = run.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(publisher?.accentHex ?: 0xFFE62429).copy(alpha = 0.25f))
                            .padding(8.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) {
                        Text(
                            run.title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (publisher != null) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC0A0A0F),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    ) {
                        Text(
                            publisher.shortName,
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                run.title,
                style = MaterialTheme.typography.titleSmall,
                fontSize = 12.sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                run.year,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun HomeLocalContinueCard(
    entry: ComicLibraryEntry,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath, entry.coverUrl) {
        if (entry.coverUrl == null) {
            localThumb = loadLocalCoverThumbnail(context, entry.filePath)
        }
    }
    val pct = if (entry.totalPages > 0) ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.width(220.dp),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                when {
                    !entry.coverUrl.isNullOrBlank() -> AsyncImage(
                        model = entry.coverUrl,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    localThumb != null -> Image(
                        bitmap = localThumb!!,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.totalPages > 0) {
                    ExpressiveWavyProgressBar(progress = pct, height = 5.dp)
                    Text(
                        "Page ${entry.currentPage + 1}/${entry.totalPages}",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
