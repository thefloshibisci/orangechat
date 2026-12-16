/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.video

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.video.VIDEO_GIFT_EFFECT_DURATION_MS
import me.rerere.rikkahub.data.video.VideoGiftEffect

@Composable
internal fun GiftSound(effect: VideoGiftEffect, gain: Float, progress: () -> Float) {
    if (gain <= 0f) return
    val track = when (effect) {
        VideoGiftEffect.Fireworks -> R.raw.gift_fireworks
        VideoGiftEffect.MeteorShower -> R.raw.gift_meteor
        VideoGiftEffect.GalaxyTrain -> R.raw.gift_train
        VideoGiftEffect.Bubble -> return
    }
    val resources = LocalContext.current.resources
    // Nested inside the event key. Never request audio focus or alter call routing.
    LifecycleResumeEffect(track, gain) {
        var active = true
        val player = runCatching { MediaPlayer() }.getOrNull()
        player?.runCatching {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            resources.openRawResourceFd(track).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            setVolume(gain, gain)
            setOnErrorListener { _, _, _ -> true }
            setOnPreparedListener { ready ->
                val offset = (progress() * VIDEO_GIFT_EFFECT_DURATION_MS).toLong()
                if (active && offset < VIDEO_GIFT_EFFECT_DURATION_MS) {
                    runCatching {
                        if (offset > 40) ready.seekTo(offset, MediaPlayer.SEEK_CLOSEST)
                        ready.start()
                    }
                }
            }
            prepareAsync()
        }
        onPauseOrDispose {
            active = false
            player?.release()
        }
    }
}
