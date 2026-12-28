/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.video

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.video.VIDEO_GIFT_EFFECT_DURATION_MS
import me.rerere.rikkahub.data.video.VideoGiftEffect

internal fun giftSoundAudioAttributes(inCall: Boolean): AudioAttributes =
    AudioAttributes.Builder()
        .setUsage(if (inCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

@Composable
internal fun GiftSound(
    effect: VideoGiftEffect,
    gain: Float,
    inCall: Boolean = false,
    progress: () -> Float,
) {
    val clampedGain = gain.coerceIn(0f, 1f)
    if (clampedGain <= 0f) return
    val track = when (effect) {
        VideoGiftEffect.Fireworks -> R.raw.gift_fireworks
        VideoGiftEffect.MeteorShower -> R.raw.gift_meteor
        VideoGiftEffect.GalaxyTrain -> R.raw.gift_train
        VideoGiftEffect.Bubble -> return
    }
    val resources = LocalContext.current.resources
    val currentGain by rememberUpdatedState(clampedGain)
    val currentProgress by rememberUpdatedState(progress)
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    LaunchedEffect(clampedGain, activePlayer) {
        activePlayer?.let { player ->
            runCatching { player.setVolume(clampedGain, clampedGain) }
        }
    }

    // Nested inside the event key. Never request audio focus or alter call routing.
    LifecycleResumeEffect(track, inCall) {
        var active = true
        val player = runCatching { MediaPlayer() }.getOrNull()
        activePlayer = player
        player?.runCatching {
            setAudioAttributes(giftSoundAudioAttributes(inCall))
            resources.openRawResourceFd(track).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val initialGain = currentGain
            setVolume(initialGain, initialGain)
            setOnErrorListener { failed, _, _ ->
                active = false
                if (activePlayer === failed) activePlayer = null
                runCatching { failed.release() }
                true
            }
            setOnPreparedListener { ready ->
                val offset = (currentProgress() * VIDEO_GIFT_EFFECT_DURATION_MS).toLong()
                if (active && offset < VIDEO_GIFT_EFFECT_DURATION_MS) {
                    runCatching {
                        val liveGain = currentGain
                        ready.setVolume(liveGain, liveGain)
                        if (offset > 40) {
                            ready.setOnSeekCompleteListener { sought ->
                                if (active) runCatching { sought.start() }
                            }
                            ready.seekTo(offset, MediaPlayer.SEEK_CLOSEST)
                        } else {
                            ready.start()
                        }
                    }
                }
            }
            prepareAsync()
        }?.onFailure {
            active = false
            if (activePlayer === player) activePlayer = null
            runCatching { player.release() }
        }
        onPauseOrDispose {
            active = false
            if (activePlayer === player) activePlayer = null
            runCatching { player?.release() }
        }
    }
}
