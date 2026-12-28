package me.rerere.rikkahub.data.reading

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

private const val READ_SHARE_HEADER = "[共度·书摘]\n"
private const val READ_SHARE_LIMIT = 16000
private const val READ_QUOTE_LIMIT = 6000
private val readBookIdPattern = Regex("[a-f0-9]{64}")

data class ReadShare(
    val bookId: String,
    val title: String,
    val author: String,
    val chapter: Int,
    val chapterTitle: String,
    val paragraph: Int,
    val quote: String,
    val note: String,
    val contextBefore: String = "",
    val contextAfter: String = "",
)

/** The source text is retained in ordinary messages, exports and backups. No book access is granted by a card. */
fun readShareText(book: ReadBook, chapter: Int, paragraph: Int, quote: String, note: String = ""): String {
    require(readBookIdPattern.matches(book.id)) { "书籍编号无效" }
    val sourceChapter = book.chapters.getOrNull(chapter) ?: error("章节已不存在")
    val source = sourceChapter.paragraphs.getOrNull(paragraph) ?: error("段落已不存在")
    require(quote.isNotBlank() && quote.length <= READ_QUOTE_LIMIT && source.contains(quote)) { "书摘须来自当前段落，最多 6000 字" }
    require(note.length <= 4000) { "分享想法最多 4000 字" }
    return encodeReadShare(book, chapter, paragraph, quote, note)
        .also { require(it.length <= READ_SHARE_LIMIT) { "分享内容过长，请少选一些文字" } }
}

/** Share a verified continuous source excerpt spanning one or more paragraphs within the same chapter. */
fun readRangeShareText(
    book: ReadBook,
    chapter: Int,
    startParagraph: Int,
    startOffset: Int,
    endParagraph: Int,
    endOffset: Int,
    note: String = "",
): String {
    require(readBookIdPattern.matches(book.id)) { "书籍编号无效" }
    val sourceChapter = book.chapters.getOrNull(chapter) ?: error("章节已不存在")
    require(startParagraph in sourceChapter.paragraphs.indices &&
        endParagraph in startParagraph..sourceChapter.paragraphs.lastIndex) { "段落范围无效" }
    require(note.length <= 4000) { "分享想法最多 4000 字" }
    val quote = buildVerifiedRangeQuote(sourceChapter, startParagraph, startOffset, endParagraph, endOffset)
        ?: error("请选择有效的正文片段")
    require(quote.isNotBlank() && quote.length <= READ_QUOTE_LIMIT) { "书摘最多 6000 字" }
    return encodeReadShare(book, chapter, startParagraph, quote, note)
        .also { require(it.length <= READ_SHARE_LIMIT) { "分享内容过长，请少选一些文字" } }
}

private fun buildVerifiedRangeQuote(
    chapter: ReadChapter,
    startParagraph: Int,
    startOffset: Int,
    endParagraph: Int,
    endOffset: Int,
): String? {
    if (startParagraph !in chapter.paragraphs.indices || endParagraph !in startParagraph..chapter.paragraphs.lastIndex) {
        return null
    }
    if (startParagraph == endParagraph) {
        if (startParagraph in chapter.images) return null
        val source = chapter.paragraphs[startParagraph]
        if (startOffset !in 0..source.length || endOffset !in startOffset..source.length ||
            source.readSplitsPair(startOffset) || source.readSplitsPair(endOffset)
        ) return null
        return source.substring(startOffset, endOffset)
    }
    val parts = mutableListOf<String>()
    for (paragraph in startParagraph..endParagraph) {
        if (paragraph in chapter.images) continue
        val source = chapter.paragraphs[paragraph]
        val from = if (paragraph == startParagraph) startOffset else 0
        val to = if (paragraph == endParagraph) endOffset else source.length
        if (from !in 0..source.length || to !in from..source.length ||
            source.readSplitsPair(from) || source.readSplitsPair(to)
        ) return null
        val slice = source.substring(from, to).trimEnd('\r', '\n')
        if (slice.isNotEmpty()) parts += slice
    }
    return parts.joinToString("\n").takeIf { it.isNotBlank() }
}

/** Share only source slices from the measured page, not the rest of its chapter. */
fun readPageShareText(book: ReadBook, anchor: ReadProgress, viewport: ReadViewport): String {
    viewport.validate(book, anchor)
    val chapter = book.chapters[viewport.chapter]
    val fragments = viewport.fragments.filterNot { it.paragraph in chapter.images }
    require(fragments.isNotEmpty()) { "这页只有插图，没有可分享的正文" }
    val source = fragments.joinToString("\n") { chapter.paragraphs[it.paragraph].substring(it.start, it.end).trimEnd('\r', '\n') }
    require(source.isNotBlank()) { "这页没有可分享的正文" }
    fun card(limit: Int): String {
        val excerpt = source.readTake(limit).trimEnd()
        return encodeReadShare(book, viewport.chapter, fragments.first().paragraph, excerpt,
            if (source.trimEnd().length > excerpt.length) "本页较长，书摘仅包含开头的原文。" else "")
    }
    var low = 0
    var high = minOf(source.length, READ_QUOTE_LIMIT)
    val full = card(high)
    if (full.length <= READ_SHARE_LIMIT) return full
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (card(mid).length <= READ_SHARE_LIMIT) low = mid else high = mid - 1
    }
    return card(low)
}

