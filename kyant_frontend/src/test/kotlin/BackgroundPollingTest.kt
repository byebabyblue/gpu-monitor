import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.google.gson.JsonParser
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackgroundPollingTest {
    @Test
    fun hidingAndMinimizingCancelPollingWithoutAFrameAndRestoreRefreshesImmediately() = runBlocking {
        val shown = mutableStateOf(true)
        val minimized = mutableStateOf(false)
        val events = Channel<String>(Channel.UNLIMITED)
        val job = launch {
            whileDashboardVisible({ shown.value && !minimized.value }) {
                events.trySend("start")
                try {
                    awaitCancellation()
                } finally {
                    events.trySend("stop")
                }
            }
        }
        try {
            withTimeout(5_000) {
                assertEquals("start", events.receive())
                Snapshot.withMutableSnapshot { minimized.value = true }
                assertEquals("stop", events.receive())
                Snapshot.withMutableSnapshot { minimized.value = false }
                assertEquals("start", events.receive())
                Snapshot.withMutableSnapshot { shown.value = false }
                assertEquals("stop", events.receive())
                Snapshot.withMutableSnapshot { shown.value = true }
                assertEquals("start", events.receive())
            }
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun historyRetriesTransientErrorsAndCoalescesUpdatesBySampleTime() = runBlocking {
        val sample = mutableStateOf("a")
        val calls = Channel<String>(Channel.UNLIMITED)
        var count = 0
        val job = launch {
            observeGpuHistory({ sample.value }, intervalMillis = 10) {
                calls.trySend(sample.value)
                ++count > 1
            }
        }
        try {
            withTimeout(6_000) {
                assertEquals("a", calls.receive())
                assertEquals("a", calls.receive())
                Snapshot.withMutableSnapshot { sample.value = "b" }
                Snapshot.withMutableSnapshot { sample.value = "c" }
                assertEquals("c", calls.receive())
                assertEquals(3, count)
            }
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun compactIdleViewAndLegacyResponsesHaveTheSameQueueRules() {
        val stamp = LocalDateTime.of(2026, 10, 15, 11, 10, 5)
        val now = stamp.atZone(ZoneId.systemDefault()).toEpochSecond()
        fun read(queue: String) = readIdleSamples(JsonParser.parseString(
            """{"node":{"connected":true,"last_update":"$stamp",$queue,
               "gpus":[{"index":0,"util_percent":0,"memory_used_mib":10,"memory_total_mib":8192}]}}"""
        ).asJsonObject, now)
        val legacy = read(""""queued_tasks":[{}]""")
        assertEquals(1, legacy.single().queued)
        assertEquals(legacy, read(""""queued_count":1"""))
        assertEquals(0, read(""""queued_count":0""").single().queued)
        for (bad in listOf("-1", "0.2", "null", "\"0\"", "true", "5000000000")) {
            assertTrue(read(""""queued_count":$bad""").isEmpty(), "invalid queue count $bad")
        }
    }
}
