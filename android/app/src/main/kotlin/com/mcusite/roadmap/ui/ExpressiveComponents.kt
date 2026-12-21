package com.mcusite.roadmap.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelColors
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------------------
// Standardized Panel Design System Components
// ---------------------------------------------------------------------------

@Composable
fun PanelSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = PanelSpacing.sm, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 36.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
fun PanelChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingDotColor: Color? = null,
    icon: ImageVector? = null,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = PanelShapes.chip,
        color = bg,
        modifier = modifier.heightIn(min = 36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingDotColor != null) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selected) fg else leadingDotColor),
                )
            }
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PanelPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = PanelShapes.chip,
        contentPadding = PaddingValues(horizontal = PanelSpacing.lg, vertical = PanelSpacing.md),
        modifier = modifier.heightIn(min = PanelSpacing.touchTarget),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PanelSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = PanelShapes.chip,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = PanelSpacing.lg, vertical = PanelSpacing.md),
        modifier = modifier.heightIn(min = PanelSpacing.touchTarget),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PanelTertiaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
        modifier = modifier.heightIn(min = PanelSpacing.touchTarget),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

@Composable
fun PanelProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 4.dp,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = PanelMotion.easeOutDefault(reduceMotion),
        label = "panelProgress",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor),
    ) {
        if (animated > 0.002f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .height(height)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
fun PanelSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = PanelShapes.card,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val base = MaterialTheme.colorScheme.surface
    val highlight = MaterialTheme.colorScheme.surfaceVariant
    if (reduceMotion) {
        Box(modifier = modifier.clip(shape).background(base))
    } else {
        val infinite = rememberInfiniteTransition(label = "panelShimmer")
        val shift by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1000f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shift",
        )
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(shift - 300f, 0f),
                        end = Offset(shift, 300f),
                    ),
                ),
        )
    }
}

@Composable
fun PanelCoverSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
        PanelSkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = PanelShapes.card,
        )
        PanelSkeletonBox(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .height(12.dp),
            shape = PanelShapes.thumb,
        )
        PanelSkeletonBox(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(10.dp),
            shape = PanelShapes.thumb,
        )
    }
}

@Composable
fun PanelRowSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PanelShapes.card)
            .background(MaterialTheme.colorScheme.surface)
            .padding(PanelSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelSkeletonBox(
            modifier = Modifier
                .width(52.dp)
                .aspectRatio(2f / 3f),
            shape = PanelShapes.thumb,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
            PanelSkeletonBox(Modifier.fillMaxWidth(0.75f).height(14.dp), PanelShapes.thumb)
            PanelSkeletonBox(Modifier.fillMaxWidth(0.45f).height(10.dp), PanelShapes.thumb)
            PanelSkeletonBox(Modifier.fillMaxWidth(0.9f).height(10.dp), PanelShapes.thumb)
        }
    }
}

@Composable
fun PanelCoverCard(
    title: String,
    modifier: Modifier = Modifier,
    coverUrl: String? = null,
    subtitle: String? = null,
    badgeText: String? = null,
    publisherId: String? = null,
    progress: Float? = null,
    topEndContent: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(PanelShapes.card)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(PanelShapes.card)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(PanelSpacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (badgeText != null) {
                Surface(
                    shape = PanelShapes.thumb,
                    color = Color(0xCC0E0E11),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (publisherId != null) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(PanelColors.publisherColor(publisherId)),
                            )
                        }
                        Text(
                            text = badgeText,
                            fontFamily = MonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (topEndContent != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    topEndContent()
                }
            }

            if (progress != null && progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(6.dp),
                ) {
                    PanelProgressBar(
                        progress = progress,
                        height = 3.dp,
                        trackColor = Color(0x80000000),
                    )
                }
            }
        }

        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = MonoFontFamily,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PanelEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Surface(
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PanelSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (primaryLabel != null && onPrimary != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                    modifier = Modifier.padding(top = PanelSpacing.xs),
                ) {
                    if (secondaryLabel != null && onSecondary != null) {
                        PanelSecondaryButton(text = secondaryLabel, onClick = onSecondary)
                    }
                    PanelPrimaryButton(text = primaryLabel, onClick = onPrimary)
                }
            }
        }
    }
}