private fun encodeReadShare(
    book: ReadBook, chapter: Int, paragraph: Int, quote: String, note: String,
    before: String = "", after: String = "",
): String =
    READ_SHARE_HEADER + buildJsonObject {
        put("bookId", book.id)
        put("title", book.title.readTake(160))
        put("author", book.author.readTake(160))
        put("chapter", chapter)
        put("chapterTitle", book.chapters[chapter].title.readTake(160))
        put("paragraph", paragraph)
        put("quote", quote)
        put("note", note)
        if (before.isNotBlank()) put("contextBefore", before)
        if (after.isNotBlank()) put("contextAfter", after)
    }

fun parseReadShare(text: String): ReadShare? {
    if (!text.startsWith(READ_SHARE_HEADER) || text.length > READ_SHARE_LIMIT) return null
    return runCatching {
        val value = Json.parseToJsonElement(text.removePrefix(READ_SHARE_HEADER)).jsonObject
        fun string(key: String, max: Int): String {
            val field = value[key] as? JsonPrimitive ?: error("缺少书摘字段")
            require(field.isString)
            return checkNotNull(field.contentOrNull).also { require(it.length <= max) }
        }
        fun index(key: String): Int = (value[key] as? JsonPrimitive)?.intOrNull
            ?.also { require(it in 0..1_000_000) } ?: error("无效书摘位置")
        ReadShare(
            bookId = string("bookId", 64).also { require(readBookIdPattern.matches(it)) },
            title = string("title", 160).also { require(it.isNotBlank()) },
            author = string("author", 160),
            chapter = index("chapter"),
            chapterTitle = string("chapterTitle", 160),
            paragraph = index("paragraph"),
            quote = string("quote", READ_QUOTE_LIMIT).also { require(it.isNotBlank()) },
            note = string("note", 4000),
            contextBefore = if ("contextBefore" in value) string("contextBefore", CONTEXT_LIMIT) else "",
            contextAfter = if ("contextAfter" in value) string("contextAfter", CONTEXT_LIMIT) else "",
        )
    }.getOrNull()
}

fun String.readTake(limit: Int): String {
    if (length <= limit) return this
    val end = if (limit > 0 && this[limit - 1].isHighSurrogate() && this[limit].isLowSurrogate()) limit - 1 else limit
    return substring(0, end.coerceAtLeast(0))
}

private const val CONTEXT_LIMIT = 800

/** Build an optional preview from the exact selection, without looking up a book from a received card. */
fun contextualReadShare(
    book: ReadBook, card: String, start: Int, progress: ReadProgress, pageMode: Boolean,
    viewport: ReadViewport?, wholePage: Boolean = false,
    endParagraph: Int? = null, endOffset: Int? = null,
): String? {
    val share = parseReadShare(card) ?: return null
    if (book.id != share.bookId) return null
    val chapter = book.chapters.getOrNull(share.chapter) ?: return null
    val source = chapter.paragraphs.getOrNull(share.paragraph) ?: return null
    if (start !in source.indices || source.readSplitsPair(start) || share.paragraph in chapter.images) return null
    val multiParagraph = !wholePage && endParagraph != null && endOffset != null && endParagraph > share.paragraph
    if (multiParagraph) {
        val verified = buildVerifiedRangeQuote(chapter, share.paragraph, start, endParagraph, endOffset)
        if (verified != share.quote) return null
    } else if (!wholePage && !source.startsWith(share.quote, start)) {
        return null
    }
    val page = if (pageMode) viewport ?: return null else null
    if (page != null && runCatching { page.validate(book, progress) }.isFailure) return null
    if (wholePage && (page == null || card != readPageShareText(book, progress, page))) return null
    val snapshot = ReadSnapshot(book, progress, emptyList(), viewport = page)
    val limit = snapshot.readLimit()
    val resolvedEndParagraph = if (multiParagraph) endParagraph else share.paragraph
    val resolvedEndOffset = if (multiParagraph) endOffset else start + share.quote.length
    if (!wholePage) {
        val endSource = chapter.paragraphs.getOrNull(resolvedEndParagraph) ?: return null
        if (resolvedEndOffset !in 0..endSource.length || endSource.readSplitsPair(resolvedEndOffset)) return null
    }
    if (!snapshot.containsPosition(share.chapter, resolvedEndParagraph, if (wholePage) start else resolvedEndOffset)) return null

    val before = (maxOf(0, share.paragraph - 3)..share.paragraph)
        .filterNot { it in chapter.images }
        .joinToString("\n") { index ->
            val text = chapter.paragraphs[index]
            val stop = if (index == share.paragraph) start else text.length
            text.take(stop)
        }.takeLast(CONTEXT_LIMIT).dropWhile { it.isLowSurrogate() }.trim()

    // A whole page already ends at the furthest visible fragment.
    val lastIndex = if (share.chapter == limit.chapter) limit.paragraph else chapter.paragraphs.lastIndex
    val after = if (wholePage) "" else (resolvedEndParagraph..minOf(lastIndex, resolvedEndParagraph + 3))
        .filterNot { it in chapter.images }
        .joinToString("\n") { index ->
            val text = chapter.paragraphs[index]
            val stop = if (pageMode && share.chapter == limit.chapter && index == lastIndex) limit.offset else text.length
            val from = if (index == resolvedEndParagraph) resolvedEndOffset else 0
            if (from > stop) "" else text.substring(from, stop)
        }.readTake(CONTEXT_LIMIT).trim()
    if (before.isBlank() && after.isBlank()) return null
    return encodeReadShare(book, share.chapter, share.paragraph, share.quote, share.note, before, after)
        .takeIf { it.length <= READ_SHARE_LIMIT }
}
