package com.mcusite.roadmap.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mcusite.roadmap.AVATAR_PRESETS
import com.mcusite.roadmap.R
import com.mcusite.roadmap.UserProfile
import java.io.File

@Composable
fun UserAvatar(
    profile: UserProfile,
    size: Dp,
    modifier: Modifier = Modifier,
    showRing: Boolean = false,
) {
    val customFile = profile.customAvatarPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
    val ringColor = MaterialTheme.colorScheme.primary
    val outerMod = modifier
        .size(size)
        .then(
            if (showRing) Modifier.border(1.dp, ringColor, CircleShape)
            else Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape),
        )
        .clip(CircleShape)

    Box(modifier = outerMod, contentAlignment = Alignment.Center) {
        if (customFile != null) {
            AsyncImage(
                model = customFile,
                contentDescription = "${profile.displayName} avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CharacterPresetAvatar(
                presetId = profile.avatarPresetId,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun CharacterPresetAvatar(
    presetId: String,
    modifier: Modifier = Modifier,
) {
    val preset = AVATAR_PRESETS.find { it.id == presetId } ?: AVATAR_PRESETS.firstOrNull()
    if (preset == null) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer))
        return
    }
    val drawableRes = when (preset.id) {
        "spidey" -> R.drawable.avatar_spidey
        "batman" -> R.drawable.avatar_batman
        "superman" -> R.drawable.avatar_superman
        "wonder_woman" -> R.drawable.avatar_wonder_woman
        "doom" -> R.drawable.avatar_doom
        "wolverine" -> R.drawable.avatar_wolverine
        "scarlet_witch" -> R.drawable.avatar_scarlet_witch
        "ironman" -> R.drawable.avatar_ironman
        "hellboy" -> R.drawable.avatar_hellboy
        "invincible" -> R.drawable.avatar_invincible
        else -> null
    }
    Box(
        modifier = modifier.background(Color(preset.bgHex)),
        contentAlignment = Alignment.Center,
    ) {
        if (drawableRes != null) {
            Image(
                painter = painterResource(drawableRes),
                contentDescription = preset.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = preset.label.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.85f),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
    }
}
