/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import me.rerere.rikkahub.data.datastore.DisplayMaterialMode
import me.rerere.rikkahub.ui.theme.LocalMaterialMode

/**
 * Shared scroll-capture-safe Haze modifier.
 * Automatically disables live blur on pre-Android 12 devices or during OEM/Android scroll capture.
 */
@Composable
fun Modifier.optionalHazeEffect(
    state: HazeState?,
    style: HazeStyle,
    enabled: Boolean = true,
): Modifier {
    if (state == null || !enabled) return this
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    if (LocalScrollCaptureInProgress.current) return this
    return this.hazeEffect(state = state, style = style)
}

/**
 * Shared scroll-capture-safe Haze source modifier.
 */
@Composable
fun Modifier.optionalHazeSource(
    state: HazeState?,
    enabled: Boolean = true,
    zIndex: Float = 0f,
): Modifier {
    if (state == null || !enabled) return this
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    if (LocalScrollCaptureInProgress.current) return this
    return this.hazeSource(state = state, zIndex = zIndex)
}

/**
 * Shared static glass / translucent surface decoration for cards, search fields, and list items.
 *
 * Uses [drawOutline] rather than casting to `Outline.Generic`, so [androidx.compose.foundation.shape.RoundedCornerShape],
 * [androidx.compose.foundation.shape.CircleShape], and custom shapes all render their gradient border cleanly.
 */
@Composable
fun Modifier.materialGlassSurface(
    shape: Shape,
    materialMode: DisplayMaterialMode = LocalMaterialMode.current,
    packageBorderColor: Color? = null,
    borderWidth: Dp = 1.dp,
): Modifier {
    val onSurface = MaterialTheme.colorScheme.onSurface
    return when (materialMode) {
        DisplayMaterialMode.FLAT,
        DisplayMaterialMode.FOLLOW_THEME -> this

        DisplayMaterialMode.TRANSLUCENT -> this.drawWithCache {
            val strokePx = borderWidth.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            val borderColor = packageBorderColor ?: onSurface.copy(alpha = 0.18f)
            onDrawBehind {
                drawOutline(
                    outline = outline,
                    color = borderColor,
                    style = Stroke(width = strokePx),
                )
            }
        }

        DisplayMaterialMode.GLASS -> this.drawWithCache {
            val strokePx = borderWidth.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            val glassFillBrush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.18f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            val glassBorderBrush = if (packageBorderColor != null) {
                Brush.linearGradient(
                    listOf(
                        packageBorderColor,
                        packageBorderColor.copy(alpha = packageBorderColor.alpha * 0.65f),
                        Color.Transparent,
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            } else {
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.48f),
                        onSurface.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.09f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                )
            }
            onDrawBehind {
                drawOutline(outline = outline, brush = glassFillBrush)
                drawOutline(
                    outline = outline,
                    brush = glassBorderBrush,
                    style = Stroke(width = strokePx),
                )
            }
        }
    }
}

/**
 * Shared glass highlight + vertical bevel border overlay used by drawer items, conversation rows,
 * and favorite cards so they share one consistent glass finish without duplicating 3-box stacks.
 */
@Composable
fun BoxScope.MaterialGlassLayers(
    shape: Shape,
    alphaScale: Float = 1f,
    borderWidth: Dp = 1.dp,
) {
    val colorScheme = MaterialTheme.colorScheme
    val safeAlpha = alphaScale.coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        colorScheme.onSurface.copy(alpha = 0.1f * safeAlpha),
                        colorScheme.primary.copy(alpha = 0.07f * safeAlpha),
                        Color.Transparent,
                    )
                )
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colorScheme.onSurface.copy(alpha = 0.13f * safeAlpha),
                        colorScheme.onSurface.copy(alpha = 0.035f * safeAlpha),
                        Color.Transparent,
                    )
                )
            )
            .border(
                width = borderWidth,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        colorScheme.onSurface.copy(alpha = 0.2f * safeAlpha),
                        colorScheme.onSurface.copy(alpha = 0.045f * safeAlpha),
                        Color.Transparent,
                    )
                ),
                shape = shape,
            )
    )
}

/**
 * Shared border stroke helper for translucent / glass cards when a Material Surface border is preferred.
 */
@Composable
fun materialSurfaceBorder(
    materialMode: DisplayMaterialMode = LocalMaterialMode.current,
    packageBorderColor: Color? = null,
    alphaScale: Float = 1f,
    borderWidth: Dp = 1.dp,
): BorderStroke? {
    val safeAlpha = alphaScale.coerceIn(0f, 1f)
    val scaledPackageBorder = packageBorderColor?.let { it.copy(alpha = it.alpha * safeAlpha) }
    val onSurface = MaterialTheme.colorScheme.onSurface
    return when (materialMode) {
        DisplayMaterialMode.TRANSLUCENT -> BorderStroke(
            width = borderWidth,
            color = scaledPackageBorder ?: onSurface.copy(alpha = 0.16f * safeAlpha),
        )
        DisplayMaterialMode.GLASS -> BorderStroke(
            width = borderWidth,
            color = scaledPackageBorder ?: onSurface.copy(alpha = 0.12f * safeAlpha),
        )
        DisplayMaterialMode.FLAT,
        DisplayMaterialMode.FOLLOW_THEME -> null
    }
}
