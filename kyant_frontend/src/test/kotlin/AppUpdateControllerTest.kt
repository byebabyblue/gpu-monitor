import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppUpdateControllerTest {
    @Test
    fun failedCheckShowsOnlySafeDetailsAndClearsOldRelease() = runBlocking {
        val directory = Files.createTempDirectory("xerver-failed-check").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var failure: Exception = UpdateCheckFailure("GitHub 接口请求受限，发布页连接超时")
            val controller = AppUpdateController(scope, directory.resolve("config.json"), { Result.failure(failure) })
            controller.release = UpdateChecker.releaseFromLatestLocation("$GpuMonitorReleasesUrl/tag/v99.0.0")
            controller.check(true)
            withTimeout(5000) { while (controller.busy) delay(10) }
            assertEquals(null, controller.release)
            assertEquals("检查失败 · GitHub 接口请求受限，发布页连接超时", controller.message)
            failure = IllegalStateException("private network details")
            controller.check(true)
            withTimeout(5000) { while (controller.busy) delay(10) }
            assertEquals("检查失败 · 请检查网络后重试", controller.message)
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test
    fun manualChecksShareOneRequestAndNeverScheduleOnStartup() = runBlocking {
        val directory = Files.createTempDirectory("xerver-application-update").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        try {
            val config = directory.resolve("config.json").apply {
                writeText("""{"ui":{"update_check_interval_hours":168}}""")
            }
            val now = AtomicLong(1_800_000_000_000L)
            val calls = AtomicInteger()
            val release = UpdateChecker.releaseFromLatestLocation("$GpuMonitorReleasesUrl/tag/v99.0.0")
            val controller = AppUpdateController(scope, config, {
                calls.incrementAndGet()
                started.countDown()
                check(finish.await(5, TimeUnit.SECONDS))
                Result.success(release)
            }, now::get)
            assertEquals(0, calls.get())
            controller.check(true)
            assertTrue(started.await(5, TimeUnit.SECONDS))
            // Recreated windows continue to use this same application controller.
            controller.check(true)
            controller.check(true)
            assertEquals(1, calls.get())
            finish.countDown()
            withTimeout(5000) { while (controller.busy) delay(10) }
            now.addAndGet(12 * 3_600_000L)
            controller.check(true)
            withTimeout(5000) { while (controller.busy) delay(10) }
            assertEquals(2, calls.get())
            val restarted = AppUpdateController(scope, config, { error("deadline should persist") }, now::get)
            assertEquals("", restarted.message)
            assertEquals(now.get(), restarted.lastAttemptMillis)
        } finally {
            finish.countDown()
            scope.cancel()
            directory.deleteRecursively()
        }
    }
}
