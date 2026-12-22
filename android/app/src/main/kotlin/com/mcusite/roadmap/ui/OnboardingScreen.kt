package com.mcusite.roadmap.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.R
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.formatFolderLabel
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing

/**
 * Skippable 3-screen first-run onboarding:
 * 1) What Panel is + theme/accent, 2) Pick favorite publishers, 3) Add a comics folder.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    initialProfile: UserProfile,
    themeMode: String = "dark",
    accent: String = "crimson",
    onSelectThemeMode: (String) -> Unit = {},
    onSelectAccent: (String) -> Unit = {},
    onAddFolder: (Uri) -> Unit = {},
    onFinish: (UserProfile) -> Unit,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    var step by remember { mutableIntStateOf(0) }
    var draftPublishers by remember { mutableStateOf(initialProfile.favoritePublishers) }
    var addedFolders by remember { mutableStateOf<List<String>>(emptyList()) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            onAddFolder(uri)
            val lbl = formatFolderLabel(uri)
            if (lbl !in addedFolders) addedFolders = addedFolders + lbl
        }
    }

    val completedProfile = initialProfile.copy(
        favoritePublishers = draftPublishers,
        onboardingCompleted = true,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = PanelSpacing.screenPadding, vertical = PanelSpacing.md),
    ) {
        // Top row: Back, 3-dot indicator, Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                IconButton(
                    onClick = { step-- },
                    modifier = Modifier.size(PanelSpacing.touchTarget),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            } else {
                Spacer(Modifier.size(PanelSpacing.touchTarget))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { idx ->
                    val active = idx == step
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (active) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    )
                }
            }

            TextButton(onClick = { onFinish(completedProfile) }) {
                Text("Skip", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState >= initialState
                    (fadeIn(PanelMotion.easeOutFast(reduceMotion)) + slideInHorizontally(PanelMotion.easeOutDefault(reduceMotion)) { if (forward) it / 8 else -it / 8 }) togetherWith
                        (fadeOut(PanelMotion.easeOutFast(reduceMotion)) + slideOutHorizontally(PanelMotion.easeOutDefault(reduceMotion)) { if (forward) -it / 8 else it / 8 })
                },
                label = "onboardingStep",
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = PanelSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                ) {
                    when (currentStep) {
                        0 -> {
                            Spacer(Modifier.height(PanelSpacing.sm))
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_art),
                                contentDescription = "Panel app icon",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(18.dp)),
                            )
                            Text(
                                text = "Welcome to Panel",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Track reading orders, discover releases, download comics in-app, and read CBZ, CBS, CBT, ZIP, PDF, and EPUB.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Column(
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OnboardingFeatureCard(
                                    icon = Icons.AutoMirrored.Filled.MenuBook,
                                    title = "Reading Guides & Releases",
                                    subtitle = "Curated Marvel, DC, Image, and Dark Horse runs plus monthly issues.",
                                )
                                OnboardingFeatureCard(
                                    icon = Icons.Filled.Download,
                                    title = "In-App Downloads & Converter",
                                    subtitle = "Download comics directly and convert CBR, CB7, or PDF to CBZ.",
                                )
                                OnboardingFeatureCard(
                                    icon = Icons.Filled.AutoStories,
                                    title = "Fast Native Reader",
                                    subtitle = "LTR, RTL, double-page, vertical scroll, zoom memory, and edge taps.",
                                )
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Theme & Accent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                ExpressiveConnectedButtonGroup(
                                    items = listOf("system", "light", "dark"),
                                    selectedItem = themeMode,
                                    onSelect = onSelectThemeMode,
                                    label = { it.replaceFirstChar { c -> c.uppercase() } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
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
                                            selected = accent == key,
                                            leadingDotColor = dot,
                                            onClick = { onSelectAccent(key) },
                                        )
                                    }
                                }
                            }
                        }

                        1 -> {
                            Text(
                                text = "Pick favorite publishers",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Selected ${draftPublishers.size} — prioritized on Home, Releases, and Search.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Column(
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                COMIC_PUBLISHERS.forEach { pub ->
                                    val selected = pub.id in draftPublishers
                                    Surface(
                                        onClick = {
                                            draftPublishers = if (selected && draftPublishers.size > 1) {
                                                draftPublishers - pub.id
                                            } else {
                                                draftPublishers + pub.id
                                            }
                                        },
                                        shape = PanelShapes.card,
                                        color = MaterialTheme.colorScheme.surface,
                                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(PanelSpacing.lg),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(PanelColors.publisherColor(pub.id)),
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(pub.name, style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    pub.tagline,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (selected) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            val folderAdded = addedFolders.isNotEmpty()
                            Spacer(Modifier.height(PanelSpacing.lg))
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (folderAdded) Icons.Filled.Check else Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    tint = if (folderAdded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            Text(
                                text = if (folderAdded) "${addedFolders.size} folder(s) linked" else "Add a comics folder",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Point Panel at a folder of .cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, or .epub comics. Incompatible archives can be converted to CBZ right in your library.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (folderAdded) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    addedFolders.forEach { label ->
                                        Surface(
                                            shape = PanelShapes.card,
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                            ) {
                                                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                            PanelSecondaryButton(
                                text = if (folderAdded) "Add another folder" else "Choose folder",
                                icon = Icons.Filled.CreateNewFolder,
                                onClick = { folderPicker.launch(null) },
                            )
                        }
                    }
                }
            }
        }

        PanelPrimaryButton(
            text = when (step) {
                0 -> "Get Started"
                2 -> if (addedFolders.isNotEmpty()) "Enter Panel" else "Skip for now"
                else -> "Continue"
            },
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            onClick = { if (step < 2) step++ else onFinish(completedProfile) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OnboardingFeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Surface(
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(PanelSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
