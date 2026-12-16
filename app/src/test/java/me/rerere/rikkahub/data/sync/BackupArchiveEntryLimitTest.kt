/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.sync

import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveEntryLimitTest {
    @Test
    fun ignoredEntryIsStoppedAtTheRemainingArchiveBudget() = runBlocking {
        val input = ByteArrayInputStream(ByteArray(64 * 1024))

        val failure = runCatching { discardArchiveEntry(input, 16) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(64 * 1024 - 17, input.available())
    }

    @Test
    fun ignoredEntryAtTheLimitIsFullyConsumed() = runBlocking {
        val input = ByteArrayInputStream(ByteArray(16))

        assertEquals(16L, discardArchiveEntry(input, 16))
        assertEquals(0, input.available())
    }
}