@Composable
fun PanelErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    PanelEmptyState(
        icon = Icons.Filled.ErrorOutline,
        title = "Something went wrong",
        message = message,
        primaryLabel = "Retry",
        onPrimary = onRetry,
        secondaryLabel = secondaryLabel,
        onSecondary = onSecondary,
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------
// Existing shared names kept compatible & restyled to Panel Design Tokens
// ---------------------------------------------------------------------------

enum class ExpressiveGroupedItemPosition {
    Single,
    Top,
    Middle,
    Bottom,
}

fun groupedCardShape(position: ExpressiveGroupedItemPosition): Shape = when (position) {
    ExpressiveGroupedItemPosition.Single -> PanelShapes.card
    ExpressiveGroupedItemPosition.Top -> RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    ExpressiveGroupedItemPosition.Middle -> RoundedCornerShape(4.dp)
    ExpressiveGroupedItemPosition.Bottom -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
}

@Composable
fun ExpressiveComicBackdrop(
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.background
    val dotColor = if (darkTheme) Color.White else Color.Black
    val glowAlpha = if (darkTheme) 0.14f else 0.08f
    val dotAlpha = if (darkTheme) 0.075f else 0.055f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Top-end crimson ambient glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = glowAlpha), Color.Transparent),
                    center = Offset(w * 0.88f, h * 0.06f),
                    radius = w * 0.85f,
                ),
            )
            // Soft bottom-start balancing glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = glowAlpha * 0.38f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.92f),
                    radius = w * 0.7f,
                ),
            )
            // Subtle fading comic halftone dots along the top region
            val spacing = 14.dp.toPx()
            val maxY = (h * 0.34f).coerceAtMost(280.dp.toPx())
            var y = spacing * 0.6f
            var row = 0
            while (y < maxY) {
                val fade = (1f - (y / maxY)).coerceIn(0f, 1f)
                val r = 1.6.dp.toPx() * (0.45f + 0.55f * fade)
                var x = if (row % 2 == 0) spacing * 0.5f else spacing
                while (x < w) {
                    val edgeBoost = (x / w).coerceIn(0.25f, 1f)
                    drawCircle(
                        color = dotColor.copy(alpha = dotAlpha * fade * edgeBoost),
                        radius = r,
                        center = Offset(x, y),
                    )
                    x += spacing
                }
                y += spacing
                row++
            }
        }
    }
}

@Composable
fun HalftoneGlowHeaderBackdrop(
    glowColor: Color,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w * 0.22f, h * 0.32f),
                radius = w * 0.75f,
            ),
        )
        val spacing = 11.dp.toPx()
        var y = spacing * 0.5f
        var row = 0
        while (y < h) {
            val fade = (1f - (y / h)).coerceIn(0f, 1f)
            val r = 1.5.dp.toPx() * fade
            var x = if (row % 2 == 0) spacing * 0.5f else spacing
            while (x < w) {
                drawCircle(
                    color = glowColor.copy(alpha = 0.14f * fade),
                    radius = r,
                    center = Offset(x, y),
                )
                x += spacing
            }
            y += spacing
            row++
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, surface.copy(alpha = 0.78f), surface),
            ),
        )
    }
}

@Composable
fun ExpressiveGroupedCard(
    position: ExpressiveGroupedItemPosition = ExpressiveGroupedItemPosition.Single,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = groupedCardShape(position)
    val border = borderColor?.let { BorderStroke(1.dp, it) }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(PanelSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                content = content,
            )
        }
    } else {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = border,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(PanelSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                content = content,
            )
        }
    }
}

@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val angle = if (reduceMotion) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "panelSpinner")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "angle",
        ).value
    }

    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = containerColor, style = stroke)
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 95f,
            useCenter = false,
            style = stroke,
        )
    }
}

