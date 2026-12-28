/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.datastore

import me.rerere.rikkahub.data.files.attachmentReferenceGuard

import me.rerere.rikkahub.data.security.SecretCrypto

import android.content.Context
import android.util.Log
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import io.pebbletemplates.pebble.PebbleEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.ImageAspectRatio
import me.rerere.ai.ui.ImageGenerationQuality
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.ai.prompts.DEFAULT_COMPRESS_PROMPT
import me.rerere.rikkahub.data.ai.prompts.DEFAULT_OCR_PROMPT
import me.rerere.rikkahub.data.ai.prompts.DEFAULT_SUGGESTION_PROMPT
import me.rerere.rikkahub.data.ai.prompts.DEFAULT_TITLE_PROMPT
import me.rerere.rikkahub.data.ai.prompts.DEFAULT_TRANSLATION_PROMPT
import me.rerere.rikkahub.data.ai.prompts.resolveCompressPrompt
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV1Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV2Migration
import me.rerere.rikkahub.data.datastore.migration.PreferenceStoreV3Migration
import me.rerere.rikkahub.data.interaction.normalizeCustomChatReactionPresets
import me.rerere.rikkahub.data.interaction.normalizeReactionUsageCounts
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.sync.RestorePreferencesSession
import me.rerere.rikkahub.data.sync.s3.S3Config
import me.rerere.rikkahub.ui.theme.PresetThemes
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.search.SearchCommonOptions
import me.rerere.search.SearchServiceOptions
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid

private const val TAG = "PreferencesStore"

private val Context.settingsStore by preferencesDataStore(
    name = "settings",
    produceMigrations = { context ->
        listOf(
            PreferenceStoreV1Migration(),
            PreferenceStoreV2Migration(),
            PreferenceStoreV3Migration()
        )
    }
)

