package com.mcusite.roadmap.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mcusite.roadmap.AVATAR_PRESETS
import com.mcusite.roadmap.A11ySettings
import com.mcusite.roadmap.AppUpdater
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.ComicSource
import com.mcusite.roadmap.LibraryFolder
import com.mcusite.roadmap.UpdateDownloadState
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.copyAvatarToAppStorage
import com.mcusite.roadmap.openUrl
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class SettingsPage(val title: String) {
    Hub("Settings"),
    Profile("Profile"),
    Appearance("Appearance"),
    Reading("Reading"),
    Library("Library & Storage"),
    Sources("Sources & Databases"),
    Data("Data & Sync"),
    Updates("Updates"),
    About("About"),
}

private fun dirSizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var total = 0L
    dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
    return total
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    profile: UserProfile,
    themeMode: String,
    isDarkEffective: Boolean,
    amoledDark: Boolean,
    dynamicColor: Boolean,
    accent: String,
    defaultGridView: Boolean,
    volumeKeysEnabled: Boolean,
    defaultReaderMode: String = "LTR",
    tapZonesEnabled: Boolean = true,
    a11y: A11ySettings,
    sources: List<ComicSource>,
    dbSources: List<ComicSource>,
    folders: List<LibraryFolder>,
    downloadFolder: LibraryFolder? = null,
    deleteOriginalAfterConvert: Boolean = false,
    onUpdateProfile: (UserProfile) -> Unit,
    onReplayOnboarding: () -> Unit,
    onAddFolder: (Uri) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onRescanFolders: () -> Unit = {},
    onSetDownloadFolder: (Uri) -> Unit = {},
    onClearDownloadFolder: () -> Unit = {},
    onConvertComicToCbz: (Uri) -> Unit = {},
    onToggleDeleteOriginalAfterConvert: (Boolean) -> Unit = {},
    onSelectThemeMode: (String) -> Unit,
    onToggleAmoledDark: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectAccent: (String) -> Unit,
    onToggleDefaultView: (Boolean) -> Unit,
    onToggleVolumeKeys: (Boolean) -> Unit,
    onSelectReaderMode: (String) -> Unit = {},
    onToggleTapZones: (Boolean) -> Unit = {},
    onUpdateA11y: (A11ySettings) -> Unit,
    onUpdateSources: (List<ComicSource>) -> Unit,
    onUpdateDbSources: (List<ComicSource>) -> Unit,
    onOpenSync: () -> Unit,
    onClearCache: () -> Unit,
    onResetProgress: () -> Unit,
    autoCheckUpdates: Boolean = true,
    includePrereleases: Boolean = false,
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onToggleIncludePrereleases: (Boolean) -> Unit = {},
    onCloseSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentVersionName = remember(context) { AppUpdater.getCurrentVersionName(context) }
    val availableUpdate by AppUpdater.availableUpdate.collectAsState()
    val checkingUpdate by AppUpdater.checking.collectAsState()
    val updateError by AppUpdater.lastError.collectAsState()
    val updateDownloadState by AppUpdater.downloadState.collectAsState()
    val reduceMotion = PanelMotion.rememberReduceMotion()
    var currentPage by remember { mutableStateOf(SettingsPage.Hub) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showHowToSourceDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var cacheSizeBytes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(currentPage) {
        if (currentPage == SettingsPage.Library || currentPage == SettingsPage.Hub) {
            cacheSizeBytes = withContext(Dispatchers.IO) { dirSizeBytes(context.cacheDir) }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onAddFolder(uri)
    }
    val downloadFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onSetDownloadFolder(uri)
    }
    val convertPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onConvertComicToCbz(uri)
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            copyAvatarToAppStorage(context, uri)?.let { saved ->
                onUpdateProfile(profile.copy(customAvatarPath = saved))
            }
        }
    }

    BackHandler(enabled = true) {
        if (currentPage != SettingsPage.Hub) currentPage = SettingsPage.Hub
        else onCloseSettings()
    }

    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val customSources = remember(sources) { sources.filter { !it.builtIn } }
    val builtInSources = remember(sources) { sources.filter { it.builtIn } }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PanelSpacing.sm, vertical = PanelSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    if (currentPage != SettingsPage.Hub) currentPage = SettingsPage.Hub
                    else onCloseSettings()
                },
                modifier = Modifier.size(PanelSpacing.touchTarget),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = currentPage.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                val forward = targetState != SettingsPage.Hub
                (fadeIn(PanelMotion.easeOutFast(reduceMotion)) + slideInHorizontally(PanelMotion.easeOutDefault(reduceMotion)) { if (forward) it / 8 else -it / 8 }) togetherWith
                    (fadeOut(PanelMotion.easeOutFast(reduceMotion)) + slideOutHorizontally(PanelMotion.easeOutDefault(reduceMotion)) { if (forward) -it / 8 else it / 8 })
            },
            label = "settingsSubpage",
            modifier = Modifier.weight(1f),
        ) { page ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                when (page) {
                    SettingsPage.Hub -> {
                        item(key = "hub_profile") {
                            SettingsNavRow(
                                icon = null,
                                leadingContent = { UserAvatar(profile = profile, size = 40.dp, showRing = false) },
                                title = profile.displayName,
                                value = "${profile.favoritePublishers.size} favorite publishers",
                                onClick = { currentPage = SettingsPage.Profile },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_appearance") {
                            val modeLabel = themeMode.replaceFirstChar { it.uppercase() }
                            val accentLabel = accent.replaceFirstChar { it.uppercase() }
                            SettingsNavRow(
                                icon = Icons.Filled.Palette,
                                title = "Appearance",
                                value = "$modeLabel · $accentLabel",
                                onClick = { currentPage = SettingsPage.Appearance },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_reading") {
                            SettingsNavRow(
                                icon = Icons.Filled.FormatSize,
                                title = "Reading",
                                value = "$defaultReaderMode · ${(a11y.fontScale * 100).toInt()}% text · Volume keys ${if (volumeKeysEnabled) "On" else "Off"}",
                                onClick = { currentPage = SettingsPage.Reading },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_library") {
                            SettingsNavRow(
                                icon = Icons.Filled.FolderOpen,
                                title = "Library & Storage",
                                value = "${folders.size} folder(s) · ${formatBytes(cacheSizeBytes)} cache",
                                onClick = { currentPage = SettingsPage.Library },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_sources") {
                            SettingsNavRow(
                                icon = Icons.Filled.Public,
                                title = "Sources & Databases",
                                value = if (customSources.isEmpty()) "No custom sources added" else "${customSources.size} custom source(s)",
                                onClick = { currentPage = SettingsPage.Sources },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_data") {
                            SettingsNavRow(
                                icon = Icons.Filled.Sync,
                                title = "Data & Sync",
                                value = "Backup & restore JSON",
                                onClick = { currentPage = SettingsPage.Data },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_updates") {
                            SettingsNavRow(
                                icon = Icons.Filled.Refresh,
                                title = "Updates",
                                value = availableUpdate?.let { "Update available: ${it.tagName}" }
                                    ?: "Up to date · v$currentVersionName",
                                onClick = { currentPage = SettingsPage.Updates },
                            )
                            SettingsDivider()
                        }
                        item(key = "hub_about") {
                            SettingsNavRow(
                                icon = Icons.Filled.Info,
                                title = "About",
                                value = "Panel v$currentVersionName",
                                onClick = { currentPage = SettingsPage.About },
                            )
                        }
                    }

                    SettingsPage.Profile -> {
                        item(key = "prof_main") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.lg),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.lg),
                                ) {
                                    UserAvatar(profile = profile, size = 64.dp, showRing = false)
                                    Row(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                        PanelSecondaryButton(
                                            text = "Upload photo",
                                            icon = Icons.Filled.AddPhotoAlternate,
                                            onClick = { avatarPicker.launch("image/*") },
                                        )
                                        if (profile.customAvatarPath != null) {
                                            TextButton(onClick = { onUpdateProfile(profile.copy(customAvatarPath = null)) }) {
                                                Text("Remove")
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = profile.displayName,
                                    onValueChange = { onUpdateProfile(profile.copy(displayName = it)) },
                                    label = { Text("Display Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                    Text("Character Avatars", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    AVATAR_PRESETS.chunked(5).forEach { rowPresets ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            rowPresets.forEach { preset ->
                                                val selected = profile.customAvatarPath == null && profile.avatarPresetId == preset.id
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable {
                                                            onUpdateProfile(profile.copy(avatarPresetId = preset.id, customAvatarPath = null))
                                                        }
                                                        .padding(vertical = 4.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                                            .padding(2.dp)
                                                            .clip(CircleShape),
                                                    ) {
                                                        CharacterPresetAvatar(preset.id, Modifier.fillMaxSize())
                                                    }
                                                    Text(
                                                        preset.label,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                                    Text("Favorite Publishers", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                    ) {
                                        COMIC_PUBLISHERS.forEach { pub ->
                                            val selected = pub.id in profile.favoritePublishers
                                            PanelChip(
                                                label = pub.shortName,
                                                selected = selected,
                                                leadingDotColor = PanelColors.publisherColor(pub.id),
                                                onClick = {
                                                    val next = if (selected && profile.favoritePublishers.size > 1) {
                                                        profile.favoritePublishers - pub.id
                                                    } else {
                                                        profile.favoritePublishers + pub.id
                                                    }
                                                    onUpdateProfile(profile.copy(favoritePublishers = next))
                                                },
                                            )
                                        }
                                    }
                                }

                                PanelTertiaryButton(text = "Replay welcome setup", onClick = onReplayOnboarding)
                            }
                        }
                    }

                    SettingsPage.Appearance -> {
                        item(key = "app_theme_mode") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Theme", style = MaterialTheme.typography.titleSmall)
                                ExpressiveConnectedButtonGroup(
                                    items = listOf("system", "light", "dark"),
                                    selectedItem = themeMode,
                                    onSelect = onSelectThemeMode,
                                    label = { it.replaceFirstChar { c -> c.uppercase() } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            SettingsDivider()
                        }
                        item(key = "app_accent") {
                            val enabled = !dynamicColor && !a11y.highContrast
                            Column(
                                modifier = Modifier
                                    .padding(PanelSpacing.screenPadding)
                                    .alpha(if (enabled) 1f else 0.5f),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Accent", style = MaterialTheme.typography.titleSmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                    verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                ) {
                                    listOf(
                                        Triple("crimson", "Crimson", PanelColors.DarkAccent),
                                        Triple("gold", "Gold", PanelColors.DarkWarning),
                                        Triple("cosmic", "Cosmic", Color(0xFF4C9BFF)),
                                        Triple("emerald", "Emerald", PanelColors.DarkSuccess),
                                        Triple("violet", "Violet", Color(0xFF9F77F5)),
                                    ).forEach { (key, label, dot) ->
                                        PanelChip(
                                            label = label,
                                            selected = accent == key && enabled,
                                            leadingDotColor = dot,
                                            onClick = { if (enabled) onSelectAccent(key) },
                                        )
                                    }
                                }
                            }
                            SettingsDivider()
                        }
                        item(key = "app_amoled") {
                            SettingsToggleRow(
                                icon = Icons.Filled.Contrast,
                                title = "AMOLED pure black",
                                value = "Use #000000 background in dark mode",
                                checked = amoledDark,
                                enabled = isDarkEffective && !a11y.highContrast,
                                onCheckedChange = onToggleAmoledDark,
                            )
                            SettingsDivider()
                        }
                        if (supportsDynamicColor) {
                            item(key = "app_dynamic") {
                                SettingsToggleRow(
                                    icon = Icons.Filled.Palette,
                                    title = "Dynamic color",
                                    value = "Match system wallpaper palette",
                                    checked = dynamicColor,
                                    enabled = !a11y.highContrast,
                                    onCheckedChange = onToggleDynamicColor,
                                )
                            }
                        }
                    }

                    SettingsPage.Reading -> {
                        item(key = "read_mode") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Default reading mode", style = MaterialTheme.typography.titleSmall)
                                ExpressiveConnectedButtonGroup(
                                    items = listOf("LTR", "RTL", "VERTICAL"),
                                    selectedItem = defaultReaderMode,
                                    onSelect = onSelectReaderMode,
                                    label = {
                                        when (it) {
                                            "RTL" -> "RTL"
                                            "VERTICAL" -> "Vertical"
                                            else -> "LTR"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            SettingsDivider()
                        }
                        item(key = "read_text_scale") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Text scale", style = MaterialTheme.typography.titleSmall)
                                ExpressiveConnectedButtonGroup(
                                    items = listOf(0.9f, 1.0f, 1.15f, 1.3f),
                                    selectedItem = a11y.fontScale,
                                    onSelect = { onUpdateA11y(a11y.copy(fontScale = it)) },
                                    label = { "${(it * 100).toInt()}%" },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            SettingsDivider()
                        }
                        item(key = "read_volume") {
                            SettingsToggleRow(
                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                title = "Volume keys turn pages",
                                value = "Use hardware volume buttons in reader",
                                checked = volumeKeysEnabled,
                                onCheckedChange = onToggleVolumeKeys,
                            )
                            SettingsDivider()
                        }
                        item(key = "read_tap_zones") {
                            SettingsToggleRow(
                                icon = Icons.Filled.TouchApp,
                                title = "Tap zones",
                                value = "Left/right edges turn pages, center toggles controls",
                                checked = tapZonesEnabled,
                                onCheckedChange = onToggleTapZones,
                            )
                            SettingsDivider()
                        }
                        item(key = "read_contrast") {
                            SettingsToggleRow(
                                icon = Icons.Filled.Contrast,
                                title = "High contrast",
                                value = "Stronger text and outline contrast",
                                checked = a11y.highContrast,
                                onCheckedChange = { onUpdateA11y(a11y.copy(highContrast = it)) },
                            )
                            SettingsDivider()
                        }
                        item(key = "read_dyslexia") {
                            SettingsToggleRow(
                                icon = Icons.Filled.SpaceBar,
                                title = "Readable spacing",
                                value = "Wider letter and line spacing",
                                checked = a11y.dyslexiaSpacing,
                                onCheckedChange = { onUpdateA11y(a11y.copy(dyslexiaSpacing = it)) },
                            )
                        }
                    }

                    SettingsPage.Library -> {
                        item(key = "lib_folders") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                            ) {
                                Text("Linked folders", style = MaterialTheme.typography.titleSmall)
                                if (folders.isEmpty()) {
                                    Text(
                                        "No comics folders linked yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    folders.forEach { folder ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(PanelShapes.card)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(start = PanelSpacing.md, end = PanelSpacing.xs, top = PanelSpacing.xs, bottom = PanelSpacing.xs),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(PanelSpacing.md))
                                            Text(folder.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            IconButton(onClick = { onRemoveFolder(folder.uri) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Remove ${folder.label}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                                    PanelPrimaryButton(
                                        text = "Add folder",
                                        icon = Icons.Filled.CreateNewFolder,
                                        onClick = { folderPicker.launch(null) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (folders.isNotEmpty()) {
                                        PanelSecondaryButton(
                                            text = "Rescan",
                                            icon = Icons.Filled.Refresh,
                                            onClick = onRescanFolders,
                                        )
                                    }
                                }
                            }
                            SettingsDivider()
                        }
                        item(key = "lib_download_dir") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Download location", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    downloadFolder?.label ?: "Downloads/PanelComics (Default)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm), modifier = Modifier.fillMaxWidth()) {
                                    PanelSecondaryButton(
                                        text = "Choose folder",
                                        icon = Icons.Filled.FolderOpen,
                                        onClick = { downloadFolderPicker.launch(null) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (downloadFolder != null) {
                                        TextButton(onClick = onClearDownloadFolder) {
                                            Text("Reset")
                                        }
                                    }
                                }
                            }
                            SettingsDivider()
                        }
                        item(key = "lib_convert") {
                            SettingsNavRow(
                                icon = Icons.Filled.Sync,
                                title = "Convert comic to CBZ",
                                value = "Convert .cbr, .cb7, .cbt, or .pdf to .cbz",
                                trailingText = "Pick file",
                                onClick = { convertPicker.launch(arrayOf("*/*")) },
                            )
                            SettingsDivider()
                        }
                        item(key = "lib_delete_orig") {
                            SettingsToggleRow(
                                icon = Icons.Filled.Delete,
                                title = "Delete original after converting",
                                value = "Remove old file once converted to .cbz",
                                checked = deleteOriginalAfterConvert,
                                onCheckedChange = onToggleDeleteOriginalAfterConvert,
                            )
                            SettingsDivider()
                        }
                        item(key = "lib_cache") {
                            SettingsNavRow(
                                icon = Icons.Filled.DeleteSweep,
                                title = "Clear cache",
                                value = "Currently ${formatBytes(cacheSizeBytes)}",
                                trailingText = "Clear",
                                onClick = {
                                    onClearCache()
                                    cacheSizeBytes = 0L
                                },
                            )
                        }
                    }

                    SettingsPage.Sources -> {
                        item(key = "src_custom") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                            ) {
                                Text("Your sources", style = MaterialTheme.typography.titleSmall)
                                if (customSources.isEmpty()) {
                                    PanelEmptyState(
                                        icon = Icons.Filled.Public,
                                        title = "No custom sources yet",
                                        message = "Sources are user-added. Add a URL template using {query} to search your preferred catalog.",
                                        primaryLabel = "Add source",
                                        onPrimary = { showAddSourceDialog = true },
                                    )
                                    TextButton(
                                        onClick = { showHowToSourceDialog = true },
                                        modifier = Modifier.align(Alignment.CenterHorizontally),
                                    ) {
                                        Text("How to add a source", color = MaterialTheme.colorScheme.primary)
                                    }
                                } else {
                                    customSources.forEach { src ->
                                        SourceToggleRow(
                                            source = src,
                                            onToggle = { checked ->
                                                onUpdateSources(sources.map { if (it.id == src.id) it.copy(enabled = checked) else it })
                                            },
                                            onDelete = { onUpdateSources(sources.filterNot { it.id == src.id }) },
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                    ) {
                                        PanelPrimaryButton(
                                            text = "Add source",
                                            icon = Icons.Filled.Add,
                                            onClick = { showAddSourceDialog = true },
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = { showHowToSourceDialog = true }) {
                                            Text("Help")
                                        }
                                    }
                                }
                            }
                            SettingsDivider()
                        }
                        if (builtInSources.isNotEmpty()) {
                            item(key = "src_builtin") {
                                Column(
                                    modifier = Modifier.padding(PanelSpacing.screenPadding),
                                    verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                ) {
                                    Text("Built-in lookup links", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    builtInSources.forEach { src ->
                                        SourceToggleRow(
                                            source = src,
                                            onToggle = { checked ->
                                                onUpdateSources(sources.map { if (it.id == src.id) it.copy(enabled = checked) else it })
                                            },
                                            onDelete = null,
                                        )
                                    }
                                }
                                SettingsDivider()
                            }
                        }
                        item(key = "src_db") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Text("Reference databases", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                dbSources.forEach { src ->
                                    SourceToggleRow(
                                        source = src,
                                        onToggle = { checked ->
                                            onUpdateDbSources(dbSources.map { if (it.id == src.id) it.copy(enabled = checked) else it })
                                        },
                                        onDelete = null,
                                    )
                                }
                            }
                        }
                    }

                    SettingsPage.Data -> {
                        item(key = "data_sync") {
                            SettingsNavRow(
                                icon = Icons.Filled.Sync,
                                title = "Backup / Restore JSON",
                                value = "Export or import progress, bookmarks, and lists",
                                onClick = onOpenSync,
                            )
                            SettingsDivider()
                        }
                        item(key = "data_reset") {
                            SettingsNavRow(
                                icon = Icons.Filled.Restore,
                                title = "Clear all progress",
                                value = "Remove read checkmarks and bookmarks on this device",
                                titleColor = MaterialTheme.colorScheme.primary,
                                onClick = { showResetConfirm = true },
                            )
                        }
                    }

                    SettingsPage.Updates -> {
                        item(key = "upd_controls") {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.screenPadding),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                            ) {
                                Text(
                                    text = availableUpdate?.let { "Update available: ${it.tagName} (current: v$currentVersionName)" }
                                        ?: (updateError?.let { "Check failed: $it" } ?: "Up to date · Panel v$currentVersionName"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (availableUpdate != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            AppUpdater.checkForUpdates(currentVersionName, includePrereleases)
                                        }
                                    },
                                    enabled = !checkingUpdate,
                                    shape = PanelShapes.chip,
                                ) {
                                    Text(if (checkingUpdate) "Checking..." else "Check for Updates")
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Check for updates on launch", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Show a popup on startup when a newer Panel version is out",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = autoCheckUpdates,
                                        onCheckedChange = onToggleAutoCheckUpdates,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Opt in to Prereleases (Beta)", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Include early beta APKs when checking for updates",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = includePrereleases,
                                        onCheckedChange = { enabled ->
                                            onToggleIncludePrereleases(enabled)
                                            scope.launch {
                                                AppUpdater.checkForUpdates(currentVersionName, enabled)
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        availableUpdate?.let { upd ->
                            item(key = "upd_card") {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = PanelSpacing.screenPadding),
                                    shape = PanelShapes.card,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(PanelSpacing.md),
                                        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = upd.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (upd.isPrerelease) {
                                                Surface(
                                                    shape = PanelShapes.chip,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                ) {
                                                    Text(
                                                        "Beta",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "v${upd.currentVersion} -> v${upd.latestVersion} · ${upd.assetName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = upd.changelog,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 220.dp)
                                                .verticalScroll(rememberScrollState()),
                                        )
                                        when (val dl = updateDownloadState) {
                                            is UpdateDownloadState.Downloading -> {
                                                LinearProgressIndicator(
                                                    progress = { (dl.progress / 100f).coerceIn(0f, 1f) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                Text(
                                                    "Downloading... ${dl.progress}% (${formatBytes(dl.bytesDownloaded)})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            is UpdateDownloadState.Error -> {
                                                Text(
                                                    "Download failed: ${dl.message}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                            is UpdateDownloadState.Ready -> {
                                                Text(
                                                    "Ready to install (${dl.file.name})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            UpdateDownloadState.Idle -> {}
                                        }
                                        Button(
                                            onClick = {
                                                val dl = updateDownloadState
                                                if (dl is UpdateDownloadState.Ready && dl.file.exists()) {
                                                    AppUpdater.installApk(context, dl.file)
                                                } else {
                                                    AppUpdater.downloadAndInstall(context, upd)
                                                }
                                            },
                                            enabled = updateDownloadState !is UpdateDownloadState.Downloading,
                                            shape = PanelShapes.chip,
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                when (val dl = updateDownloadState) {
                                                    is UpdateDownloadState.Downloading -> "Downloading (${dl.progress}%)..."
                                                    is UpdateDownloadState.Ready -> "Install Update"
                                                    else -> "Download & Install"
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsPage.About -> {
                        item(key = "about_main") {
                            SettingsNavRow(
                                icon = Icons.Filled.Info,
                                title = "Panel",
                                value = "Version 1.0.0 · Comic browser, downloader, and reader",
                                onClick = {},
                            )
                        }
                        item(key = "about_desktop") {
                            SettingsNavRow(
                                icon = Icons.Filled.Download,
                                title = "Panel for Windows (Desktop Preview)",
                                value = "Download desktop installer from GitHub Releases",
                                onClick = { openUrl(context, "https://github.com/yashaswahuh/panel/releases") },
                            )
                        }
                        item(key = "about_web") {
                            SettingsNavRow(
                                icon = Icons.Filled.Public,
                                title = "Panel Web App",
                                value = "Open Panel in your browser",
                                onClick = { openUrl(context, "https://yashaswahuh.github.io/panel/") },
                            )
                        }
                        item(key = "about_github") {
                            SettingsNavRow(
                                icon = Icons.Filled.Code,
                                title = "Source Code on GitHub",
                                value = "github.com/yashaswahuh/panel",
                                onClick = { openUrl(context, "https://github.com/yashaswahuh/panel") },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddSourceDialog) {
        var name by remember { mutableStateOf("") }
        var urlTemplate by remember { mutableStateOf("") }
        var isDirect by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddSourceDialog = false },
            title = { Text("Add source", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = urlTemplate,
                        onValueChange = { urlTemplate = it },
                        label = { Text("URL template ({query})") },
                        placeholder = { Text("https://example.com/?s={query}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Direct download", style = MaterialTheme.typography.bodyMedium)
                            Text("Only .cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, .epub allowed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = isDirect, onCheckedChange = { isDirect = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val n = name.trim()
                        val u = urlTemplate.trim()
                        if (n.isNotEmpty() && (u.startsWith("http://") || u.startsWith("https://"))) {
                            onUpdateSources(
                                sources + ComicSource(
                                    id = "custom_${System.currentTimeMillis()}",
                                    name = n,
                                    urlTemplate = u,
                                    isDirectDownload = isDirect,
                                    enabled = true,
                                    builtIn = false,
                                ),
                            )
                            showAddSourceDialog = false
                        }
                    },
                    shape = PanelShapes.chip,
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddSourceDialog = false }) { Text("Cancel") } },
        )
    }

    if (showHowToSourceDialog) {
        AlertDialog(
            onDismissRequest = { showHowToSourceDialog = false },
            title = { Text("How to add a source", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Enter any HTTPS search URL and replace the search term with {query}. Example: https://example.org/search?q={query}\n\nEnable Direct download only for links that point directly to .cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, or .epub files.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { Button(onClick = { showHowToSourceDialog = false }, shape = PanelShapes.chip) { Text("Got it") } },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Clear all progress?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("This removes all read checkmarks and bookmarks on this device. Your comic files and folders are untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetProgress()
                    },
                    shape = PanelShapes.chip,
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = PanelSpacing.screenPadding + 36.dp + PanelSpacing.md),
    )
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector?,
    title: String,
    value: String,
    onClick: () -> Unit,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
) {
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PanelSpacing.screenPadding, vertical = PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            if (leadingContent != null) {
                leadingContent()
            } else if (icon != null) {
                Box(
                    modifier = Modifier.size(36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailingText != null) {
                Text(trailingText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            } else {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    value: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = PanelSpacing.screenPadding, vertical = PanelSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
    ) {
        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SourceToggleRow(
    source: ComicSource,
    onToggle: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = PanelSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(source.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                source.urlTemplate,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete ${source.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        Switch(checked = source.enabled, onCheckedChange = onToggle)
    }
}
