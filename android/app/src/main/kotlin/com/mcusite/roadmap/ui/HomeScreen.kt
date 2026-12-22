package com.mcusite.roadmap.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.ComicLibraryEntry
import com.mcusite.roadmap.ComicPublisher
import com.mcusite.roadmap.FEATURED_COMIC_RUNS
import com.mcusite.roadmap.FeaturedComicRun
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ReleaseItem
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.loadLocalCoverThumbnail
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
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
    onNavigateLibrary: () -> Unit = {},
    onOpenReleaseDetail: (ReleaseItem) -> Unit = {},
    onSearchPublisher: (ComicPublisher) -> Unit = {},
    readingStreak: Int = 0,
) {
    val greeting = remember {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hr < 12 -> "Good morning"
            hr < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val continueItems = remember(library) {
        library.sortedWith(
            compareByDescending<ComicLibraryEntry> { it.currentPage > 0 }
                .thenByDescending { it.lastOpenedAt },
        ).take(8)
    }
    val nextMilestone = remember(catalog, readIds) {
        catalog.roadmap.firstOrNull { it.id !in readIds }
    }
    val essentialRuns = remember(profile.favoritePublishers) {
        FEATURED_COMIC_RUNS.sortedByDescending { it.publisherId in profile.favoritePublishers }
    }
    val featuredRun = essentialRuns.firstOrNull()
    val rowRuns = remember(essentialRuns) { essentialRuns.drop(1) }

    val cal = remember { Calendar.getInstance() }
    val year = cal.get(Calendar.YEAR)
    val monthIndex = cal.get(Calendar.MONTH)
    var monthReleases by remember { mutableStateOf<List<ReleaseItem>>(emptyList()) }
    var releasesLoading by remember { mutableStateOf(false) }
    var releasesError by remember { mutableStateOf<String?>(null) }
    var releasesRetryNonce by remember { mutableIntStateOf(0) }

    val activeReleasePubs = remember(profile.favoritePublishers) {
        val supported = setOf("marvel", "dc", "image", "dark_horse")
        profile.favoritePublishers.filter { it in supported }.toSet().ifEmpty { setOf("marvel", "dc", "image", "dark_horse") }
    }

    LaunchedEffect(year, monthIndex, activeReleasePubs, releasesRetryNonce) {
        releasesLoading = true
        releasesError = null
        try {
            val (items, _) = MarvelApi.fetchMonthlyReleases(
                year = year,
                monthIndex = monthIndex,
                continueToken = null,
                favoritePublishers = activeReleasePubs,
            )
            monthReleases = items.take(12)
        } catch (e: Exception) {
            releasesError = e.message ?: "Could not load this month's releases"
        } finally {
            releasesLoading = false
        }
    }

    val colRegex = remember { Regex("\\b(TPB|HC|Omnibus|Epic Collection|Compendium)\\b", RegexOption.IGNORE_CASE) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PanelSpacing.screenPadding,
            end = PanelSpacing.screenPadding,
            top = PanelSpacing.sm,
            bottom = 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sectionGap),
    ) {
        // 1. Small 1-line greeting + Continue Reading Hero
        item(key = "home_continue_section") {
            Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$greeting, ${profile.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (readingStreak >= 1) {
                        Surface(
                            shape = PanelShapes.chip,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocalFireDepartment,
                                    contentDescription = "$readingStreak day reading streak",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "${readingStreak}d",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }

                if (continueItems.isNotEmpty()) {
                    PanelSectionHeader(
                        title = "Continue Reading",
                        actionLabel = "See all",
                        onAction = onNavigateLibrary,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                    ) {
                        items(continueItems, key = { it.id }) { entry ->
                            HomeContinueHeroCard(
                                entry = entry,
                                onClick = { onReadLocalComic(entry) },
                            )
                        }
                    }
                } else {
                    PanelEmptyState(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = "Start your reading shelf",
                        message = "Open the reading guide or add a comics folder in your library to resume right where you left off.",
                        primaryLabel = "Explore Guide",
                        onPrimary = onNavigateGuide,
                        secondaryLabel = "Open Library",
                        onSecondary = onNavigateLibrary,
                    )
                }
            }
        }

        // 2. Next in your Guide (one compact card with Open button)
        if (nextMilestone != null) {
            item(key = "home_next_guide") {
                val era = remember(catalog, nextMilestone) { catalog.eras.find { it.id == nextMilestone.era } }
                val bmp = remember(nextMilestone.id) { decodeBase64Cover(nextMilestone.id, nextMilestone.cover) }
                var guideFallbackCover by remember(nextMilestone.id) { mutableStateOf<String?>(null) }
                LaunchedEffect(nextMilestone.id, bmp) {
                    if (bmp == null) {
                        guideFallbackCover = runCatching {
                            MarvelApi.fetchFallbackCover(nextMilestone.wiki.ifBlank { nextMilestone.title })
                        }.getOrNull()
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                    PanelSectionHeader(
                        title = "Next in your Guide",
                        actionLabel = "See all",
                        onAction = onNavigateGuide,
                    )
                    Surface(
                        onClick = { onOpenMilestone(nextMilestone) },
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
                                    .width(56.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(PanelShapes.thumb)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                when {
                                    bmp != null -> Image(
                                        bitmap = bmp,
                                        contentDescription = nextMilestone.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    !guideFallbackCover.isNullOrBlank() -> AsyncImage(
                                        model = guideFallbackCover,
                                        contentDescription = nextMilestone.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    else -> FallbackPoster(nextMilestone)
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
                            ) {
                                Text(
                                    text = listOfNotNull(era?.num, nextMilestone.year).joinToString(" · "),
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                                Text(
                                    text = nextMilestone.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = nextMilestone.issues,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = { onOpenMilestone(nextMilestone) },
                                shape = PanelShapes.chip,
                                contentPadding = PaddingValues(horizontal = PanelSpacing.lg, vertical = PanelSpacing.sm),
                            ) {
                                Text("Open", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // 3. New this month (horizontal row from Releases)
        item(key = "home_new_releases") {
            Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                PanelSectionHeader(
                    title = "New this month",
                    actionLabel = "See all",
                    onAction = onNavigateReleases,
                )
                when {
                    releasesLoading && monthReleases.isEmpty() -> {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                            items(4, key = { "rel_sk_$it" }) {
                                PanelCoverSkeleton(modifier = Modifier.width(116.dp))
                            }
                        }
                    }
                    releasesError != null && monthReleases.isEmpty() -> {
                        PanelErrorState(
                            message = releasesError!!,
                            onRetry = { releasesRetryNonce++ },
                        )
                    }
                    monthReleases.isNotEmpty() -> {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                            items(monthReleases, key = { "${it.publisherId}_${it.title}" }) { rel ->
                                val isCol = colRegex.containsMatchIn(rel.title)
                                PanelCoverCard(
                                    title = rel.title,
                                    coverUrl = rel.thumb,
                                    badgeText = if (isCol) "TPB" else "NEW",
                                    publisherId = rel.publisherId,
                                    onClick = { onOpenReleaseDetail(rel) },
                                    modifier = Modifier.width(116.dp),
                                )
                            }
                        }
                    }
                    else -> {
                        Surface(
                            shape = PanelShapes.card,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No releases listed for ${MarvelApi.MONTHS[monthIndex]} $year yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(PanelSpacing.lg),
                            )
                        }
                    }
                }
            }
        }

        // 4. Essential Series (compact Featured card + horizontal cover row)
        if (essentialRuns.isNotEmpty()) {
            item(key = "home_essential_series") {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                    PanelSectionHeader(title = "Essential Series")

                    if (featuredRun != null) {
                        HomeCompactFeaturedCard(
                            run = featuredRun,
                            onClick = { onOpenFeaturedRun(featuredRun) },
                        )
                    }

                    if (rowRuns.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                            items(rowRuns, key = { it.id }) { run ->
                                HomeEssentialRunCard(
                                    run = run,
                                    onClick = { onOpenFeaturedRun(run) },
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
private fun HomeContinueHeroCard(
    entry: ComicLibraryEntry,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath) {
        localThumb = loadLocalCoverThumbnail(context, entry.filePath)
    }
    val httpCover = entry.coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    val pct = if (entry.totalPages > 0) {
        ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        onClick = onClick,
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.width(268.dp),
    ) {
        Row(
            modifier = Modifier.padding(PanelSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .aspectRatio(2f / 3f)
                    .clip(PanelShapes.thumb)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                when {
                    localThumb != null -> Image(
                        bitmap = localThumb!!,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    httpCover != null -> AsyncImage(
                        model = httpCover,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = entry.format,
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.totalPages > 0) {
                    PanelProgressBar(progress = pct, height = 4.dp)
                    Text(
                        text = "Page ${entry.currentPage + 1} of ${entry.totalPages}",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Tap to start reading",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeCompactFeaturedCard(
    run: FeaturedComicRun,
    onClick: () -> Unit,
) {
    val coverUrl = rememberRunCoverUrl(run)
    Surface(
        onClick = onClick,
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
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .clip(PanelShapes.thumb)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = coverUrl,
                        contentDescription = run.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(PanelColors.publisherColor(run.publisherId)),
                    )
                    Text(
                        text = "Featured · ${PanelColors.publisherLabel(run.publisherId)} · ${run.year}",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = run.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${run.creator} · ${run.issues}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeEssentialRunCard(
    run: FeaturedComicRun,
    onClick: () -> Unit,
) {
    val coverUrl = rememberRunCoverUrl(run)
    PanelCoverCard(
        title = run.title,
        coverUrl = coverUrl,
        subtitle = run.year,
        badgeText = PanelColors.publisherLabel(run.publisherId).uppercase(),
        publisherId = run.publisherId,
        onClick = onClick,
        modifier = Modifier.width(116.dp),
    )
}
