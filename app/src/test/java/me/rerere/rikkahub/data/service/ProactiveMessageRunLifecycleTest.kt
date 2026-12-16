/*
 * 西瓜瓣 WatermelonChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.app.Application
import android.app.Service
import android.content.Intent
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class ProactiveMessageRunLifecycleTest {
    @Test
    fun earlyReturningStartLeavesOlderRunAliveAndLastCompletionStopsLatestStart() {
        val controller = Robolectric.buildService(ProactiveMessageTriggerService::class.java).create()
        val service = controller.get()

        try {
            val activeRunCount = AtomicInteger(1)
            setField(service, "activeRunCount", activeRunCount)
            setField(service, "latestStartId", 1)

            val earlyReturnIntent = Intent().putExtra(
                ProactiveMessageTriggerService.EXTRA_DEVICE_EVENT_CONTEXT,
                "legacy-device-event",
            )
            assertEquals(
                Service.START_NOT_STICKY,
                service.onStartCommand(earlyReturnIntent, 0, 2),
            )

            assertEquals("The early-return start must finish only its own run", 1, activeRunCount.get())
            assertFalse("The older run is still active", shadowOf(service).isStoppedBySelf)
            assertEquals(2, getField<Int>(service, "latestStartId"))

            finishRun(service, 1)

            assertEquals(0, activeRunCount.get())
            assertTrue("The final completion must stop the service", shadowOf(service).isStoppedBySelf)
        } finally {
            controller.destroy()
        }
    }

    private fun setField(target: Any, name: String, value: Any) {
        target.javaClass.getDeclaredField(name).apply {
            isAccessible = true
            set(target, value)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> getField(target: Any, name: String): T =
        target.javaClass.getDeclaredField(name).let { field ->
            field.isAccessible = true
            field.get(target) as T
        }

    private fun finishRun(service: ProactiveMessageTriggerService, startId: Int) {
        service.javaClass.getDeclaredMethod("finishRun", Int::class.javaPrimitiveType!!).apply {
            isAccessible = true
            invoke(service, startId)
        }
    }
}
