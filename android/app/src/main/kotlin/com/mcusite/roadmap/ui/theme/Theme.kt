package com.mcusite.roadmap.ui.theme

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Pure-Compose press overlay indication that avoids Android RippleDrawable
 * text-line/bounds rendering artifacts across OEM GPUs.
 */
class ExpressivePressIndication(private val overlayColor: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        ExpressivePressNode(interactionSource, overlayColor)

    override fun hashCode(): Int = overlayColor.hashCode()
    override fun equals(other: Any?): Boolean =
        other is ExpressivePressIndication && other.overlayColor == overlayColor

    private class ExpressivePressNode(
        private val interactionSource: InteractionSource,
        private val overlayColor: Color,
    ) : Modifier.Node(), DrawModifierNode {
        private val alpha = Animatable(0f)

        override fun onAttach() {
            coroutineScope.launch {
                interactionSource.interactions.collect { interaction ->
                    when (interaction) {
                        is PressInteraction.Press -> {
                            alpha.animateTo(0.11f, spring(stiffness = Spring.StiffnessMedium))
                        }
                        is PressInteraction.Release,
                        is PressInteraction.Cancel -> {
                            alpha.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                    }
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val a = alpha.value
            if (a > 0.002f) {
                drawRect(color = overlayColor.copy(alpha = a))
                invalidateDraw()
            }
        }
    }
}

private val LightColorScheme = lightColorScheme(
    primary = PaperCrimson,
    onPrimary = Color.White,
    primaryContainer = PaperCrimsonContainer,
    onPrimaryContainer = PaperOnCrimsonContainer,
    secondary = PaperGold,
    onSecondary = Color.White,
    secondaryContainer = PaperGoldContainer,
    onSecondaryContainer = PaperOnGoldContainer,
    tertiary = PaperGreen,
    onTertiary = Color.White,
    tertiaryContainer = PaperGreenContainer,
    onTertiaryContainer = PaperOnGreenContainer,
    background = PaperBg,
    onBackground = PaperInk,
    surface = PaperSurface,
    onSurface = PaperInk,
    surfaceVariant = PaperSurfaceHigh,
    onSurfaceVariant = PaperInkSecondary,
    surfaceContainerLowest = PaperSurfaceLowest,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurface,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = PaperSurfaceHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkCrimson,
    onPrimary = DarkCrimsonOn,
    primaryContainer = DarkCrimsonContainer,
    onPrimaryContainer = DarkOnCrimsonContainer,
    secondary = DarkGold,
    onSecondary = DarkGoldOn,
    secondaryContainer = DarkGoldContainer,
    onSecondaryContainer = DarkOnGoldContainer,
    tertiary = DarkGreen,
    onTertiary = DarkGreenOn,
    tertiaryContainer = DarkGreenContainer,
    onTertiaryContainer = DarkOnGreenContainer,
    background = DarkBg,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkInkSecondary,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
)

private val HighContrastDarkScheme = darkColorScheme(
    primary = Color(0xFFFF4545),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF5C0A0A),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFBBF24),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF473000),
    onSecondaryContainer = Color(0xFFFFF3C4),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF0A3D1C),
    onTertiaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0E0E12),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1D1D24),
    onSurfaceVariant = Color(0xFFE4E4E7),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0D0D12),
    surfaceContainer = Color(0xFF15151C),
    surfaceContainerHigh = Color(0xFF1E1E28),
    surfaceContainerHighest = Color(0xFF282834),
    outline = Color(0xCCFFFFFF),
    outlineVariant = Color(0x80FFFFFF),
)

private val HighContrastLightScheme = lightColorScheme(
    primary = Color(0xFFB91C1C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEE2E2),
    onPrimaryContainer = Color(0xFF7F1D1D),
    secondary = Color(0xFF92400E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = Color(0xFF166534),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCFCE7),
    onTertiaryContainer = Color(0xFF14532D),
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7FA),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE4E4E7),
    onSurfaceVariant = Color(0xFF18181B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F4F6),
    surfaceContainer = Color(0xFFECECF0),
    surfaceContainerHigh = Color(0xFFE2E2E8),
    surfaceContainerHighest = Color(0xFFD6D6DE),
    outline = Color.Black,
    outlineVariant = Color(0x99000000),
)

private val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

