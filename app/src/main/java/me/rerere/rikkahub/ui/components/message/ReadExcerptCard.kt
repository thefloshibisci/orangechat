package me.rerere.rikkahub.ui.components.message

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.BookOpen01
import me.rerere.rikkahub.data.reading.ReadShare

/**
 * Editorial paper-book excerpt card for shared reading passages.
 * Displays the exact persisted excerpt; it never grants access to the underlying book.
 */
@Composable
fun ReadExcerptCard(share: ReadShare) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val paperTop = if (dark) Color(0xFF282420) else Color(0xFFFDF9F1)
    val paperBottom = if (dark) Color(0xFF1F1C19) else Color(0xFFF3EBDC)
    val borderTint = if (dark) Color(0xFF473E35) else Color(0xFFDDD0BE)
    val accentRibbon = if (dark) Color(0xFFC9A680) else Color(0xFF9C7654)
    val inkPrimary = if (dark) Color(0xFFECE5DA) else Color(0xFF2B251E)
    val inkMuted = if (dark) Color(0xFFA99F92) else Color(0xFF7B7062)
    val badgeBg = if (dark) Color(0xFF362F28) else Color(0xFFEDE2D1)
    val noteBg = if (dark) Color(0xFF312B25) else Color(0xFFEFE6D6)
    val dividerTint = if (dark) Color(0xFF3E362E) else Color(0xFFE2D6C4)
    val cardShape = RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 16.dp, bottomEnd = 16.dp)
    val displayTitle = remember(share.title) { formatReadShareTitle(share.title) }

    Surface(
        shape = cardShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderTint),
        shadowElevation = if (dark) 0.dp else 2.dp,
        modifier = Modifier
            .widthIn(min = 240.dp, max = 356.dp)
            .padding(vertical = 4.dp)
            .testTag("read-excerpt-card"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(paperTop, paperBottom)))
                .height(IntrinsicSize.Min),
        ) {
            // Left bookmark-spine ribbon strip spanning the full card height.
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(4.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                accentRibbon.copy(alpha = 0.88f),
                                accentRibbon.copy(alpha = 0.52f),
                                accentRibbon.copy(alpha = 0.88f),
                            )
                        )
                    ),
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Eyebrow header: "书摘" badge + chapter title
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(badgeBg)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            HugeIcons.BookOpen01,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = accentRibbon,
                        )
                        Text(
                            "书摘",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.6.sp,
                            color = accentRibbon,
                        )
                    }
                    if (share.chapterTitle.isNotBlank()) {
                        Text(
                            share.chapterTitle,
                            Modifier.weight(1f),
                            fontSize = 11.5.sp,
                            color = inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Optional faded preceding context
                if (share.contextBefore.isNotBlank()) {
                    Text(
                        "… ${share.contextBefore}",
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = inkMuted.copy(alpha = 0.80f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Hero literary quote block with subtle opening quotation mark
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        "“",
                        fontFamily = FontFamily.Serif,
                        fontSize = 26.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentRibbon.copy(alpha = 0.42f),
                        modifier = Modifier.offset(y = (-2).dp),
                    )
                    Text(
                        share.quote,
                        Modifier.weight(1f),
                        fontSize = 15.sp,
                        lineHeight = 24.5.sp,
                        letterSpacing = 0.2.sp,
                        color = inkPrimary,
                    )
                }

                // Optional faded trailing context
                if (share.contextAfter.isNotBlank()) {
                    Text(
                        "${share.contextAfter} …",
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = inkMuted.copy(alpha = 0.80f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Reader's note block (when present)
                if (share.note.isNotBlank()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(noteBg.copy(alpha = 0.78f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "页边想法",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.5.sp,
                            color = accentRibbon,
                        )
                        Text(
                            share.note,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            fontStyle = FontStyle.Normal,
                            color = inkPrimary.copy(alpha = 0.92f),
                        )
                    }
                }

                // Footer attribution row: book title + author
                HorizontalDivider(thickness = 0.75.dp, color = dividerTint)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .width(2.5.dp)
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(accentRibbon.copy(alpha = 0.75f)),
                    )
                    Text(
                        displayTitle,
                        Modifier.weight(1f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = inkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (share.author.isNotBlank()) {
                        Text(
                            share.author,
                            fontSize = 11.5.sp,
                            color = inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

internal fun formatReadShareTitle(title: String): String {
    val trimmed = title.trim()
    return if (trimmed.startsWith("《") && trimmed.endsWith("》")) trimmed else "《$trimmed》"
}
