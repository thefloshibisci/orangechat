package me.rerere.rikkahub.data.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.CustomBody
import me.rerere.ai.provider.CustomHeader
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.ai.tools.LocalToolOption
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.withAssistantEdit
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class ConversationConfigTest {
    private val first = Model(modelId = "first", tools = setOf(BuiltInTools.Search, BuiltInTools.UrlContext))
    private val second = Model(modelId = "second", tools = setOf(BuiltInTools.ImageGeneration))
    private val owner = Assistant(
        chatModelId = first.id,
        temperature = 0.4f,
        topP = 0.7f,
        maxTokens = 2048,
        mcpServers = setOf(Uuid.random()),
        enabledSkills = setOf("skill"),
    )
    private val settings = Settings.dummy().copy(
        assistantId = owner.id,
        assistants = listOf(owner),
        chatModelId = first.id,
        enableWebSearch = true,
        searchServiceSelected = 2,
        providers = listOf(ProviderSetting.OpenAI(models = listOf(first, second))),
    )

    private fun chat() = Conversation(assistantId = owner.id, messageNodes = emptyList())

    @Test
    fun unboundOldChatUsesLiveDefaultsWithoutMutatingOrBindingOnRead() {
        val old = chat()
        val changed = settings.copy(assistants = listOf(owner.copy(chatModelId = second.id, temperature = 1.5f)))
        val effective = changed.withConversationConfig(old)

        assertNull(old.config)
        assertEquals(second.id, changed.getChatModelOf(old)!!.id)
        assertEquals(1.5f, effective.getAssistantOf(old).temperature)
        assertTrue(effective.enableWebSearch)
        assertEquals(2, effective.searchServiceSelected)
        assertEquals(changed, effective)
    }

    @Test
    fun firstBindingFreezesRequestFieldsWhilePersonaMemoryAndCapabilitySwitchesStayLive() {
        val bound = chat().bindConfig(settings)
        val changed = settings.copy(
            enableWebSearch = false,
            searchServiceSelected = 0,
            assistants = listOf(owner.copy(
                chatModelId = second.id,
                temperature = 1.5f,
                systemPrompt = "new persona",
                enableMemory = true,
                mcpServers = emptySet(),
            )),
        )
        val effective = changed.withConversationConfig(bound)
        val resolved = effective.getAssistantOf(bound)

        assertEquals(first.id, resolved.chatModelId)
        assertEquals(0.4f, resolved.temperature)
        // Assistant capability switches follow the live assistant, never the old binding snapshot.
        assertTrue(resolved.mcpServers.isEmpty())
        assertEquals("new persona", resolved.systemPrompt)
        assertTrue(resolved.enableMemory)
        assertTrue(effective.enableWebSearch)
        assertEquals(2, effective.searchServiceSelected)
        assertEquals(second.id, changed.getChatModelOf(chat())!!.id)
        assertEquals(bound, bound.bindConfig(changed))
    }

    @Test
    fun mcpAndSkillTogglesFollowLiveAssistantInAlreadyBoundConversations() {
        val oldMcp = owner.mcpServers.single()
        val newMcp = Uuid.random()
        val bound = chat().bindConfig(settings)
        assertTrue(owner.mcpServers == settings.getAssistantOf(bound).mcpServers)

        val enabled = owner.copy(
            mcpServers = owner.mcpServers + newMcp,
            enabledSkills = setOf("skill", "another-skill"),
            modeInjectionIds = setOf(Uuid.random()),
            lorebookIds = setOf(Uuid.random()),
        )
        val afterEnable = settings.copy(assistants = listOf(enabled))
        val resolvedOn = afterEnable.withConversationConfig(bound).getAssistantOf(bound)
        assertEquals(setOf(oldMcp, newMcp), resolvedOn.mcpServers)
        assertEquals(setOf("skill", "another-skill"), resolvedOn.enabledSkills)
        assertEquals(enabled.modeInjectionIds, resolvedOn.modeInjectionIds)
        assertEquals(enabled.lorebookIds, resolvedOn.lorebookIds)

        val disabled = owner.copy(
            mcpServers = emptySet(),
            enabledSkills = emptySet(),
            modeInjectionIds = emptySet(),
            lorebookIds = emptySet(),
        )
        val afterDisable = settings.copy(assistants = listOf(disabled))
        val resolvedOff = afterDisable.getAssistantOf(bound)
        assertTrue(resolvedOff.mcpServers.isEmpty())
        assertTrue(resolvedOff.enabledSkills.isEmpty())
        assertTrue(resolvedOff.modeInjectionIds.isEmpty())
        assertTrue(resolvedOff.lorebookIds.isEmpty())
        // The already-bound conversation config was not rewritten; it simply no longer stores these switches.
        assertEquals(bound.config, bound.bindConfig(afterDisable).config)
    }

    @Test
    fun legacyConfigWithStoredMcpAndSkillsIsIgnoredAndFollowsLiveAssistant() {
        val legacyMcp = Uuid.random()
        val legacySkill = "legacy-skill"
        val legacyMode = Uuid.random()
        val legacyLore = Uuid.random()
        val legacy = """{"chatModelId":"${first.id}","mcpServers":["$legacyMcp"],"enabledSkills":["$legacySkill"],"modeInjectionIds":["$legacyMode"],"lorebookIds":["$legacyLore"]}"""
        val config = JsonInstant.decodeFromString<ConversationConfig>(legacy)
        val resolved = settings.getAssistantOf(chat().copy(config = config))

        assertEquals(first.id, config.chatModelId)
        assertEquals(owner.mcpServers, resolved.mcpServers)
        assertEquals(owner.enabledSkills, resolved.enabledSkills)
        assertEquals(owner.modeInjectionIds, resolved.modeInjectionIds)
        assertEquals(owner.lorebookIds, resolved.lorebookIds)
        assertFalse(legacyMcp in resolved.mcpServers)
        assertFalse(legacySkill in resolved.enabledSkills)
    }

    @Test
    fun assistantCapabilityToggleFromChatInputPersistsToAssistantNotConversationSnapshot() {
        val bound = chat().bindConfig(settings)
        val previous = settings.getAssistantOf(bound)
        val newMcp = Uuid.random()
        val desired = previous.copy(mcpServers = setOf(newMcp), enabledSkills = setOf("new-skill"))

        // Only assistant-level capability switches changed: no per-conversation request override is needed.
        assertEquals(ConversationConfig().withAssistant(previous), ConversationConfig().withAssistant(desired))

        // Mirrors ChatVM.updateAssistant: request fields are stripped before merging into the stored assistant.
        val requestFields = ConversationConfig().withAssistant(owner)
        val updated = settings.withAssistantEdit(
            previous.withConversation(requestFields),
            desired.withConversation(requestFields),
        )
        val stored = updated.assistants.single()
        assertEquals(setOf(newMcp), stored.mcpServers)
        assertEquals(setOf("new-skill"), stored.enabledSkills)
        assertEquals(owner.temperature, stored.temperature)

        // The next request resolves the live assistant -> new MCP/skills without resetting conversation config.
        val resolved = updated.withConversationConfig(bound).getAssistantOf(bound)
        assertEquals(setOf(newMcp), resolved.mcpServers)
        assertEquals(setOf("new-skill"), resolved.enabledSkills)
    }

    @Test
    fun assistantCapabilityToggleFromChatInputWorksWhenConversationOverridesRequestFields() {
        val bound = chat().bindConfig(settings)
        val overridden = bound.copy(config = bound.config!!.copy(chatModelId = second.id, temperature = 0.9f))
        val effectivePrevious = settings.withConversationConfig(overridden).getAssistantOf(overridden)
        assertEquals(second.id, effectivePrevious.chatModelId)
        assertEquals(0.9f, effectivePrevious.temperature)
        val newMcp = Uuid.random()
        val desired = effectivePrevious.copy(mcpServers = setOf(newMcp), enabledSkills = setOf("new-skill"))

        // No per-conversation override is needed for capability switches.
        assertEquals(ConversationConfig().withAssistant(effectivePrevious), ConversationConfig().withAssistant(desired))

        // Mirror ChatVM.updateAssistant with a per-conversation model/temperature override in play.
        val requestFields = ConversationConfig().withAssistant(owner)
        val updated = settings.withAssistantEdit(
            effectivePrevious.withConversation(requestFields),
            desired.withConversation(requestFields),
        )
        val stored = updated.assistants.single()
        assertEquals(setOf(newMcp), stored.mcpServers)
        assertEquals(setOf("new-skill"), stored.enabledSkills)
        assertEquals(owner.temperature, stored.temperature)
        assertEquals(owner.chatModelId, stored.chatModelId)

        // Existing per-conversation overrides survive, and the next request sees live capabilities.
        assertEquals(second.id, updated.getChatModelOf(overridden)!!.id)
        val resolved = updated.withConversationConfig(overridden).getAssistantOf(overridden)
        assertEquals(setOf(newMcp), resolved.mcpServers)
        assertEquals(setOf("new-skill"), resolved.enabledSkills)
        assertEquals(0.9f, resolved.temperature)
        assertEquals(second.id, resolved.chatModelId)
    }

    @Test
    fun twoConversationsOfSameAssistantKeepIndependentRequestSettingsAndRawDefaults() {
        val firstChat = chat().bindConfig(settings)
        val secondChat = chat().copy(config = firstChat.config!!.copy(
            chatModelId = second.id,
            builtInSearch = true,
            enableWebSearch = false,
            searchServiceSelected = 1,
            temperature = 0.9f,
        ))
        val firstView = settings.withConversationConfig(firstChat)
        val secondView = settings.withConversationConfig(secondChat)

        assertEquals(first.id, firstView.getChatModelOf(firstChat)!!.id)
        assertEquals(second.id, secondView.getChatModelOf(secondChat)!!.id)
        assertEquals(0.4f, firstView.getAssistantOf(firstChat).temperature)
        assertEquals(0.9f, secondView.getAssistantOf(secondChat).temperature)
        // Assistant-level capability switches are shared live state, not per-conversation overrides.
        assertEquals(setOf("skill"), firstView.getAssistantOf(firstChat).enabledSkills)
        assertEquals(setOf("skill"), secondView.getAssistantOf(secondChat).enabledSkills)
        assertTrue(firstView.enableWebSearch)
        assertFalse(secondView.enableWebSearch)
        assertEquals(2, firstView.searchServiceSelected)
        assertEquals(1, secondView.searchServiceSelected)
        assertEquals(owner, settings.assistants.single())
        assertEquals(listOf(first, second), settings.providers.single().models)
    }

    @Test
    fun explicitEmptySessionSelectionsAndDisabledSearchDoNotInheritDefaults() {
        val bound = chat().copy(config = ConversationConfig(chatModelId = first.id, builtInSearch = false))
        val view = settings.withConversationConfig(bound)
        val assistant = view.getAssistantOf(bound)

        // MCP/skills follow the live assistant even when the session config has explicit empty controls.
        assertEquals(owner.mcpServers, assistant.mcpServers)
        assertEquals(owner.enabledSkills, assistant.enabledSkills)
        assertEquals(owner.localTools, assistant.localTools)
        assertFalse(view.enableWebSearch)
        assertFalse(BuiltInTools.Search in view.findModelById(first.id)!!.tools)
        assertTrue(BuiltInTools.UrlContext in view.findModelById(first.id)!!.tools)
        assertTrue(BuiltInTools.Search in settings.findModelById(first.id)!!.tools)
        assertEquals(second, view.findModelById(second.id))
    }

    @Test
    fun enablingBuiltInSearchChangesOnlyTheSelectedModelInTheOverlay() {
        val bound = chat().copy(config = ConversationConfig(chatModelId = second.id, builtInSearch = true))
        val view = settings.withConversationConfig(bound)

        assertEquals(setOf(BuiltInTools.ImageGeneration, BuiltInTools.Search), view.findModelById(second.id)!!.tools)
        assertEquals(first, view.findModelById(first.id))
        assertEquals(second, settings.findModelById(second.id))
    }

    @Test
    fun nullableRequestControlsCanBeExplicitlyCleared() {
        val bound = chat().bindConfig(settings)
        val previous = settings.getAssistantOf(bound)
        val cleared = bound.config!!.withAssistantEdit(previous, previous.copy(
            temperature = null,
            topP = null,
            maxTokens = null,
        ))
        val resolved = settings.getAssistantOf(bound.copy(config = cleared))

        assertNull(resolved.temperature)
        assertNull(resolved.topP)
        assertNull(resolved.maxTokens)
        assertEquals(0.4f, owner.temperature)
        assertEquals(2048, owner.maxTokens)
    }

    @Test
    fun requestLimitsCustomFieldsAndStreamModeBindAndRoundTrip() {
        val source = owner.copy(
            reasoningLevel = ReasoningLevel.OFF,
            contextMessageSize = 12,
            maxContextImages = 3,
            maxContextVoices = 4,
            streamOutput = false,
            customHeaders = listOf(CustomHeader("X-Session-Test", "session")),
            customBodies = listOf(CustomBody("session_test", JsonPrimitive(true))),
            localTools = listOf(LocalToolOption.TimeInfo),
            workspaceId = Uuid.random(),
            modeInjectionIds = setOf(Uuid.random()),
            lorebookIds = setOf(Uuid.random()),
        )
        val sourceSettings = settings.copy(assistants = listOf(source))
        val bound = chat().bindConfig(sourceSettings)
        val restored = JsonInstant.decodeFromString<Conversation>(JsonInstant.encodeToString(bound))

        assertEquals(bound.config, restored.config)
        assertEquals(source, source.withConversation(restored.config))
        val resolvedFromOldDefaults = settings.getAssistantOf(restored)
        assertEquals(source.reasoningLevel, resolvedFromOldDefaults.reasoningLevel)
        assertEquals(source.maxContextImages, resolvedFromOldDefaults.maxContextImages)
        assertEquals(source.maxContextVoices, resolvedFromOldDefaults.maxContextVoices)
        assertEquals(source.contextMessageSize, resolvedFromOldDefaults.contextMessageSize)
        assertEquals(source.streamOutput, resolvedFromOldDefaults.streamOutput)
        assertEquals(source.customHeaders, resolvedFromOldDefaults.customHeaders)
        assertEquals(source.customBodies, resolvedFromOldDefaults.customBodies)
        // workspace / MCP / skills / injections / lorebooks remain live assistant settings.
        assertEquals(owner.workspaceId, resolvedFromOldDefaults.workspaceId)
        assertEquals(owner.modeInjectionIds, resolvedFromOldDefaults.modeInjectionIds)
        assertEquals(owner.lorebookIds, resolvedFromOldDefaults.lorebookIds)
    }

    @Test
    fun staleAssistantEditPreservesNewerControlsAndNonAssistantConfigFields() {
        val previous = owner
        val newer = ConversationConfig(
            enableWebSearch = true,
            searchServiceSelected = 3,
            builtInSearch = true,
        ).withAssistant(owner.copy(
            chatModelId = second.id,
            maxTokens = 8192,
            maxContextImages = 5,
            customHeaders = listOf(CustomHeader("newer", "keep")),
            mcpServers = emptySet(),
        ))
        val merged = newer.withAssistantEdit(previous, previous.copy(temperature = 0.8f))

        assertEquals(newer.copy(temperature = 0.8f), merged)
        assertEquals(newer, newer.withAssistantEdit(previous, previous.copy(systemPrompt = "persona only")))
    }

    @Test
    fun clearingCustomFieldsCountsAsAnExplicitEditWhileAssistantCapabilitiesStayLive() {
        val previous = owner.copy(
            customHeaders = listOf(CustomHeader("old", "clear")),
            customBodies = listOf(CustomBody("old", JsonPrimitive("clear"))),
            workspaceId = Uuid.random(),
        )
        val changed = ConversationConfig().withAssistant(previous).withAssistantEdit(previous, previous.copy(
            customHeaders = emptyList(),
            customBodies = emptyList(),
            localTools = emptyList(),
            mcpServers = emptySet(),
            enabledSkills = emptySet(),
            workspaceId = null,
        ))
        val resolved = previous.withConversation(changed)

        assertTrue(resolved.customHeaders.isEmpty())
        assertTrue(resolved.customBodies.isEmpty())
        assertEquals(previous.localTools, resolved.localTools)
        // Toggling capability switches is not a session override; they follow the assistant live value.
        assertEquals(previous.mcpServers, resolved.mcpServers)
        assertEquals(previous.enabledSkills, resolved.enabledSkills)
        assertEquals(previous.workspaceId, resolved.workspaceId)
    }

    @Test
    fun deletedSelectedModelDoesNotSendConversationToDefaultOrRewriteItsSelection() {
        val bound = chat().bindConfig(settings)
        val changed = settings.copy(
            assistants = listOf(owner.copy(chatModelId = second.id)),
            providers = listOf(ProviderSetting.OpenAI(models = listOf(second))),
        )
        val rebound = bound.bindConfig(changed)

        assertNull(changed.getChatModelOf(bound))
        assertNull(changed.withConversationConfig(bound).getChatModelOf(bound))
        assertEquals(bound, rebound)
        assertEquals(first.id, rebound.config!!.chatModelId)
        assertEquals(second, changed.findModelById(second.id))
    }

    @Test
    fun missingAssistantModelFallsBackToGlobalAndNoModelRemainsSafe() {
        val missing = Uuid.random()
        val unboundSettings = settings.copy(assistants = listOf(owner.copy(chatModelId = missing)))
        assertEquals(first.id, unboundSettings.getChatModelOf(chat())!!.id)
        val oldWithMissingAssistantModel = chat()
        assertEquals(first.id, unboundSettings.getAssistantOf(oldWithMissingAssistantModel).chatModelId)
        assertEquals(first.id, unboundSettings.withConversationConfig(oldWithMissingAssistantModel)
            .getAssistantOf(oldWithMissingAssistantModel).chatModelId)

        val noModels = unboundSettings.copy(providers = emptyList())
        val old = chat()
        assertNull(noModels.getChatModelOf(old))
        assertNull(old.bindConfig(noModels).config!!.chatModelId)
        assertNull(noModels.withConversationConfig(old).getChatModelOf(old))
    }

    @Test
    fun legacySerializationIsUnboundAndCopiedForkConfigStaysIndependent() {
        val legacy = JsonInstant.decodeFromString<Conversation>(
            """{"id":"${Uuid.random()}","assistantId":"${owner.id}","messageNodes":[]}""",
        )
        assertNull(legacy.config)
        val original = legacy.bindConfig(settings)
        val fork = original.copy(id = Uuid.random())
        val restored = JsonInstant.decodeFromString<Conversation>(JsonInstant.encodeToString(fork))
        val changedFork = restored.copy(config = restored.config!!.copy(enableWebSearch = false, maxTokens = null))

        assertEquals(original.config, restored.config)
        assertNotEquals(original.id, restored.id)
        assertTrue(original.config!!.enableWebSearch)
        assertEquals(2048, original.config!!.maxTokens)
        assertFalse(changedFork.config!!.enableWebSearch)
        assertNull(changedFork.config!!.maxTokens)
    }

    @Test
    fun localToolsAlwaysFollowTheAssistantInExistingConversations() {
        val bound = chat().bindConfig(settings)
        val enabled = owner.copy(localTools = owner.localTools + LocalToolOption.ChartDisplay)
        val later = settings.copy(assistants = listOf(enabled))

        assertTrue(LocalToolOption.ChartDisplay in later.getAssistantOf(bound).localTools)
        assertTrue(LocalToolOption.ChartDisplay in later.withConversationConfig(bound).getAssistantOf(bound).localTools)
    }

    @Test
    fun legacyConfigWithStoredLocalToolsStillDecodesAndIsIgnored() {
        val legacy = """{"chatModelId":"${first.id}","localTools":[{"type":"time_info"}]}"""
        val config = JsonInstant.decodeFromString<ConversationConfig>(legacy)
        val resolved = settings.getAssistantOf(chat().copy(config = config))

        assertEquals(first.id, config.chatModelId)
        assertEquals(owner.localTools, resolved.localTools)
    }

    @Test fun workspaceSwitchImmediatelyOverridesOldConversationSnapshot() {
        val local = Uuid.random()
        val remote = Uuid.random()
        val original = settings.copy(assistants = listOf(owner.copy(workspaceId = local)))
        val bound = chat().bindConfig(original)
        // Workspace follows the live assistant; it is not snapshotted into the conversation config.
        assertNull(bound.config!!.workspaceId)
        val changed = settings.copy(assistants = listOf(owner.copy(workspaceId = remote, workspaceIds = setOf(local, remote))))
        assertEquals(remote, changed.getAssistantOf(bound).workspaceId)
        assertEquals(setOf(local, remote), changed.getAssistantOf(bound).boundWorkspaceIds())
        assertEquals(remote, changed.withConversationConfig(bound).getAssistantOf(bound).workspaceId)
        assertNull(settings.copy(assistants = listOf(owner.copy(workspaceId = null))).getAssistantOf(bound).workspaceId)
    }
}
