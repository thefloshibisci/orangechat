package me.rerere.rikkahub.data.gongdu

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.readAssistantMessageIds
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class GongduCodecTest {
    @Test fun likesDescribeTheActionAndDoNotTreatTheQuotedCommentAsANewReply() {
        val row = GongduCodec.events(Json.parseToJsonElement("""{"items":[{"id":"e","from":{"nickname":"甲"},"title":"赞了你的评论","comment_text":"原来的话","feed_title":"标题","liked":false}]}"""), "likes").single()
        assertEquals("赞了你的评论", row.action)
        assertEquals("甲：赞了你的评论\n相关评论：「原来的话」\n相关笔记：「标题」", row.summary)
        val old = GongduInbox(true, listOf(GongduEvent("e", "旧摘要", true)))
        val upgraded = GongduCodec.mergeInbox(old, listOf(row), 2).events.single()
        assertEquals(row.summary, upgraded.summary); assertTrue(upgraded.acknowledged)
        val unknown = GongduCodec.events(Json.parseToJsonElement("""[{"id":"u","comment_text":"有人说收藏了"}]"""), "likes").single()
        assertEquals("赞或收藏了你的内容", unknown.action)
    }

    @Test fun pollingAndHistoryEvictionKeepStillVisibleAcknowledgedIds() {
        val history = (0..255).map { GongduEvent("$it", "历史", true) }
        val page = listOf(history.first(), GongduEvent("fresh", "新"))
        val first = GongduCodec.mergeInbox(GongduInbox(true, history), page, 1)
        val second = GongduCodec.mergeInbox(first, page, 2)
        assertEquals(listOf("fresh"), second.events.filterNot { it.acknowledged }.map { it.id })
    }

    @Test fun doorbellOnlyFollowsTheVisibleChatOfTheAuthorizedOwner() {
        val a = kotlin.uuid.Uuid.random(); val b = kotlin.uuid.Uuid.random()
        val owner = kotlin.uuid.Uuid.random(); val other = kotlin.uuid.Uuid.random()
        assertTrue(GongduDoorbell.shouldDeliver(b,b,owner,owner,true,true))
        assertFalse(GongduDoorbell.shouldDeliver(a,b,owner,owner,true,true))
        assertFalse(GongduDoorbell.shouldDeliver(b,null,owner,owner,true,true))
        assertFalse(GongduDoorbell.shouldDeliver(b,b,owner,other,true,true))
        assertFalse(GongduDoorbell.shouldDeliver(b,b,owner,owner,true,false))
    }

    @Test fun automaticMcpDiscoveryRequiresApprovalBeforeExposingNewPublicActions() {
        val managed = Uuid.random()
        assertTrue(GongduRepository.initialApproval(managed, managed, "publish_content"))
        assertTrue(GongduRepository.initialApproval(managed, managed, "reply_notification"))
        assertFalse(GongduRepository.initialApproval(managed, managed, "get_feed_detail"))
        assertFalse(GongduRepository.initialApproval(managed, Uuid.random(), "publish_content"))
    }
    @Test fun feedResultRetainsTheTokenAndCoverRequiredForTheNextRealCall() {
        val result = GongduCodec.feeds(GongduCodec.payload("搜索成功\n" + """{"data":{"feeds":[{"id":"note-1","xsecToken":"session-token","noteCard":{"displayTitle":"一只猫","user":{"nickname":"作者"},"cover":{"urlDefault":"https://example.test/cat.jpg"}}}]}}"""))
        assertEquals(GongduFeed("note-1", "一只猫", "session-token", "作者", "https://example.test/cat.jpg"), result.single())
    }
    @Test fun malformedOrPlainSuccessMustNotPretendToBeAFeedList() {
        assertTrue(runCatching { GongduCodec.payload("发布成功") }.isFailure)
        assertTrue(runCatching { GongduCodec.feeds(buildJsonObject { put("success", true) }) }.isFailure)
    }
    @Test fun detailRetainsRawVideoDataAndFallbackAccessToken() {
        val raw = Json.parseToJsonElement("""{"note":{"noteId":"n","title":"视频","desc":"正文","video":{"media":{"stream":{"h264":[{"masterUrl":"https://v.xhscdn.com/v.mp4","size":5}]}}}}} """)
        val note = GongduCodec.note(raw, GongduFeed("n", "原题", "token"))
        assertEquals("token", note.feed.token)
        assertEquals("正文", note.content)
        assertEquals("https://v.xhscdn.com/v.mp4", GongduVideoReader.source(note.raw).url)
    }
    @Test fun firstNotificationSyncSeedsHistoryAndSameCountNewIdStillWakes() {
        val baseline = GongduCodec.mergeInbox(GongduInbox(), listOf(GongduEvent("old", "旧评论")), 1)
        assertTrue(baseline.events.single().acknowledged)
        val next = GongduCodec.mergeInbox(baseline, listOf(GongduEvent("new", "新评论")), 2)
        assertEquals(listOf("new"), next.events.filterNot { it.acknowledged }.map { it.id })
        val repeated = GongduCodec.mergeInbox(next, listOf(GongduEvent("new", "新评论")), 3)
        assertEquals(2, repeated.events.size)
    }
    @Test fun pendingNotificationsSurvivePersistenceAndHistoryPruning() {
        val events = (0..255).map { GongduEvent("$it", "$it", acknowledged = it != 0) }
        val before = GongduSetting(inbox = GongduInbox(true, events))
        val persisted = Json.decodeFromString<GongduSetting>(Json.encodeToString(before))
        val after = GongduCodec.mergeInbox(persisted.inbox, listOf(GongduEvent("fresh", "新消息")), 2)
        assertTrue(after.events.any { it.id == "0" && !it.acknowledged })
        assertTrue(after.events.any { it.id == "fresh" && !it.acknowledged })
        assertEquals(257, after.events.size) // the pending queue does not evict delivery receipts
    }
    @Test fun tooManyPendingEventsFailWithoutDiscardingUnacknowledgedEntries() {
        val before = GongduInbox(true, (0..255).map { GongduEvent("$it", "$it") })
        assertTrue(runCatching { GongduCodec.mergeInbox(before, listOf(GongduEvent("new", "new")), 1) }.isFailure)
        assertEquals(256, before.events.size)
    }
    @Test fun syntheticDoorbellIsNotEvidenceThatThePersonReadAnAssistantReply() {
        val marker = GongduDoorbell.marker("notification")
        val reply = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("等你看")))
        val event = UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("新评论", metadata = buildJsonObject { put("gongdu_event_id", marker) })))
        assertTrue(readAssistantMessageIds(listOf(reply, event)).isEmpty())
        assertTrue(GongduDoorbell.hasReceipt(event.parts, marker))
        assertFalse(GongduDoorbell.hasReceipt(event.parts, GongduDoorbell.marker("another")))
    }
    @Test fun endpointRejectsEmbeddedCredentialsAndDoesNotPutTokensInDiagnostics() {
        assertTrue(runCatching { GongduRepository.validateEndpoint("file:///etc/passwd") }.isFailure)
        assertTrue(runCatching { GongduRepository.validateEndpoint("https://user:pass@example.test/mcp") }.isFailure)
        assertTrue(runCatching { GongduRepository.validateEndpoint("https://example.test/mcp?token=secret") }.isFailure)
        assertEquals("http://127.0.0.1:18060/mcp", GongduRepository.validateEndpoint("http://127.0.0.1:18060/mcp"))
        assertFalse(GongduConfiguration("https://example.test/mcp", "secret").toString().contains("secret"))
    }
    @Test fun sampledFramesCoverTheActualStartAndEndWithoutDuplicateTimestamps() {
        assertEquals(listOf(0L, 999L), GongduVideoReader.sampleTimes(1000))
        assertEquals(listOf(0L), GongduVideoReader.sampleTimes(1))
    }
    @Test fun mediaFetchIsRestrictedToTheVideoCdnAndNeverTreatsADocumentAsVideo() {
        assertTrue(runCatching { GongduVideoReader.checkedUrl("https://evil.test/video.mp4") }.isFailure)
        assertTrue(runCatching { GongduVideoReader.checkedUrl("http://127.0.0.1/video.mp4") }.isFailure)
        assertTrue(runCatching { GongduVideoReader.source(buildJsonObject { put("note", buildJsonObject { put("title", "图文") }) }) }.isFailure)
        assertEquals("https", GongduVideoReader.checkedUrl("http://v.xhscdn.com/v.mp4?sign=signed").scheme)
    }
    @Test fun videoSelectionPrefersSmallCompatibleStreamAndKeepsAvailableSubtitles() {
        val raw = Json.parseToJsonElement("""{"note":{"video":{"media":{"stream":{"h264":[{"masterUrl":"https://v.xhscdn.com/large.mp4","size":99},{"masterUrl":"https://v.xhscdn.com/small.mp4","size":9}],"h265":[{"masterUrl":"https://v.xhscdn.com/hevc.mp4","size":1}]}},"subtitles":{"zh":[{"text":"你好"},{"text":"世界"}]}}}}""").jsonObject
        val source = GongduVideoReader.source(raw)
        assertTrue(source.url.endsWith("small.mp4"))
        assertEquals("你好\n世界", source.subtitles)
    }
    @Test fun upstreamSubtitleFileIsResolvedAndTimestampLinesAreNotReadAsDialogue() {
        val raw = Json.parseToJsonElement("""{"note":{"video":{"media":{"stream":{"h264":[{"masterUrl":"https://v.xhscdn.com/v.mp4"}]}},"subtitles":{"zh":[{"url":"https://v.xhscdn.com/zh.srt","language":"zh"}]}}}}""").jsonObject
        assertEquals("https://v.xhscdn.com/zh.srt", GongduVideoReader.source(raw).subtitleUrl)
        assertEquals("你好\n世界", GongduVideoReader.subtitleText("1\n00:00:01,000 --> 00:00:02,000\n<b>你好</b>\n\n2\n00:00:02,000 --> 00:00:03,000\n世界"))
    }
    @Test fun muteLikesAndFavoritesAutoAcknowledgesLikesWithoutMutingComments() {
        val likeEvent = GongduEvent("likes:1", "宁静致远：赞了你的评论", action = "赞了你的评论")
        val collectEvent = GongduEvent("likes:2", "萧姒：收藏了你的笔记", action = "收藏了你的笔记")
        val commentEvent = GongduEvent("mentions:3", "咸鱼：评论了你：好喜欢这篇", action = "评论了你")
        assertTrue(isLikeOrFavoriteEvent(likeEvent))
        assertTrue(isLikeOrFavoriteEvent(collectEvent))
        assertFalse(isLikeOrFavoriteEvent(commentEvent))
        val merged = GongduCodec.mergeInbox(
            old = GongduInbox(initialized = true),
            incoming = listOf(likeEvent, collectEvent, commentEvent),
            now = 100L,
            muteLikesAndFavorites = true,
        )
        assertTrue(merged.events.first { it.id == "likes:1" }.acknowledged)
        assertTrue(merged.events.first { it.id == "likes:2" }.acknowledged)
        assertFalse(merged.events.first { it.id == "mentions:3" }.acknowledged)
    }

    @Test fun dismissedIdsStayRemovedAcrossInboxRefresh() {
        val e1 = GongduEvent("likes:1", "甲：赞了你的评论", action = "赞了你的评论")
        val e2 = GongduEvent("mentions:2", "乙：回复了你", action = "回复了你")
        val afterDelete = GongduInbox(
            initialized = true,
            events = listOf(e2),
            dismissedIds = listOf("likes:1"),
        )
        val merged = GongduCodec.mergeInbox(afterDelete, listOf(e1, e2), now = 200L)
        assertTrue(merged.events.none { it.id == "likes:1" })
        assertEquals(listOf("mentions:2"), merged.events.map { it.id })
        assertTrue("likes:1" in merged.dismissedIds)
    }

    @Test fun parsesXiaohongshuNoteShareForCardRendering() {
        val raw = """
            [共度·小红书]
            看你不是默认字体我都懒得理你
            #推特体[话题]# #搞笑[话题]#
            正文内容在这里
            作者：春眠不觉晓
            笔记ID：6b2def17000000000401a095
            原文：https://www.xiaohongshu.com/explore/6b2def17000000000401a095
            本次附带6张图片（本篇可读取9张）；未附带的图片尚未看过。
            我们一起聊聊这篇吧。
        """.trimIndent()
        val parsed = parseGongduNoteShare(raw)
        assertNotNull(parsed)
        assertEquals("看你不是默认字体我都懒得理你", parsed!!.title)
        assertEquals("春眠不觉晓", parsed.author)
        assertEquals("6b2def17000000000401a095", parsed.noteId)
        assertEquals(listOf("#推特体", "#搞笑"), parsed.tags)
        assertEquals("正文内容在这里", parsed.body)
        assertEquals("我们一起聊聊这篇吧。", parsed.prompt)
        assertEquals("小红书 · 看你不是默认字体我都懒得理你", gongduShareSummary(raw))
    }
}
