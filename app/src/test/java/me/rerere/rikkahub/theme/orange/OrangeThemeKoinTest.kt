package me.rerere.rikkahub.theme.orange

import android.app.Application
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.di.appModule
import me.rerere.rikkahub.di.dataSourceModule
import me.rerere.rikkahub.di.repositoryModule
import me.rerere.rikkahub.di.viewModelModule
import me.rerere.rikkahub.plugin.di.pluginModule
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 真实 DI 图回归：使用 App 启动时同一组 Koin modules 解析 [OrangeThemeManager]。
 *
 * 背景：`OrangeThemeManager` 的构造参数是接口 `OrangeThemeSettings`；若 Koin 只注册了
 * `SettingsStore` 而没有按接口绑定，`get()` 会按参数类型查找 `OrangeThemeSettings` 并抛
 * `NoDefinitionFoundException`（真机上打开 设置→主题 / 主题管理插件页 时崩溃）。
 * 该测试曾真实捕获此问题，后续不要再移除/改名接口绑定时忘了同步。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class OrangeThemeKoinTest {
    @After
    fun tearDown() {
        runCatching { stopKoin() }
    }

    @Test
    fun `real production koin modules resolve manager and interface binding`() {
        val app = RuntimeEnvironment.getApplication()
        startKoin {
            androidContext(app)
            modules(appModule, viewModelModule, dataSourceModule, repositoryModule, pluginModule)
        }
        val koin = GlobalContext.get()

        val settingsStore = koin.get<SettingsStore>()
        val settingsByInterface = koin.get<OrangeThemeSettings>()
        assertSame("OrangeThemeSettings must be the same singleton as SettingsStore", settingsStore, settingsByInterface)

        // Before the DI fix this threw: NoDefinitionFoundException: No definition found for type
        // 'me.rerere.rikkahub.theme.orange.OrangeThemeSettings'.
        val manager = koin.get<OrangeThemeManager>()
        assertNotNull(manager)
        assertSame(manager, koin.get<OrangeThemeManager>())
        assertNotNull(manager.state.value)
    }
}
