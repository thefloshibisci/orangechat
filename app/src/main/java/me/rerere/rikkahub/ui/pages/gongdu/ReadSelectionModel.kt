/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.gongdu

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import me.rerere.rikkahub.data.reading.ReadAnnotation
import me.rerere.rikkahub.data.reading.ReadChapter

internal data class ReadSelectionSegment(
    val paragraph: Int,
    val sourceStart: Int,
    val sourceEnd: Int,
    val displayStart: Int,
    val displayEnd: Int,
)

internal data class ReadParagraphPiece(
    val paragraph: Int,
    val start: Int,
    val end: Int,
)

internal data class ResolvedReadRange(
    val startParagraph: Int,
    val startOffset: Int,
    val endParagraph: Int,
    val endOffset: Int,
    val pieces: List<ReadParagraphPiece>,
)

internal data class ReadParagraphSelection(
    val bookId: String,
    val chapter: Int,
    val paragraph: Int,
    val chapterTitle: String,
    val text: String,
    val start: Int = 0,
    val end: Int = text.length,
    val segments: List<ReadSelectionSegment> = listOf(
        ReadSelectionSegment(paragraph, 0, text.length, 0, text.length),
    ),
    val selectionText: String = text,
    val selectionStart: Int = start,
    val selectionEnd: Int = end,
    val paragraphRange: TextRange = TextRange(0, text.length),
) {
    fun resolveRange(displayStart: Int, displayEnd: Int): ResolvedReadRange? {
        val from = minOf(displayStart, displayEnd).coerceIn(0, selectionText.length)
        val to = maxOf(displayStart, displayEnd).coerceIn(0, selectionText.length)
        if (from >= to) return null
        val pieces = segments.mapNotNull { seg ->
            val overlapStart = maxOf(from, seg.displayStart)
            val overlapEnd = minOf(to, seg.displayEnd)
            if (overlapStart >= overlapEnd) return@mapNotNull null
            val rawStart = seg.sourceStart + (overlapStart - seg.displayStart)
            val rawEnd = seg.sourceStart + (overlapEnd - seg.displayStart)
            val slice = selectionText.substring(overlapStart, overlapEnd)
            if (slice.isBlank() || rawStart >= rawEnd) return@mapNotNull null
            ReadParagraphPiece(seg.paragraph, rawStart, rawEnd)
        }
        val first = pieces.firstOrNull() ?: return null
        val last = pieces.last()
        return ResolvedReadRange(
            startParagraph = first.paragraph,
            startOffset = first.start,
            endParagraph = last.paragraph,
            endOffset = last.end,
            pieces = pieces,
        )
    }
}

internal fun buildPagedReadSelection(
    bookId: String,
    chapterIndex: Int,
    chapter: ReadChapter,
    visibleFragments: List<ReadPageFragment>,
    tappedFragment: ReadPageFragment,
    from: Int,
    to: Int,
): ReadParagraphSelection {
    val tappedSource = chapter.paragraphs[tappedFragment.paragraph]
    val textFragments = visibleFragments.filterNot { it.image }
    if (textFragments.size <= 1) {
        return ReadParagraphSelection(
            bookId = bookId,
            chapter = chapterIndex,
            paragraph = tappedFragment.paragraph,
            chapterTitle = chapter.title,
            text = tappedSource,
            start = from,
            end = to,
        )
    }
    val combined = StringBuilder()
    val segments = mutableListOf<ReadSelectionSegment>()
    var initialStart = 0
    var initialEnd = 0
    var tappedParagraphRange = TextRange(0, 0)
    textFragments.forEach { fragment ->
        val source = chapter.paragraphs[fragment.paragraph]
        val fragEnd = source.substring(fragment.start, fragment.end).trimEnd('\n', '\r').length + fragment.start
        if (fragEnd <= fragment.start) return@forEach
        if (combined.isNotEmpty()) combined.append('\n')
        val displayStart = combined.length
        combined.append(source, fragment.start, fragEnd)
        val displayEnd = combined.length
        segments += ReadSelectionSegment(fragment.paragraph, fragment.start, fragEnd, displayStart, displayEnd)
        if (fragment.paragraph == tappedFragment.paragraph && fragment.start == tappedFragment.start) {
            tappedParagraphRange = TextRange(displayStart, displayEnd)
            val clampedFrom = from.coerceIn(fragment.start, fragEnd)
            val clampedTo = to.coerceIn(clampedFrom, fragEnd)
            initialStart = displayStart + (clampedFrom - fragment.start)
            initialEnd = displayStart + (clampedTo - fragment.start)
            if (initialStart >= initialEnd) {
                initialStart = displayStart
                initialEnd = displayEnd
            }
        }
    }
    if (segments.isEmpty() || initialStart >= initialEnd) {
        return ReadParagraphSelection(bookId, chapterIndex, tappedFragment.paragraph, chapter.title, tappedSource, from, to)
    }
    return ReadParagraphSelection(
        bookId = bookId,
        chapter = chapterIndex,
        paragraph = tappedFragment.paragraph,
        chapterTitle = chapter.title,
        text = tappedSource,
        start = from,
        end = to,
        segments = segments,
        selectionText = combined.toString(),
        selectionStart = initialStart,
        selectionEnd = initialEnd,
        paragraphRange = tappedParagraphRange,
    )
}

