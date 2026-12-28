package me.rerere.rikkahub.plugin.localdata

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE)
class LocalDataNamespaceLockTest {
    @Test
    fun `separate sessions for one plugin namespace cannot mutate together`() {
        val active = AtomicInteger()
        val maximumActive = AtomicInteger()
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondAttempting = CountDownLatch(1)
        val secondEntered = CountDownLatch(1)

        val first = thread {
            LocalDataNamespaceLock.withLock("local-moments") {
                maximumActive.updateAndGet { maxOf(it, active.incrementAndGet()) }
                firstEntered.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
                active.decrementAndGet()
            }
        }
        assertTrue(firstEntered.await(5, TimeUnit.SECONDS))

        val second = thread {
            secondAttempting.countDown()
            LocalDataNamespaceLock.withLock("local-moments") {
                maximumActive.updateAndGet { maxOf(it, active.incrementAndGet()) }
                secondEntered.countDown()
                active.decrementAndGet()
            }
        }
        try {
            assertTrue(secondAttempting.await(5, TimeUnit.SECONDS))
            assertFalse(secondEntered.await(100, TimeUnit.MILLISECONDS))
            releaseFirst.countDown()
            assertTrue(secondEntered.await(5, TimeUnit.SECONDS))
            first.join(5_000)
            second.join(5_000)
            assertEquals(1, maximumActive.get())
        } finally {
            releaseFirst.countDown()
            first.join(5_000)
            second.join(5_000)
        }
    }

    @Test
    fun `databaseReadAndWriteWaitForNamespaceLock`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val database = LocalDataDatabase(context, "local-moments-lock-test")
        val lockHeld = CountDownLatch(1)
        val releaseLock = CountDownLatch(1)
        val readEntered = CountDownLatch(1)
        val writeEntered = CountDownLatch(1)

        val holder = thread {
            LocalDataNamespaceLock.withLock(database.pluginId) {
                lockHeld.countDown()
                releaseLock.await(5, TimeUnit.SECONDS)
            }
        }
        assertTrue(lockHeld.await(5, TimeUnit.SECONDS))

        val reader = thread {
            database.read { db ->
                readEntered.countDown()
                db.rawQuery("SELECT COUNT(*) FROM meta", emptyArray()).use { it.moveToFirst() }
            }
        }
        val writer = thread {
            database.transaction {
                writeEntered.countDown()
            }
        }
        try {
            assertFalse(readEntered.await(100, TimeUnit.MILLISECONDS))
            assertFalse(writeEntered.await(100, TimeUnit.MILLISECONDS))
            releaseLock.countDown()
            assertTrue(readEntered.await(5, TimeUnit.SECONDS))
            assertTrue(writeEntered.await(5, TimeUnit.SECONDS))
            holder.join(5_000)
            reader.join(5_000)
            writer.join(5_000)
        } finally {
            releaseLock.countDown()
            holder.join(5_000)
            reader.join(5_000)
            writer.join(5_000)
            database.close()
        }
    }
}
