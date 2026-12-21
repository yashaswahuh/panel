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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreateNewFolder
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.R
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing

/**
 * Skippable 3-screen first-run onboarding:
 * 1) What Panel is, 2) Pick favorite publishers, 3) Add a comics folder.
 */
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
    var folderAdded by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            onAddFolder(uri)
            folderAdded = true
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
                        .padding(vertical = PanelSpacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(PanelSpacing.lg),
                ) {
                    when (currentStep) {
                        0 -> {
                            Spacer(Modifier.height(PanelSpacing.xl))
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_art),
                                contentDescription = "Panel app icon",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(20.dp)),
                            )
                            Text(
                                text = "Welcome to Panel",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Track classic reading orders, check monthly releases, and read your local CBZ, ZIP, and PDF comics in one calm place.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }

                        1 -> {
                            Text(
                                text = "Pick favorite publishers",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "We'll prioritize their releases and iconic runs on Home and Search.",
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
                            Spacer(Modifier.height(PanelSpacing.xl))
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
                                text = if (folderAdded) "Folder linked" else "Add a comics folder",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Point Panel at a folder of .cbz, .zip, or .pdf comics. Files stay where they are — nothing is copied.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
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
                2 -> if (folderAdded) "Enter Panel" else "Skip for now"
                else -> "Continue"
            },
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            onClick = { if (step < 2) step++ else onFinish(completedProfile) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
