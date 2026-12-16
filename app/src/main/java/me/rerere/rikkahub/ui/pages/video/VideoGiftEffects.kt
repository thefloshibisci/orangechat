/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.video

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.rikkahub.data.video.VIDEO_GIFT_EFFECT_DURATION_MS
import me.rerere.rikkahub.data.video.VideoGift
import me.rerere.rikkahub.data.video.VideoGiftEffect
import me.rerere.rikkahub.data.video.VideoGiftEffectRequest

/**
 * 原创全屏礼物特效（Compose Canvas；仅可选的跳过按钮接收触摸，其余绘制层透传）。
 *
 * 三档高礼物各有一段 8.2 秒的完整动画：
 * - 夏日烟火：五轮不同高度的烟火爆发 + 重力下坠的粒子；
 * - 流星雨：倾斜落下的流星带 + 拖尾余晖；
 * - 银河铁道之夜：发光列车 + 星轨 + 流星。
 *
 * 整段 overlay 按请求的**事件身份**（[VideoGiftEffectRequest.key]）分组：连续两次送同档位
 * 礼物时枚举相等，但 key 不同，进度与 `LaunchedEffect` 都会重建，
 * 第二次一定从 0 重新播，不会停在上一轮已经跑完的 1f 上（空屏）。
 */
@Composable
internal fun VideoGiftEffectOverlay(
    effect: VideoGiftEffectRequest?,
    modifier: Modifier = Modifier,
    soundGain: Float = 0f,
    onSkip: ((String) -> Unit)? = null,
) {
    if (effect == null) return
    val gift = effect.gift
    if (!gift.isFullScreenEffect()) return
    key(effect.key) {
        val animated = remember { ValueAnimator.areAnimatorsEnabled() }
        val progress = remember { mutableFloatStateOf(if (animated) 0f else .5f) }
        if (animated) {
            // Audio and the queue use real time, independent of the system animator speed.
            LaunchedEffect(Unit) {
                val start = withFrameNanos { it }
                while (progress.floatValue < 1f) {
                    val elapsed = withFrameNanos { it - start }
                    progress.floatValue = (elapsed / (VIDEO_GIFT_EFFECT_DURATION_MS * 1_000_000f)).coerceIn(0f, 1f)
                }
            }
            GiftSound(gift.effect, soundGain) { progress.floatValue }
        }
        Box(modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize().graphicsLayer {
                val t = progress.floatValue
                alpha = minOf(t / .055f, (1f - t) / .09f, 1f).coerceIn(0f, 1f)
            }) {
                giftOverlay(gift.effect, progress.floatValue)
            }
            if (onSkip != null) VideoGiftSkip(effect.key, onSkip)
        }
    }
}

@Composable
internal fun VideoGiftSkip(key: String, onSkip: (String) -> Unit, inCall: Boolean = false) {
    Box(Modifier.fillMaxSize(), contentAlignment = if (inCall) Alignment.TopStart else Alignment.TopEnd) {
        Button(
            onClick = { onSkip(key) },
            modifier = Modifier.statusBarsPadding()
                .padding(start = if (inCall) 12.dp else 0.dp, top = if (inCall) 62.dp else 12.dp, end = if (inCall) 0.dp else 16.dp)
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = "跳过当前礼物特效，继续播放队列" },
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0x99202440),
                contentColor = Color.White,
            ),
        ) {
            Text("跳过特效")
        }
    }
}

private fun VideoGift.isFullScreenEffect(): Boolean = effect != VideoGiftEffect.Bubble

/** 低档礼物（心心/花束）的预览：它们本来就不是全屏动画，只挂全屏 overlay 会什么都看不见。 */
internal data class VideoGiftBubblePreviewState(
    val key: String,
    val gift: VideoGift,
    val label: String,
)

/** 气泡预览的展示时长；比 8.2 秒的全屏特效短，不长时间压住页面。 */
internal const val VIDEO_GIFT_BUBBLE_PREVIEW_MS: Long = 2_600L

/**
 * 心心 / 花束这类"只出气泡"的礼物的可见预览。
 *
 * 关键约束：
 * - **纯绘制，不拦截触摸**（没有 clickable/pointerInput）：预览期间返回、关闭、底部按钮照常可点；
 * - 只在页面上浮一颗气泡，不是全屏遮罩，所以也不会挡住顶栏；
 * - 和通话里一样显示 `图标 + 当前展示名`，用户改完名字就能立刻看到效果。
 */
@Composable
internal fun VideoGiftBubblePreview(
    preview: VideoGiftBubblePreviewState?,
    modifier: Modifier = Modifier,
) {
    if (preview == null) return
    key(preview.key) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            if (!ValueAnimator.areAnimatorsEnabled()) {
                progress.snapTo(.5f)
                return@LaunchedEffect
            }
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = VIDEO_GIFT_BUBBLE_PREVIEW_MS.toInt(),
                    easing = LinearEasing,
                ),
            )
        }
        Box(
            modifier
                .fillMaxSize()
                .padding(bottom = 96.dp)
                .graphicsLayer {
                    val t = progress.value
                    alpha = minOf(t / .15f, (1f - t) / .25f, 1f).coerceIn(0f, 1f)
                    translationY = -28.dp.toPx() * t
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.96f))
                    .border(1.dp, Color.White, RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GiftIcon(preview.gift, 38.dp)
                Text(preview.label, fontSize = 13.sp, color = Color(0xFF2B2F44))
            }
        }
    }
}
