import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateLookupTest {
    private val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("proxy.invalid", 8080))
    private val direct = Proxy.NO_PROXY
    private val release = UpdateChecker.releaseFromLatestLocation("$GpuMonitorReleasesUrl/tag/v99.0.0")
    private val calls = mutableListOf<Pair<UpdateSource, Proxy>>()
    private val messages = mutableListOf<String>()
    private var now = 10_000L
    private var pauses = 0

    private fun lookup(
        proxies: (java.net.URI) -> List<Proxy> = { listOf(proxy) },
        request: (UpdateSource, Proxy) -> GpuMonitorRelease,
    ) = UpdateLookup(
        request = { source, route ->
            calls += source to route
            request(source, route)
        },
        selectProxies = proxies, clock = { now }, pause = { pauses++ }, log = { messages += it },
    )

    @Test
    fun directSuccessNeverConsultsProxyOrPage() {
        val checker = lookup({ error("Unexpected proxy lookup") }) { _, _ -> release }
        assertEquals(release, checker.fetch().getOrThrow())
        assertEquals(listOf(UpdateSource.API to direct), calls)
        assertEquals(1, messages.size)
        assertEquals(0, pauses)
    }

    @Test
    fun failedConnectionUsesTheProxyForThatHostOnce() {
        val checker = lookup({ uri ->
            assertEquals("api.github.com", uri.host)
            listOf(direct, proxy, proxy)
        }) { _, route ->
            if (route == direct) throw SocketTimeoutException()
            release
        }
        assertEquals(release, checker.fetch().getOrThrow())
        assertEquals(listOf(UpdateSource.API to direct, UpdateSource.API to proxy), calls)
    }

    @Test
    fun limitedApiUsesPublicPageUntilResetAndDoesNotChangeIpToRetryApi() {
        val checker = lookup { source, _ ->
            if (source == UpdateSource.API && now < 30_000) throw UpdateHttpError(403, "0", "30")
            release
        }
        repeat(2) { assertEquals(release, checker.fetch().getOrThrow()) }
        now = 30_000
        assertEquals(release, checker.fetch().getOrThrow())
        assertEquals(listOf(UpdateSource.API to direct, UpdateSource.PAGE to proxy,
            UpdateSource.PAGE to proxy, UpdateSource.API to direct), calls)
        assertTrue(messages.first().contains("请求受限（HTTP 403）"))
    }

    @Test
    fun limitedPageAndApiRespectRetryAfter() {
        val checker = lookup { _, _ -> throw UpdateHttpError(429, retryAfterSeconds = "4") }
        assertTrue(checker.fetch().isFailure)
        now += 3_999
        assertTrue(checker.fetch().isFailure)
        assertEquals(2, calls.size)
        now++
        assertTrue(checker.fetch().isFailure)
        assertEquals(4, calls.size)
        assertEquals(0, pauses)
    }

    @Test
    fun brokenProxyOnPublicPageFallsBackToDirect() {
        val checker = lookup({ uri -> if (uri.host == "github.com") listOf(proxy) else listOf(direct) }) { source, route ->
            if (source == UpdateSource.API) throw UnknownHostException()
            if (route == proxy) throw UpdateHttpError(407)
            release
        }
        assertEquals(release, checker.fetch().getOrThrow())
        assertEquals(listOf(UpdateSource.API to direct, UpdateSource.PAGE to proxy, UpdateSource.PAGE to direct), calls)
    }

    @Test
    fun noProxyMakesOnlyOneDelayedPageRetryOnTransientError() {
        val checker = lookup({ listOf(direct) }) { source, _ ->
            if (source == UpdateSource.API) throw UpdateHttpError(403)
            if (pauses == 0) throw ConnectException()
            release
        }
        assertEquals(release, checker.fetch().getOrThrow())
        assertEquals(listOf(UpdateSource.API to direct, UpdateSource.PAGE to direct, UpdateSource.PAGE to direct), calls)
        assertEquals(1, pauses)
    }

    @Test
    fun brokenProxyConfigurationAndInvalidRedirectDoNotLoopOrExposeDetails() {
        val checker = lookup({ error("private proxy") }) { source, _ ->
            if (source == UpdateSource.API) throw UnknownHostException("private DNS")
            UpdateChecker.releaseFromLatestLocation("https://private.invalid/user")
        }
        val problem = assertIs<UpdateCheckFailure>(checker.fetch().exceptionOrNull())
        assertEquals("GitHub 接口域名解析失败，发布页返回的版本信息无效", problem.message)
        assertFalse(messages.any { it.contains("private") })
        assertEquals(2, calls.size)
        assertEquals(0, pauses)
    }

    @Test
    fun totalFailureIsBoundedAndRedacted() {
        val checker = lookup { source, _ ->
            if (source == UpdateSource.API) throw ConnectException("private API details")
            throw SocketTimeoutException("private page details")
        }
        val problem = assertIs<UpdateCheckFailure>(checker.fetch().exceptionOrNull())
        assertEquals("GitHub 接口无法连接，发布页连接超时", problem.message)
        assertFalse(messages.any { it.contains("private") })
        assertEquals(listOf(UpdateSource.API to direct, UpdateSource.API to proxy,
            UpdateSource.PAGE to proxy, UpdateSource.PAGE to direct), calls)
        assertEquals(0, pauses)
    }

    @Test
    fun onlyAcceptStableVersionsAndInstallerInThisRepositoryAndTag() {
        val installer = "$GpuMonitorReleasesUrl/download/v99.0.0/Xerver-99.0.0.exe"
        fun parse(url: String) = UpdateChecker.releaseFromApi(
            """{"tag_name":"v99.0.0","name":null,"html_url":"https://invalid.example/",
                "assets":[{"browser_download_url":"$url"}]}""",
        )
        val actual = parse(installer)
        assertEquals(installer, actual.installerUrl)
        assertEquals(release.pageUrl, actual.pageUrl)
        assertTrue(actual.updateAvailable)
        assertNull(parse(installer.replace("github.com", "example.com")).installerUrl)
        assertNull(parse(installer.replace("v99.", "v98.")).installerUrl)
        assertNull(parse("$installer/../other.exe").installerUrl)
        assertFailsWith<IllegalArgumentException> { UpdateChecker.releaseFromApi("""{"tag_name":"v99.0.0-beta"}""") }
    }

    @Test
    fun liveReleaseAndPublicPageWhenRequested() {
        if (System.getenv("XERVER_LIVE_UPDATE_CHECK") != "1") return
        // Simulate an unavailable API, but exercise the actual release page and JVM proxy settings.
        val checker = UpdateLookup(request = { source, route ->
            if (source == UpdateSource.API) throw UpdateHttpError(429)
            UpdateChecker.request(source, route)
        }, log = {})
        val actual = checker.fetch().getOrThrow()
        assertTrue(actual.tagName.matches(Regex("""v?\d+\.\d+\.\d+""")))
        assertTrue(actual.pageUrl.startsWith("$GpuMonitorReleasesUrl/tag/"))
        assertNull(actual.installerUrl)
    }
}
