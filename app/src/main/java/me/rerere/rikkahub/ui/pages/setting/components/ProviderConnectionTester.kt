/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import me.rerere.rikkahub.ui.theme.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.ModelType
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.provider.providers.GoogleModelListException
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Connect
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ai.ModelSelector
import me.rerere.rikkahub.ui.theme.extendColors
import me.rerere.rikkahub.utils.UiState
import org.koin.compose.koinInject
import me.rerere.rikkahub.data.ai.UsageRecorder
import me.rerere.rikkahub.data.ai.UsageSource
import me.rerere.rikkahub.data.ai.UsageTag

@Composable
fun ProviderConnectionTester(
    internalProvider: ProviderSetting,
) {
    var showTestDialog by remember { mutableStateOf(false) }
    val providerManager = koinInject<ProviderManager>()
    val usageRecorder = koinInject<UsageRecorder>()
    val scope = rememberCoroutineScope()

    IconButton(onClick = { showTestDialog = true }) {
        Icon(HugeIcons.Connect, "测试连接")
    }

    if (showTestDialog) {
        if (internalProvider is ProviderSetting.Google && internalProvider.models.none { it.type == ModelType.CHAT }) {
            GoogleListTest(internalProvider, providerManager) { showTestDialog = false }
            return
        }
        var model by remember(internalProvider) {
            mutableStateOf(internalProvider.models.firstOrNull { it.type == ModelType.CHAT })
        }
        var nonStreamingState: UiState<String> by remember { mutableStateOf(UiState.Idle) }
        var streamingState: UiState<String> by remember { mutableStateOf(UiState.Idle) }
        var toolsState: UiState<String> by remember { mutableStateOf(UiState.Idle) }
        var streamingText by remember { mutableStateOf("") }

        fun resetStates() {
            nonStreamingState = UiState.Idle
            streamingState = UiState.Idle
            toolsState = UiState.Idle
            streamingText = ""
        }

        AlertDialog(
            onDismissRequest = { showTestDialog = false },
            title = {
                Text(stringResource(R.string.setting_provider_page_test_connection))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ModelSelector(
                        modelId = model?.id,
                        providers = listOf(internalProvider),
                        type = ModelType.CHAT,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        model = it
                    }

                    TestResultItem(
                        label = "非流式",
                        state = nonStreamingState,
                        resultText = (nonStreamingState as? UiState.Success)?.data ?: ""
                    )

                    TestResultItem(
                        label = "流式",
                        state = streamingState,
                        resultText = streamingText
                    )

                    TestResultItem(
                        label = "工具调用",
                        state = toolsState,
                        resultText = (toolsState as? UiState.Success)?.data ?: ""
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (model == null) return@TextButton
                        val provider = usageRecorder.wrap(
                            providerManager.getProviderByType(internalProvider), UsageTag(UsageSource.CONNECTION_TEST),
                        )
                        resetStates()
                        scope.launch {
                            launch {
                                runCatching {
                                    nonStreamingState = UiState.Loading
                                    val chunk = provider.generateText(
                                        providerSetting = internalProvider,
                                        messages = listOf(UIMessage.system("You are a helpful assistant"), UIMessage.user("hello")),
                                        params = TextGenerationParams(
                                            model = model!!,
                                            reasoningLevel = ReasoningLevel.AUTO,
                                            customHeaders = model!!.customHeaders,
                                            customBody = model!!.customBodies
                                        )
                                    )
                                    val text = chunk.choices.firstOrNull()?.message?.parts
                                        ?.filterIsInstance<UIMessagePart.Text>()
                                        ?.joinToString("") { it.text } ?: ""
                                    nonStreamingState = UiState.Success(text)
                                }.onFailure { nonStreamingState = UiState.Error(it) }
                            }
                            launch {
                                runCatching {
                                    streamingState = UiState.Loading
                                    val flow = provider.streamText(
                                        providerSetting = internalProvider,
                                        messages = listOf(UIMessage.system("You are a helpful assistant"), UIMessage.user("hello")),
                                        params = TextGenerationParams(
                                            model = model!!,
                                            reasoningLevel = ReasoningLevel.AUTO,
                                            customHeaders = model!!.customHeaders,
                                            customBody = model!!.customBodies
                                        )
                                    )
                                    flow.collect { chunk ->
                                        chunk.choices.firstOrNull()?.delta?.parts
                                            ?.filterIsInstance<UIMessagePart.Text>()
                                            ?.forEach { streamingText += it.text }
                                    }
                                    streamingState = UiState.Success("")
                                }.onFailure { streamingState = UiState.Error(it) }
                            }
                            launch {
                                runCatching {
                                    toolsState = UiState.Loading
                                    val testTool = Tool(
                                        name = "get_current_time",
                                        description = "Get the current date and time.",
                                        execute = { emptyList() }
                                    )
                                    val chunk = provider.generateText(
                                        providerSetting = internalProvider,
                                        messages = listOf(UIMessage.system("You are a helpful assistant"), UIMessage.user("Use the get_current_time tool.")),
                                        params = TextGenerationParams(
                                            model = model!!,
                                            tools = listOf(testTool),
                                            reasoningLevel = ReasoningLevel.AUTO,
                                            customHeaders = model!!.customHeaders,
                                            customBody = model!!.customBodies
                                        )
                                    )
                                    val message = chunk.choices.firstOrNull()?.message
                                    val toolCall = message?.parts
                                        ?.filterIsInstance<UIMessagePart.Tool>()
                                        ?.firstOrNull()
                                    val result = if (toolCall != null) {
                                        "调用: ${toolCall.toolName}  入参: ${toolCall.input}"
                                    } else {
                                        val text = message?.parts
                                            ?.filterIsInstance<UIMessagePart.Text>()
                                            ?.joinToString("") { it.text } ?: ""
                                        "未调用工具，响应: $text"
                                    }
                                    toolsState = UiState.Success(result)
                                }.onFailure { toolsState = UiState.Error(it) }
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.setting_provider_page_test))
                }
            }
        )
    }
}

