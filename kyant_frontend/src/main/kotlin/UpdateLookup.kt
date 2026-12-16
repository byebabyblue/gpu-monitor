import java.io.IOException
import java.net.ConnectException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal enum class UpdateSource(val label: String, val uri: URI) {
    API("GitHub 接口", URI.create("https://api.github.com/repos/byebabyblue/gpu-monitor/releases/latest")),
    PAGE("发布页", URI.create("$GpuMonitorReleasesUrl/latest")),
}

internal class UpdateHttpError(
    val status: Int,
    remaining: String? = null,
    resetSeconds: String? = null,
    retryAfterSeconds: String? = null,
) : IOException("HTTP $status") {
    private val waitSeconds = retryAfterSeconds?.toLongOrNull()?.takeIf { it > 0 }
    val rateLimited = status == 429 || (status == 403 && (remaining == "0" || waitSeconds != null))
    private val reset = resetSeconds?.toLongOrNull()?.takeIf { remaining == "0" }

    fun retryAt(now: Long): Long? {
        if (!rateLimited && waitSeconds == null) return null
        val until = maxOf((reset ?: 0) * 1000, now + (waitSeconds ?: 0) * 1000)
        return if (until > now) until else now + 60_000
    }
}

/** Only fixed descriptions and HTTP status codes reach the UI or the log. */
internal class UpdateCheckFailure(summary: String) : IOException(summary)

private fun Exception.description(): String = when (this) {
    is UpdateHttpError -> when {
        rateLimited -> "请求受限（HTTP $status）"
        status == 407 -> "代理需要认证"
        else -> "返回 HTTP $status"
    }
    is UnknownHostException -> "域名解析失败"
    is SocketTimeoutException -> "连接超时"
    is ConnectException -> "无法连接"
    is SSLException -> "安全连接失败"
    is IOException -> "网络连接中断"
    else -> "返回的版本信息无效"
}

private fun Exception.canTryAnotherRoute(): Boolean = when (this) {
    is UpdateHttpError -> status == 407 || status == 408 || status in 500..599
    is IOException -> true
    else -> false
}

/** One user request, at most two attempts per source. Never retry a throttled API via another IP. */
internal class UpdateLookup(
    private val request: (UpdateSource, Proxy) -> GpuMonitorRelease,
    private val selectProxies: (URI) -> List<Proxy> = { ProxySelector.getDefault()?.select(it).orEmpty() },
    private val clock: () -> Long = System::currentTimeMillis,
    private val pause: () -> Unit = { Thread.sleep(300) },
    private val log: (String) -> Unit = StartupDiagnostics::log,
) {
    // AppUpdateController serializes requests. No timers or background polling.
    private val retryAfter = mutableMapOf<UpdateSource, Long>()

    fun fetch(): Result<GpuMonitorRelease> = runCatching {
        val problems = mutableListOf<String>()
        for (source in UpdateSource.entries) {
            if (clock() < (retryAfter[source] ?: 0L)) {
                problems += "${source.label}暂时限流"
                continue
            }
            var reason = ""
            for (route in routes(source)) {
                val path = if (route == Proxy.NO_PROXY) "直连" else "系统代理"
                try {
                    val release = request(source, route)
                    log("检查更新 · ${source.label} · $path · 成功")
                    return@runCatching release
                } catch (error: Exception) {
                    reason = error.description()
                    log("检查更新 · ${source.label} · $path · $reason")
                    val until = (error as? UpdateHttpError)?.retryAt(clock())
                    if (until != null) retryAfter[source] = until
                    if (until != null || !error.canTryAnotherRoute()) break
                }
            }
            problems += "${source.label}$reason"
        }
        throw UpdateCheckFailure(problems.joinToString("，"))
    }

    // Resolve proxies lazily, separately for each host (including PAC rules).
    private fun routes(source: UpdateSource): Sequence<Proxy> = sequence {
        if (source == UpdateSource.API) yield(Proxy.NO_PROXY)
        val proxy = try {
            selectProxies(source.uri).firstOrNull { it.type() != Proxy.Type.DIRECT }
        } catch (_: RuntimeException) {
            log("检查更新 · 读取系统代理失败")
            null
        }
        if (proxy != null) yield(proxy)
        if (source == UpdateSource.PAGE) {
            yield(Proxy.NO_PROXY)
            if (proxy == null) {
                pause()
                yield(Proxy.NO_PROXY)
            }
        }
    }
}
