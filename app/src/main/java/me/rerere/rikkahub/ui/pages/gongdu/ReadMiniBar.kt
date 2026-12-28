package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.rikkahub.data.reading.ReadRepository
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.koin.compose.koinInject

@Composable
internal fun ChatReadMiniBar(
    conversationId: String,
    readGlass: HazeState? = null,
    backdropColor: Color = MaterialTheme.colorScheme.background,
    inDeck: Boolean = false,
    onShare: (String) -> Boolean,
) {
    key(conversationId) {
        var requestedBookId by rememberSaveable { mutableStateOf<String?>(null) }
        ReadMiniBar(
            conversationId = conversationId,
            onOpen = { requestedBookId = it },
            readGlass = readGlass,
            backdropColor = backdropColor,
            inDeck = inDeck,
        )
        requestedBookId?.let { id ->
            Dialog(
                onDismissRequest = { requestedBookId = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                GongduReadRoom(
                    conversationId,
                    onNavigateBack = { requestedBookId = null },
                    onShare = { if (onShare(it)) requestedBookId = null },
                    initialBookId = id,
                )
            }
        }
    }
}

@Composable
fun ReadMiniBar(
    conversationId: String,
    onOpen: (String) -> Unit,
    readGlass: HazeState? = null,
    backdropColor: Color = MaterialTheme.colorScheme.background,
    inDeck: Boolean = false,
) {
    val repository = koinInject<ReadRepository>()
    val session by repository.session.collectAsStateWithLifecycle()
    val book by repository.currentBook.collectAsStateWithLifecycle()
    val progress by repository.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val current = book ?: return
    if (session.conversationId != conversationId || session.bookId != current.id) return
    val dark = LocalDarkMode.current
    val paperTop = if (dark) Color(0xFF2E2720) else Color(0xFFF7F1E3)
    val paperBottom = if (dark) Color(0xFF241F19) else Color(0xFFEFE6D2)
    val border = if (dark) Color(0xFF6E5C49) else Color(0xFFBFA98A)
    val ink = if (dark) Color(0xFFEFE5D4) else Color(0xFF3A2D20)
    val secondaryInk = if (dark) Color(0xFFCDBAA1) else Color(0xFF6E5B47)
    val progressColor = if (dark) Color(0xFFB9785D) else Color(0xFFA65E46)
    val chapterProgress = ((progress.chapter + 1).toFloat() / current.chapters.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .sessionCapsuleCard(inDeck)
            .testTag("read-mini-bar")
            .sessionCapsule(
                glass = readGlass,
                backdropColor = backdropColor,
                tint = paperTop.copy(alpha = if (dark) .94f else .92f),
                borderBrush = Brush.linearGradient(listOf(border.copy(alpha = .95f), border.copy(alpha = .52f))),
            )
            .background(
                Brush.verticalGradient(listOf(paperTop.copy(alpha = .28f), paperBottom.copy(alpha = .22f))),
                SessionCapsuleShape,
            )
            .drawWithContent {
                drawContent()
                val fiberColor = if (dark) Color(0xFFE1C59D) else Color(0xFF8E6B45)
                repeat(17) { index ->
                    val y = (size.height * ((index * 37 + 11) % 100) / 100f).coerceIn(2f, size.height - 2f)
                    val x = size.width * ((index * 61 + 19) % 100) / 100f
                    drawLine(
                        color = fiberColor.copy(alpha = if (index % 3 == 0) .055f else .032f),
                        start = androidx.compose.ui.geometry.Offset(x, y),
                        end = androidx.compose.ui.geometry.Offset(
                            (x + 8.dp.toPx() + index * .7f).coerceAtMost(size.width), y,
                        ),
                        strokeWidth = .55.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawLine(
                    color = border.copy(alpha = .24f),
                    start = androidx.compose.ui.geometry.Offset(26.dp.toPx(), size.height - 5.dp.toPx()),
                    end = androidx.compose.ui.geometry.Offset(size.width - 26.dp.toPx(), size.height - 5.dp.toPx()),
                    strokeWidth = .65.dp.toPx(),
                )
            },
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = "打开共读", onClick = { onOpen(current.id) })
                    .fillMaxHeight()
                    .padding(start = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReadMiniBookBadge(
                    book = current,
                    dark = dark,
                    ribbonColor = progressColor,
                    modifier = Modifier.size(width = 26.dp, height = 34.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text("共读", style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
                    Text(
                        "${current.title} · ${current.chapters.getOrNull(progress.chapter)?.title.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = { scope.launch { repository.closeBook(conversationId) } },
                modifier = Modifier.size(width = 48.dp, height = SessionCapsuleHeight),
            ) {
                Icon(HugeIcons.Cancel01, "结束共读", Modifier.size(19.dp), tint = ink)
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(1.5.dp)
                .clip(CircleShape)
                .background(progressColor.copy(alpha = .20f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(chapterProgress)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(progressColor),
            )
        }
    }
}

@Composable
private fun ReadMiniBookBadge(
    book: me.rerere.rikkahub.data.reading.ReadBook,
    dark: Boolean,
    ribbonColor: Color,
    modifier: Modifier = Modifier,
) {
    val coverImage = remember(book.id, book.coverImageId) {
        book.coverImageId?.let { book.images[it] }
    }
    val pageBlockShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 5.dp, bottomEnd = 5.dp)
    val pageBase = if (dark) Color(0xFF3E3831) else Color(0xFFFBF6EC)
    val pageEdge = if (dark) Color(0xFF28241F) else Color(0xFFD8CCB9)
    Box(modifier) {
        // Subtle 3D paper-block edge peeking from the right and bottom of the miniature cover.
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = 2.dp, top = 1.5.dp)
                .background(Brush.horizontalGradient(listOf(pageEdge, pageBase, pageEdge)), pageBlockShape)
                .border(.5.dp, pageEdge, pageBlockShape),
        )
        ReadMiniBookCover(
            bookId = book.id,
            title = book.title,
            author = book.author,
            format = book.format,
            image = coverImage,
            dark = dark,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 2.dp, bottom = 2.dp),
        )
        // Tiny silk bookmark ribbon anchored along the top edge.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 5.dp)
                .size(width = 3.5.dp, height = 7.dp)
                .clip(RoundedCornerShape(bottomStart = 1.5.dp, bottomEnd = 1.5.dp))
                .background(ribbonColor.copy(alpha = .92f)),
        )
    }
}