class SettingsStore(
    private val context: Context,
    scope: AppScope,
) : KoinComponent, me.rerere.rikkahub.theme.orange.OrangeThemeSettings {
    companion object {
        // 版本号
        val VERSION = intPreferencesKey("data_version")

        // UI设置
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val THEME_ID = stringPreferencesKey("theme_id")
        val ORANGE_THEME_ID = stringPreferencesKey("orange_theme_id")
        val CUSTOM_THEMES = stringPreferencesKey("custom_themes")
        val DISPLAY_SETTING = stringPreferencesKey("display_setting")
        val GONGDU_SETTING = stringPreferencesKey("gongdu_setting")
        val DEVELOPER_MODE = booleanPreferencesKey("developer_mode")
        val CUSTOM_REACTION_PRESETS = stringPreferencesKey("custom_reaction_presets")
        val REACTION_USAGE_COUNTS = stringPreferencesKey("reaction_usage_counts")

        // 免责声明与用户协议
        val DISCLAIMER_ACCEPTED = booleanPreferencesKey("disclaimer_accepted")
        val DISCLAIMER_ACCEPTED_AT = intPreferencesKey("disclaimer_accepted_at")

        // 模型选择
        val ENABLE_WEB_SEARCH = booleanPreferencesKey("enable_web_search")
        val FAVORITE_MODELS = stringPreferencesKey("favorite_models")
        val SELECT_MODEL = stringPreferencesKey("chat_model")
        val TITLE_MODEL = stringPreferencesKey("title_model")
        val TRANSLATE_MODEL = stringPreferencesKey("translate_model")
        val SUGGESTION_MODEL = stringPreferencesKey("suggestion_model")
        val IMAGE_GENERATION_MODEL = stringPreferencesKey("image_generation_model")
        val IMAGE_GENERATION_ASPECT_RATIO = stringPreferencesKey("image_generation_aspect_ratio")
        val IMAGE_GENERATION_QUALITY = stringPreferencesKey("image_generation_quality")
        val IMAGE_GENERATION_PERSONA_REFS = stringPreferencesKey("image_generation_persona_refs")
        val TITLE_PROMPT = stringPreferencesKey("title_prompt")
        val TRANSLATION_PROMPT = stringPreferencesKey("translation_prompt")
        val TRANSLATE_THINKING_BUDGET = intPreferencesKey("translate_thinking_budget")
        val SUGGESTION_PROMPT = stringPreferencesKey("suggestion_prompt")
        val OCR_MODEL = stringPreferencesKey("ocr_model")
        val OCR_PROMPT = stringPreferencesKey("ocr_prompt")
        val COMPRESS_MODEL = stringPreferencesKey("compress_model")
        val COMPRESS_PROMPT = stringPreferencesKey("compress_prompt")

        // 提供商
        val PROVIDERS = stringPreferencesKey("providers")

        // 助手
        val SELECT_ASSISTANT = stringPreferencesKey("select_assistant")
        val ASSISTANTS = stringPreferencesKey("assistants")
        val ASSISTANT_TAGS = stringPreferencesKey("assistant_tags")

        // 搜索
        val SEARCH_SERVICES = stringPreferencesKey("search_services")
        val SEARCH_COMMON = stringPreferencesKey("search_common")
        val SEARCH_SELECTED = intPreferencesKey("search_selected")

        // MCP
        val MCP_SERVERS = stringPreferencesKey("mcp_servers")

        // WebDAV
        val WEBDAV_CONFIG = stringPreferencesKey("webdav_config")

        // S3
        val S3_CONFIG = stringPreferencesKey("s3_config")

        // TTS
        val TTS_PROVIDERS = stringPreferencesKey("tts_providers")
        val SELECTED_TTS_PROVIDER = stringPreferencesKey("selected_tts_provider")

        // ASR
        val ASR_PROVIDERS = stringPreferencesKey("asr_providers")
        val SELECTED_ASR_PROVIDER = stringPreferencesKey("selected_asr_provider")
        val VOICE_CALL_KEEP_LISTENING_DURING_REPLY = booleanPreferencesKey("voice_call_keep_listening_during_reply")

        // 视频通话（礼物默认关闭）
        val VIDEO_CALL_SETTING = stringPreferencesKey("video_call_setting")

        // Web Server
        val WEB_SERVER_ENABLED = booleanPreferencesKey("web_server_enabled")
        val WEB_SERVER_PORT = intPreferencesKey("web_server_port")
        val WEB_SERVER_JWT_ENABLED = booleanPreferencesKey("web_server_jwt_enabled")
        val WEB_SERVER_ACCESS_PASSWORD = stringPreferencesKey("web_server_access_password")
        val WEB_SERVER_LOCALHOST_ONLY = booleanPreferencesKey("web_server_localhost_only")

        // 提示词注入
        val MODE_INJECTIONS = stringPreferencesKey("mode_injections")
        val LOREBOOKS = stringPreferencesKey("lorebooks")
        val QUICK_MESSAGES = stringPreferencesKey("quick_messages")

        // 备份提醒
        val BACKUP_REMINDER_CONFIG = stringPreferencesKey("backup_reminder_config")
        val AUTO_BACKUP_CONFIG = stringPreferencesKey("auto_backup_config")

        // 统计
        val LAUNCH_COUNT = intPreferencesKey("launch_count")

        // 系统工具设置
        val SYSTEM_TOOLS_SETTING = stringPreferencesKey("system_tools_setting")

        // 主动消息设置
        val PROACTIVE_MESSAGE_SETTING = stringPreferencesKey("proactive_message_setting")

        // 保活服务设置
        val KEEP_ALIVE_ENABLED = booleanPreferencesKey("keep_alive_enabled")

        // 外部记忆库
        val EXTERNAL_MEMORIES = stringPreferencesKey("external_memories")
        val SEREIN_HOOK = stringPreferencesKey("serein_hook")

        // Mini App
        val MINI_APPS = stringPreferencesKey("mini_apps")

        // 强制确认所有工具调用
        val FORCE_CONFIRM_TOOL_CALLS = booleanPreferencesKey("force_confirm_tool_calls")

        // 后台触发工作流时拦截敏感工具（needsApproval=true）
        val WORKFLOW_HEADLESS_BLOCK_SENSITIVE = booleanPreferencesKey("workflow_headless_block_sensitive")

        // 自动批准所有工具调用（懒人模式）
        val AUTO_APPROVE_ALL_TOOLS = booleanPreferencesKey("auto_approve_all_tools")

        /** Composite settings that contain credentials or authentication tokens. */
        private val PROTECTED_STRING_KEYS: Set<Preferences.Key<String>> = setOf(
            PROVIDERS,
            ASSISTANTS,
            SEARCH_SERVICES,
            MCP_SERVERS,
            WEBDAV_CONFIG,
            S3_CONFIG,
            TTS_PROVIDERS,
            ASR_PROVIDERS,
            WEB_SERVER_ACCESS_PASSWORD,
            SYSTEM_TOOLS_SETTING,
            SEREIN_HOOK,
            MINI_APPS,
        )
    }

    private val dataStore = context.settingsStore
    private val updateMutex = Mutex()
    private val legacyMemoryRetirement = LegacyExternalMemoryRetirement()
    private val protectedDecodeCache = ProtectedSettingsDecodeCache()
    private val plainJsonDecodeCache = ProtectedSettingsDecodeCache()

    init {
        // Upgrade existing plaintext secrets in the background. The read path below still
        // understands both formats while this migration is pending or unable to run.
        scope.launch(Dispatchers.IO) {
            try {
                updateMutex.withLock {
                    dataStore.edit { preferences ->
                        retireExternalMemoryPreferences(preferences)
                        PROTECTED_STRING_KEYS.forEach { key ->
                            val stored = preferences[key]
                            if (!stored.isNullOrEmpty() && !SecretCrypto.isEncrypted(stored)) {
                                try {
                                    val encrypted = SecretCrypto.encrypt(stored, key.name)
                                    if (!encrypted.isNullOrEmpty()) {
                                        preferences[key] = encrypted
                                    }
                                } catch (error: Exception) {
                                    Log.w(TAG, "Failed to encrypt protected preference '${key.name}'", error)
                                }
                            }
                        }
                    }
                }
            } catch (error: Exception) {
                Log.w(TAG, "Protected preference encryption migration failed", error)
            }
        }
    }


    // 用于检测 assistants 列表是否真正变化，避免无关设置写入触发 Pebble 模板缓存清空
    @Volatile
    private var lastAssistantsForCacheInvalidation: List<Assistant>? = null

    private val unreadableProtectedSettingKeys = ConcurrentHashMap.newKeySet<String>()

    val settingsFlowRaw = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }.map { preferences ->
            Settings(
                gongdu = preferences.readCachedJson(GONGDU_SETTING, me.rerere.rikkahub.data.gongdu.GongduSetting()) {
                    JsonInstant.decodeFromString(it)
                },
                disclaimerAccepted = preferences[DISCLAIMER_ACCEPTED] == true,
                disclaimerAcceptedAt = preferences[DISCLAIMER_ACCEPTED_AT] ?: 0,
                enableWebSearch = preferences[ENABLE_WEB_SEARCH] == true,
                favoriteModels = preferences.readCachedJson(FAVORITE_MODELS, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                chatModelId = preferences[SELECT_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_AUTO_MODEL_ID,
                titleModelId = preferences[TITLE_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_AUTO_MODEL_ID,
                translateModeId = preferences[TRANSLATE_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_AUTO_MODEL_ID,
                suggestionModelId = preferences[SUGGESTION_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_AUTO_MODEL_ID,
                imageGenerationModelId = preferences[IMAGE_GENERATION_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_IMAGE_GENERATION_MODEL_ID,
                imageGenerationAspectRatio = preferences[IMAGE_GENERATION_ASPECT_RATIO]
                    ?.let { saved -> ImageAspectRatio.entries.firstOrNull { it.name == saved } }
                    ?: ImageAspectRatio.SQUARE,
                imageGenerationQuality = preferences[IMAGE_GENERATION_QUALITY]
                    ?.let { saved -> ImageGenerationQuality.entries.firstOrNull { it.name == saved } }
                    ?: ImageGenerationQuality.AUTO,
                imageGenerationPersonaRefs = preferences.readCachedJson(
                    IMAGE_GENERATION_PERSONA_REFS,
                    emptyList(),
                ) { JsonInstant.decodeFromString(it) },
                titlePrompt = preferences[TITLE_PROMPT] ?: DEFAULT_TITLE_PROMPT,
                translatePrompt = preferences[TRANSLATION_PROMPT] ?: DEFAULT_TRANSLATION_PROMPT,
                translateThinkingBudget = preferences[TRANSLATE_THINKING_BUDGET] ?: 0,
                suggestionPrompt = preferences[SUGGESTION_PROMPT] ?: DEFAULT_SUGGESTION_PROMPT,
                ocrModelId = preferences[OCR_MODEL]?.let { Uuid.parse(it) }
                    ?: DEFAULT_OCR_MODEL_ID,
                ocrPrompt = preferences[OCR_PROMPT] ?: DEFAULT_OCR_PROMPT,
                compressModelId = preferences[COMPRESS_MODEL]?.let { Uuid.parse(it) },
                compressPrompt = resolveCompressPrompt(preferences[COMPRESS_PROMPT] ?: DEFAULT_COMPRESS_PROMPT),
                assistantId = preferences[SELECT_ASSISTANT]?.let { Uuid.parse(it) }
                    ?: DEFAULT_ASSISTANT_ID,
                assistantTags = preferences.readCachedJson(ASSISTANT_TAGS, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                providers = preferences.readPlaintextOrMigrate(PROVIDERS, emptyList()) { JsonInstant.decodeFromString(it) },
                assistants = preferences.readPlaintextOrMigrate(ASSISTANTS, emptyList()) { JsonInstant.decodeFromString(it) },
                dynamicColor = preferences[DYNAMIC_COLOR] != false,
                themeId = preferences[THEME_ID] ?: PresetThemes[0].id,
                orangeThemeId = preferences[ORANGE_THEME_ID]?.takeIf { it.isNotBlank() },
                customThemes = preferences.readCachedJson(CUSTOM_THEMES, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                developerMode = preferences[DEVELOPER_MODE] == true,
                customReactionPresets = preferences.readCachedJson(CUSTOM_REACTION_PRESETS, emptyList()) {
                    normalizeCustomChatReactionPresets(JsonInstant.decodeFromString(it))
                },
                reactionUsageCounts = preferences.readCachedJson(REACTION_USAGE_COUNTS, emptyMap()) {
                    normalizeReactionUsageCounts(JsonInstant.decodeFromString(it))
                },
                displaySetting = preferences.readCachedJson(DISPLAY_SETTING, DisplaySetting()) {
                    JsonInstant.decodeFromString(it)
                },
                searchServices = preferences.readPlaintextOrMigrate<List<SearchServiceOptions>>(
                    SEARCH_SERVICES,
                    listOf<SearchServiceOptions>(SearchServiceOptions.DEFAULT),
                ) { JsonInstant.decodeFromString(it) },
                searchCommonOptions = preferences.readCachedJson(SEARCH_COMMON, SearchCommonOptions()) {
                    JsonInstant.decodeFromString(it)
                },
                searchServiceSelected = preferences[SEARCH_SELECTED] ?: 0,
                mcpServers = preferences.readPlaintextOrMigrate(MCP_SERVERS, emptyList()) { JsonInstant.decodeFromString(it) },
                webDavConfig = preferences.readPlaintextOrMigrate(WEBDAV_CONFIG, WebDavConfig()) { JsonInstant.decodeFromString(it) },
                s3Config = preferences.readPlaintextOrMigrate(S3_CONFIG, S3Config()) { JsonInstant.decodeFromString(it) },
                ttsProviders = preferences.readPlaintextOrMigrate(TTS_PROVIDERS, emptyList()) { JsonInstant.decodeFromString(it) },
                selectedTTSProviderId = preferences[SELECTED_TTS_PROVIDER]?.let { Uuid.parse(it) }
                    ?: DEFAULT_SYSTEM_TTS_ID,
                asrProviders = preferences.readPlaintextOrMigrate(ASR_PROVIDERS, emptyList()) { JsonInstant.decodeFromString(it) },
                selectedASRProviderId = preferences[SELECTED_ASR_PROVIDER]?.let { Uuid.parse(it) },
                voiceCallKeepListeningDuringReply = preferences[VOICE_CALL_KEEP_LISTENING_DURING_REPLY] ?: true,
                videoCallSetting = preferences.readCachedJson(VIDEO_CALL_SETTING, me.rerere.rikkahub.data.video.VideoCallSetting()) {
                    val stored = JsonInstant.decodeFromString<me.rerere.rikkahub.data.video.VideoCallSetting>(it)
                    // 预览校准角度只允许 0/90/180/270：手写过 datastore、或旧版本留下的
                    // 任意整数在进矩阵之前先归一化，绝不让非法角度把预览转成一个奇怪的角度。
                    stored.copy(
                        previewRotationFrontDegrees = me.rerere.rikkahub.data.video.PreviewCalibration
                            .normalize(stored.previewRotationFrontDegrees),
                        previewRotationBackDegrees = me.rerere.rikkahub.data.video.PreviewCalibration
                            .normalize(stored.previewRotationBackDegrees),
                    )
                },
                modeInjections = preferences.readCachedJson(MODE_INJECTIONS, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                lorebooks = preferences.readCachedJson(LOREBOOKS, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                quickMessages = preferences.readCachedJson(QUICK_MESSAGES, emptyList()) {
                    JsonInstant.decodeFromString(it)
                },
                webServerEnabled = preferences[WEB_SERVER_ENABLED] == true,
                webServerPort = preferences[WEB_SERVER_PORT] ?: 8080,
                webServerJwtEnabled = preferences[WEB_SERVER_JWT_ENABLED] == true,
                webServerAccessPassword = preferences.readPlaintextOrMigrate(WEB_SERVER_ACCESS_PASSWORD, "") { it },
                webServerLocalhostOnly = preferences[WEB_SERVER_LOCALHOST_ONLY] ?: true,
                backupReminderConfig = preferences.readCachedJson(BACKUP_REMINDER_CONFIG, BackupReminderConfig()) {
                    JsonInstant.decodeFromString(it)
                },
                autoBackupConfig = preferences.readCachedJson(AUTO_BACKUP_CONFIG, AutoBackupConfig()) {
                    JsonInstant.decodeFromString(it)
                },
                launchCount = preferences[LAUNCH_COUNT] ?: 0,
                systemToolsSetting = preferences.readPlaintextOrMigrate(SYSTEM_TOOLS_SETTING, SystemToolsSetting()) { JsonInstant.decodeFromString(it) },
                proactiveMessageSetting = preferences.readCachedJson(PROACTIVE_MESSAGE_SETTING, ProactiveMessageSetting()) {
                    JsonInstant.decodeFromString(it)
                },
                keepAliveEnabled = preferences[KEEP_ALIVE_ENABLED] == true,
                externalMemories = emptyList(),
                sereinHook = preferences.readPlaintextOrMigrate(SEREIN_HOOK, me.rerere.rikkahub.data.serein.SereinHookConfig()) { JsonInstant.decodeFromString(it) },
                miniApps = preferences.readPlaintextOrMigrate(MINI_APPS, emptyList()) { JsonInstant.decodeFromString(it) },
                forceConfirmToolCalls = preferences[FORCE_CONFIRM_TOOL_CALLS] != false,
                workflowHeadlessBlockSensitive = preferences[WORKFLOW_HEADLESS_BLOCK_SENSITIVE] != false,
                autoApproveAllTools = preferences[AUTO_APPROVE_ALL_TOOLS] == true,
            ).withoutLegacyExternalMemories()
        }
        .map {
            var providers = it.providers.ifEmpty { DEFAULT_PROVIDERS }.toMutableList()
            DEFAULT_PROVIDERS.forEach { defaultProvider ->
                if (providers.none { it.id == defaultProvider.id }) {
                    providers.add(defaultProvider.copyProvider())
                }
            }
            providers = providers.map { provider ->
                val defaultProvider = DEFAULT_PROVIDERS.find { it.id == provider.id }
                if (defaultProvider != null) {
                    provider.copyProvider(
                        builtIn = defaultProvider.builtIn,
                        description = defaultProvider.description,
                        shortDescription = defaultProvider.shortDescription,
                    )
                } else provider
            }.toMutableList()
            val assistants = it.assistants.ifEmpty { DEFAULT_ASSISTANTS }.toMutableList()
            DEFAULT_ASSISTANTS.forEach { defaultAssistant ->
                if (assistants.none { it.id == defaultAssistant.id }) {
                    assistants.add(defaultAssistant.copy())
                }
            }
            val ttsProviders = it.ttsProviders.ifEmpty { DEFAULT_TTS_PROVIDERS }.toMutableList()
            DEFAULT_TTS_PROVIDERS.forEach { defaultTTSProvider ->
                if (ttsProviders.none { provider -> provider.id == defaultTTSProvider.id }) {
                    ttsProviders.add(defaultTTSProvider.copyProvider())
                }
            }
            it.copy(
                providers = providers,
                assistants = assistants,
                ttsProviders = ttsProviders,
            )
        }
        .map { settings ->
            // 去重并清理无效引用
            val validMcpServerIds = settings.mcpServers.map { it.id }.toSet()
            val validModeInjectionIds = settings.modeInjections.map { it.id }.toSet()
            val validLorebookIds = settings.lorebooks.map { it.id }.toSet()
            val validQuickMessageIds = settings.quickMessages.map { it.id }.toSet()
            val asrProviders = settings.asrProviders.distinctBy { it.id }
            settings.copy(
                providers = settings.providers.distinctBy { it.id }.map { provider ->
                    when (provider) {
                        is ProviderSetting.OpenAI -> provider.copy(
                            models = provider.models.distinctBy { model -> model.id }
                        )

                        is ProviderSetting.Google -> provider.copy(
                            models = provider.models.distinctBy { model -> model.id }
                        )

                        is ProviderSetting.Codex -> provider.copy(models = provider.models.distinctBy { it.id })
                        is ProviderSetting.Claude -> provider.copy(
                            models = provider.models.distinctBy { model -> model.id }
                        )
                    }
                },
                assistants = settings.assistants.distinctBy { it.id }.map { assistant ->
                    assistant.copy(
                        // 过滤掉不存在的 MCP 服务器 ID
                        mcpServers = assistant.mcpServers.filter { serverId ->
                            serverId in validMcpServerIds
                        }.toSet(),
                        // 过滤掉不存在的模式注入 ID
                        modeInjectionIds = assistant.modeInjectionIds.filter { id ->
                            id in validModeInjectionIds
                        }.toSet(),
                        // 过滤掉不存在的 Lorebook ID
                        lorebookIds = assistant.lorebookIds.filter { id ->
                            id in validLorebookIds
                        }.toSet(),
                        // 过滤掉不存在的快捷消息 ID
                        quickMessageIds = assistant.quickMessageIds.filter { id ->
                            id in validQuickMessageIds
                        }.toSet()
                    )
                },
                ttsProviders = settings.ttsProviders.distinctBy { it.id },
                asrProviders = asrProviders,
                selectedASRProviderId = settings.selectedASRProviderId
                    ?.takeIf { id -> asrProviders.any { provider -> provider.id == id } }
                    ?: asrProviders.firstOrNull()?.id,
                favoriteModels = settings.favoriteModels.filter { uuid ->
                    settings.providers.flatMap { it.models }.any { it.id == uuid }
                },
                modeInjections = settings.modeInjections.distinctBy { it.id },
                lorebooks = settings.lorebooks.distinctBy { it.id },
                quickMessages = settings.quickMessages.distinctBy { it.id },
                miniApps = settings.miniApps.distinctBy { it.id },
            )
        }
        .flowOn(Dispatchers.IO)
        .onEach {
            // 只在助手列表变化时才清空 Pebble 模板缓存（assistant 的 messageTemplate 字段决定模板内容）
            // 避免无关设置变化（如显示设置、provider 设置等）触发不必要的模板重新编译
            if (it.assistants != lastAssistantsForCacheInvalidation) {
                lastAssistantsForCacheInvalidation = it.assistants
                get<PebbleEngine>().templateCache.invalidateAll()
            }
        }

    override val settingsFlow = MutableStateFlow(Settings.dummy())
    private val pendingWrites = AtomicInteger()

    fun <T> select(selector: (Settings) -> T): Flow<T> =
        settingsFlow.filter { !it.init }.map(selector).distinctUntilChanged()

    fun <T> selectRaw(selector: (Settings) -> T): Flow<T> =
        settingsFlowRaw.map(selector).distinctUntilChanged()

    val displaySettingFlow: Flow<DisplaySetting> = select { it.displaySetting }
    val sereinHookFlow: Flow<me.rerere.rikkahub.data.serein.SereinHookConfig> = select { it.sereinHook }
    val gongduFlow: Flow<me.rerere.rikkahub.data.gongdu.GongduSetting> = select { it.gongdu }
    val videoCallSettingFlow: Flow<me.rerere.rikkahub.data.video.VideoCallSetting> = select { it.videoCallSetting }
    val proactiveMessageSettingFlow: Flow<ProactiveMessageSetting> = select { it.proactiveMessageSetting }

    init {
        scope.launch {
            runCatching {
                settingsFlowRaw.distinctUntilChanged().collect { committed ->
                    // A slow disk emission must not visually undo a newer optimistic write.
                    if (pendingWrites.get() == 0) {
                        attachmentReferenceGuard.beginWrite().use {
                            settingsFlow.value = committed
                        }
                    }
                }
            }.onFailure {
                it.printStackTrace()
                Log.e(TAG, "Error while collecting settings: ${it.message}", it)
            }
        }
    }

    override suspend fun update(settings: Settings) {
        if(settings.init) {
            Log.w(TAG, "Cannot update dummy settings")
            return
        }
        updateMutex.withLock {
            publishAndPersist(settings, settingsFlowRaw.first())
        }
    }

    internal suspend fun <T> withRestoreSession(block: suspend (RestorePreferencesSession<Settings>) -> T): T =
        updateMutex.withLock {
            val previous = dataStore.data.first()
            // Finish migrations and validate the current snapshot before touching any restore targets.
            settingsFlowRaw.first()
            block(RestorePreferencesSession(
                file = context.preferencesDataStoreFile("settings"),
                apply = { restored ->
                    check(!restored.init) { "Cannot restore dummy settings" }
                    publishAndPersist(restored, settingsFlowRaw.first())
                },
                rollback = {
                    attachmentReferenceGuard.beginWrite().use {
                        dataStore.updateData { previous }
                        settingsFlow.value = settingsFlowRaw.first()
                    }
                },
            ))
        }

    /** Apply a change to the latest snapshot and persist it atomically. */
    override suspend fun update(fn: (Settings) -> Settings) {
        updateMutex.withLock {
            val current = settingsFlowRaw.first()
            publishAndPersist(fn(current), current)
        }
    }

    /** Merge an editor's changes under the same lock as the write, preserving newer unrelated fields. */
    suspend fun updateFrom(previous: Settings, desired: Settings) {
        if (previous.init || desired.init) {
            Log.w(TAG, "Cannot update from dummy settings")
            return
        }
        // Three full settings JSON trees may be merged here. Never do that on the UI thread.
        withContext(Dispatchers.Default) {
            update { current -> current.withSettingsEdit(previous, desired) }
        }
    }

    private suspend fun publishAndPersist(requested: Settings, previous: Settings) {
        val settings = requested.withoutLegacyExternalMemories()
        attachmentReferenceGuard.beginWrite().use {
            if(settings.init) {
                Log.w(TAG, "Cannot update dummy settings")
                return
            }
            pendingWrites.incrementAndGet()
            settingsFlow.value = settings
            try {
                withContext(Dispatchers.IO) {
                    persistSettings(settings, previous)
                }
            } finally {
                if (pendingWrites.decrementAndGet() == 0) {
                    withContext(NonCancellable) {
                        runCatching { settingsFlow.value = settingsFlowRaw.first() }
                            .onFailure {
                                Log.w(TAG, "Failed to refresh settings after write", it)
                            }
                    }
                }
            }
        }
    }

    private suspend fun persistSettings(
        settings: Settings,
        previous: Settings,
    ) {
        val loadedSettings = previous
        fun canWriteProtected(
            key: Preferences.Key<String>,
            value: Any?,
            loadedValue: Any?,
        ): Boolean {
            if (key.name !in unreadableProtectedSettingKeys) return true
            if (value == loadedValue) return false
            unreadableProtectedSettingKeys.remove(key.name)
            return true
        }
        dataStore.edit { preferences ->
            preferences.putIfChanged(DYNAMIC_COLOR, settings.dynamicColor, previous.dynamicColor)
            preferences.putIfChanged(THEME_ID, settings.themeId, previous.themeId)
            if (settings.orangeThemeId != previous.orangeThemeId) {
                val id = settings.orangeThemeId
                if (id == null) preferences.remove(ORANGE_THEME_ID) else preferences[ORANGE_THEME_ID] = id
            }
            preferences.putJsonIfChanged(CUSTOM_THEMES, settings.customThemes != previous.customThemes) {
                JsonInstant.encodeToString(settings.customThemes)
            }
            preferences.putIfChanged(DEVELOPER_MODE, settings.developerMode, previous.developerMode)
            val nextPresets = normalizeCustomChatReactionPresets(settings.customReactionPresets)
            val prevPresets = normalizeCustomChatReactionPresets(previous.customReactionPresets)
            preferences.putJsonIfChanged(CUSTOM_REACTION_PRESETS, nextPresets != prevPresets) {
                JsonInstant.encodeToString(nextPresets)
            }
            val nextUsageCounts = normalizeReactionUsageCounts(settings.reactionUsageCounts)
            val prevUsageCounts = normalizeReactionUsageCounts(previous.reactionUsageCounts)
            preferences.putJsonIfChanged(REACTION_USAGE_COUNTS, nextUsageCounts != prevUsageCounts) {
                JsonInstant.encodeToString(nextUsageCounts)
            }
            preferences.putJsonIfChanged(DISPLAY_SETTING, settings.displaySetting != previous.displaySetting) {
                JsonInstant.encodeToString(settings.displaySetting)
            }
            preferences.putJsonIfChanged(GONGDU_SETTING, settings.gongdu != previous.gongdu) {
                JsonInstant.encodeToString(settings.gongdu)
            }

            preferences.putIfChanged(DISCLAIMER_ACCEPTED, settings.disclaimerAccepted, previous.disclaimerAccepted)
            preferences.putIfChanged(
                DISCLAIMER_ACCEPTED_AT,
                settings.disclaimerAcceptedAt,
                previous.disclaimerAcceptedAt,
            )

            preferences.putIfChanged(ENABLE_WEB_SEARCH, settings.enableWebSearch, previous.enableWebSearch)
            preferences.putJsonIfChanged(FAVORITE_MODELS, settings.favoriteModels != previous.favoriteModels) {
                JsonInstant.encodeToString(settings.favoriteModels)
            }
            preferences.putIfChanged(SELECT_MODEL, settings.chatModelId.toString(), previous.chatModelId.toString())
            preferences.putIfChanged(TITLE_MODEL, settings.titleModelId.toString(), previous.titleModelId.toString())
            preferences.putIfChanged(
                TRANSLATE_MODEL,
                settings.translateModeId.toString(),
                previous.translateModeId.toString(),
            )
            preferences.putIfChanged(
                SUGGESTION_MODEL,
                settings.suggestionModelId.toString(),
                previous.suggestionModelId.toString(),
            )
            preferences.putIfChanged(
                IMAGE_GENERATION_MODEL,
                settings.imageGenerationModelId.toString(),
                previous.imageGenerationModelId.toString(),
            )
            preferences.putIfChanged(
                IMAGE_GENERATION_ASPECT_RATIO,
                settings.imageGenerationAspectRatio.name,
                previous.imageGenerationAspectRatio.name,
            )
            preferences.putIfChanged(
                IMAGE_GENERATION_QUALITY,
                settings.imageGenerationQuality.name,
                previous.imageGenerationQuality.name,
            )
            preferences.putJsonIfChanged(
                IMAGE_GENERATION_PERSONA_REFS,
                settings.imageGenerationPersonaRefs != previous.imageGenerationPersonaRefs,
            ) {
                JsonInstant.encodeToString(settings.imageGenerationPersonaRefs)
            }
            preferences.putIfChanged(TITLE_PROMPT, settings.titlePrompt, previous.titlePrompt)
            preferences.putIfChanged(TRANSLATION_PROMPT, settings.translatePrompt, previous.translatePrompt)
            preferences.putIfChanged(
                TRANSLATE_THINKING_BUDGET,
                settings.translateThinkingBudget,
                previous.translateThinkingBudget,
            )
            preferences.putIfChanged(SUGGESTION_PROMPT, settings.suggestionPrompt, previous.suggestionPrompt)
            preferences.putIfChanged(OCR_MODEL, settings.ocrModelId.toString(), previous.ocrModelId.toString())
            preferences.putIfChanged(OCR_PROMPT, settings.ocrPrompt, previous.ocrPrompt)
            if (settings.compressModelId != previous.compressModelId) {
                settings.compressModelId?.let { preferences[COMPRESS_MODEL] = it.toString() }
                    ?: preferences.remove(COMPRESS_MODEL)
            }
            preferences.putIfChanged(COMPRESS_PROMPT, settings.compressPrompt, previous.compressPrompt)

            if (canWriteProtected(PROVIDERS, settings.providers, loadedSettings.providers)) {
                preferences.putSecretIfChanged(
                    PROVIDERS,
                    settings.providers != previous.providers,
                ) { JsonInstant.encodeToString(settings.providers) }
            }

            if (canWriteProtected(ASSISTANTS, settings.assistants, loadedSettings.assistants)) {
                preferences.putSecretIfChanged(
                    ASSISTANTS,
                    settings.assistants != previous.assistants,
                ) { JsonInstant.encodeToString(settings.assistants) }
            }
            preferences.putIfChanged(
                SELECT_ASSISTANT,
                settings.assistantId.toString(),
                previous.assistantId.toString(),
            )
            preferences.putJsonIfChanged(ASSISTANT_TAGS, settings.assistantTags != previous.assistantTags) {
                JsonInstant.encodeToString(settings.assistantTags)
            }

            val canWriteSearchServices = canWriteProtected(
                SEARCH_SERVICES,
                settings.searchServices,
                loadedSettings.searchServices,
            )
            if (canWriteSearchServices) {
                preferences.putSecretIfChanged(
                    SEARCH_SERVICES,
                    settings.searchServices != previous.searchServices,
                ) { JsonInstant.encodeToString(settings.searchServices) }
            }
            preferences.putJsonIfChanged(
                SEARCH_COMMON,
                settings.searchCommonOptions != previous.searchCommonOptions,
            ) { JsonInstant.encodeToString(settings.searchCommonOptions) }
            val maxSearchIndex = (settings.searchServices.size - 1).coerceAtLeast(0)
            val clampedSearchSelected = settings.searchServiceSelected.coerceIn(0, maxSearchIndex)
            if ((canWriteSearchServices || settings.searchServiceSelected != loadedSettings.searchServiceSelected) &&
                (clampedSearchSelected != previous.searchServiceSelected || preferences[SEARCH_SELECTED] == null)
            ) {
                preferences[SEARCH_SELECTED] = clampedSearchSelected
            }

            if (canWriteProtected(MCP_SERVERS, settings.mcpServers, loadedSettings.mcpServers)) {
                preferences.putSecretIfChanged(
                    MCP_SERVERS,
                    settings.mcpServers != previous.mcpServers,
                ) { JsonInstant.encodeToString(settings.mcpServers) }
            }
            if (canWriteProtected(WEBDAV_CONFIG, settings.webDavConfig, loadedSettings.webDavConfig)) {
                preferences.putSecretIfChanged(
                    WEBDAV_CONFIG,
                    settings.webDavConfig != previous.webDavConfig,
                ) { JsonInstant.encodeToString(settings.webDavConfig) }
            }
            if (canWriteProtected(S3_CONFIG, settings.s3Config, loadedSettings.s3Config)) {
                preferences.putSecretIfChanged(
                    S3_CONFIG,
                    settings.s3Config != previous.s3Config,
                ) { JsonInstant.encodeToString(settings.s3Config) }
            }
            if (canWriteProtected(TTS_PROVIDERS, settings.ttsProviders, loadedSettings.ttsProviders)) {
                preferences.putSecretIfChanged(
                    TTS_PROVIDERS,
                    settings.ttsProviders != previous.ttsProviders,
                ) { JsonInstant.encodeToString(settings.ttsProviders) }
            }
            if (settings.selectedTTSProviderId != previous.selectedTTSProviderId) {
                settings.selectedTTSProviderId?.let {
                    preferences[SELECTED_TTS_PROVIDER] = it.toString()
                } ?: preferences.remove(SELECTED_TTS_PROVIDER)
            }
            if (canWriteProtected(ASR_PROVIDERS, settings.asrProviders, loadedSettings.asrProviders)) {
                preferences.putSecretIfChanged(
                    ASR_PROVIDERS,
                    settings.asrProviders != previous.asrProviders,
                ) { JsonInstant.encodeToString(settings.asrProviders) }
            }
            if (settings.selectedASRProviderId != previous.selectedASRProviderId) {
                settings.selectedASRProviderId?.let {
                    preferences[SELECTED_ASR_PROVIDER] = it.toString()
                } ?: preferences.remove(SELECTED_ASR_PROVIDER)
            }
            preferences.putIfChanged(
                VOICE_CALL_KEEP_LISTENING_DURING_REPLY,
                settings.voiceCallKeepListeningDuringReply,
                previous.voiceCallKeepListeningDuringReply,
            )
            preferences.putJsonIfChanged(VIDEO_CALL_SETTING, settings.videoCallSetting != previous.videoCallSetting) {
                JsonInstant.encodeToString(settings.videoCallSetting)
            }
            preferences.putJsonIfChanged(MODE_INJECTIONS, settings.modeInjections != previous.modeInjections) {
                JsonInstant.encodeToString(settings.modeInjections)
            }
            preferences.putJsonIfChanged(LOREBOOKS, settings.lorebooks != previous.lorebooks) {
                JsonInstant.encodeToString(settings.lorebooks)
            }
            preferences.putJsonIfChanged(QUICK_MESSAGES, settings.quickMessages != previous.quickMessages) {
                JsonInstant.encodeToString(settings.quickMessages)
            }
            preferences.putIfChanged(WEB_SERVER_ENABLED, settings.webServerEnabled, previous.webServerEnabled)
            preferences.putIfChanged(WEB_SERVER_PORT, settings.webServerPort, previous.webServerPort)
            preferences.putIfChanged(WEB_SERVER_JWT_ENABLED, settings.webServerJwtEnabled, previous.webServerJwtEnabled)
            if (canWriteProtected(
                    WEB_SERVER_ACCESS_PASSWORD,
                    settings.webServerAccessPassword,
                    loadedSettings.webServerAccessPassword,
                )
            ) {
                preferences.putSecretIfChanged(
                    WEB_SERVER_ACCESS_PASSWORD,
                    settings.webServerAccessPassword != previous.webServerAccessPassword,
                ) { settings.webServerAccessPassword }
            }
            preferences.putIfChanged(
                WEB_SERVER_LOCALHOST_ONLY,
                settings.webServerLocalhostOnly,
                previous.webServerLocalhostOnly,
            )
            preferences.putJsonIfChanged(
                BACKUP_REMINDER_CONFIG,
                settings.backupReminderConfig != previous.backupReminderConfig,
            ) { JsonInstant.encodeToString(settings.backupReminderConfig) }
            preferences.putJsonIfChanged(
                AUTO_BACKUP_CONFIG,
                settings.autoBackupConfig != previous.autoBackupConfig,
            ) { JsonInstant.encodeToString(settings.autoBackupConfig) }
            preferences.putIfChanged(LAUNCH_COUNT, settings.launchCount, previous.launchCount)
            if (canWriteProtected(SYSTEM_TOOLS_SETTING, settings.systemToolsSetting, loadedSettings.systemToolsSetting)) {
                preferences.putSecretIfChanged(
                    SYSTEM_TOOLS_SETTING,
                    settings.systemToolsSetting != previous.systemToolsSetting,
                ) { JsonInstant.encodeToString(settings.systemToolsSetting) }
            }
            preferences.putJsonIfChanged(
                PROACTIVE_MESSAGE_SETTING,
                settings.proactiveMessageSetting != previous.proactiveMessageSetting,
            ) { JsonInstant.encodeToString(settings.proactiveMessageSetting) }
            preferences.putIfChanged(KEEP_ALIVE_ENABLED, settings.keepAliveEnabled, previous.keepAliveEnabled)
            retireExternalMemoryPreferences(preferences)
            if (canWriteProtected(MINI_APPS, settings.miniApps, loadedSettings.miniApps)) {
                preferences.putSecretIfChanged(
                    MINI_APPS,
                    settings.miniApps != previous.miniApps,
                ) { JsonInstant.encodeToString(settings.miniApps) }
            }
            if (canWriteProtected(SEREIN_HOOK, settings.sereinHook, loadedSettings.sereinHook)) {
                preferences.putSecretIfChanged(SEREIN_HOOK, settings.sereinHook != previous.sereinHook) {
                    JsonInstant.encodeToString(settings.sereinHook)
                }
            }
            preferences.putIfChanged(
                FORCE_CONFIRM_TOOL_CALLS,
                settings.forceConfirmToolCalls,
                previous.forceConfirmToolCalls,
            )
            preferences.putIfChanged(
                WORKFLOW_HEADLESS_BLOCK_SENSITIVE,
                settings.workflowHeadlessBlockSensitive,
                previous.workflowHeadlessBlockSensitive,
            )
            preferences.putIfChanged(
                AUTO_APPROVE_ALL_TOOLS,
                settings.autoApproveAllTools,
                previous.autoApproveAllTools,
            )
        }
    }

    suspend fun updateAssistant(assistantId: Uuid) {
        update { it.copy(assistantId = assistantId) }
    }

    suspend fun updateAssistantModel(assistantId: Uuid, modelId: Uuid) {
        update { settings ->
            settings.copy(
                assistants = settings.assistants.map { assistant ->
                    if (assistant.id == assistantId) {
                        assistant.copy(chatModelId = modelId)
                    } else {
                        assistant
                    }
                }
            )
        }
    }

    suspend fun updateAssistantReasoningLevel(assistantId: Uuid, reasoningLevel: ReasoningLevel) {
        update { settings ->
            settings.copy(
                assistants = settings.assistants.map { assistant ->
                    if (assistant.id == assistantId) {
                        assistant.copy(reasoningLevel = reasoningLevel)
                    } else {
                        assistant
                    }
                }
            )
        }
    }

    suspend fun updateAssistantMcpServers(assistantId: Uuid, mcpServers: Set<Uuid>) {
        update { settings ->
            settings.copy(
                assistants = settings.assistants.map { assistant ->
                    if (assistant.id == assistantId) {
                        assistant.copy(mcpServers = mcpServers)
                    } else {
                        assistant
                    }
                }
            )
        }
    }

    suspend fun updateAssistantInjections(
        assistantId: Uuid,
        modeInjectionIds: Set<Uuid>,
        lorebookIds: Set<Uuid>,
        quickMessageIds: Set<Uuid> = emptySet(),
    ) {
        update { settings ->
            settings.copy(
                assistants = settings.assistants.map { assistant ->
                    if (assistant.id == assistantId) {
                        assistant.copy(
                            modeInjectionIds = modeInjectionIds,
                            lorebookIds = lorebookIds,
                            quickMessageIds = quickMessageIds,
                        )
                    } else {
                        assistant
                    }
                }
            )
        }
    }

    private fun retireExternalMemoryPreferences(preferences: MutablePreferences) {
        legacyMemoryRetirement.retire(
            preferences,
            decrypt = { stored, name ->
                if (SecretCrypto.isEncrypted(stored)) SecretCrypto.decrypt(stored, name) else stored
            },
            encrypt = { plain, name -> SecretCrypto.encrypt(plain, name) },
        )
    }

    private inline fun <T> Preferences.readCachedJson(
        key: Preferences.Key<String>,
        default: T,
        crossinline decode: (String) -> T,
    ): T {
        val raw = this[key] ?: run {
            plainJsonDecodeCache.forget(key.name)
            return default
        }
        return runCatching {
            plainJsonDecodeCache.read(key.name, raw) { decode(raw) }
        }.getOrElse { default }
    }

    private inline fun <reified T> Preferences.readPlaintextOrMigrate(
        key: Preferences.Key<String>,
        default: T,
        crossinline decode: (String) -> T,
    ): T {
        val raw = this[key] ?: run {
            protectedDecodeCache.forget(key.name)
            unreadableProtectedSettingKeys.remove(key.name)
            return default
        }
        return runCatching {
            protectedDecodeCache.read(key.name, raw) {
                val plaintext = if (SecretCrypto.isEncrypted(raw)) SecretCrypto.decrypt(raw, key.name) else raw
                checkNotNull(plaintext) { "Protected preference unavailable" }
                decode(plaintext)
            }
        }
            .onSuccess { unreadableProtectedSettingKeys.remove(key.name) }
            .getOrElse {
                unreadableProtectedSettingKeys.add(key.name)
                Log.w(TAG, "Failed to decode protected preference '${key.name}', preserving raw value", it)
                default
            }
    }

    private inline fun MutablePreferences.putSecretIfChanged(
        key: Preferences.Key<String>,
        changed: Boolean,
        plaintext: () -> String,
    ) {
        val stored = this[key]
        if (!changed && (stored == null || SecretCrypto.isEncrypted(stored))) return
        SecretCrypto.encrypt(plaintext(), key.name)?.let { encrypted ->
            this[key] = encrypted
        }
    }
}

internal inline fun <T> MutablePreferences.putIfChanged(
    key: Preferences.Key<T>,
    newValue: T,
    oldValue: T,
) {
    if (newValue != oldValue) {
        this[key] = newValue
    }
}

internal inline fun MutablePreferences.putJsonIfChanged(
    key: Preferences.Key<String>,
    changed: Boolean,
    encode: () -> String,
) {
    if (changed) {
        this[key] = encode()
    }
}
