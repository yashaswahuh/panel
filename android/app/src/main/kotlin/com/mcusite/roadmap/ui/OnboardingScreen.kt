package com.mcusite.roadmap.ui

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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mcusite.roadmap.AVATAR_PRESETS
import com.mcusite.roadmap.COMIC_PUBLISHERS
import com.mcusite.roadmap.R
import com.mcusite.roadmap.UserProfile
import com.mcusite.roadmap.copyAvatarToAppStorage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    initialProfile: UserProfile,
    themeMode: String,
    accent: String,
    onSelectThemeMode: (String) -> Unit,
    onSelectAccent: (String) -> Unit,
    onFinish: (UserProfile) -> Unit,
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var draftName by remember { mutableStateOf(if (initialProfile.displayName == "Reader") "" else initialProfile.displayName) }
    var draftPreset by remember { mutableStateOf(initialProfile.avatarPresetId) }
    var draftCustomPath by remember { mutableStateOf(initialProfile.customAvatarPath) }
    var draftPublishers by remember { mutableStateOf(initialProfile.favoritePublishers) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            copyAvatarToAppStorage(context, uri)?.let { savedPath ->
                draftCustomPath = savedPath
            }
        }
    }

    val previewProfile = UserProfile(
        displayName = draftName.trim().ifBlank { "Reader" },
        avatarPresetId = draftPreset,
        customAvatarPath = draftCustomPath,
        favoritePublishers = draftPublishers,
        onboardingCompleted = true,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Top bar with Back / Step indicator / Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                IconButton(onClick = { step-- }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            } else {
                Spacer(Modifier.size(48.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { idx ->
                    val active = idx == step
                    Box(
                        modifier = Modifier
                            .height(7.dp)
                            .width(if (active) 24.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                    )
                }
            }

            TextButton(onClick = { onFinish(previewProfile) }) {
                Text("Skip", fontSize = 13.sp)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    val forward = targetState >= initialState
                    (fadeIn() + slideInHorizontally { if (forward) it / 6 else -it / 6 }) togetherWith
                        (fadeOut() + slideOutHorizontally { if (forward) -it / 6 else it / 6 })
                },
                label = "onboardingStep",
            ) { currentStep ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    when (currentStep) {
                        0 -> {
                            Spacer(Modifier.height(20.dp))
                            Image(
                                painter = painterResource(R.drawable.ic_launcher_art),
                                contentDescription = "Panel",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(22.dp)),
                            )
                            Text(
                                text = "Your Comic Book Home",
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Track iconic runs, explore monthly pull lists, read local CBZ/PDF comics, and follow top publishers in one place.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                COMIC_PUBLISHERS.forEach { pub ->
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(pub.accentHex)),
                                            )
                                            Text(pub.shortName, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            Text("Create Your Profile", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "Pick a character emblem or upload your own profile photo.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            UserAvatar(profile = previewProfile, size = 88.dp, showRing = true)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { imagePicker.launch("image/*") },
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload Photo", fontSize = 12.sp)
                                }
                                if (draftCustomPath != null) {
                                    TextButton(onClick = { draftCustomPath = null }) {
                                        Text("Use Character", fontSize = 12.sp)
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = draftName,
                                onValueChange = { draftName = it },
                                label = { Text("Display Name") },
                                placeholder = { Text("Enter your name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Text(
                                "Character Avatars",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.Start),
                            )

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
                                            val selected = draftCustomPath == null && draftPreset == preset.id
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        draftPreset = preset.id
                                                        draftCustomPath = null
                                                    }
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(50.dp)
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
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        2 -> {
                            Text("Follow Top Publishers", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "We'll highlight runs and releases from your favorites on Home.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                                        shape = RoundedCornerShape(18.dp),
                                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(pub.accentHex)),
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
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Text("Personalize Your Look", style = MaterialTheme.typography.headlineMedium)
                            Text(
                                "Choose your theme and accent color. You can customize everything later in Settings.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            ExpressiveGroupedCard {
                                Text("Theme Mode", style = MaterialTheme.typography.titleSmall)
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

                            ExpressiveGroupedCard {
                                Text("Accent Palette", style = MaterialTheme.typography.titleSmall)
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
                                            selected = accent == key,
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
                }
            }
        }

        Button(
            onClick = {
                if (step < 3) step++ else onFinish(previewProfile)
            },
            shape = CircleShape,
            contentPadding = PaddingValues(vertical = 14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                when (step) {
                    0 -> "Get Started"
                    3 -> "Enter Panel"
                    else -> "Continue"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
            )
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}
