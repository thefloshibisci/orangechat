package me.rerere.rikkahub.data.gongdu

import me.rerere.ai.ui.UIMessagePart
import okhttp3.HttpUrl

data class GongduNoteShare(
    val title: String,
    val body: String,
    val tags: List<String>,
    val author: String,
    val noteId: String,
    val url: String,
    val imageNotice: String,
    val prompt: String,
)

private val XhsHeaderRegex = Regex("^\\[共度\\s*[·・]\\s*小红书\\]\\s*$")
private val XhsTopicTagRegex = Regex("#([^#\\n\\r]{1,32})\\[话题\\]#")
private val XhsVideoRefRegex = Regex("^\\[本视频补看引用[^\\]]*\\]$")

/** Parses a persisted Xiaohongshu note share text block back into structured card fields without altering stored text. */
fun parseGongduNoteShare(text: String): GongduNoteShare? {
    val normalized = text.replace("\r\n", "\n").trim()
    if (normalized.isEmpty()) return null
    val lines = normalized.lines()
    if (!XhsHeaderRegex.matches(lines.first().trim())) return null
    val rest = lines.drop(1)
    if (rest.isEmpty()) return null

    var author = ""
    var noteId = ""
    var url = ""
    var imageNotice = ""
    var prompt = ""
    val contentLines = mutableListOf<String>()

    var metaStarted = false
    for (rawLine in rest) {
        val trimmed = rawLine.trim()
        when {
            trimmed.startsWith("作者：") -> {
                metaStarted = true
                author = trimmed.removePrefix("作者：").trim()
            }
            trimmed.startsWith("笔记ID：") -> {
                metaStarted = true
                noteId = trimmed.removePrefix("笔记ID：").trim()
            }
            trimmed.startsWith("原文：") -> {
                metaStarted = true
                url = trimmed.removePrefix("原文：").trim()
            }
            trimmed.startsWith("本次附带") || trimmed.startsWith("当前模型未启用识图") -> {
                metaStarted = true
                imageNotice = trimmed
            }
            XhsVideoRefRegex.matches(trimmed) -> {
                metaStarted = true
            }
            metaStarted -> {
                if (trimmed.isNotEmpty()) {
                    prompt = if (prompt.isEmpty()) trimmed else "$prompt\n$trimmed"
                }
            }
            else -> contentLines += rawLine
        }
    }

    // Must look like a genuine Xiaohongshu note share (has noteId or URL or author).
    if (noteId.isBlank() && url.isBlank() && author.isBlank()) return null

    val firstNonBlankIdx = contentLines.indexOfFirst { it.isNotBlank() }
    val title = if (firstNonBlankIdx >= 0) contentLines[firstNonBlankIdx].trim() else "小红书笔记"
    val rawBody = if (firstNonBlankIdx >= 0) {
        contentLines.drop(firstNonBlankIdx + 1).joinToString("\n").trim()
    } else {
        ""
    }
    val tags = mutableListOf<String>()
    val bodyWithoutTopicTags = XhsTopicTagRegex.replace(rawBody) { match ->
        val label = match.groupValues[1].trim()
        if (label.isNotEmpty()) tags += "#$label"
        ""
    }.lines().map { it.trimEnd() }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()

    return GongduNoteShare(
        title = title.ifBlank { "小红书笔记" },
        body = bodyWithoutTopicTags,
        tags = tags.distinct(),
        author = author,
        noteId = noteId,
        url = url,
        imageNotice = imageNotice,
        prompt = prompt,
    )
}

/** Platform URL, encoded from note identifiers; never accept a service-supplied URI scheme. */
fun gongduNoteUrl(note: GongduNote): String = HttpUrl.Builder()
    .scheme("https").host("www.xiaohongshu.com").addPathSegment("explore").addPathSegment(note.feed.id)
    .apply { if (note.feed.token.isNotBlank()) {
        addQueryParameter("xsec_token", note.feed.token)
        addQueryParameter("xsec_source", "pc_feed")
    } }.build().toString()

fun gongduNoteShareParts(note: GongduNote, vision: Boolean): List<UIMessagePart> {
    val images = note.images
    val included = if (vision) images.take(GongduToolResultPolicy.MAX_IMAGES_PER_REQUEST) else emptyList()
    return buildList {
        add(UIMessagePart.Text(buildString {
            append("[共度·小红书]\n${note.feed.title}\n${note.content}\n作者：${note.feed.author}\n笔记ID：${note.feed.id}\n")
            append("原文：${gongduNoteUrl(note)}\n")
            when {
                !vision && images.isNotEmpty() -> append("当前模型未启用识图，本次仅分享文字，未提供图片。\n")
                images.isNotEmpty() -> append("本次附带${included.size}张图片（本篇可读取${images.size}张）；未附带的图片尚未看过。\n")
            }
            append("我们一起聊聊这篇吧。")
        }))
        included.forEach { add(UIMessagePart.Image(it.url)) }
    }
}
