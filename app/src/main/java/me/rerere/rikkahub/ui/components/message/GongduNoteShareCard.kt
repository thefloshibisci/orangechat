/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Link01
import me.rerere.rikkahub.data.gongdu.GongduNoteShare
import me.rerere.rikkahub.ui.components.richtext.ZoomableAsyncImage

/**
 * Editorial Xiaohongshu note card for "[共度·小红书]" messages shared from 一起逛 -> 和助手聊.
 * Preserves the full underlying message text for model context while rendering a clean visual card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GongduNoteShareCard(
    share: GongduNoteShare,
    imageUrls: List<String> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cardTop = if (dark) Color(0xFF282325) else Color(0xFFFFFCFC)
    val cardBottom = if (dark) Color(0xFF1E1B1D) else Color(0xFFFCF4F5)
    val borderTint = if (dark) Color(0xFF473A3E) else Color(0xFFEAD4D7)
    val brandAccent = if (dark) Color(0xFFFF7A85) else Color(0xFFE53E4D)
    val badgeBg = if (dark) Color(0xFF3E262A) else Color(0xFFFFE9EC)
    val tagBg = if (dark) Color(0xFF332B2E) else Color(0xFFF6ECEE)
    val inkPrimary = if (dark) Color(0xFFF2EAEB) else Color(0xFF261E20)
    val inkMuted = if (dark) Color(0xFFB3A4A7) else Color(0xFF7B6B6E)
    val dividerTint = if (dark) Color(0xFF3E3336) else Color(0xFFEFDFE2)
    val uriHandler = LocalUriHandler.current
    var expanded by remember(share.noteId, share.title) { mutableStateOf(false) }
    val validImages = remember(imageUrls) { imageUrls.filter { it.isNotBlank() } }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderTint),
        shadowElevation = if (dark) 0.dp else 2.dp,
        modifier = modifier
            .widthIn(min = 248.dp, max = 356.dp)
            .padding(vertical = 4.dp)
            .testTag("gongdu-note-share-card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(cardTop, cardBottom)))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header: Xiaohongshu badge + author + original link button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeBg)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(brandAccent),
                    )
                    Text(
                        text = "小红书 · 一起逛",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = brandAccent,
                        maxLines = 1,
                    )
                }
                if (share.author.isNotBlank()) {
                    Text(
                        text = "@${share.author}",
                        fontSize = 11.5.sp,
                        color = inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (share.url.startsWith("http://") || share.url.startsWith("https://")) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { runCatching { uriHandler.openUri(share.url) } }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "原文",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = brandAccent,
                        )
                        Icon(
                            imageVector = HugeIcons.Link01,
                            contentDescription = "打开原文",
                            modifier = Modifier.size(13.dp),
                            tint = brandAccent,
                        )
                    }
                }
            }

            // Title
            Text(
                text = share.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = inkPrimary,
                lineHeight = 21.sp,
                maxLines = if (expanded) 6 else 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Attached photo gallery inside card (zoomable on tap)
            if (validImages.isNotEmpty()) {
                when (validImages.size) {
                    1 -> {
                        ZoomableAsyncImage(
                            model = validImages.first(),
                            contentDescription = share.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 230.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                    else -> {
                        val columns = if (validImages.size == 2 || validImages.size == 4) 2 else 3
                        val rows = validImages.chunked(columns)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rows.forEach { rowUrls ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    rowUrls.forEach { imgUrl ->
                                        ZoomableAsyncImage(
                                            model = imgUrl,
                                            contentDescription = share.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                    repeat(columns - rowUrls.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Body excerpt (collapsible)
            if (share.body.isNotBlank()) {
                val isLong = share.body.length > 90 || share.body.count { it == '\n' } >= 3
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isLong) Modifier.clickable { expanded = !expanded } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = share.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = inkPrimary.copy(alpha = 0.88f),
                        lineHeight = 19.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isLong) {
                        Text(
                            text = if (expanded) "收起正文" else "展开全文",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = brandAccent,
                        )
                    }
                }
            }

            // Clean topic tag chips (collapsed to first 6 tags unless expanded)
            if (share.tags.isNotEmpty()) {
                val visibleTags = if (expanded || share.tags.size <= 6) share.tags else share.tags.take(6)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    visibleTags.forEach { tag ->
                        Text(
                            text = tag,
                            fontSize = 11.sp,
                            color = inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tagBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (!expanded && share.tags.size > 6) {
                        Text(
                            text = "+${share.tags.size - 6}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = brandAccent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeBg)
                                .clickable { expanded = true }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // Subtle metadata + user prompt footer
            if (share.imageNotice.isNotBlank() || share.prompt.isNotBlank()) {
                HorizontalDivider(color = dividerTint)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (share.prompt.isNotBlank()) {
                        Text(
                            text = share.prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkPrimary,
                        )
                    }
                    if (share.imageNotice.isNotBlank()) {
                        Text(
                            text = share.imageNotice,
                            fontSize = 11.sp,
                            color = inkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
