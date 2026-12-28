package me.rerere.rikkahub.data.reading

import org.junit.Assert.*
import org.junit.Test

class ReadShareContextTest {
    private val book = ReadBook("a".repeat(64), "书", format = "txt", chapters = listOf(
        ReadChapter("章", listOf("起因", "插图", "甲说甲答。未读", "下一段", "结局"), mapOf(1 to "img")),
    ))
    private val card = readShareText(book, 0, 2, "甲", "我的想法")
    private val progress = ReadProgress(0, 2)
    private val page = ReadViewport(0, 1, 3, listOf(ReadVisibleFragment(2, 0, 5)))

    @Test fun repeatedQuoteUsesSelectionOffsetAndStopsAtPageEnd() {
        val text = contextualReadShare(book, card, 2, progress, true, page)!!
        val share = parseReadShare(text)!!
        assertEquals("起因\n甲说", share.contextBefore)
        assertEquals("答。", share.contextAfter)
        assertEquals("甲", share.quote)
        assertEquals("我的想法", share.note)
        assertFalse(text.contains("未读"))
        assertFalse(text.contains("插图"))
        assertEquals("", parseReadShare(card)!!.contextBefore)
    }

    @Test fun wholePageAddsOnlyPreviousText() {
        val plain = readPageShareText(book, progress, page)
        val text = contextualReadShare(book, plain, 0, progress, true, page, wholePage = true)!!
        assertEquals("起因", parseReadShare(text)!!.contextBefore)
        assertEquals("", parseReadShare(text)!!.contextAfter)
        assertFalse(text.contains("未读"))
    }

    @Test fun earlierAnnotationInScrollModeCanIncludeReachedParagraph() {
        val text = contextualReadShare(book, card, 2, ReadProgress(0, 3), false, null)!!
        assertEquals("答。未读\n下一段", parseReadShare(text)!!.contextAfter)
        assertFalse(text.contains("结局"))
    }

    @Test fun invalidPositionOrMissingPageDoesNotExpand() {
        assertNull(contextualReadShare(book, card, 1, progress, true, page))
        assertNull(contextualReadShare(book, card, 2, progress, true, null))
        assertNull(contextualReadShare(book, card, 2, ReadProgress(), true, page))
        assertNull(contextualReadShare(book, card, 2, ReadProgress(), false, null))
    }

    @Test fun boundedContextPreservesUnicode() {
        val prefix = "🐟" + "前".repeat(799)
        val suffix = "后".repeat(799) + "🐟"
        val long = book.copy(chapters = listOf(ReadChapter("章", listOf(prefix + "甲" + suffix))))
        val plain = readShareText(long, 0, 0, "甲")
        val text = contextualReadShare(long, plain, prefix.length, ReadProgress(), false, null)!!
        val share = parseReadShare(text)!!
        assertEquals("前".repeat(799), share.contextBefore)
        assertEquals("后".repeat(799), share.contextAfter)
    }

    @Test fun crossParagraphRangeShareAndContextRespectReadBoundary() {
        val multiCard = readRangeShareText(
            book = book,
            chapter = 0,
            startParagraph = 0,
            startOffset = 1,
            endParagraph = 2,
            endOffset = 4,
            note = "跨段摘录",
        )
        val parsed = parseReadShare(multiCard)!!
        assertEquals("因\n甲说甲答", parsed.quote)
        assertEquals("跨段摘录", parsed.note)
        assertFalse(parsed.quote.contains("插图"))

        val expanded = contextualReadShare(
            book = book,
            card = multiCard,
            start = 1,
            progress = progress,
            pageMode = true,
            viewport = page,
            endParagraph = 2,
            endOffset = 4,
        )!!
        val withContext = parseReadShare(expanded)!!
        assertEquals("起", withContext.contextBefore)
        assertEquals("。", withContext.contextAfter)
        assertFalse(expanded.contains("未读"))
    }
}
