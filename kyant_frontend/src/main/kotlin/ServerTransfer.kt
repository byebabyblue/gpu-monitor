import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class SshAddress(val host: String, val port: Int, val user: String, val key: String = "")

/** Parses connection data only; it never invokes a shell or runs the pasted command. */
internal fun parseSshAddress(text: String): SshAddress {
    val tokens = Regex("""("[^"]*"|'[^']*'|[^\s]+)""").findAll(text.trim())
        .map { it.value.removeSurrounding(34.toChar().toString()).removeSurrounding("'") }.toList()
    require(tokens.isNotEmpty()) { "请粘贴 SSH 连接地址" }
    var user = ""
    var key = ""
    var hostPart = ""
    var port = 22
    var explicitPort = false
    var i = if (tokens[0].equals("ssh", true) || tokens[0].equals("ssh.exe", true)) 1 else 0
    while (i < tokens.size) {
        val value = tokens[i++]
        when {
            value in listOf("-p", "-l", "-i") -> {
                require(i < tokens.size) { "SSH 选项后缺少参数" }
                val arg = tokens[i++]
                when (value) {
                    "-p" -> { port = arg.toIntOrNull() ?: error("SSH 端口不是数字"); explicitPort = true }
                    "-l" -> user = arg
                    "-i" -> key = arg
                }
            }
            value.startsWith("-p") -> { port = value.drop(2).toIntOrNull() ?: error("SSH 端口不是数字"); explicitPort = true }
            value.startsWith("-") -> error("仅支持 SSH 地址及 -p、-l、-i 选项")
            hostPart.isEmpty() -> hostPart = value
            else -> error("请仅粘贴 SSH 连接信息，不要附带远程命令")
        }
    }
    if ("@" in hostPart) {
        val username = hostPart.substringBeforeLast("@")
        require(user.isEmpty() || user == username) { "SSH 用户名不一致" }
        user = username
        hostPart = hostPart.substringAfterLast("@")
    }
    if (hostPart.startsWith("[")) {
        val end = hostPart.indexOf(']')
        require(end > 1) { "IPv6 地址格式不正确" }
        val suffix = hostPart.substring(end + 1)
        if (suffix.isNotEmpty()) {
            require(suffix.startsWith(":") && !explicitPort) { "SSH 端口重复或地址格式不正确" }
            port = suffix.drop(1).toIntOrNull() ?: error("SSH 端口不是数字")
        }
        hostPart = hostPart.substring(1, end)
    } else if (hostPart.count { it == ':' } == 1) {
        require(!explicitPort) { "SSH 端口重复，请只写一处" }
        port = hostPart.substringAfter(':').toIntOrNull() ?: error("SSH 端口不是数字")
        hostPart = hostPart.substringBefore(':')
    }
    require(hostPart.isNotBlank() && !hostPart.startsWith("-") && hostPart.none { it.isWhitespace() } &&
        user.isNotBlank() && port in 1..65535) { "请检查用户、主机地址和端口" }
    return SshAddress(hostPart, port, user, key)
}

internal fun serverExportJson(config: JsonObject, includePasswords: Boolean): JsonObject {
    val servers = config.getAsJsonArray("servers") ?: error("配置中没有服务器列表")
    val allowed = listOf("name", "host", "port", "user", "disk_path", "key") +
        if (includePasswords) listOf("password", "passphrase") else emptyList()
    val list = JsonArray()
    servers.forEach { entry ->
        require(entry.isJsonObject) { "服务器配置格式不正确" }
        list.add(JsonObject().apply {
            for (field in allowed) entry.asJsonObject.get(field)?.let { add(field, it.deepCopy()) }
        })
    }
    return JsonObject().apply {
        addProperty("format", "xerver-servers")
        addProperty("version", 1)
        add("servers", list)
    }
}

internal object ServerTransfer {
    fun read(file: File): JsonObject {
        require(file.length() in 1..900_000L) { "配置文件为空或超过 900 KB" }
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8).removePrefix("﻿"))
        val servers = if (root.isJsonArray) root else root.takeIf { it.isJsonObject }?.asJsonObject?.get("servers")
        require(servers != null && servers.isJsonArray) { "请选择 Xerver 导出的 JSON，或含 servers 的 config.json" }
        return JsonObject().apply { add("servers", servers) }
    }

    fun export(configFile: File, destination: File, includePasswords: Boolean): Int {
        require(destination.extension.equals("json", true)) { "导出文件名需要以 .json 结尾" }
        val source = configFile.canonicalFile
        val recovery = source.parentFile.resolve("config.backup.json").canonicalFile
        val target = destination.canonicalFile
        require(target != source && target != recovery) { "请选择其他导出路径，不能覆盖正在使用的配置或恢复备份" }
        val root = JsonParser.parseString(configFile.readText(Charsets.UTF_8).removePrefix("﻿")).asJsonObject
        val exported = serverExportJson(root, includePasswords)
        val temp = Files.createTempFile(destination.absoluteFile.parentFile.toPath(), "xerver-export-", ".tmp")
        try {
            Files.writeString(temp, GsonBuilder().setPrettyPrinting().create().toJson(exported))
            Files.move(temp, destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally { Files.deleteIfExists(temp) }
        return exported.getAsJsonArray("servers").size()
    }
}
