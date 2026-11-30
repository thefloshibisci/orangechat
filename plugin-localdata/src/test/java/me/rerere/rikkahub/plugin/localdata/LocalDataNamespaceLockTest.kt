package me.rerere.rikkahub.plugin.localdata

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