object ExpressiveMotion {
    fun <T> fastSpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> defaultSpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> fastEffects(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessHigh,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Earth616RoadmapTheme(
    darkTheme: Boolean = true,
    accent: String = "crimson",
    dynamicColor: Boolean = false,
    amoledDark: Boolean = false,
    highContrast: Boolean = false,
    fontScale: Float = 1.0f,
    dyslexiaSpacing: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDynamic = dynamicColor && !highContrast && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseScheme = when {
        highContrast && darkTheme -> HighContrastDarkScheme
        highContrast && !darkTheme -> HighContrastLightScheme
        useDynamic && darkTheme -> dynamicDarkColorScheme(context)
        useDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val accentedScheme = if (highContrast || useDynamic) {
        baseScheme
    } else when (accent) {
        "gold" -> if (darkTheme) {
            baseScheme.copy(
                primary = DarkGold,
                onPrimary = DarkGoldOn,
                primaryContainer = DarkGoldContainer,
                onPrimaryContainer = DarkOnGoldContainer,
                surfaceTint = DarkGold,
            )
        } else {
            baseScheme.copy(
                primary = PaperGold,
                onPrimary = Color.White,
                primaryContainer = PaperGoldContainer,
                onPrimaryContainer = PaperOnGoldContainer,
                surfaceTint = PaperGold,
            )
        }
        "cosmic" -> if (darkTheme) {
            baseScheme.copy(
                primary = DarkCosmic,
                onPrimary = DarkCosmicOn,
                primaryContainer = DarkCosmicContainer,
                onPrimaryContainer = DarkOnCosmicContainer,
                secondaryContainer = DarkCosmicContainer,
                onSecondaryContainer = DarkOnCosmicContainer,
                surfaceTint = DarkCosmic,
            )
        } else {
            baseScheme.copy(
                primary = PaperCosmic,
                onPrimary = Color.White,
                primaryContainer = PaperCosmicContainer,
                onPrimaryContainer = PaperOnCosmicContainer,
                secondaryContainer = PaperCosmicContainer,
                onSecondaryContainer = PaperOnCosmicContainer,
                surfaceTint = PaperCosmic,
            )
        }
        "emerald" -> if (darkTheme) {
            baseScheme.copy(
                primary = DarkEmerald,
                onPrimary = DarkEmeraldOn,
                primaryContainer = DarkEmeraldContainer,
                onPrimaryContainer = DarkOnEmeraldContainer,
                secondaryContainer = DarkEmeraldContainer,
                onSecondaryContainer = DarkOnEmeraldContainer,
                surfaceTint = DarkEmerald,
            )
        } else {
            baseScheme.copy(
                primary = PaperEmerald,
                onPrimary = Color.White,
                primaryContainer = PaperEmeraldContainer,
                onPrimaryContainer = PaperOnEmeraldContainer,
                secondaryContainer = PaperEmeraldContainer,
                onSecondaryContainer = PaperOnEmeraldContainer,
                surfaceTint = PaperEmerald,
            )
        }
        "violet" -> if (darkTheme) {
            baseScheme.copy(
                primary = DarkViolet,
                onPrimary = DarkVioletOn,
                primaryContainer = DarkVioletContainer,
                onPrimaryContainer = DarkOnVioletContainer,
                secondaryContainer = DarkVioletContainer,
                onSecondaryContainer = DarkOnVioletContainer,
                surfaceTint = DarkViolet,
            )
        } else {
            baseScheme.copy(
                primary = PaperViolet,
                onPrimary = Color.White,
                primaryContainer = PaperVioletContainer,
                onPrimaryContainer = PaperOnVioletContainer,
                secondaryContainer = PaperVioletContainer,
                onSecondaryContainer = PaperOnVioletContainer,
                surfaceTint = PaperViolet,
            )
        }
        else -> if (darkTheme) {
            baseScheme.copy(
                secondaryContainer = DarkCrimsonContainer,
                onSecondaryContainer = DarkOnCrimsonContainer,
            )
        } else {
            baseScheme.copy(
                secondaryContainer = PaperCrimsonContainer,
                onSecondaryContainer = PaperOnCrimsonContainer,
            )
        }
    }

    val scheme = if (amoledDark && darkTheme && !highContrast) {
        accentedScheme.copy(
            background = AmoledBg,
            surfaceContainerLowest = AmoledSurfaceLowest,
            surfaceContainerLow = AmoledSurfaceLow,
            surface = AmoledSurface,
            surfaceContainer = AmoledSurface,
            surfaceContainerHigh = AmoledSurfaceHigh,
            surfaceContainerHighest = AmoledSurfaceHighest,
        )
    } else {
        accentedScheme
    }

    val typography = if (dyslexiaSpacing) {
        ExpressiveTypography.copy(
            bodyLarge = ExpressiveTypography.bodyLarge.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 27.sp,
                letterSpacing = 0.6.sp,
            ),
            bodyMedium = ExpressiveTypography.bodyMedium.copy(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.55.sp,
            ),
        )
    } else {
        ExpressiveTypography
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density,
        fontScale = baseDensity.fontScale * fontScale.coerceIn(0.9f, 1.4f),
    )
    val pressIndication = remember(darkTheme) {
        ExpressivePressIndication(if (darkTheme) Color.White else Color.Black)
    }

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = ExpressiveShapes,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides scheme.onBackground,
                LocalIndication provides pressIndication,
                LocalRippleConfiguration provides null,
                content = content,
            )
        }
    }
}
