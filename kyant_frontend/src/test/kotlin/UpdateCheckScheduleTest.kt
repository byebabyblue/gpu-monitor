import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class UpdateCheckScheduleTest {
    @Test
    fun manualCheckTimesPersistAcrossRestarts() {
        val directory = Files.createTempDirectory("xerver-update-state").toFile()
        try {
            val file = directory.resolve("update.timestamp")
            val state = UpdateCheckSchedule(file)
            assertEquals(0L, state.lastAttemptMillis())
            state.recordAttempt(10000L).getOrThrow()
            assertEquals(10000L, UpdateCheckSchedule(file).lastAttemptMillis())
        } finally { directory.deleteRecursively() }
    }

    @Test
    fun fallbackAcceptsOnlyStableVersionsFromThisRepository() {
        assertTrue(UpdateChecker.releaseFromLatestLocation("/byebabyblue/gpu-monitor/releases/tag/v99.0.0").updateAvailable)
        assertFailsWith<IllegalArgumentException> { UpdateChecker.releaseFromLatestLocation("https://evil.example/releases/tag/v99.0.0") }
        assertFailsWith<IllegalArgumentException> { UpdateChecker.releaseFromLatestLocation("https://github.com/other/project/releases/tag/v99.0.0") }
        assertFailsWith<IllegalArgumentException> { UpdateChecker.releaseFromLatestLocation("$GpuMonitorReleasesUrl/tag/v99.0.0-beta") }
    }
}
