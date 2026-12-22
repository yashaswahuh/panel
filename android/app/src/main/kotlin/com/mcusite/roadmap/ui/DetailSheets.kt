package com.mcusite.roadmap.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.Catalog
import com.mcusite.roadmap.ComicLibraryEntry
import com.mcusite.roadmap.ComicSource
import com.mcusite.roadmap.Era
import com.mcusite.roadmap.IssueDetail
import com.mcusite.roadmap.LookupItem
import com.mcusite.roadmap.MarvelApi
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.ResolvedIssue
import com.mcusite.roadmap.WikiDetail
import com.mcusite.roadmap.cleanComicFileName
import com.mcusite.roadmap.decodeBase64Cover
import com.mcusite.roadmap.estimateScope
import com.mcusite.roadmap.filterDbSourcesForPublisher
import com.mcusite.roadmap.formatComicDisplayTitle
import com.mcusite.roadmap.isNeedsConversionFormat
import com.mcusite.roadmap.loadLocalCoverThumbnail
import com.mcusite.roadmap.openOrDownloadSourceUrl
import com.mcusite.roadmap.openUrl
import com.mcusite.roadmap.parseMilestoneIssues
import com.mcusite.roadmap.recommendQuizTrack
import com.mcusite.roadmap.triggerComicSource
import com.mcusite.roadmap.ui.theme.ExpressiveMotion
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import com.mcusite.roadmap.urlEnc
import kotlinx.coroutines.launch

