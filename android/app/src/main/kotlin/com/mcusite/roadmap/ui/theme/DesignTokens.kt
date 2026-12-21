package com.mcusite.roadmap.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

object PanelColors {
    // Dark palette: near-black + 2 surface levels + single crimson accent
    val DarkBackground = Color(0xFF0E0E11)
    val DarkSurface = Color(0xFF17171C)
    val DarkSurfaceRaised = Color(0xFF222229)
    val DarkTextPrimary = Color(0xFFF3F2F5)
    val DarkTextSecondary = Color(0xFFB4B0BE)
    val DarkTextMuted = Color(0xFF8C8896)
    val DarkOutline = Color(0x24FFFFFF)
    val DarkOutlineSubtle = Color(0x14FFFFFF)
    val DarkAccent = Color(0xFFE53935)
    val DarkAccentSoft = Color(0xFF3A1617)
    val DarkAccentOnSoft = Color(0xFFFFD8D6)

    // Light palette: clean paper + 2 surface levels + single crimson accent
    val LightBackground = Color(0xFFF6F6F8)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceRaised = Color(0xFFECEBEF)
    val LightTextPrimary = Color(0xFF161519)
    val LightTextSecondary = Color(0xFF4A4752)
    val LightTextMuted = Color(0xFF6B6774)
    val LightOutline = Color(0x24161519)
    val LightOutlineSubtle = Color(0x12161519)
    val LightAccent = Color(0xFFC62828)
    val LightAccentSoft = Color(0xFFFCE4E4)
    val LightAccentOnSoft = Color(0xFF4A0A0A)

    // Semantic status (muted, never loud)
    val DarkSuccess = Color(0xFF34C77B)
    val DarkSuccessSoft = Color(0xFF123222)
    val LightSuccess = Color(0xFF16794B)
    val LightSuccessSoft = Color(0xFFD5F2E2)

    val DarkWarning = Color(0xFFE5A93B)
    val DarkWarningSoft = Color(0xFF362810)
    val LightWarning = Color(0xFF9E6A0A)
    val LightWarningSoft = Color(0xFFFCEFD2)

    // Small dots/badges only — never large fills
    fun publisherColor(publisherId: String?): Color = when (publisherId?.lowercase()) {
        "marvel" -> Color(0xFFE53935)
        "dc" -> Color(0xFF2B7CE9)
        "dark_horse" -> Color(0xFFE09A2B)
        "image" -> Color(0xFF65B36E)
        "idw" -> Color(0xFF8B6FD9)
        "boom" -> Color(0xFFDE6B8A)
        else -> Color(0xFF8C8896)
    }

    fun publisherLabel(publisherId: String?): String = when (publisherId?.lowercase()) {
        "marvel" -> "Marvel"
        "dc" -> "DC"
        "dark_horse" -> "Dark Horse"
        "image" -> "Image"
        "idw" -> "IDW"
        "boom" -> "BOOM!"
        else -> "Indie"
    }
}

object PanelSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val screenPadding = 16.dp
    val sectionGap = 24.dp
    val touchTarget = 48.dp
}

object PanelShapes {
    val thumb = RoundedCornerShape(8.dp)
    val card = RoundedCornerShape(12.dp)
    val sheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val chip = CircleShape
}

object PanelMotion {
    const val FAST_MS = 160
    const val DEFAULT_MS = 220

    @Composable
    fun rememberReduceMotion(): Boolean {
        val context = LocalContext.current
        return remember(context) {
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
        }
    }

    fun <T> easeOutFast(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(FAST_MS, easing = FastOutSlowInEasing)

    fun <T> easeOutDefault(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else tween(DEFAULT_MS, easing = FastOutSlowInEasing)
}
