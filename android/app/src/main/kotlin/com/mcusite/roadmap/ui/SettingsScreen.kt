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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Sync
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mcusite.roadmap.AVATAR_PRESETS
import com.mcusite.roadmap.A11ySettings
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.ComicSource
import com.mcusite.roadmap.LibraryFolder
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.copyAvatarToAppStorage

private enum class SettingsPage(val title: String) {
    Hub("Settings"),
    Profile("Profile & Preferences"),
    Appearance("Appearance"),
    Reading("Reading & Accessibility"),
    Library("Library & Storage"),
    Sources("Sources & Databases"),
    Data("Data & Sync"),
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
    a11y: A11ySettings,
    sources: List<ComicSource>,
    dbSources: List<ComicSource>,
    folders: List<LibraryFolder>,
    onUpdateProfile: (UserProfile) -> Unit,
    onReplayOnboarding: () -> Unit,
    onAddFolder: (Uri) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onSelectThemeMode: (String) -> Unit,
    onToggleAmoledDark: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectAccent: (String) -> Unit,
    onToggleDefaultView: (Boolean) -> Unit,
    onToggleVolumeKeys: (Boolean) -> Unit,
    onUpdateA11y: (A11ySettings) -> Unit,
    onUpdateSources: (List<ComicSource>) -> Unit,
    onUpdateDbSources: (List<ComicSource>) -> Unit,
    onOpenSync: () -> Unit,
    onClearCache: () -> Unit,
    onResetProgress: () -> Unit,
    onCloseSettings: () -> Unit,
) {
    val context = LocalContext.current
    var currentPage by remember { mutableStateOf(SettingsPage.Hub) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onAddFolder(uri)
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Subpage / Hub top navigation row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = {
                    if (currentPage != SettingsPage.Hub) currentPage = SettingsPage.Hub
                    else onCloseSettings()
                },
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = currentPage.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                val forward = targetState != SettingsPage.Hub
                (fadeIn() + slideInHorizontally { if (forward) it / 8 else -it / 8 }) togetherWith
                    (fadeOut() + slideOutHorizontally { if (forward) -it / 8 else it / 8 })
            },
            label = "settingsSubpage",
            modifier = Modifier.weight(1f),
        ) { page ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when (page) {
                    SettingsPage.Hub -> {
                        item(key = "hub_profile") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Single,
                                onClick = { currentPage = SettingsPage.Profile },
                                modifier = Modifier.padding(bottom = 12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    UserAvatar(profile = profile, size = 56.dp, showRing = true)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${profile.favoritePublishers.size} favorite publishers · Edit profile & avatar",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        item(key = "hub_appearance") {
                            val modeLabel = themeMode.replaceFirstChar { it.uppercase() }
                            val accentLabel = accent.replaceFirstChar { it.uppercase() }
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Top,
                                onClick = { currentPage = SettingsPage.Appearance },
                            ) {
                                SettingsCategoryTile(
                                    icon = Icons.Filled.Palette,
                                    title = "Appearance",
                                    subtitle = "$modeLabel · $accentLabel" + if (amoledDark && isDarkEffective) " · AMOLED" else "",
                                )
                            }
                        }

                        item(key = "hub_reading") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Middle,
                                onClick = { currentPage = SettingsPage.Reading },
                            ) {
                                SettingsCategoryTile(
                                    icon = Icons.Filled.FormatSize,
                                    title = "Reading & Accessibility",
                                    subtitle = "Text ${(a11y.fontScale * 100).toInt()}% · Volume keys ${if (volumeKeysEnabled) "On" else "Off"}",
                                )
                            }
                        }

                        item(key = "hub_library") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Middle,
                                onClick = { currentPage = SettingsPage.Library },
                            ) {
                                SettingsCategoryTile(
                                    icon = Icons.Filled.FolderOpen,
                                    title = "Library & Storage",
                                    subtitle = if (folders.isNotEmpty()) "${folders.size} folder(s) linked" else "No comics folders selected",
                                )
                            }
                        }

                        item(key = "hub_sources") {
                            val dlCount = sources.count { it.enabled }
                            val dbCount = dbSources.count { it.enabled }
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Middle,
                                onClick = { currentPage = SettingsPage.Sources },
                            ) {
                                SettingsCategoryTile(
                                    icon = Icons.Filled.Public,
                                    title = "Sources & Databases",
                                    subtitle = "$dlCount download · $dbCount databases enabled",
                                )
                            }
                        }

                        item(key = "hub_data") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Bottom,
                                onClick = { currentPage = SettingsPage.Data },
                            ) {
                                SettingsCategoryTile(
                                    icon = Icons.Filled.Sync,
                                    title = "Data & Sync",
                                    subtitle = "Backup JSON, cache & progress reset",
                                )
                            }
                        }

                        item(key = "hub_about") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Single,
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.Info)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Panel", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Comic Book Home & Reader · v0.3.0",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        Icons.AutoMirrored.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }

                    SettingsPage.Profile -> {
                        item(key = "prof_avatar") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    UserAvatar(profile = profile, size = 68.dp, showRing = true)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Profile Picture", style = MaterialTheme.typography.titleSmall)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { avatarPicker.launch("image/*") },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            ) {
                                                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text("Upload", fontSize = 12.sp)
                                            }
                                            if (profile.customAvatarPath != null) {
                                                TextButton(
                                                    onClick = { onUpdateProfile(profile.copy(customAvatarPath = null)) },
                                                ) {
                                                    Text("Remove", fontSize = 12.sp)
                                                }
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
                            }
                        }

                        item(key = "prof_presets") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                Text("Character Avatars", style = MaterialTheme.typography.titleSmall)
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    AVATAR_PRESETS.chunked(5).forEach { rowPresets ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            rowPresets.forEach { preset ->
                                                val selected = profile.customAvatarPath == null && profile.avatarPresetId == preset.id
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable {
                                                            onUpdateProfile(
                                                                profile.copy(avatarPresetId = preset.id, customAvatarPath = null),
                                                            )
                                                        }
                                                        .padding(vertical = 4.dp, horizontal = 2.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .then(
                                                                if (selected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                                                else Modifier,
                                                            )
                                                            .padding(2.dp)
                                                            .clip(CircleShape),
                                                    ) {
                                                        CharacterPresetAvatar(preset.id, Modifier.fillMaxSize())
                                                    }
                                                    Text(
                                                        preset.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "prof_publishers") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                                Text("Favorite Publishers", style = MaterialTheme.typography.titleSmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    COMIC_PUBLISHERS.forEach { pub ->
                                        val selected = pub.id in profile.favoritePublishers
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                val next = if (selected && profile.favoritePublishers.size > 1) {
                                                    profile.favoritePublishers - pub.id
                                                } else {
                                                    profile.favoritePublishers + pub.id
                                                }
                                                onUpdateProfile(profile.copy(favoritePublishers = next))
                                            },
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
                                TextButton(onClick = onReplayOnboarding) {
                                    Text("Replay Welcome Setup", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    SettingsPage.Appearance -> {
                        item(key = "set_theme_preview") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                                Text(
                                    "Live Preview",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Secret Wars (2015)", style = MaterialTheme.typography.titleSmall)
                                            ExpressiveVerdictBadge(verdict = "must", label = "Must Read")
                                        }
                                        ExpressiveWavyProgressBar(progress = 0.65f, height = 6.dp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {},
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            ) {
                                                Text("Open Issue", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                            FilledTonalButton(
                                                onClick = {},
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            ) {
                                                Text("Bookmark", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "set_theme_mode") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.DarkMode)
                                    Column(Modifier.weight(1f)) {
                                        Text("Theme Mode", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Match device setting or force light/dark",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                ExpressiveConnectedButtonGroup(
                                    items = listOf("system", "light", "dark"),
                                    selectedItem = themeMode,
                                    onSelect = onSelectThemeMode,
                                    label = {
                                        when (it) {
                                            "system" -> "System"
                                            "light" -> "Light"
                                            else -> "Dark"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        item(key = "set_amoled") {
                            val enabled = isDarkEffective && !a11y.highContrast
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                SettingsSwitchRow(
                                    icon = Icons.Filled.Contrast,
                                    title = "AMOLED Pure Black",
                                    subtitle = if (isDarkEffective) "True #000000 background for OLED displays" else "Available when dark theme is active",
                                    checked = amoledDark,
                                    enabled = enabled,
                                    onCheckedChange = onToggleAmoledDark,
                                )
                            }
                        }

                        if (supportsDynamicColor) {
                            item(key = "set_dynamic_color") {
                                ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                    SettingsSwitchRow(
                                        icon = Icons.Filled.Palette,
                                        title = "Dynamic Color",
                                        subtitle = "Match system Material You wallpaper palette",
                                        checked = dynamicColor,
                                        enabled = !a11y.highContrast,
                                        onCheckedChange = onToggleDynamicColor,
                                    )
                                }
                            }
                        }

                        item(key = "set_accent") {
                            val paletteEnabled = !dynamicColor && !a11y.highContrast
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.alpha(if (paletteEnabled) 1f else 0.55f),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        SettingsLeadingIcon(Icons.Filled.Palette)
                                        Column(Modifier.weight(1f)) {
                                            Text("Accent Palette", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                if (dynamicColor) "Disabled while Dynamic Color is active" else "Choose highlight color across cards and controls",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        listOf(
                                            Triple("crimson", "Crimson", Color(0xFFD96B6B)),
                                            Triple("gold", "Gold", Color(0xFFDFB87A)),
                                            Triple("cosmic", "Cosmic", Color(0xFF8FB8DE)),
                                            Triple("emerald", "Emerald", Color(0xFF86C5A6)),
                                            Triple("violet", "Violet", Color(0xFFBAA6DE)),
                                        ).forEach { (key, label, dot) ->
                                            FilterChip(
                                                selected = accent == key && paletteEnabled,
                                                enabled = paletteEnabled,
                                                onClick = { onSelectAccent(key) },
                                                shape = CircleShape,
                                                leadingIcon = {
                                                    Box(
                                                        Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(dot),
                                                    )
                                                },
                                                label = { Text(label, fontSize = 12.sp) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "set_grid_default") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                                SettingsSwitchRow(
                                    icon = if (defaultGridView) Icons.Filled.GridView else Icons.AutoMirrored.Filled.FormatListBulleted,
                                    title = "Poster Grid Default",
                                    subtitle = "Start Guide in 2-column cover grid",
                                    checked = defaultGridView,
                                    onCheckedChange = onToggleDefaultView,
                                )
                            }
                        }
                    }

                    SettingsPage.Reading -> {
                        item(key = "set_text_size") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.FormatSize)
                                    Column(Modifier.weight(1f)) {
                                        Text("Text Size", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Scale interface labels and reading notes",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                ExpressiveConnectedButtonGroup(
                                    items = listOf(0.9f, 1.0f, 1.15f, 1.3f),
                                    selectedItem = a11y.fontScale,
                                    onSelect = { onUpdateA11y(a11y.copy(fontScale = it)) },
                                    label = { "${(it * 100).toInt()}%" },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        item(key = "set_high_contrast") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                SettingsSwitchRow(
                                    icon = Icons.Filled.Contrast,
                                    title = "High Contrast",
                                    subtitle = "WCAG AAA text and crisp boundaries",
                                    checked = a11y.highContrast,
                                    onCheckedChange = { onUpdateA11y(a11y.copy(highContrast = it)) },
                                )
                            }
                        }

                        item(key = "set_dyslexia") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Middle) {
                                SettingsSwitchRow(
                                    icon = Icons.Filled.SpaceBar,
                                    title = "Readable Spacing",
                                    subtitle = "Wider letters and taller line height",
                                    checked = a11y.dyslexiaSpacing,
                                    onCheckedChange = { onUpdateA11y(a11y.copy(dyslexiaSpacing = it)) },
                                )
                            }
                        }

                        item(key = "set_volume_keys") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                                SettingsSwitchRow(
                                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                                    title = "Volume Keys Turn Pages",
                                    subtitle = "Use hardware volume buttons in the comic reader",
                                    checked = volumeKeysEnabled,
                                    onCheckedChange = onToggleVolumeKeys,
                                )
                            }
                        }
                    }

                    SettingsPage.Library -> {
                        item(key = "set_folder") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Single) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.FolderOpen)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            if (folders.isNotEmpty()) "${folders.size} folder(s) linked" else "No comics folders selected",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            "Scans .cbz, .zip, and .pdf files across your folders without copying them into app storage",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (folders.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        folders.forEach { folder ->
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                shape = MaterialTheme.shapes.medium,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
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
                                                        modifier = Modifier.size(34.dp),
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.Delete,
                                                            contentDescription = "Remove ${folder.label}",
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Button(
                                    onClick = { folderPicker.launch(null) },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    SettingsPage.Sources -> {
                        item(key = "set_dl_sources") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Top) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.Download)
                                    Column(Modifier.weight(1f)) {
                                        Text("Comic Download Sources", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Manage download links or add custom URL templates ({query})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sources.forEach { src ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = MaterialTheme.shapes.medium,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Text(src.name, style = MaterialTheme.typography.titleSmall)
                                                        Surface(
                                                            color = if (src.isDirectDownload) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                                            shape = CircleShape,
                                                        ) {
                                                            Text(
                                                                if (src.isDirectDownload) "Direct" else "Web",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (src.isDirectDownload) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        src.urlTemplate,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }

                                                if (!src.builtIn) {
                                                    IconButton(
                                                        onClick = { onUpdateSources(sources.filterNot { it.id == src.id }) },
                                                    ) {
                                                        Icon(Icons.Filled.Delete, contentDescription = "Delete ${src.name}", tint = MaterialTheme.colorScheme.primary)
                                                    }
                                                }

                                                Switch(
                                                    checked = src.enabled,
                                                    onCheckedChange = { checked ->
                                                        onUpdateSources(sources.map { if (it.id == src.id) it.copy(enabled = checked) else it })
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }

                                Button(
                                    onClick = { showAddSourceDialog = true },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Custom Source", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        item(key = "set_db_sources") {
                            ExpressiveGroupedCard(position = ExpressiveGroupedItemPosition.Bottom) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    SettingsLeadingIcon(Icons.Filled.Public)
                                    Column(Modifier.weight(1f)) {
                                        Text("Database & Reference Links", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Includes Marvel DB, DC DB, Wikipedia, Open Library, and Grand Comics Database",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    dbSources.forEach { src ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            shape = MaterialTheme.shapes.medium,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(src.name, style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        src.urlTemplate,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }

                                                Switch(
                                                    checked = src.enabled,
                                                    onCheckedChange = { checked ->
                                                        onUpdateDbSources(dbSources.map { if (it.id == src.id) it.copy(enabled = checked) else it })
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SettingsPage.Data -> {
                        item(key = "set_sync") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Top,
                                onClick = onOpenSync,
                            ) {
                                SettingsActionRow(
                                    icon = Icons.Filled.Sync,
                                    title = "Export / Import Progress",
                                    subtitle = "Back up or restore checkmarks, bookmarks, and lists as JSON",
                                )
                            }
                        }

                        item(key = "set_clear_cache") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Middle,
                                onClick = onClearCache,
                            ) {
                                SettingsActionRow(
                                    icon = Icons.Filled.DeleteSweep,
                                    title = "Clear Cache",
                                    subtitle = "Reset cached database entries and live search suggestions",
                                )
                            }
                        }

                        item(key = "set_reset_progress") {
                            ExpressiveGroupedCard(
                                position = ExpressiveGroupedItemPosition.Bottom,
                                onClick = { showResetConfirm = true },
                            ) {
                                SettingsActionRow(
                                    icon = Icons.Filled.Restore,
                                    title = "Clear All Progress",
                                    subtitle = "Remove all read checkmarks and bookmarks on this device",
                                    titleColor = MaterialTheme.colorScheme.primary,
                                    iconTint = MaterialTheme.colorScheme.primary,
                                )
                            }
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
            title = { Text("Add Custom Source", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Source Name") },
                        placeholder = { Text("Enter source name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = urlTemplate,
                        onValueChange = { urlTemplate = it },
                        label = { Text("URL or Template ({query})") },
                        placeholder = { Text("https://example.com/search?q={query}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Direct File Download", style = MaterialTheme.typography.titleSmall)
                            Text("Use Android DownloadManager for CBZ/CBR/PDF", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    shape = CircleShape,
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSourceDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Clear All Progress?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("This removes all read checkmarks and bookmarks on this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetProgress()
                    },
                    shape = CircleShape,
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsCategoryTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsLeadingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsLeadingIcon(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(36.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLeadingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsLeadingIcon(icon, tint = iconTint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