@Composable
fun <T> ExpressiveConnectedButtonGroup(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector?)? = null,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    Surface(
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PanelSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val selected = item == selectedItem
                val bg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = PanelMotion.easeOutFast(reduceMotion),
                    label = "segBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = PanelMotion.easeOutFast(reduceMotion),
                    label = "segFg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(PanelShapes.thumb)
                        .background(bg)
                        .clickable { onSelect(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = PanelSpacing.sm),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val ic = icon?.invoke(item)
                        if (ic != null) {
                            Icon(ic, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = label(item),
                            color = fg,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

data class NavTabSpec<T>(
    val tab: T,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

/**
 * Solid opaque bottom navigation bar respecting gesture-nav insets.
 * Active item = crimson accent icon + label; inactive = muted.
 */
@Composable
fun <T> ExpressiveFloatingNavBar(
    tabs: List<NavTabSpec<T>>,
    selectedTab: T,
    onSelect: (T) -> Unit,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = PanelSpacing.xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { spec ->
                val selected = spec.tab == selectedTab
                val tint by animateColorAsState(
                    targetValue = if (selected) accent else muted,
                    animationSpec = PanelMotion.easeOutFast(reduceMotion),
                    label = "navTint",
                )
                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = PanelSpacing.touchTarget)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                if (!selected) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(spec.tab)
                            },
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = if (selected) spec.selectedIcon else spec.unselectedIcon,
                        contentDescription = spec.label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = spec.label,
                        color = tint,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun ExpressiveWavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    height: Dp = 4.dp,
) {
    PanelProgressBar(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        height = height,
    )
}

@Composable
fun ExpressiveSearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
) {
    Surface(
        shape = PanelShapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.heightIn(min = PanelSpacing.touchTarget),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = PanelSpacing.md, end = PanelSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
fun ExpressiveVerdictBadge(
    verdict: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = when (verdict) {
        "must" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "rec" -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = PanelShapes.chip,
        color = bg,
        modifier = modifier,
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = PanelSpacing.sm, vertical = 3.dp),
        )
    }
}

@Composable
fun ExpressiveStatPill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
) {
    Surface(
        shape = PanelShapes.chip,
        color = containerColor,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(12.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ExpressiveProgressRingBadge(
    progress: Float,
    label: String,
    modifier: Modifier = Modifier,
    ringSize: Dp = 28.dp,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val clamped = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = PanelMotion.easeOutDefault(reduceMotion),
        label = "ringProgress",
    )
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
    ) {
        Canvas(modifier = Modifier.size(ringSize)) {
            val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke,
            )
            drawArc(
                color = primary,
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                style = stroke,
            )
        }
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
fun ScrollToTopPill(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = PanelMotion.rememberReduceMotion()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(PanelMotion.easeOutFast(reduceMotion)),
        exit = fadeOut(PanelMotion.easeOutFast(reduceMotion)),
        modifier = modifier,
    ) {
        Surface(
            onClick = onClick,
            shape = PanelShapes.chip,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.heightIn(min = 40.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = PanelSpacing.md, vertical = PanelSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowUp,
                    contentDescription = "Back to top",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    "Top",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private val paletteColorCache = ConcurrentHashMap<String, Color>()

@Composable
fun rememberDominantCoverColor(
    key: String,
    bitmap: ImageBitmap?,
    fallback: Color = MaterialTheme.colorScheme.primary,
): Color {
    var color by remember(key, fallback) { mutableStateOf(paletteColorCache[key] ?: fallback) }
    LaunchedEffect(key, bitmap) {
        if (bitmap == null) return@LaunchedEffect
        paletteColorCache[key]?.let {
            color = it
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.Default) {
            runCatching {
                val p = Palette.from(bitmap.asAndroidBitmap()).maximumColorCount(12).generate()
                val rgb = p.vibrantSwatch?.rgb
                    ?: p.lightVibrantSwatch?.rgb
                    ?: p.dominantSwatch?.rgb
                rgb?.let { Color(it) }
            }.getOrNull()
        }
        if (extracted != null) {
            paletteColorCache[key] = extracted
            color = extracted
        }
    }
    return color
}
