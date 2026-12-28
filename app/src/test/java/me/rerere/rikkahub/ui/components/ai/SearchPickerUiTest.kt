package me.rerere.rikkahub.ui.components.ai

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.cancel
import me.rerere.ai.provider.BuiltInTools
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.Navigator
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "zh-w400dp-h800dp")
class SearchPickerUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun googleModelAliasCanDisableAndReenableBuiltInSearch() {
        val model = Model(modelId = "[GCP]gemini-4-argon", tools = setOf(BuiltInTools.Search))
        verifySearchToggle(ProviderSetting.Google(vertexAI = true, models = listOf(model)))
    }

    @Test fun googleModelWithOpaqueIdCanEnableSearchFromOff() {
        val model = Model(modelId = "deployment-42", displayName = "自定义线路")
        verifySearchToggle(ProviderSetting.Google(models = listOf(model)))
    }

    @Test fun effectiveGoogleOverrideCanEnableSearchFromOff() {
        val model = Model(modelId = "routing-slot-8", providerOverwrite = ProviderSetting.Google())
        verifySearchToggle(ProviderSetting.Claude(models = listOf(model)))
    }

    @Test fun responsesModelWithOpaqueIdCanEnableSearchFromOff() {
        val model = Model(modelId = "deployment-42", displayName = "自定义线路")
        verifySearchToggle(ProviderSetting.OpenAI(useResponseApi = true, models = listOf(model)))
    }

    @Test fun chatCompletionsModelWithOpaqueIdCanEnableSearchFromOff() {
        val model = Model(modelId = "routing-slot-42", displayName = "自定义线路")
        verifySearchToggle(ProviderSetting.OpenAI(useResponseApi = false, models = listOf(model)))
    }

    @Test fun codexModelHidesBuiltInSearchWhenOff() {
        assertBuiltInSearchVisible(
            ProviderSetting.Codex(models = listOf(Model(modelId = "gpt-5"))),
            expectedVisible = false,
        )
    }

    @Test fun codexModelAllowsDisablingPreexistingBuiltInSearch() {
        assertBuiltInSearchVisible(
            ProviderSetting.Codex(models = listOf(Model(modelId = "gpt-5", tools = setOf(BuiltInTools.Search)))),
            expectedVisible = true,
        )
    }

    @Test fun claudeModelHidesBuiltInSearchWhenOff() {
        assertBuiltInSearchVisible(
            ProviderSetting.Claude(models = listOf(Model(modelId = "claude-sonnet-4-6"))),
            expectedVisible = false,
        )
    }

    @Test fun claudeModelAllowsDisablingPreexistingBuiltInSearch() {
        assertBuiltInSearchVisible(
            ProviderSetting.Claude(
                models = listOf(Model(modelId = "claude-sonnet-4-6", tools = setOf(BuiltInTools.Search))),
            ),
            expectedVisible = true,
        )
    }

    private fun assertBuiltInSearchVisible(provider: ProviderSetting, expectedVisible: Boolean) {
        var settings by mutableStateOf(Settings(providers = listOf(provider), searchServices = emptyList()))
        val app = compose.activity.application
        val koin = koinApplication { modules(module {
            single { SettingsStore(app, AppScope().also { it.cancel() }) }
        }) }
        val navigator = Navigator(mutableListOf())
        try {
            compose.setContent {
                KoinIsolatedContext(koin) {
                    CompositionLocalProvider(LocalNavController provides navigator) {
                        MaterialTheme {
                            SearchPickerButton(
                                false,
                                settings,
                                onToggleSearch = {},
                                onUpdateSearchService = {},
                                model = settings.providers.single().models.single(),
                                onUpdateSetting = { settings = it },
                            )
                        }
                    }
                }
            }
            val webSearch = compose.activity.getString(R.string.use_web_search)
            val builtIn = compose.activity.getString(R.string.built_in_search_title)
            compose.onNodeWithContentDescription(webSearch).performClick()
            if (expectedVisible) {
                compose.onNodeWithText(builtIn).assertIsDisplayed()
                compose.onAllNodes(isToggleable()).onFirst().assertIsOn().performClick().assertIsOff()
            } else {
                compose.onNodeWithText(builtIn).assertDoesNotExist()
            }
        } finally {
            koin.close()
        }
    }

    private fun verifySearchToggle(provider: ProviderSetting) {
        val startsOn = BuiltInTools.Search in provider.models.single().tools
        var settings by mutableStateOf(Settings(providers = listOf(provider), searchServices = emptyList()))
        val app = compose.activity.application
        val koin = koinApplication { modules(module {
            single { SettingsStore(app, AppScope().also { it.cancel() }) }
        }) }
        val navigator = Navigator(mutableListOf())
        try {
            compose.setContent {
                KoinIsolatedContext(koin) {
                    CompositionLocalProvider(LocalNavController provides navigator) {
                        MaterialTheme {
                            SearchPickerButton(false, settings, onToggleSearch = {}, onUpdateSearchService = {},
                                model = settings.providers.single().models.single(), onUpdateSetting = { settings = it })
                        }
                    }
                }
            }
            val webSearch = compose.activity.getString(R.string.use_web_search)
            val builtIn = compose.activity.getString(R.string.built_in_search_title)
            compose.onNodeWithContentDescription(webSearch).performClick()
            compose.onNodeWithText(builtIn).assertIsDisplayed()
            val toggle = compose.onAllNodes(isToggleable()).onFirst()
            if (startsOn) toggle.assertIsOn().performClick()
            toggle.assertIsOff()
            compose.onNodeWithText(webSearch).assertIsDisplayed()
            toggle.performClick().assertIsOn()
            compose.onNodeWithText(webSearch).assertDoesNotExist()
            toggle.performClick().assertIsOff()
            compose.onNodeWithText(webSearch).assertIsDisplayed()
        } finally {
            koin.close()
        }
    }
}
