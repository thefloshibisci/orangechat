/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.theme.orange

import kotlinx.coroutines.flow.StateFlow
import me.rerere.rikkahub.data.datastore.Settings

/**
 * `OrangeThemeManager` 需要的最小设置能力：读取当前快照、原子更新。
 * 生产环境由 `SettingsStore` 实现（同一把 updateMutex / 同一份持久化）；
 * 测试可用内存 fake 实现，不触碰 DataStore。
 */
interface OrangeThemeSettings {
    val settingsFlow: StateFlow<Settings>
    suspend fun update(settings: Settings)
    suspend fun update(fn: (Settings) -> Settings)
}
