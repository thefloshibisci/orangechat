/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.plugin.di

import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubGrantStore
import me.rerere.rikkahub.plugin.imagehub.ImageHubService
import me.rerere.rikkahub.plugin.imagehub.ImageHubThumbnailCache
import me.rerere.rikkahub.plugin.loader.PluginLoader
import me.rerere.rikkahub.plugin.localtasks.LocalTaskHosts
import me.rerere.rikkahub.plugin.manager.PluginManager
import me.rerere.rikkahub.plugin.provider.PluginImageResults
import me.rerere.rikkahub.plugin.provider.PluginChatImages
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import me.rerere.rikkahub.plugin.repository.PluginRepository
import me.rerere.rikkahub.plugin.scanner.PluginScanner
import me.rerere.rikkahub.plugin.ui.PluginViewModel
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * 插件模块依赖注入
 */
val pluginModule = module {
    // Scanner
    single { PluginScanner(androidContext(), get()) }

    // Repository
    single { PluginRepository(androidContext()) }

    // Loader - 需要 OkHttpClient 和 SettingsStore
    single { PluginLoader(androidContext(), get<OkHttpClient>(), get<SettingsStore>()) }

    // ImageHub 持久共享图片核心服务
    single { ImageHubGrantStore(androidContext()) }
    single { ImageHubThumbnailCache(androidContext()) }
    single { ImageHubService(androidContext(), get(), get(), get(), get()) }

    // Manager
    single {
        PluginManager(
            androidContext(), get(), get(), get(), get(), get(),
            stopActiveTasks = { pluginId -> LocalTaskHosts.peek(pluginId)?.stopAll() ?: 0 },
            releaseActiveTasks = { pluginId -> LocalTaskHosts.release(pluginId) },
            onPluginUninstalled = { pluginId -> get<ImageHubService>().onPluginUninstalled(pluginId) },
        )
    }

    // Provider - 需要PluginManager来确保插件已初始化
    single {
        val imageHub = get<ImageHubService>()
        PluginImageResults(
            context = androidContext(),
            filesManager = get<me.rerere.rikkahub.data.files.FilesManager>(),
            onImageProduced = { img ->
                imageHub.registerGeneratedProvenance(
                    fileName = img.file.name,
                    producerPluginId = img.pluginId,
                    toolName = img.toolName,
                    assetKey = img.assetKey,
                    mimeType = img.mime,
                    width = img.width,
                    height = img.height,
                    byteSize = img.byteSize,
                    digest = img.sha256,
                )
            },
        )
    }
    single { PluginChatImages(androidContext()) }
    single { PluginToolProvider(get(), get(), get(), get(), get()) }

    // ViewModel
    viewModel { PluginViewModel(get(), get(), androidContext()) }
}
