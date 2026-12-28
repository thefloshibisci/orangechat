/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.lerp
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.ui.theme.popupContainerColor

/**
 * Unified modal bottom sheet primitive for WatermelonChat.
 *
 * Standardizes:
 * - Readable popup container opacity ([popupContainerColor], decoupled from low interface surface opacity);
 * - Consistent top corners (28.dp) with optional smooth spring expansion to full screen (0.dp corner,
 *   drag handle automatically hidden, status bar inset applied cleanly);
 * - Consistent drag handle visibility and overscroll suppression.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    fullScreen: Boolean = false,
    showDragHandle: Boolean = !fullScreen,
    dragHandleTag: String? = null,
    sheetGesturesEnabled: Boolean = true,
    containerColor: Color? = null,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedContainerColor = containerColor ?: popupContainerColor(BottomSheetDefaults.ContainerColor)
    val animatedCorner by animateDpAsState(
        targetValue = if (fullScreen) 0.dp else 28.dp,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "app-modal-sheet-corner",
    )

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = animatedCorner, topEnd = animatedCorner),
        containerColor = resolvedContainerColor,
        sheetGesturesEnabled = sheetGesturesEnabled,
        contentWindowInsets = contentWindowInsets,
        dragHandle = if (showDragHandle) {
            {
                if (dragHandleTag != null) {
                    Box(Modifier.testTag(dragHandleTag)) {
                        BottomSheetDefaults.DragHandle()
                    }
                } else {
                    BottomSheetDefaults.DragHandle()
                }
            }
        } else {
            null
        },
    ) {
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            content()
        }
    }
}

/**
 * Companion height/inset animator for sheets that smoothly expand from partial height to full screen.
 */
@Composable
fun rememberExpandableSheetMetrics(
    fullScreen: Boolean,
    collapsedMaxHeightRatio: Float = 0.85f,
): ExpandableSheetMetrics {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val maxSheetHeight = screenHeight * collapsedMaxHeightRatio
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val progress by animateFloatAsState(
        targetValue = if (fullScreen) 1f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "app-sheet-expand-progress",
    )
    return ExpandableSheetMetrics(
        minHeight = lerp(0.dp, screenHeight, progress),
        maxHeight = lerp(maxSheetHeight, screenHeight, progress),
        topPadding = lerp(0.dp, statusTop + 10.dp, progress),
    )
}

data class ExpandableSheetMetrics(
    val minHeight: Dp,
    val maxHeight: Dp,
    val topPadding: Dp,
)
