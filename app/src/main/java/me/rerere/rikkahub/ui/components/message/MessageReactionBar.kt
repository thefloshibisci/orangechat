package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import me.rerere.rikkahub.ui.theme.AlertDialog
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.rerere.rikkahub.data.interaction.CHAT_REACTION_KAOMOJI
import me.rerere.rikkahub.data.interaction.MessageReaction

@Composable
internal fun MessageReactionBar(
    quote: String,
    reactions: List<MessageReaction>,
    presets: List<String> = CHAT_REACTION_KAOMOJI,
    onToggle: ((String, String) -> Unit)?,
) {
    if (onToggle == null || reactions.isEmpty()) return
    var picking by remember(quote) { mutableStateOf(false) }
    val grouped = reactions.filter { it.quote == quote }.groupBy { it.emoji }
    if (grouped.isEmpty()) return
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            grouped.forEach { (reaction, rows) ->
                val own = rows.any { it.actor == "user" }
                Surface(
                    onClick = { onToggle(reaction, quote) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (own) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.height(28.dp),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$reaction ${rows.map { it.actor }.distinct().size}",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            Surface(
                onClick = { picking = true },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.height(28.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "颜文字＋",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
    if (picking) {
        MessageReactionPicker(
            segments = listOf(quote),
            presets = presets,
            onDismiss = { picking = false },
        ) { reaction, selected ->
            onToggle(reaction, selected)
            picking = false
        }
    }
}

@Composable
internal fun MessageReactionPicker(
    segments: List<String>,
    presets: List<String> = CHAT_REACTION_KAOMOJI,
    onDismiss: () -> Unit,
    onSelect: (String, String) -> Unit,
) {
    val choices = segments.ifEmpty { listOf("") }
    val availablePresets = presets.ifEmpty { CHAT_REACTION_KAOMOJI }
    var selected by remember(choices) { mutableStateOf(choices.last()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("贴个颜文字") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (choices.size > 1) {
                    Text("先选要回应的那一句", style = MaterialTheme.typography.labelMedium)
                    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        choices.forEach { sentence ->
                            Surface(
                                color = if (selected == sentence) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                modifier = Modifier.clickable { selected = sentence },
                            ) {
                                Text(sentence.take(160), Modifier.padding(8.dp))
                            }
                        }
                    }
                }
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        availablePresets.forEach { reaction ->
                            Surface(
                                onClick = { onSelect(reaction, selected) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.height(36.dp),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        reaction,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
