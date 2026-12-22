package com.mcusite.roadmap.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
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
import com.mcusite.roadmap.ComicLibraryEntry
import com.mcusite.roadmap.CustomListItem
import com.mcusite.roadmap.CustomReadingList
import com.mcusite.roadmap.LibraryFolder
import com.mcusite.roadmap.Milestone
import com.mcusite.roadmap.formatComicDisplayTitle
import com.mcusite.roadmap.isNeedsConversionFormat
import com.mcusite.roadmap.loadLocalCoverThumbnail
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    catalog: Catalog,
    readIds: Set<String>,
    library: List<ComicLibraryEntry>,
    folders: List<LibraryFolder>,
    scanningFolder: Boolean,
    recognizingMetadata: Boolean,
    customLists: List<CustomReadingList>,
    onAddFolder: (Uri) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRefreshFolders: () -> Unit,
    onImportAndOpen: (Uri) -> Unit,
    onOpenEntryDetails: (ComicLibraryEntry) -> Unit,
    onReadNow: (ComicLibraryEntry) -> Unit,
    onConvertEntry: (ComicLibraryEntry) -> Unit = {},
    onRemoveEntry: (ComicLibraryEntry) -> Unit,
    onRemoveEntries: (Set<String>) -> Unit = {},
    onMarkEntriesFinished: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onUpdateCustomLists: (List<CustomReadingList>) -> Unit,
    onOpenMilestone: (Milestone) -> Unit,
    onSelectTrackInGuide: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = PanelMotion.rememberReduceMotion()
    var subTab by remember { mutableIntStateOf(0) } // 0 = My Comics, 1 = Lists
    var showCreateListDialog by remember { mutableStateOf(false) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var isGrid by remember { mutableStateOf(true) }
    var sortMode by remember { mutableStateOf("recent") } // recent | title | progress
    var expandedListId by remember { mutableStateOf<String?>(null) }
    var addComicTarget by remember { mutableStateOf<ComicLibraryEntry?>(null) }
    var addBulkListTargets by remember { mutableStateOf<List<ComicLibraryEntry>?>(null) }
    var deleteListTarget by remember { mutableStateOf<CustomReadingList?>(null) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var comicSearch by remember { mutableStateOf("") }
    var comicStatus by remember { mutableStateOf("all") } // all | reading | unread | finished

    val inSelectionMode = selectedIds.isNotEmpty()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportAndOpen(uri)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onAddFolder(uri)
    }

    fun launchFilePicker() {
        filePicker.launch(
            arrayOf(
                "application/vnd.comicbook+zip",
                "application/x-cbz",
                "application/zip",
                "application/pdf",
                "application/octet-stream",
                "*/*",
            ),
        )
    }

    val filteredComics = remember(library, comicSearch, comicStatus, sortMode) {
        val q = comicSearch.trim().lowercase()
        val base = library.filter { e ->
            val matchQ = q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                (e.originalFileName?.lowercase()?.contains(q) == true)
            val isFinished = e.totalPages > 0 && e.currentPage >= e.totalPages - 1
            val isReading = e.currentPage > 0 && !isFinished
            val isUnread = e.currentPage == 0
            val matchStatus = when (comicStatus) {
                "reading" -> isReading
                "unread" -> isUnread
                "finished" -> isFinished
                else -> true
            }
            matchQ && matchStatus
        }
        when (sortMode) {
            "title" -> base.sortedBy { it.title.lowercase() }
            "progress" -> base.sortedByDescending {
                if (it.totalPages > 0) (it.currentPage + 1).toFloat() / it.totalPages.toFloat() else 0f
            }
            else -> base.sortedByDescending { it.lastOpenedAt }
        }
    }

    val milestoneMap = remember(catalog) { catalog.roadmap.associateBy { it.id } }
    val comicMap = remember(library) { library.associateBy { it.id } }
    val continueReading = remember(library) {
        library.firstOrNull { it.currentPage > 0 && (it.totalPages <= 0 || it.currentPage < it.totalPages - 1) }
            ?: library.firstOrNull()
    }
    val pagesRead = remember(library) { library.sumOf { it.currentPage } }
    val comicsDone = remember(library) { library.count { it.totalPages > 0 && it.currentPage >= it.totalPages - 1 } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PanelSpacing.screenPadding,
            end = PanelSpacing.screenPadding,
            top = PanelSpacing.xs,
            bottom = 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
    ) {
        item(key = "library_head") {
            Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.md)) {
                if (inSelectionMode) {
                    // Contextual Multi-Select Bar
                    Surface(
                        shape = PanelShapes.card,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(PanelSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { selectedIds = emptySet() }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                                    }
                                    Text(
                                        "${selectedIds.size} selected",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        selectedIds = if (selectedIds.size == filteredComics.size) emptySet()
                                        else filteredComics.map { it.id }.toSet()
                                    },
                                ) {
                                    Text(if (selectedIds.size == filteredComics.size) "None" else "All")
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                TextButton(onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onMarkEntriesFinished(selectedIds, true)
                                    selectedIds = emptySet()
                                }) { Text("Read", style = MaterialTheme.typography.labelMedium) }
                                TextButton(onClick = {
                                    onMarkEntriesFinished(selectedIds, false)
                                    selectedIds = emptySet()
                                }) { Text("Unread", style = MaterialTheme.typography.labelMedium) }
                                TextButton(onClick = {
                                    addBulkListTargets = library.filter { it.id in selectedIds }
                                }) { Text("Add to list", style = MaterialTheme.typography.labelMedium) }
                                TextButton(onClick = {
                                    onRemoveEntries(selectedIds)
                                    selectedIds = emptySet()
                                }) { Text("Remove", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                } else {
                    // Header row: Title + Search + Grid/List + "+"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Library",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            if (scanningFolder || recognizingMetadata) {
                                Text(
                                    text = if (scanningFolder) "Scanning folders…" else "Matching metadata…",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (subTab == 0 && library.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    showSearch = !showSearch
                                    if (!showSearch) comicSearch = ""
                                },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                                    contentDescription = "Search library",
                                    tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { isGrid = !isGrid },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    imageVector = if (isGrid) Icons.AutoMirrored.Filled.FormatListBulleted else Icons.Filled.GridView,
                                    contentDescription = if (isGrid) "List view" else "Grid view",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = { showAddSheet = true },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "Add comic or folder",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                // Slim underline tabs: My Comics | Lists
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.xl)) {
                        listOf(
                            0 to "My Comics (${library.size})",
                            1 to "Lists (${catalog.tracks.count { it.id != "all" } + customLists.size})",
                        ).forEach { (idx, label) ->
                            val selected = subTab == idx
                            Column(
                                modifier = Modifier
                                    .clickable {
                                        subTab = idx
                                        selectedIds = emptySet()
                                    }
                                    .padding(vertical = PanelSpacing.sm),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }

                // Single slim horizontal row of 3 small stats
                Surface(
                    shape = PanelShapes.card,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = PanelSpacing.md, horizontal = PanelSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SlimStatCell("Pages read", "$pagesRead", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        SlimStatCell("Comics done", "$comicsDone", Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
                        SlimStatCell("Guide stops", "${readIds.size}/${catalog.roadmap.size}", Modifier.weight(1f))
                    }
                }
            }
        }

        if (subTab == 0) {
            if (showSearch && library.isNotEmpty()) {
                item(key = "lib_search") {
                    AnimatedVisibility(
                        visible = showSearch,
                        enter = fadeIn(PanelMotion.easeOutFast(reduceMotion)) + expandVertically(PanelMotion.easeOutFast(reduceMotion)),
                        exit = fadeOut(PanelMotion.easeOutFast(reduceMotion)) + shrinkVertically(PanelMotion.easeOutFast(reduceMotion)),
                    ) {
                        ExpressiveSearchPill(
                            value = comicSearch,
                            onValueChange = { comicSearch = it },
                            placeholder = "Search your library",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (continueReading != null && comicSearch.isBlank() && comicStatus == "all" && !inSelectionMode) {
                item(key = "continue_reading_card") {
                    LibraryContinueCard(
                        entry = continueReading,
                        onOpenDetails = { onOpenEntryDetails(continueReading) },
                        onReadNow = { onReadNow(continueReading) },
                    )
                }
            }

            if (library.isNotEmpty()) {
                item(key = "filter_sort_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(
                                listOf("all" to "All", "reading" to "Reading", "unread" to "Unread", "finished" to "Finished"),
                                key = { it.first },
                            ) { (code, lbl) ->
                                PanelChip(
                                    label = lbl,
                                    selected = comicStatus == code,
                                    onClick = { comicStatus = code },
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.size(44.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort comics",
                                    tint = if (sortMode != "recent") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                listOf("recent" to "Recent", "title" to "Title", "progress" to "Progress").forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                label,
                                                fontWeight = if (sortMode == code) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            sortMode = code
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredComics.isEmpty()) {
                item(key = "empty_comics") {
                    PanelEmptyState(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = if (library.isEmpty()) "Your library is empty" else "No comics match that filter",
                        message = if (library.isEmpty()) {
                            "Link a folder with .cbz, .zip, or .pdf comics. Manage folders anytime in Settings > Library & Storage."
                        } else {
                            "Try clearing your search or switching status filters."
                        },
                        primaryLabel = if (library.isEmpty()) "Add folder" else "Show all",
                        onPrimary = {
                            if (library.isEmpty()) folderPicker.launch(null)
                            else {
                                comicSearch = ""
                                comicStatus = "all"
                            }
                        },
                        secondaryLabel = if (library.isEmpty()) "Import file" else null,
                        onSecondary = if (library.isEmpty()) ({ launchFilePicker() }) else null,
                    )
                }
            } else if (isGrid) {
                items(filteredComics.chunked(3), key = { "grid_${it.first().id}" }) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { entry ->
                            LibraryGridItem(
                                entry = entry,
                                selected = entry.id in selectedIds,
                                selectionMode = inSelectionMode,
                                onClick = {
                                    if (inSelectionMode) {
                                        selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                    } else {
                                        onOpenEntryDetails(entry)
                                    }
                                },
                                onReadNow = { onReadNow(entry) },
                                onConvert = { onConvertEntry(entry) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(filteredComics, key = { it.id }) { entry ->
                    LibraryListRow(
                        entry = entry,
                        selected = entry.id in selectedIds,
                        selectionMode = inSelectionMode,
                        onClick = {
                            if (inSelectionMode) {
                                selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                            } else {
                                onOpenEntryDetails(entry)
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedIds = if (entry.id in selectedIds) selectedIds - entry.id else selectedIds + entry.id
                        },
                        onReadNow = { onReadNow(entry) },
                        onConvert = { onConvertEntry(entry) },
                        onAddToList = { addComicTarget = entry },
                        onRemove = { onRemoveEntry(entry) },
                    )
                }
            }
        } else {
            // Lists tab
            item(key = "lists_hdr") {
                PanelSectionHeader(
                    title = "Your Lists (${customLists.size})",
                    actionLabel = "New list",
                    onAction = { showCreateListDialog = true },
                )
            }

            if (customLists.isEmpty()) {
                item(key = "empty_custom_lists") {
                    PanelEmptyState(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        title = "No custom lists yet",
                        message = "Combine Guide stops and local comics into your own pull lists or weekend queues.",
                        primaryLabel = "Create list",
                        onPrimary = { showCreateListDialog = true },
                    )
                }
            } else {
                items(customLists, key = { it.id }) { list ->
                    val expanded = expandedListId == list.id
                    Surface(
                        onClick = { expandedListId = if (expanded) null else list.id },
                        shape = PanelShapes.card,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(PanelSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(list.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${list.items.size} item(s)" + if (list.note.isNotBlank()) " · ${list.note}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { deleteListTarget = list }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete list", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                                Icon(
                                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (expanded) "Collapse" else "Expand",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            AnimatedVisibility(
                                visible = expanded,
                                enter = expandVertically(PanelMotion.easeOutDefault(reduceMotion)) + fadeIn(PanelMotion.easeOutFast(reduceMotion)),
                                exit = shrinkVertically(PanelMotion.easeOutDefault(reduceMotion)) + fadeOut(PanelMotion.easeOutFast(reduceMotion)),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (list.items.isEmpty()) {
                                        Text(
                                            "Empty list — add items from Guide stops or comics.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        list.items.forEach { li ->
                                            Surface(
                                                onClick = {
                                                    if (li.type == "milestone") milestoneMap[li.refId]?.let(onOpenMilestone)
                                                    else comicMap[li.refId]?.let(onOpenEntryDetails)
                                                },
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = PanelShapes.thumb,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            if (li.type == "milestone") "GUIDE STOP" else "COMIC",
                                                            fontFamily = MonoFontFamily,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        Text(li.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    IconButton(
                                                        onClick = {
                                                            onUpdateCustomLists(
                                                                customLists.map { cur ->
                                                                    if (cur.id == list.id) cur.copy(items = cur.items.filterNot { it == li }) else cur
                                                                },
                                                            )
                                                        },
                                                        modifier = Modifier.size(36.dp),
                                                    ) {
                                                        Icon(Icons.Filled.Close, contentDescription = "Remove from list", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "tracks_hdr") {
                PanelSectionHeader(
                    title = "Curated Guide Tracks",
                    modifier = Modifier.padding(top = PanelSpacing.sm),
                )
            }

            val officialTracks = catalog.tracks.filter { it.id != "all" }
            items(officialTracks, key = { it.id }) { track ->
                val ids = track.ids.orEmpty()
                val done = ids.count { readIds.contains(it) }
                val progress = if (ids.isNotEmpty()) done.toFloat() / ids.size.toFloat() else 0f
                Surface(
                    onClick = { onSelectTrackInGuide(track.id) },
                    shape = PanelShapes.card,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(PanelSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(track.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                "$done/${ids.size}",
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(track.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PanelProgressBar(progress = progress, height = 3.dp)
                    }
                }
            }
        }
    }

    // "+" Add sheet: Import comic file or Add folder
    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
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
                Text("Add to Library", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = PanelSpacing.sm))
                Surface(
                    onClick = {
                        showAddSheet = false
                        launchFilePicker()
                    },
                    color = Color.Transparent,
                    shape = PanelShapes.card,
                    modifier = Modifier.fillMaxWidth().heightIn(min = PanelSpacing.touchTarget),
                ) {
                    Row(
                        modifier = Modifier.padding(PanelSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                    ) {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column {
                            Text("Import comic file", style = MaterialTheme.typography.bodyLarge)
                            Text("Open a single .cbz, .zip, or .pdf", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(
                    onClick = {
                        showAddSheet = false
                        folderPicker.launch(null)
                    },
                    color = Color.Transparent,
                    shape = PanelShapes.card,
                    modifier = Modifier.fillMaxWidth().heightIn(min = PanelSpacing.touchTarget),
                ) {
                    Row(
                        modifier = Modifier.padding(PanelSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                    ) {
                        Icon(Icons.Filled.CreateNewFolder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column {
                            Text("Add folder", style = MaterialTheme.typography.bodyLarge)
                            Text("Auto-sync comics without copying files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (folders.isNotEmpty()) {
                    Surface(
                        onClick = {
                            showAddSheet = false
                            onRefreshFolders()
                        },
                        color = Color.Transparent,
                        shape = PanelShapes.card,
                        modifier = Modifier.fillMaxWidth().heightIn(min = PanelSpacing.touchTarget),
                    ) {
                        Row(
                            modifier = Modifier.padding(PanelSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Column {
                                Text("Rescan folders", style = MaterialTheme.typography.bodyLarge)
                                Text("Check ${folders.size} linked folder(s) for new comics", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateListDialog) {
        var name by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateListDialog = false },
            title = { Text("New Reading List", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("List name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val n = name.trim()
                        if (n.isNotEmpty()) {
                            val newList = CustomReadingList(id = "list_${System.currentTimeMillis()}", name = n, note = note.trim())
                            onUpdateCustomLists(listOf(newList) + customLists)
                            expandedListId = newList.id
                            showCreateListDialog = false
                        }
                    },
                    shape = PanelShapes.chip,
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateListDialog = false }) { Text("Cancel") } },
        )
    }

    addComicTarget?.let { comic ->
        AddToListDialog(
            item = CustomListItem(type = "comic", refId = comic.id, title = comic.title),
            lists = customLists,
            onUpdateLists = onUpdateCustomLists,
            onDismiss = { addComicTarget = null },
        )
    }

    addBulkListTargets?.let { entries ->
        AlertDialog(
            onDismissRequest = { addBulkListTargets = null },
            title = { Text("Add ${entries.size} comic(s) to list", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs)) {
                    if (customLists.isEmpty()) {
                        Text("Create a custom list in the Lists tab first.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        customLists.forEach { list ->
                            Surface(
                                onClick = {
                                    val newItems = entries.map { CustomListItem(type = "comic", refId = it.id, title = it.title) }
                                    val next = customLists.map { cur ->
                                        if (cur.id != list.id) cur
                                        else {
                                            val existingKeys = cur.items.map { it.type to it.refId }.toSet()
                                            cur.copy(items = cur.items + newItems.filterNot { (it.type to it.refId) in existingKeys })
                                        }
                                    }
                                    onUpdateCustomLists(next)
                                    selectedIds = emptySet()
                                    addBulkListTargets = null
                                },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = PanelShapes.thumb,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(list.name, modifier = Modifier.padding(PanelSpacing.md), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addBulkListTargets = null }) { Text("Close") } },
        )
    }

    deleteListTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteListTarget = null },
            title = { Text("Delete reading list?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "\"${target.name}\" and its ${target.items.size} item(s) will be removed. Your local comic files won't be deleted.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateCustomLists(customLists.filterNot { it.id == target.id })
                        deleteListTarget = null
                    },
                    shape = PanelShapes.chip,
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteListTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SlimStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun LibraryContinueCard(
    entry: ComicLibraryEntry,
    onOpenDetails: () -> Unit,
    onReadNow: () -> Unit,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath) {
        localThumb = loadLocalCoverThumbnail(context, entry.filePath)
    }
    val pct = if (entry.totalPages > 0) ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        onClick = onOpenDetails,
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(PanelSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComicCoverThumbnail(entry, localThumb, Modifier.width(60.dp).aspectRatio(2f / 3f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs)) {
                Text("CONTINUE", fontFamily = MonoFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (entry.totalPages > 0) {
                    PanelProgressBar(progress = pct, height = 3.dp)
                    Text("Page ${entry.currentPage + 1} of ${entry.totalPages}", fontFamily = MonoFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Button(
                onClick = onReadNow,
                shape = PanelShapes.chip,
                contentPadding = PaddingValues(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Read", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridItem(
    entry: ComicLibraryEntry,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onReadNow: () -> Unit,
    onConvert: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath) {
        localThumb = loadLocalCoverThumbnail(context, entry.filePath)
    }
    val isFinished = entry.totalPages > 0 && entry.currentPage >= entry.totalPages - 1
    val isNew = entry.currentPage == 0
    val pct = if (entry.totalPages > 0) ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = modifier
            .clip(PanelShapes.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(PanelShapes.card)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            ComicCoverThumbnail(entry, localThumb, Modifier.fillMaxSize())

            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color(0x44000000)),
                )
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) MaterialTheme.colorScheme.primary else Color(0xAAFFFFFF),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp),
                )
            } else if (isFinished) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Finished", tint = MaterialTheme.colorScheme.onTertiary, modifier = Modifier.size(12.dp))
                }
            } else if (isNew) {
                Surface(
                    shape = PanelShapes.thumb,
                    color = Color(0xCC0E0E11),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp),
                ) {
                    Text(
                        "NEW",
                        fontFamily = MonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }

            if (entry.totalPages > 0 && entry.currentPage > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(6.dp),
                ) {
                    PanelProgressBar(progress = pct, height = 3.dp, trackColor = Color(0x88000000))
                }
            }
        }
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!selectionMode) {
            val needsConvert = isNeedsConversionFormat(entry.format)
            Surface(
                onClick = if (needsConvert) onConvert else onReadNow,
                shape = PanelShapes.chip,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (needsConvert) Icons.Filled.Sync else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = when {
                            needsConvert -> "Convert"
                            entry.currentPage > 0 && !isFinished -> "Resume"
                            else -> "Read"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryListRow(
    entry: ComicLibraryEntry,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onReadNow: () -> Unit,
    onConvert: () -> Unit,
    onAddToList: () -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath) {
        localThumb = loadLocalCoverThumbnail(context, entry.filePath)
    }
    val pct = if (entry.totalPages > 0) ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = PanelShapes.card,
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(PanelShapes.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.padding(PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            ComicCoverThumbnail(entry, localThumb, Modifier.width(50.dp).aspectRatio(2f / 3f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs)) {
                Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(entry.format)
                        if (entry.totalPages > 0) append(" · Page ${entry.currentPage + 1}/${entry.totalPages}")
                    },
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (entry.totalPages > 0) PanelProgressBar(progress = pct, height = 3.dp)
            }
            if (selectionMode) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = if (selected) "Selected" else "Not selected",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                IconButton(onClick = onAddToList, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to list", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                val needsConvert = isNeedsConversionFormat(entry.format)
                Button(
                    onClick = if (needsConvert) onConvert else onReadNow,
                    shape = PanelShapes.chip,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Icon(if (needsConvert) Icons.Filled.Sync else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(
                        when {
                            needsConvert -> "Convert"
                            entry.currentPage > 0 -> "Resume"
                            else -> "Read"
                        },
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ComicCoverThumbnail(
    entry: ComicLibraryEntry,
    localThumb: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val httpCover = entry.coverUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
    Box(
        modifier = modifier
            .clip(PanelShapes.thumb)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        when {
            localThumb != null -> Image(
                bitmap = localThumb,
                contentDescription = "${entry.title} cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            httpCover != null -> AsyncImage(
                model = httpCover,
                contentDescription = "${entry.title} cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    entry.format,
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun AddToListDialog(
    item: CustomListItem,
    lists: List<CustomReadingList>,
    onUpdateLists: (List<CustomReadingList>) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Reading List", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lists.forEach { list ->
                        val exists = list.items.any { it.type == item.type && it.refId == item.refId }
                        Surface(
                            onClick = {
                                val nextLists = lists.map { cur ->
                                    if (cur.id != list.id) cur
                                    else if (exists) cur.copy(items = cur.items.filterNot { it.type == item.type && it.refId == item.refId })
                                    else cur.copy(items = cur.items + item)
                                }
                                onUpdateLists(nextLists)
                            },
                            color = if (exists) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = PanelShapes.thumb,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = PanelSpacing.md, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(list.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                if (exists) Icon(Icons.Filled.Check, contentDescription = "Added", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("New list name…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val n = newName.trim()
                            if (n.isNotEmpty()) {
                                val created = CustomReadingList(
                                    id = "list_${System.currentTimeMillis()}",
                                    name = n,
                                    items = listOf(item),
                                )
                                onUpdateLists(listOf(created) + lists)
                                newName = ""
                            }
                        },
                        shape = PanelShapes.chip,
                    ) { Text("Create") }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss, shape = PanelShapes.chip) { Text("Done") } },
    )
}