@Composable
private fun TestResultItem(
    label: String,
    state: UiState<String>,
    resultText: String
) {
    var showErrorSheet by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(64.dp)
        )
        when (state) {
            is UiState.Idle -> Text(
                text = "—",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            is UiState.Loading -> LinearWavyProgressIndicator(modifier = Modifier.weight(1f))
            is UiState.Success -> Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "✓",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.extendColors.green6
                )
                if (resultText.isNotBlank()) {
                    Text(
                        text = resultText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            is UiState.Error -> Text(
                text = state.error.message ?: "Error",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.extendColors.red6,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { showErrorSheet = true }
            )
        }
    }

    if (showErrorSheet && state is UiState.Error) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val stackTrace = remember(state.error) {
            state.error.stackTraceToString()
        }
        ModalBottomSheet(
            onDismissRequest = { showErrorSheet = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = state.error.message ?: "Error",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.extendColors.red6
                )
                Text(
                    text = stackTrace,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun GoogleListTest(
    provider: ProviderSetting.Google,
    manager: ProviderManager,
    onDismiss: () -> Unit,
) {
    var state by remember(provider) { mutableStateOf<UiState<String>>(UiState.Idle) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("测试连接") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("尚未添加聊天模型，将通过获取模型列表测试连接。")
                TestResultItem("模型列表", state, (state as? UiState.Success)?.data.orEmpty())
            }
        },
        confirmButton = {
            TextButton(
                enabled = state !is UiState.Loading,
                onClick = {
                    state = UiState.Loading
                    scope.launch {
                        state = try {
                            val count = manager.getProviderByType(provider).listModels(provider).size
                            UiState.Success("连接成功，找到 $count 个可用模型")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            UiState.Error(IllegalStateException(modelListingError(e)))
                        }
                    }
                },
            ) { Text("测试") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

internal fun modelListingError(error: Exception): String {
    // Other providers may include the entire response body in the exception.
    val status = error.message?.substringAfter("Failed to get models: ", "")?.take(3)?.toIntOrNull()
    return when {
        error is GoogleModelListException -> error.message.orEmpty()
        status != null -> "获取模型失败（HTTP $status），请核对接口地址、密钥和访问权限。"
        error is java.net.SocketTimeoutException -> "获取模型超时，请检查网络后重试。"
        error is java.net.UnknownHostException -> "无法解析渠道域名，请核对接口地址和网络。"
        error is java.io.IOException -> "连接模型接口失败，请检查网络和接口地址。"
        else -> "获取模型失败，请检查渠道协议、凭据和模型列表接口的响应格式。"
    }
}