internal fun buildScrollReadSelection(
    bookId: String,
    chapterIndex: Int,
    chapter: ReadChapter,
    tappedParagraph: Int,
    from: Int,
    to: Int,
): ReadParagraphSelection {
    val tappedSource = chapter.paragraphs[tappedParagraph]
    val rangeStart = (tappedParagraph - 2).coerceAtLeast(0)
    val rangeEnd = (tappedParagraph + 4).coerceAtMost(chapter.paragraphs.lastIndex)
    val candidates = (rangeStart..rangeEnd).filter { it !in chapter.images && chapter.paragraphs[it].isNotBlank() }
    if (candidates.size <= 1) {
        return ReadParagraphSelection(bookId, chapterIndex, tappedParagraph, chapter.title, tappedSource, from, to)
    }
    val combined = StringBuilder()
    val segments = mutableListOf<ReadSelectionSegment>()
    var initialStart = 0
    var initialEnd = 0
    var tappedParagraphRange = TextRange(0, 0)
    val maxWindowChars = 3600
    for (p in candidates) {
        val source = chapter.paragraphs[p]
        if (p != tappedParagraph && combined.length + source.length > maxWindowChars && p > tappedParagraph) break
        if (combined.isNotEmpty()) combined.append('\n')
        val displayStart = combined.length
        combined.append(source)
        val displayEnd = combined.length
        segments += ReadSelectionSegment(p, 0, source.length, displayStart, displayEnd)
        if (p == tappedParagraph) {
            tappedParagraphRange = TextRange(displayStart, displayEnd)
            val clampedFrom = from.coerceIn(0, source.length)
            val clampedTo = to.coerceIn(clampedFrom, source.length)
            initialStart = displayStart + clampedFrom
            initialEnd = displayStart + clampedTo
            if (initialStart >= initialEnd) {
                initialStart = displayStart
                initialEnd = displayEnd
            }
        }
    }
    if (segments.size <= 1 || initialStart >= initialEnd) {
        return ReadParagraphSelection(bookId, chapterIndex, tappedParagraph, chapter.title, tappedSource, from, to)
    }
    return ReadParagraphSelection(
        bookId = bookId,
        chapter = chapterIndex,
        paragraph = tappedParagraph,
        chapterTitle = chapter.title,
        text = tappedSource,
        start = from,
        end = to,
        segments = segments,
        selectionText = combined.toString(),
        selectionStart = initialStart,
        selectionEnd = initialEnd,
        paragraphRange = tappedParagraphRange,
    )
}

internal fun readHighlightedText(text: String, annotations: List<ReadAnnotation>): AnnotatedString = buildAnnotatedString {
    append(text)
    annotations.forEach { annotation ->
        if (annotation.start >= 0 && annotation.end <= text.length && annotation.start < annotation.end &&
            text.substring(annotation.start, annotation.end) == annotation.quote) {
            addStyle(
                SpanStyle(
                    background = if (annotation.author == "human" && annotation.replies.isEmpty()) Color(0x55E2A7B1)
                    else Color(0x556B9CAD),
                ),
                annotation.start,
                annotation.end,
            )
        }
    }
}
