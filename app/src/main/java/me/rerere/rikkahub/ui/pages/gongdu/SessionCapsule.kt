package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import me.rerere.rikkahub.ui.components.ui.optionalHazeEffect

internal val SessionCapsuleHeight = 48.dp
internal val SessionCapsuleShape = RoundedCornerShape(32.dp)

/**
 * The legacy bars own their horizontal and vertical spacing. The unified deck passes true so it
 * can own the outer padding and keep every card at the locked 380 x 48 geometry.
 */
internal fun Modifier.sessionCapsuleWidth(inDeck: Boolean = false): Modifier = if (inDeck) {
    widthIn(max = 380.dp).fillMaxWidth()
} else {
    fillMaxWidth().padding(horizontal = 24.dp).wrapContentWidth().widthIn(max = 380.dp).fillMaxWidth()
}

internal fun Modifier.sessionCapsuleCard(inDeck: Boolean = false): Modifier =
    sessionCapsuleWidth(inDeck).height(SessionCapsuleHeight)

@Composable
internal fun Modifier.sessionCapsule(
    glass: HazeState?,
    backdropColor: Color,
    tint: Color? = null,
    borderBrush: Brush? = null,
): Modifier {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    val surfaceTint = tint ?: colors.surface.copy(alpha = if (colors.surface.luminance() < .5f) .40f else .34f)
    val useHaze = glass != null &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
        !androidx.compose.ui.platform.LocalScrollCaptureInProgress.current
    return clip(SessionCapsuleShape)
        .then(
            if (!useHaze) Modifier.background(surfaceTint)
            else Modifier.optionalHazeEffect(
                state = glass,
                style = HazeStyle(
                    backgroundColor = backdropColor,
                    tint = HazeTint(surfaceTint),
                    fallbackTint = HazeTint(surfaceTint),
                    blurRadius = 5.dp,
                    noiseFactor = 0f,
                ),
            ),
        )
        .border(
            1.dp,
            borderBrush ?: SolidColor(colors.onSurface.copy(alpha = .26f)),
            SessionCapsuleShape,
        )
        .drawWithContent {
            drawContent()
            drawLine(
                color = Color.White.copy(alpha = if (surfaceTint.luminance() > .5f) .28f else .16f),
                start = androidx.compose.ui.geometry.Offset(22.dp.toPx(), 1.dp.toPx()),
                end = androidx.compose.ui.geometry.Offset(size.width - 22.dp.toPx(), 1.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
        }
}

internal fun adaptiveCapsuleInk(tint: Color, backdropColor: Color = Color.White): Color {
    val effective = if (tint.alpha < 0.99f) tint.compositeOver(backdropColor) else tint
    return if (effective.luminance() > .52f) Color(0xFF211D24) else Color(0xFFF8F3FC)
}