data class IssueTarget(
    val titleOrUrl: String,
    val thumbHint: String? = null,
    val fallbackUrl: String? = null,
    val parentMilestone: Milestone? = null,
    val localEntry: ComicLibraryEntry? = null,
    val publisherId: String? = null,
    val preResolvedLinks: Map<String, String> = emptyMap(),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcesActionSection(
    query: String,
    sources: List<ComicSource>,
    preResolvedLinks: Map<String, String> = emptyMap(),
    yearHint: String? = null,
    onOpenSettings: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled = remember(sources) { sources.filter { it.enabled } }

    ExpressiveGroupedCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(
            "DOWNLOAD COMICS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            enabled.forEach { src ->
                val handleClick: () -> Unit = {
                    val directUrl = preResolvedLinks[src.id]
                    if (src.id == "getcomics" || (src.id == "comics_codes" && directUrl.isNullOrBlank())) {
                        scope.launch {
                            onFeedback(if (src.id == "getcomics") "Finding GetComics direct download…" else "Finding ${src.name} page…")
                            val resolved = MarvelApi.resolveSourcePageUrl(src, query, directUrl, yearHint)
                            openOrDownloadSourceUrl(context, src, query, resolved, onFeedback)
                        }
                    } else if (!directUrl.isNullOrBlank()) {
                        openOrDownloadSourceUrl(context, src, query, directUrl, onFeedback)
                    } else {
                        triggerComicSource(context, src, query, onFeedback)
                    }
                }
                if (src.isDirectDownload) {
                    Button(
                        onClick = handleClick,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(src.name, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    FilledTonalButton(
                        onClick = handleClick,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${src.name} ↗", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            OutlinedButton(
                onClick = onOpenSettings,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Manage Sources", fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun MilestoneDetailContent(
    item: Milestone,
    era: Era?,
    publisherId: String = "marvel",
    isDone: Boolean,
    isSaved: Boolean,
    sources: List<ComicSource>,
    dbSources: List<ComicSource>,
    onToggleRead: () -> Unit,
    onToggleSave: () -> Unit,
    onAddToList: () -> Unit,
    onOpenIssue: (ResolvedIssue) -> Unit,
    onOpenSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    localMatch: ComicLibraryEntry? = null,
    onReadLocalComic: ((ComicLibraryEntry) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val coverBitmap = remember(item.id) { decodeBase64Cover(item.id, item.cover) }
    val coverGlow = rememberDominantCoverColor(item.id, coverBitmap)
    var detail by remember(item.id) { mutableStateOf<WikiDetail?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }

    val parsedIssues = remember(item.id) { parseMilestoneIssues(item.issues) }
    var resolvedIssues by remember(item.id) { mutableStateOf<List<ResolvedIssue>>(emptyList()) }
    var issuesLoading by remember(item.id) { mutableStateOf(parsedIssues.size > 1) }

    LaunchedEffect(item.id, publisherId) {
        loading = true
        detail = runCatching { MarvelApi.fetchWikiEntry(item.wiki) }.getOrNull()
        loading = false
    }

    LaunchedEffect(item.id, publisherId) {
        if (parsedIssues.size > 1) {
            issuesLoading = true
            resolvedIssues = runCatching { MarvelApi.resolveMilestoneIssues(parsedIssues, 0, 18, publisherId = publisherId) }
                .getOrDefault(emptyList())
            issuesLoading = false
        }
    }

    val accentColor = when (item.verdict) {
        "must" -> MaterialTheme.colorScheme.primary
        "rec" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Editorial Cover Header with accent/dominant glow + halftone dots
        Box(Modifier.fillMaxWidth()) {
            HalftoneGlowHeaderBackdrop(
                glowColor = coverGlow,
                modifier = Modifier.matchParentSize(),
            )
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = PanelShapes.card,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(2f / 3f),
                ) {
                    if (coverBitmap != null) {
                        Image(
                            bitmap = coverBitmap,
                            contentDescription = "${item.title} cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (detail?.thumb != null) {
                        AsyncImage(
                            model = detail!!.thumb,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        FallbackPoster(item)
                    }
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        "${era?.num.orEmpty()} · ${item.year}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(item.title, style = MaterialTheme.typography.headlineSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpressiveVerdictBadge(verdict = item.verdict, label = item.verdictLabel)
                        ExpressiveStatPill(
                            text = estimateScope(item.issues),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        item.issues,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (localMatch != null && onReadLocalComic != null) {
                Button(
                    onClick = { onReadLocalComic(localMatch) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (localMatch.currentPage > 0) "Open in Reader (Page ${localMatch.currentPage + 1})" else "Open in Reader",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleRead()
                    },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        if (isDone) Icons.Filled.Check else Icons.Filled.RadioButtonUnchecked,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isDone) "Completed" else "Mark Read", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSave()
                    },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        if (isSaved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        tint = if (isSaved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSaved) "Saved" else "Save", fontSize = 12.sp)
                }
                FilledTonalButton(
                    onClick = onAddToList,
                    shape = CircleShape,
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to list", modifier = Modifier.size(18.dp))
                }
            }

            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(4.dp)
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                    Text("Skip guidance: ${item.skipNote}", style = MaterialTheme.typography.bodyMedium)
                }
            }

            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                Text("OVERVIEW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    text = detail?.extract?.takeIf { it.isNotBlank() && detail?.hasPlot == true } ?: item.summary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (loading) {
                    ExpressiveWavyProgressBar(progress = 0.65f, height = 5.dp)
                }
            }

            // Issues in This Run Carousel
            if (parsedIssues.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "ISSUES IN THIS RUN (${parsedIssues.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            if (issuesLoading) "Loading covers…" else "Tap to inspect",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (resolvedIssues.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(resolvedIssues, key = { it.displayLabel }) { iss ->
                                Surface(
                                    onClick = { onOpenIssue(iss) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.width(106.dp),
                                ) {
                                    Column(Modifier.padding(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(2f / 3f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        ) {
                                            if (iss.thumb != null) {
                                                AsyncImage(
                                                    model = iss.thumb,
                                                    contentDescription = iss.displayLabel,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            } else {
                                                Text(
                                                    iss.displayLabel,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .padding(6.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            iss.displayLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 14.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            if (resolvedIssues.size < parsedIssues.size) {
                                item(key = "load_more_issues") {
                                    Surface(
                                        onClick = {
                                            if (!issuesLoading) {
                                                scope.launch {
                                                    issuesLoading = true
                                                    val next = runCatching {
                                                        MarvelApi.resolveMilestoneIssues(parsedIssues, resolvedIssues.size, 18, publisherId = publisherId)
                                                    }.getOrDefault(emptyList())
                                                    resolvedIssues = resolvedIssues + next
                                                    issuesLoading = false
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .width(106.dp)
                                            .height(186.dp),
                                    ) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                if (issuesLoading) "Loading…" else "+ Load More\n(${parsedIssues.size - resolvedIssues.size})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SourcesActionSection(
                query = item.title.substringBefore("(").trim(),
                sources = sources,
                preResolvedLinks = item.links,
                yearHint = item.year,
                onOpenSettings = onOpenSettings,
                onFeedback = onFeedback,
            )

            DbSourcesSection(
                query = item.title.substringBefore("(").trim(),
                dbSources = dbSources,
                publisherId = publisherId,
                onFeedback = onFeedback,
            )

            OutlinedButton(
                onClick = {
                    val url = detail?.fullUrl ?: "https://en.wikipedia.org/wiki/${urlEnc(item.wiki)}"
                    openUrl(context, url)
                },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open Wikipedia Entry ↗", fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IssueDetailContent(
    target: IssueTarget,
    sources: List<ComicSource>,
    dbSources: List<ComicSource>,
    onNavigateIssue: (String) -> Unit,
    onBackToMilestone: () -> Unit,
    onOpenSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    onReadLocalComic: ((ComicLibraryEntry) -> Unit)? = null,
    onRematchLocalComic: ((ComicLibraryEntry) -> Unit)? = null,
    onSelectManualMatch: ((ComicLibraryEntry, LookupItem) -> Unit)? = null,
    onConvertLocalComic: ((ComicLibraryEntry) -> Unit)? = null,
    isMarkedRead: Boolean = false,
    onToggleMarkRead: (() -> Unit)? = null,
    onAddToPullList: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val localEntry = target.localEntry
    var detail by remember(target.titleOrUrl) { mutableStateOf<IssueDetail?>(null) }
    var loading by remember(target.titleOrUrl) { mutableStateOf(true) }
    var error by remember(target.titleOrUrl) { mutableStateOf<String?>(null) }
    var showAppearances by remember(target.titleOrUrl) { mutableStateOf(true) }
    var showNotes by remember(target.titleOrUrl) { mutableStateOf(false) }
    var showTrivia by remember(target.titleOrUrl) { mutableStateOf(false) }
    var showRematchDialog by remember(localEntry?.id) { mutableStateOf(false) }
    var localThumb by remember(localEntry?.filePath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(localEntry?.filePath) {
        if (localEntry != null) {
            localThumb = loadLocalCoverThumbnail(context, localEntry.filePath)
        }
    }

    LaunchedEffect(target.titleOrUrl, target.publisherId) {
        loading = true
        error = null
        try {
            detail = MarvelApi.fetchIssueDetail(target.titleOrUrl, target.fallbackUrl, target.publisherId)
            if (detail == null) error = "Could not parse issue details."
        } catch (e: Exception) {
            error = e.message ?: "Could not reach comic database."
        } finally {
            loading = false
        }
    }

    val coverUrl = detail?.coverUrl ?: target.thumbHint ?: localEntry?.coverUrl
    val rawTitle = detail?.title ?: localEntry?.title ?: MarvelApi.extractWikiTitle(target.titleOrUrl)
    val displayTitle = formatComicDisplayTitle(rawTitle)
    val externalUrl = detail?.url ?: target.fallbackUrl ?: localEntry?.matchedUrl
        ?: "https://${MarvelApi.fandomHostForPublisher(target.publisherId, rawTitle)?.first ?: "marvel.fandom.com"}/wiki/${urlEnc(rawTitle.replace(' ', '_'))}"
    val effectivePub = target.publisherId ?: MarvelApi.inferPublisherFromUrl(externalUrl)
    val openSourceLabel = detail?.sourceLabel ?: when (effectivePub) {
        "dc" -> "DC DB"
        "image" -> "Image Wiki"
        "dark_horse" -> "Dark Horse Wiki"
        "idw" -> "TMNT Wiki"
        "marvel" -> "Marvel DB"
        else -> "Reference"
    }
    val coverGlow = rememberDominantCoverColor(localEntry?.id ?: displayTitle, localThumb)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (target.parentMilestone != null) {
            Row(Modifier.padding(horizontal = 20.dp)) {
                TextButton(onClick = onBackToMilestone) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Back to ${target.parentMilestone.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Box(Modifier.fillMaxWidth()) {
            HalftoneGlowHeaderBackdrop(
                glowColor = coverGlow,
                modifier = Modifier.matchParentSize(),
            )
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = PanelShapes.card,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .width(108.dp)
                        .aspectRatio(2f / 3f),
                ) {
                    val safeRemoteCover = coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                    when {
                        localThumb != null -> Image(
                            bitmap = localThumb!!,
                            contentDescription = "$displayTitle cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        safeRemoteCover != null -> AsyncImage(
                            model = safeRemoteCover,
                            contentDescription = "$displayTitle cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }

                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (!effectivePub.isNullOrBlank()) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(PanelColors.publisherColor(effectivePub)),
                            )
                        }
                        Text(
                            text = if (localEntry != null) "IN LIBRARY · ${localEntry.format}" else "ISSUE DETAILS",
                            fontFamily = MonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(displayTitle, style = MaterialTheme.typography.titleLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        detail?.releaseDate?.let { date ->
                            ExpressiveStatPill(
                                text = date,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        detail?.coverDate?.let { cDate ->
                            ExpressiveStatPill(
                                text = cDate,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (localEntry != null && localEntry.totalPages > 0) {
                            ExpressiveStatPill(
                                text = "Page ${localEntry.currentPage + 1}/${localEntry.totalPages}",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (localEntry == null && (onAddToPullList != null || onToggleMarkRead != null)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (onAddToPullList != null) {
                        FilledTonalButton(
                            onClick = onAddToPullList,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pull List", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (onToggleMarkRead != null) {
                        OutlinedButton(
                            onClick = onToggleMarkRead,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                if (isMarkedRead) Icons.Filled.Check else Icons.Filled.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isMarkedRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isMarkedRead) "Read" else "Mark Read", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            if (localEntry != null && onReadLocalComic != null) {
                Surface(
                    shape = PanelShapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(PanelSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    ) {
                        if (localEntry.totalPages > 0) {
                            val pct = ((localEntry.currentPage + 1).toFloat() / localEntry.totalPages.toFloat()).coerceIn(0f, 1f)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Progress", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    "Page ${localEntry.currentPage + 1} of ${localEntry.totalPages}",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            PanelProgressBar(progress = pct, height = 4.dp)
                        }
                        if (isNeedsConversionFormat(localEntry.format) && onConvertLocalComic != null) {
                            PanelPrimaryButton(
                                text = "Convert to CBZ",
                                icon = Icons.Filled.Sync,
                                onClick = { onConvertLocalComic(localEntry) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            PanelPrimaryButton(
                                text = if (localEntry.currentPage > 0) "Resume reading" else "Read now",
                                icon = Icons.Filled.PlayArrow,
                                onClick = { onReadLocalComic(localEntry) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (!localEntry.originalFileName.isNullOrBlank() || onRematchLocalComic != null || onSelectManualMatch != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = localEntry.originalFileName?.let { "File: $it" } ?: localEntry.format,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (onSelectManualMatch != null || onRematchLocalComic != null) {
                                    TextButton(
                                        onClick = {
                                            if (onSelectManualMatch != null) showRematchDialog = true
                                            else onRematchLocalComic?.invoke(localEntry)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Re-match DB", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (loading) {
                ExpressiveWavyProgressBar(progress = 0.65f, height = 5.dp)
            }
            if (error != null && detail == null && localEntry == null) {
                ExpressiveGroupedCard {
                    Text(error!!, style = MaterialTheme.typography.bodySmall)
                }
            }

            detail?.let { d ->
                val credits = listOfNotNull(
                    d.writers?.let { "Writers" to it },
                    d.pencilers?.let { "Pencilers" to it },
                    d.inkers?.let { "Inkers" to it },
                    d.colorists?.let { "Colorists" to it },
                    d.letterers?.let { "Letterers" to it },
                    d.coverArtists?.let { "Cover Artists" to it },
                    d.editors?.let { "Editors" to it },
                )
                if (credits.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        credits.forEach { (role, names) ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        role.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(names, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                ExpressiveGroupedCard {
                    Text("SYNOPSIS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(d.synopsis, style = MaterialTheme.typography.bodyMedium)
                }

                if (d.appearances.isNotEmpty()) {
                    IssueCollapsibleSection(
                        title = "Characters & Appearances (${d.appearances.size})",
                        items = d.appearances,
                        expanded = showAppearances,
                        onToggle = { showAppearances = !showAppearances },
                    )
                }

                if (d.notes.isNotEmpty()) {
                    IssueCollapsibleSection(
                        title = "Continuity & Notes (${d.notes.size})",
                        items = d.notes,
                        expanded = showNotes,
                        onToggle = { showNotes = !showNotes },
                    )
                }

                if (d.trivia.isNotEmpty()) {
                    IssueCollapsibleSection(
                        title = "Trivia (${d.trivia.size})",
                        items = d.trivia,
                        expanded = showTrivia,
                        onToggle = { showTrivia = !showTrivia },
                    )
                }
            }

            SourcesActionSection(
                query = displayTitle,
                sources = sources,
                preResolvedLinks = target.preResolvedLinks,
                yearHint = detail?.releaseDate ?: detail?.coverDate ?: target.parentMilestone?.year,
                onOpenSettings = onOpenSettings,
                onFeedback = onFeedback,
            )

            DbSourcesSection(
                query = displayTitle,
                dbSources = dbSources,
                publisherId = effectivePub,
                onFeedback = onFeedback,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { openUrl(context, externalUrl) },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open on $openSourceLabel ↗", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Comic Title", displayTitle))
                        onFeedback("Copied title")
                    },
                    shape = CircleShape,
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy title", modifier = Modifier.size(16.dp))
                }
            }

            val prevTitle = detail?.previousIssueTitle
            val nextTitle = detail?.nextIssueTitle
            if (prevTitle != null || nextTitle != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (prevTitle != null) {
                        FilledTonalButton(
                            onClick = { onNavigateIssue(prevTitle) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("← ${detail?.previousIssueLabel ?: "Previous"}", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (nextTitle != null) {
                        FilledTonalButton(
                            onClick = { onNavigateIssue(nextTitle) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("${detail?.nextIssueLabel ?: "Next"} →", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showRematchDialog && localEntry != null && onSelectManualMatch != null) {
        RematchComicDialog(
            entry = localEntry,
            onSelectMatch = { item ->
                showRematchDialog = false
                onSelectManualMatch(localEntry, item)
            },
            onAutoDetect = {
                showRematchDialog = false
                onRematchLocalComic?.invoke(localEntry)
            },
            onDismiss = { showRematchDialog = false },
        )
    }
}

@Composable
private fun IssueCollapsibleSection(
    title: String,
    items: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    ExpressiveGroupedCard(onClick = onToggle) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(ExpressiveMotion.defaultSpatial()) + fadeIn(ExpressiveMotion.fastEffects()),
            exit = shrinkVertically(ExpressiveMotion.defaultSpatial()) + fadeOut(ExpressiveMotion.fastEffects()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { entry ->
                    Text("• $entry", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DbSourcesSection(
    query: String,
    dbSources: List<ComicSource>,
    publisherId: String? = null,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val enabled = remember(dbSources, publisherId) { filterDbSourcesForPublisher(dbSources, publisherId) }
    if (enabled.isEmpty()) return

    ExpressiveGroupedCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Text(
            "DATABASE & REFERENCE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            enabled.forEach { src ->
                OutlinedButton(
                    onClick = { triggerComicSource(context, src, query, onFeedback) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text("${src.name} ↗", fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RematchComicDialog(
    entry: ComicLibraryEntry,
    onSelectMatch: (LookupItem) -> Unit,
    onAutoDetect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember(entry.id) { mutableStateOf(cleanComicFileName(entry.originalFileName ?: entry.title)) }
    var dbSrc by remember { mutableStateOf("fandom") }
    var results by remember { mutableStateOf<List<LookupItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    fun runSearch(q: String, src: String) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            searching = true
            errMsg = null
            try {
                results = when (src) {
                    "dc" -> MarvelApi.searchDcDb(trimmed)
                    "image" -> MarvelApi.searchImageDb(trimmed)
                    "dark_horse" -> MarvelApi.searchDarkHorseDb(trimmed)
                    "wiki" -> MarvelApi.searchWikipedia(trimmed)
                    else -> MarvelApi.searchMarvelDb(trimmed)
                }
            } catch (e: Exception) {
                errMsg = e.message ?: "Search failed"
                results = emptyList()
            } finally {
                searching = false
            }
        }
    }

    LaunchedEffect(entry.id, dbSrc) {
        runSearch(query, dbSrc)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Match Comic", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search title") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch(query, dbSrc) }),
                    trailingIcon = {
                        IconButton(onClick = { runSearch(query, dbSrc) }) {
                            Icon(Icons.Filled.Search, contentDescription = "Search")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        "fandom" to "Marvel",
                        "dc" to "DC",
                        "image" to "Image",
                        "dark_horse" to "Dark Horse",
                        "wiki" to "Wiki",
                    ).forEach { (id, label) ->
                        FilterChip(
                            selected = dbSrc == id,
                            onClick = { dbSrc = id },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
                if (searching) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else if (errMsg != null) {
                    Text(errMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else if (results.isEmpty()) {
                    Text("No matches found. Try editing the search.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results, key = { it.url.ifBlank { it.title } }) { item ->
                            Surface(
                                shape = PanelShapes.card,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(PanelShapes.card)
                                    .clickable { onSelectMatch(item) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 40.dp, height = 58.dp)
                                            .clip(PanelShapes.thumb)
                                            .background(MaterialTheme.colorScheme.surface),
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
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            formatComicDisplayTitle(item.title),
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            item.extract,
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            TextButton(onClick = onAutoDetect) { Text("Auto-detect") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartQuizSheet(
    catalog: Catalog,
    onDismiss: () -> Unit,
    onApply: (trackId: String, verdictMode: String, firstItem: Milestone) -> Unit,
) {
    var exp by remember { mutableStateOf("mcu") }
    var vibe by remember { mutableStateOf("events") }
    var budget by remember { mutableStateOf("core") }

    val (recTrackId, recVerdict) = recommendQuizTrack(exp, vibe, budget)
    val track = catalog.tracks.find { it.id == recTrackId } ?: catalog.tracks.first()
    val firstId = track.ids?.firstOrNull() ?: "m3"
    val firstItem = catalog.roadmap.find { it.id == firstId } ?: catalog.roadmap.first()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Text("Find Your Starting Point", style = MaterialTheme.typography.headlineSmall)

            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                QuizRow(
                    title = "1. Familiarity with Marvel Comics?",
                    options = listOf("new" to "Brand New", "mcu" to "MCU Fan", "casual" to "Some Runs", "all" to "Completionist"),
                    selected = exp,
                    onSelect = { exp = it },
                )
            }
            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                QuizRow(
                    title = "2. What vibe sounds best?",
                    options = listOf("events" to "Big Events", "spidey" to "Spidey/Noir", "xmen" to "X-Men", "cosmic" to "Cosmic", "current" to "2024–26"),
                    selected = vibe,
                    onSelect = { vibe = it },
                )
            }
            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                QuizRow(
                    title = "3. How deep do you want to go?",
                    options = listOf("quick" to "Must-Reads", "core" to "Skip Filler", "deep" to "Full Track"),
                    selected = budget,
                    onSelect = { budget = it },
                )
            }

            ExpressiveGroupedCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
            ) {
                Text("Recommended: ${track.label}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Start at ${firstItem.title} (${firstItem.year}). ${track.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = { onApply(recTrackId, recVerdict, firstItem) },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                ) {
                    Text("Start This Path →", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun QuizRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options) { (key, label) ->
                FilterChip(
                    selected = selected == key,
                    onClick = { onSelect(key) },
                    shape = CircleShape,
                    label = { Text(label, fontSize = 12.sp) },
                )
            }
        }
    }
}

@Composable
fun ExportDialog(
    initialJson: String,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onImport: (String) -> Unit,
    onReset: () -> Unit,
) {
    var text by remember { mutableStateOf(initialJson) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync Progress", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Shares read checkmarks, bookmarks, and custom sources with the Web version.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onCopy(text) }, shape = CircleShape) { Text("Copy", fontSize = 12.sp) }
                    Button(onClick = { onImport(text) }, shape = CircleShape) { Text("Import", fontSize = 12.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        dismissButton = {
            TextButton(onClick = onReset) {
                Text("Clear All", color = MaterialTheme.colorScheme.primary)
            }
        },
    )
}
