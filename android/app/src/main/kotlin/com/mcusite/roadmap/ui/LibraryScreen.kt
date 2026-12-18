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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
import com.mcusite.roadmap.loadLocalCoverThumbnail
import com.mcusite.roadmap.ui.theme.ExpressiveMotion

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
    onRemoveEntry: (ComicLibraryEntry) -> Unit,
    onUpdateCustomLists: (List<CustomReadingList>) -> Unit,
    onOpenMilestone: (Milestone) -> Unit,
    onSelectTrackInGuide: (String) -> Unit,
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = Comics, 1 = Reading Lists
    var showCreateListDialog by remember { mutableStateOf(false) }
    var expandedListId by remember { mutableStateOf<String?>(null) }
    var addComicTarget by remember { mutableStateOf<ComicLibraryEntry?>(null) }
    var comicSearch by remember { mutableStateOf("") }
    var comicStatus by remember { mutableStateOf("all") } // all | reading | unread | finished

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

    val filteredComics = remember(library, comicSearch, comicStatus) {
        val q = comicSearch.trim().lowercase()
        library.filter { e ->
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
    }

    val milestoneMap = remember(catalog) { catalog.roadmap.associateBy { it.id } }
    val comicMap = remember(library) { library.associateBy { it.id } }
    val continueReading = remember(library) {
        library.firstOrNull { it.currentPage > 0 } ?: library.firstOrNull()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "library_head") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Library",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (recognizingMetadata || scanningFolder) {
                        ExpressiveStatPill(
                            text = if (scanningFolder) "Scanning…" else "Matching DB…",
                            icon = Icons.Filled.AutoAwesome,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }

                ExpressiveConnectedButtonGroup(
                    items = listOf(0, 1),
                    selectedItem = subTab,
                    onSelect = { subTab = it },
                    label = { idx ->
                        if (idx == 0) "My Comics (${library.size})"
                        else "Lists (${catalog.tracks.count { it.id != "all" } + customLists.size})"
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                // Compact Reading Stats Strip
                val pagesRead = remember(library) { library.sumOf { it.currentPage } }
                val comicsDone = remember(library) { library.count { it.totalPages > 0 && it.currentPage >= it.totalPages - 1 } }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple("PAGES READ", "$pagesRead", MaterialTheme.colorScheme.primaryContainer),
                        Triple("COMICS DONE", "$comicsDone", MaterialTheme.colorScheme.tertiaryContainer),
                        Triple("GUIDE STOPS", "${readIds.size}/${catalog.roadmap.size}", MaterialTheme.colorScheme.secondaryContainer),
                    ).forEach { (lbl, valStr, bg) ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = bg,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Text(valStr, fontWeight = FontWeight.Black, fontSize = 15.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (subTab == 0) {
            if (continueReading != null && comicSearch.isBlank() && comicStatus == "all") {
                item(key = "continue_reading_hero") {
                    ContinueReadingHeroCard(
                        entry = continueReading,
                        onOpenDetails = { onOpenEntryDetails(continueReading) },
                        onReadNow = { onReadNow(continueReading) },
                    )
                }
            }

            item(key = "folder_sync_card") {
                ExpressiveGroupedCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text("COMICS FOLDERS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = if (folders.isNotEmpty()) "${folders.size} folder(s) linked" else "Add your Comics folders",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = if (folders.isNotEmpty()) {
                            "Auto-matches comics against Marvel DB for cover art and clean titles (.cbz, .zip, .pdf)."
                        } else {
                            "Add one or more folders containing .cbz, .zip, or .pdf files to sync covers & metadata automatically."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (folders.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            folders.forEach { folder ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Filled.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = folder.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { onRemoveFolder(folder.uri) },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Remove ${folder.label}",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { folderPicker.launch(null) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        if (folders.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = onRefreshFolders,
                                enabled = !scanningFolder,
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Rescan folders", modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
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
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import & Open Comic File", fontSize = 12.sp)
                    }
                }
            }

            if (library.isNotEmpty()) {
                item(key = "comics_filter_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpressiveSearchPill(
                            value = comicSearch,
                            onValueChange = { comicSearch = it },
                            placeholder = "Search your library",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("all" to "All", "reading" to "Reading", "unread" to "Unread", "finished" to "Finished").forEach { (code, lbl) ->
                                FilterChip(
                                    selected = comicStatus == code,
                                    onClick = { comicStatus = code },
                                    shape = CircleShape,
                                    label = { Text(lbl, fontSize = 11.sp) },
                                )
                            }
                        }
                    }
                }
            }

            if (filteredComics.isEmpty()) {
                item(key = "empty_comics") {
                    ExpressiveGroupedCard {
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                            Text(
                                if (library.isEmpty()) "No comics in your library yet" else "No comics match that filter",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "Choose your comics folder above or import a .cbz, .zip, or .pdf file. Cover art & database titles apply automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(filteredComics, key = { it.id }) { entry ->
                    LocalComicLibraryCard(
                        entry = entry,
                        onOpenDetails = { onOpenEntryDetails(entry) },
                        onReadNow = { onReadNow(entry) },
                        onAddToList = { addComicTarget = entry },
                        onRemove = { onRemoveEntry(entry) },
                    )
                }
            }
        } else {
            // Reading Lists Tab
            item(key = "custom_lists_header") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "YOUR READING LISTS (${customLists.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Button(
                        onClick = { showCreateListDialog = true },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New List", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (customLists.isEmpty()) {
                item(key = "empty_custom_lists") {
                    ExpressiveGroupedCard {
                        Text(
                            "Create custom reading lists combining Guide milestones and your local comic files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(customLists, key = { it.id }) { list ->
                    val expanded = expandedListId == list.id
                    ExpressiveGroupedCard(
                        onClick = { expandedListId = if (expanded) null else list.id },
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(list.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${list.items.size} item(s)" + if (list.note.isNotBlank()) " · ${list.note}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onUpdateCustomLists(customLists.filterNot { it.id == list.id }) },
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete list", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                            Icon(
                                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                            )
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(ExpressiveMotion.defaultSpatial()) + fadeIn(ExpressiveMotion.fastEffects()),
                            exit = shrinkVertically(ExpressiveMotion.defaultSpatial()) + fadeOut(ExpressiveMotion.fastEffects()),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (list.items.isEmpty()) {
                                    Text(
                                        "Empty list — add items from any Milestone or local Comic.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    list.items.forEach { li ->
                                        Surface(
                                            onClick = {
                                                if (li.type == "milestone") {
                                                    milestoneMap[li.refId]?.let(onOpenMilestone)
                                                } else {
                                                    comicMap[li.refId]?.let(onOpenEntryDetails)
                                                }
                                            },
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        if (li.type == "milestone") "GUIDE STOP" else "LOCAL COMIC",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                    Text(li.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                IconButton(
                                                    onClick = {
                                                        onUpdateCustomLists(
                                                            customLists.map { cur ->
                                                                if (cur.id == list.id) cur.copy(items = cur.items.filterNot { it == li }) else cur
                                                            },
                                                        )
                                                    },
                                                    modifier = Modifier.size(28.dp),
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

            item(key = "official_tracks_header") {
                Spacer(Modifier.height(4.dp))
                Text(
                    "CURATED GUIDE TRACKS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            val officialTracks = catalog.tracks.filter { it.id != "all" }
            items(officialTracks, key = { it.id }) { track ->
                val ids = track.ids.orEmpty()
                val done = ids.count { readIds.contains(it) }
                val progress = if (ids.isNotEmpty()) done.toFloat() / ids.size.toFloat() else 0f
                ExpressiveGroupedCard(
                    onClick = { onSelectTrackInGuide(track.id) },
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(track.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        ExpressiveStatPill(
                            text = "$done/${ids.size}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(track.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ExpressiveWavyProgressBar(progress = progress, height = 6.dp)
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("List Name") },
                        placeholder = { Text("Enter list name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val n = name.trim()
                        if (n.isNotEmpty()) {
                            val newList = CustomReadingList(
                                id = "list_${System.currentTimeMillis()}",
                                name = n,
                                note = note.trim(),
                            )
                            onUpdateCustomLists(listOf(newList) + customLists)
                            expandedListId = newList.id
                            showCreateListDialog = false
                        }
                    },
                    shape = CircleShape,
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateListDialog = false }) { Text("Cancel") }
            },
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
}

@Composable
private fun ContinueReadingHeroCard(
    entry: ComicLibraryEntry,
    onOpenDetails: () -> Unit,
    onReadNow: () -> Unit,
) {
    val context = LocalContext.current
    var localThumb by remember(entry.filePath) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.filePath, entry.coverUrl) {
        if (entry.coverUrl == null) {
            localThumb = loadLocalCoverThumbnail(context, entry.filePath)
        }
    }

    ExpressiveGroupedCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
        onClick = onOpenDetails,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComicCoverThumbnail(
                entry = entry,
                localThumb = localThumb,
                modifier = Modifier
                    .width(74.dp)
                    .aspectRatio(2f / 3f),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("CONTINUE READING", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (entry.totalPages > 0) {
                    val pct = ((entry.currentPage + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f)
                    ExpressiveWavyProgressBar(progress = pct, height = 6.dp)
                    Text(
                        "Page ${entry.currentPage + 1} / ${entry.totalPages}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onReadNow,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Read Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LocalComicLibraryCard(
    entry: ComicLibraryEntry,
    onOpenDetails: () -> Unit,
    onReadNow: () -> Unit,
    onAddToList: () -> Unit,
    onRemove: () -> Unit,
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
        onClick = onOpenDetails,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ComicCoverThumbnail(
                entry = entry,
                localThumb = localThumb,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(2f / 3f),
            )

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Text(
                            entry.format,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    if (entry.totalPages > 0) {
                        Text(
                            "Page ${entry.currentPage + 1}/${entry.totalPages}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (entry.totalPages > 0) {
                    ExpressiveWavyProgressBar(progress = pct, height = 5.dp)
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = onReadNow,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("Read Now", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onAddToList, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Add to reading list",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    if (!entry.fromFolder) {
                        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Remove from library",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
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
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        when {
            !entry.coverUrl.isNullOrBlank() -> AsyncImage(
                model = entry.coverUrl,
                contentDescription = "${entry.title} cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            localThumb != null -> Image(
                bitmap = localThumb,
                contentDescription = "${entry.title} cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    entry.format,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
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
                    fontSize = 12.sp,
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
                            color = if (exists) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(list.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                if (exists) Icon(Icons.Filled.Check, contentDescription = "Added", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("New list name…", fontSize = 12.sp) },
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
                        shape = CircleShape,
                    ) {
                        Text("Create")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) { Text("Done") }
        },
    )
}
