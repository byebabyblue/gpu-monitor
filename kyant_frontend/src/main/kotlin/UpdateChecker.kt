import com.google.gson.JsonParser
import java.awt.Desktop
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI

internal const val GpuMonitorVersion = "1.3.3"
internal const val GpuMonitorRepositoryUrl = "https://github.com/byebabyblue/gpu-monitor"
internal const val GpuMonitorReleasesUrl = "$GpuMonitorRepositoryUrl/releases"

private val StableTag = Regex("""[vV]?\d+(?:\.\d+){1,3}""")

internal data class GpuMonitorRelease(
    val tagName: String,
    val displayName: String,
    val pageUrl: String,
    val installerUrl: String?,
    val notes: String,
    val updateAvailable: Boolean,
)

internal object UpdateChecker {
    private val lookup = UpdateLookup(::request)

    fun fetchLatest(): Result<GpuMonitorRelease> = lookup.fetch()

    internal fun request(source: UpdateSource, route: Proxy): GpuMonitorRelease {
        val connection = source.uri.toURL().openConnection(route) as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.setRequestProperty("User-Agent", "Xerver/$GpuMonitorVersion")
            if (source == UpdateSource.API) {
                connection.setRequestProperty("Accept", "application/vnd.github+json")
            } else {
                connection.requestMethod = "HEAD"
            }

            val status = connection.responseCode
            if (source == UpdateSource.PAGE && status in listOf(301, 302, 303, 307, 308)) {
                return releaseFromLatestLocation(connection.getHeaderField("Location").orEmpty())
            }
            if (source == UpdateSource.API && status == 200) {
                val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                return releaseFromApi(response)
            }
            throw UpdateHttpError(
                status,
                connection.getHeaderField("X-RateLimit-Remaining"),
                connection.getHeaderField("X-RateLimit-Reset"),
                connection.getHeaderField("Retry-After"),
            )
        } finally {
            connection.disconnect()
        }
    }

    internal fun releaseFromLatestLocation(location: String): GpuMonitorRelease {
        val uri = UpdateSource.PAGE.uri.resolve(location)
        val prefix = "/byebabyblue/gpu-monitor/releases/tag/"
        require(uri.scheme == "https" && uri.host == "github.com" && uri.userInfo == null &&
            uri.port == -1 && uri.query == null && uri.fragment == null && uri.rawPath.startsWith(prefix)) {
            "更新服务返回了无效地址"
        }
        val tag = uri.rawPath.removePrefix(prefix)
        require(StableTag.matches(tag)) { "更新服务返回了无效版本" }
        return GpuMonitorRelease(tag, "Xerver $tag", uri.toString(), null,
            "更新内容请查看发布页面。", compareVersions(tag, GpuMonitorVersion) > 0)
    }

    internal fun releaseFromApi(response: String): GpuMonitorRelease {
        val json = JsonParser.parseString(response).asJsonObject
        val tag = json.get("tag_name")?.asString?.trim().orEmpty()
        require(StableTag.matches(tag)) { "更新服务返回了无效版本" }
        val displayName = json.get("name")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty().ifBlank { tag }
        val notes = plainTextReleaseNotes(json.get("body")?.takeUnless { it.isJsonNull }?.asString.orEmpty())
        val installerUrl = json.getAsJsonArray("assets")
            ?.asSequence()
            ?.filter { it.isJsonObject }
            ?.mapNotNull { it.asJsonObject.get("browser_download_url")?.takeIf { url -> url.isJsonPrimitive }?.asString }
            ?.firstOrNull { url ->
                val prefix = "$GpuMonitorReleasesUrl/download/$tag/"
                url.startsWith(prefix) && Regex("""(?i)[a-z0-9_.-]+\.exe""").matches(url.removePrefix(prefix))
            }

        return GpuMonitorRelease(tag, displayName, "$GpuMonitorReleasesUrl/tag/$tag", installerUrl,
            notes, compareVersions(tag, GpuMonitorVersion) > 0)
    }

    fun openInBrowser(url: String): Result<Unit> = runCatching {
        val uri = URI.create(url)
        val host = uri.host?.lowercase().orEmpty()
        require(uri.scheme == "https" && (host == "github.com" || host.endsWith(".github.com"))) {
            "更新地址不是受信任的 GitHub 链接"
        }
        check(Desktop.isDesktopSupported()) { "当前系统无法打开浏览器" }
        Desktop.getDesktop().browse(uri)
    }

    internal fun compareVersions(left: String, right: String): Int {
        val leftParts = versionParts(left)
        val rightParts = versionParts(right)
        val length = maxOf(leftParts.size, rightParts.size, 3)
        for (index in 0 until length) {
            val comparison = (leftParts.getOrElse(index) { 0 }).compareTo(rightParts.getOrElse(index) { 0 })
            if (comparison != 0) return comparison
        }
        return 0
    }

    internal fun plainTextReleaseNotes(markdown: String): String {
        val image = Regex("!\\[([^]]*)]\\([^)]+\\)")
        val link = Regex("\\[([^]]+)]\\([^)]+\\)")
        val heading = Regex("^\\s{0,3}#{1,6}\\s*")
        val quote = Regex("^\\s*>+\\s*")
        val bullet = Regex("^\\s*[-+*]\\s+")
        val numbered = Regex("^\\s*\\d+[.)]\\s+")
        val html = Regex("<[^>]+>")
        val horizontalRule = Regex("^\\s*([-*_])(?:\\s*\\1){2,}\\s*$")

        return markdown.lineSequence()
            .map { source ->
                if (horizontalRule.matches(source)) return@map ""
                source
                    .replace(image) { match -> match.groupValues[1] }
                    .replace(link) { match -> match.groupValues[1] }
                    .replace(heading, "")
                    .replace(quote, "")
                    .replace(bullet, "• ")
                    .replace(numbered, "• ")
                    .replace(html, "")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .trimEnd()
            }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun versionParts(value: String): List<Int> = value
        .trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .substringBefore('+')
        .split('.')
        .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
}
