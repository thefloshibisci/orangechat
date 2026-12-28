package me.rerere.rikkahub.data.ai.tools.local

import android.app.Application
import android.content.ComponentName
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import me.rerere.rikkahub.service.GestureQueue
import me.rerere.rikkahub.service.traverseTree
import me.rerere.rikkahub.service.useNode
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class GestureQueueTest {
    @Test fun cancelledWaiterCannotAdvanceOrBlockTheQueue() = runTest {
        val queue = GestureQueue()
        lateinit var finishFirst: (Boolean) -> Unit
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(50) { onComplete -> finishFirst = onComplete; true }
        }
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { queue.run(50) { error("cancelled") } }
        waiter.cancelAndJoin()
        val last = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(50) { onComplete -> onComplete(true); true }
        }
        assertFalse(last.isCompleted)
        finishFirst(true)
        assertTrue(first.await())
        assertTrue(last.await())
    }

    @Test fun cancelledInFlightGestureDelaysNextDispatchUntilCompleted() = runTest {
        val queue = GestureQueue()
        lateinit var finishFirst: (Boolean) -> Unit
        var secondStarted = false
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(500) { onComplete -> finishFirst = onComplete; true }
        }
        first.cancelAndJoin()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            queue.run(50) { onComplete ->
                secondStarted = true
                onComplete(true)
                true
            }
        }
        assertFalse(secondStarted)
        finishFirst(true)
        assertTrue(second.await())
        assertTrue(secondStarted)
    }

    @Test fun timeoutIncludesGestureDurationAndReleasesQueue() = runTest {
        val queue = GestureQueue()
        assertTrue(queue.run(5_000) { onComplete ->
            launch { delay(5_500); onComplete(true) }
            true
        })
        assertFalse(queue.run(50) { onComplete ->
            launch { delay(3_000); onComplete(true) }
            true
        })
        assertTrue(queue.run(50) { onComplete -> onComplete(true); true })
    }

    @Test fun connectionRequiresBothPermissionAndBinding() {
        assertEquals(AccessibilityStatus.DISABLED, accessibilityStatus(false, true))
        assertEquals(AccessibilityStatus.DISABLED, accessibilityStatus(false, false))
        assertEquals(AccessibilityStatus.ENABLED_NOT_CONNECTED, accessibilityStatus(true, false))
        assertEquals(AccessibilityStatus.CONNECTED, accessibilityStatus(true, true))
    }

    @Test fun selectorsAreExactUnlessExplicitlyRelaxed() {
        assertTrue(matchesSelector("abc", "abc", true))
        assertFalse(matchesSelector("abc", "bc", true))
        assertTrue(matchesSelector("abc", "bc", false))
        assertFalse(matchesSelector(null, "", false))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@Suppress("DEPRECATION")
class AccessibilitySafetyTest {
    @Test fun flattenedComponentsRequireAnExactMatch() {
        val expected = ComponentName("test.app", "test.app.Reader")
        assertTrue(containsComponent("bad:test.app/.Reader", expected))
        assertTrue(containsComponent("test.app/test.app.Reader", expected))
        assertFalse(containsComponent("test.app/.ReaderExtra:other/.Reader", expected))
    }

    @Test fun displayEdgesAreExclusive() {
        val bounds = Rect(0, 0, 300, 500)
        assertNull(bounds.coordinateError(0.0 to 0.0, 299.0 to 499.0))
        assertNotNull(bounds.coordinateError(300.0 to 100.0))
        assertNotNull(bounds.coordinateError(-1.0 to 0.0))
        assertNotNull(bounds.coordinateError(10.0 to 500.0))
    }

    private fun node(label: String) = AccessibilityNodeInfo.obtain().apply {
        isVisibleToUser = true
        text = label
    }

    @Test fun verboseTraversalPrunesPasswordAndHiddenSubtrees() = runBlocking {
        node("root").useNode { root ->
            val password = node("secret").apply { isPassword = true }
            val hidden = node("hidden").apply { isVisibleToUser = false }
            shadowOf(password).addChild(node("secret child"))
            shadowOf(root).addChild(password)
            shadowOf(root).addChild(hidden)
            shadowOf(root).addChild(node("public"))
            assertTrue(nodeToJson(password, 1, 1).isEmpty())
            assertTrue(nodeToJson(hidden, 1, 2).isEmpty())
            val labels = mutableListOf<String>()
            traverseTree(root, 20) { n, _, _ -> labels.add(n.text.toString()) }
            assertEquals(listOf("root", "public"), labels)
        }
    }

    @Test fun textAndAggregateOutputHaveSeparateLimits() {
        node("x".repeat(5000)).useNode { node ->
            val summary = nodeToJson(node, 1, 1)
            assertEquals(512, summary.getValue("text").toString().trim('"').length)
            val output = NodeOutput()
            repeat(500) { output.add(summary) }
            assertTrue(output.nodes.size in 1..499)
            assertTrue(output.nodes.sumOf { it.toString().length + 1 } <= 128_000)
        }
    }

    @Test fun visitDepthOutputAndTimeLimitsAreIndependent() = runBlocking {
        node("root").useNode { root ->
            shadowOf(root).addChild(node("child"))
            val visits = traverseTree(root, 8, maxVisits = 1, filter = { _, _ -> false }) { _, _, _ -> true }
            assertEquals(1, visits.seen)
            assertTrue(visits.truncated)
            assertEquals(0, visits.emitted)
            assertEquals(1, traverseTree(root, 8, maxDepth = 0) { _, _, _ -> true }.seen)
            assertEquals(1, traverseTree(root, 1) { _, _, _ -> true }.seen)
            assertEquals(0, traverseTree(root, 8, budgetMs = 0) { _, _, _ -> true }.seen)
            assertEquals(1, traverseTree(root, 8) { _, _, _ -> false }.seen)
        }
    }
}
