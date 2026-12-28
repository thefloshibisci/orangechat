/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.di

import kotlinx.serialization.json.Json
import me.rerere.highlight.Highlighter
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.ai.AILoggingManager
import me.rerere.rikkahub.data.ai.tools.LocalTools
import me.rerere.rikkahub.data.event.AppEventBus
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.utils.EmojiData
import me.rerere.rikkahub.utils.EmojiUtils
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.SoundEffectPlayer
import me.rerere.rikkahub.utils.UpdateChecker
import me.rerere.rikkahub.web.WebServerManager
import me.rerere.tts.provider.TTSManager
import org.koin.dsl.module

val appModule = module {
    single<Json> { JsonInstant }

    single {
        Highlighter(get())
    }

    single {
        AppEventBus()
    }

    // Workflows: AgentRun ledger (no-op stub), repository, engine, trigger registry.
    single { me.rerere.rikkahub.data.agentrun.AgentRunRepository() }
    single {
        me.rerere.rikkahub.data.repository.SshHostRepository(
            get<me.rerere.rikkahub.data.db.AppDatabase>().sshHostDao()
        )
    }
    single {
        me.rerere.rikkahub.workflow.repository.WorkflowRepository(
            workflowDao = get<me.rerere.rikkahub.data.db.AppDatabase>().workflowDao(),
            workflowRunDao = get<me.rerere.rikkahub.data.db.AppDatabase>().workflowRunDao(),
        )
    }
    single { me.rerere.rikkahub.workflow.condition.ContextProvider(get(), get(), get()) }
    single { me.rerere.rikkahub.workflow.execution.WorkflowActionRunner() }
    single {
        me.rerere.rikkahub.workflow.execution.WorkflowEngine(
            repository = get(),
            settingsStore = get(),
            contextProvider = get(),
            actionRunner = get(),
            auditRepo = get(),
        ).also { engine ->
            get<me.rerere.rikkahub.workflow.repository.WorkflowRepository>().bindEngine(engine)
        }
    }
    single {
        me.rerere.rikkahub.workflow.trigger.TriggerRegistry(
            context = get(),
            appScope = get(),
            workflowRepository = get(),
        )
    }

    single {
        LocalTools(get(), get(), get(), get(), get(), get(), get(), get(), get(), get())
    }

    single {
        me.rerere.rikkahub.data.ai.tools.ToolSurfaceBuilder(
            context = get(),
            localTools = get(),
            mcpManager = get(),
            filesManager = get(),
            skillManager = get(),
            pluginToolProvider = get(),
            workspaceRepository = get(),
            json = get(),
            memoryRepository = get(),
            localScenes = get(),
            localSceneSettings = get(),
        )
    }

    single {
        UpdateChecker(get(), get(), get())
    }

    // WatermelonChat 原生主题系统 v2（OrangeChatTheme.zip）：隔离存储、安装/应用/删除/恢复默认、素材供给。
    single {
        me.rerere.rikkahub.theme.orange.OrangeThemeManager(
            context = get(),
            settingsStore = get<me.rerere.rikkahub.theme.orange.OrangeThemeSettings>(),
        )
    }

    single {
        AppScope()
    }

    single { me.rerere.rikkahub.data.model.ModelCapabilitySync(get(), get()) }

    single<EmojiData> {
        EmojiUtils.loadEmoji(get())
    }

    single {
        TTSManager(get())
    }

    single {
        SoundEffectPlayer(get())
    }

    single {
        AILoggingManager()
    }

    single {
        me.rerere.rikkahub.data.ai.transformers.ExtraInfoInjectionCollector(
            context = get(),
        )
    }

    single {
        // Defensive boundary for any new entry point that has not yet joined the startup gate.
        val app = get<android.content.Context>().applicationContext as? me.rerere.rikkahub.RikkaHubApp
        check(app?.startupRecovery?.blocksChatAccess != true) { "聊天恢复尚未结束" }
        ChatService(
            context = get(),
            appScope = get(),
            settingsStore = get(),
            conversationRepo = get(),
            memoryRepository = get(),
            chatInteractionRepository = get(),
            generationHandler = get(),
            templateTransformer = get(),
            providerManager = get(),
            localTools = get(),
            mcpManager = get(),
            filesManager = get(),
            skillManager = get(),
            pluginToolProvider = get(),
            pluginLoader = get(),
            workspaceRepository = get(),
            folderRepository = get(),
            extraInfoInjectionCollector = get(),
            sereinHookRepository = get(),
            usageRecorder = get(),
            imageHubDao = get(),
        )
    }

    single {
        WebServerManager(
            context = get(),
            appScope = get(),
            chatService = get(),
            conversationRepo = get(),
            settingsStore = get(),
            filesManager = get()
        )
    }

}
