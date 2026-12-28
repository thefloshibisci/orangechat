/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import me.rerere.rikkahub.ui.theme.ColorMode

@Composable
fun rememberColorMode(): MutableState<ColorMode> {
    val prefState = rememberSharedPreferenceString("colorMode", "SYSTEM")
    return remember(prefState) {
        object : MutableState<ColorMode> {
            override var value: ColorMode
                get() = ColorMode.entries.firstOrNull { it.name == prefState.value } ?: ColorMode.SYSTEM
                set(value) {
                    prefState.value = value.name
                }

            override fun component1(): ColorMode = value

            override fun component2(): (ColorMode) -> Unit = { value = it }
        }
    }
}

@Composable
fun rememberAmoledDarkMode(): MutableState<Boolean> {
    return rememberSharedPreferenceBoolean("amoledDark", false)
}
