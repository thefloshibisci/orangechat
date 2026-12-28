/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import me.rerere.ai.core.MessageRole
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.ui.components.ui.materialGlassSurface
import me.rerere.rikkahub.ui.components.ui.optionalHazeSource
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.ui.theme.LocalMaterialMode
import me.rerere.rikkahub.ui.theme.currentGlassRenderPolicy
import me.rerere.rikkahub.utils.plus
import kotlin.uuid.Uuid

private fun extractMatchingSnippet(
    text: String,
    query: String,
): String {
    if (query.isBlank()) return text
    val matchIndex = text.indexOf(query, ignoreCase = true)
    if (matchIndex == -1) return text
    val snippet = text.substring(matchIndex)
    return if (matchIndex > 0) "...$snippet" else snippet
}

private fun buildHighlightedText(
    text: String,
    query: String,
    highlightColor: Color,
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        var startIndex = 0
        var index = text.indexOf(query, startIndex, ignoreCase = true)
        while (index >= 0) {
            append(text.substring(startIndex, index))
            withStyle(style = SpanStyle(background = highlightColor, color = Color.Black)) {
                append(text.substring(index, index + query.length))
            }
            startIndex = index + query.length
            index = text.indexOf(query, startIndex, ignoreCase = true)
        }
        if (startIndex < text.length) {
            append(text.substring(startIndex))
        }
    }
}

@Composable
internal fun ChatListPreview(
    showCompressedHistory: Boolean,
    innerPadding: PaddingValues,
    conversation: Conversation,
    settings: Settings,
    hazeState: HazeState,
    onJumpToMessage: (Int) -> Unit,
    onJumpToNode: ((Uuid) -> Unit)? = null,
) {
    var searchQuery by remember { mutableStateOf("") }
    val materialMode = LocalMaterialMode.current
    val surfaceOpacity =
        (LocalDisplaySettings.current.interfaceSurfaceOpacity / 100f).coerceIn(0f, 1f)

    val filteredMessages = remember(
        conversation.id,
        conversation.messageNodes,
        conversation.compressionRevision,
        showCompressedHistory,
        searchQuery,
    ) {
        val rawIndexById = conversation.messageNodes.withIndex().associate { (i, node) -> node.id to i }
        val displayNodes = computeChatDisplayListData(conversation, showCompressedHistory).displayNodes
        val indexed = displayNodes.map { node -> (rawIndexById[node.id] ?: -1) to node }
        if (searchQuery.isBlank()) {
            indexed
        } else {
            indexed.filter { (_, node) ->
                node.currentMessage.toText().contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val compressionDividers = remember(conversation, filteredMessages, showCompressedHistory, searchQuery) {
        conversation.compressionDividerLabels(
            filteredMessages.map { it.second },
            showCompressedHistory && searchQuery.isBlank(),
        )
    }

    val searchFieldShape: Shape = CircleShape
    val usePreviewHazeSource = currentGlassRenderPolicy(
        settings.displaySetting,
        materialMode,
    ).inputAndBarHazeEnabled

    Column(
        modifier = Modifier
            .padding(top = innerPadding.calculateTopPadding())
            .fillMaxSize()
            .optionalHazeSource(state = hazeState, enabled = usePreviewHazeSource),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(searchFieldShape)
                .materialGlassSurface(shape = searchFieldShape, materialMode = materialMode),
            placeholder = { Text(stringResource(R.string.history_page_search)) },
            leadingIcon = {
                Icon(
                    imageVector = HugeIcons.Search01,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = "Clear",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = surfaceOpacity),
                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = surfaceOpacity),
                disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = surfaceOpacity),
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
            ),
            singleLine = true,
            shape = searchFieldShape,
            maxLines = 1,
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 32.dp + innerPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            itemsIndexed(
                items = filteredMessages,
                key = { _, item -> item.second.id },
            ) { _, (originalIndex, node) ->
                val message = node.currentMessage
                val isUser = message.role == MessageRole.USER
                val resultShape: Shape = MaterialTheme.shapes.medium
                val resultContainerColor =
                    if (isUser) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!isUser) Modifier.padding(end = 24.dp) else Modifier),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    Box(modifier = Modifier.clip(resultShape)) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .materialGlassSurface(shape = resultShape, materialMode = materialMode)
                        )
                        Surface(
                            shape = resultShape,
                            color = resultContainerColor.copy(alpha = surfaceOpacity),
                        ) {
                            Row(
                                modifier = Modifier
                                    .clickable {
                                        if (onJumpToNode != null) {
                                            onJumpToNode(node.id)
                                        } else if (originalIndex >= 0) {
                                            onJumpToMessage(originalIndex)
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
                                val highlightedText = remember(searchQuery, message) {
                                    val fullText = message.toText().trim().ifBlank { "[...]" }
                                    val messageText = extractMatchingSnippet(fullText, searchQuery)
                                    buildHighlightedText(messageText, searchQuery, highlightColor)
                                }
                                Text(
                                    text = highlightedText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                compressionDividers[node.id].orEmpty().forEach { text ->
                    CompressionHistoryDivider(text)
                }
            }
        }
    }
}
