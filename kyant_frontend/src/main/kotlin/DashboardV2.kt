import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Icon
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class V2Tab(
    val label: String,
    val subtitle: String,
    val key: String,
    val icon: ImageVector,
) {
    Home("仪表盘", "全局状态与需要关注的节点", "home", Icons.Rounded.Home),
    Overview("服务器", "处理器、内存、磁盘与显卡", "overview", Icons.Rounded.Dashboard),
    Gpu("显卡监控", "设备历史曲线与每小时负载", "gpu", Icons.Rounded.Memory),
    Node("节点详情", "挂载硬盘与运行命令", "node", Icons.Rounded.Storage),
    Settings("设置", "连接、刷新、外观与启动行为", "settings", Icons.Rounded.Settings),
    ;

    companion object {
        fun fromKey(key: String): V2Tab = entries.firstOrNull { it.key == key.lowercase() } ?: Home
    }
}

private val V2FontScaleOptions = listOf(1.08, 1.215, 1.35, 1.485, 1.62, 1.8225)
private val V2BlurLevelLabels = listOf("关闭", "轻度", "中度", "重度")
internal val V2TrayLightweightDelayOptions = listOf(1, 5, 10, 30, 60)
internal val V2TextModeOptions = listOf(
    "system" to "系统",
    "dark" to "浅色",
    "light" to "深色",
)
internal val V2DiskIntervalOptions = listOf(
    10 to "10秒",
    60 to "60秒",
    60 * 60 to "1小时",
    6 * 60 * 60 to "6小时",
    24 * 60 * 60 to "24小时",
)

private const val StartupConfigTimeoutMillis = 12_000L

internal fun normalizeDiskInterval(seconds: Int): Int {
    val positiveSeconds = seconds.coerceAtLeast(1)
    return V2DiskIntervalOptions.minByOrNull { (option, _) ->
        maxOf(option, positiveSeconds).toDouble() / minOf(option, positiveSeconds)
    }?.first ?: 6 * 60 * 60
}

internal fun normalizeTrayLightweightDelayOption(minutes: Int): Int =
    V2TrayLightweightDelayOptions.minByOrNull { kotlin.math.abs(it - minutes) }
        ?: DefaultTrayLightweightDelayMinutes

internal fun dashboardDensity(baseDensity: Density, userFontScale: Double): Density = Density(
    density = baseDensity.density,
    fontScale = baseDensity.fontScale * userFontScale.coerceIn(0.90, 1.85).toFloat(),
)

internal fun isStartupAppearanceReady(
    configLoaded: Boolean,
    configuredWallpaperPath: String,
    readyWallpaperPath: String?,
    minimumDurationElapsed: Boolean,
    systemAppearanceReady: Boolean,
): Boolean = configLoaded &&
    minimumDurationElapsed &&
    systemAppearanceReady &&
    readyWallpaperPath == configuredWallpaperPath

// Observe visibility outside the frame loop. A hidden Compose window can stop
// drawing frames while an already running LaunchedEffect keeps doing I/O.
internal suspend fun whileDashboardVisible(isVisible: () -> Boolean, block: suspend () -> Unit) {
    snapshotFlow(isVisible).collectLatest { visible ->
        if (visible) block()
    }
}

internal suspend fun observeGpuHistory(
    lastUpdate: () -> String,
    intervalMillis: Long,
    fetch: suspend () -> Boolean,
) {
    // The dashboard already receives each server's sample timestamp. Skip
    // unchanged idle samples, coalesce rapid updates and retry transient errors.
    snapshotFlow(lastUpdate).conflate().collect {
        while (!fetch()) delay(intervalMillis)
        delay(2_000L)
    }
}

@Composable
internal fun GpuMonitorDashboardV2(
    updateController: AppUpdateController,
    codexIdleWatch: CodexIdleWatch? = null,
    isDashboardVisible: () -> Boolean,
    showCloseDialog: Boolean,
    onDismissCloseDialog: () -> Unit,
    onTrayLightweightPolicyChanged: (Boolean, Int) -> Unit,
    onBackendRetry: () -> Unit,
    onMinimizeRequest: () -> Unit,
    onExitRequest: () -> Unit,
) {
    val contentBackdrop = rememberLayerBackdrop()
    val navigationBackdrop = rememberLayerBackdrop()
    val scope = rememberCoroutineScope()

    var apiPort by remember { mutableIntStateOf(MonitorClient.initialPort()) }
    var servers by remember { mutableStateOf<List<MonitorServer>>(emptyList()) }
    var selectedServerName by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableStateOf(V2Tab.Home) }
    var config by remember { mutableStateOf(DashboardConfig(PollSettings(apiPort = apiPort))) }
    var apiOnline by remember { mutableStateOf(false) }
    var apiMessage by remember { mutableStateOf("正在连接后端…") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var configTick by remember { mutableIntStateOf(0) }
    var configLoaded by remember { mutableStateOf(false) }
    var configAvailable by remember { mutableStateOf(false) }
    var configGeneration by remember { mutableIntStateOf(0) }
    var defaultPageApplied by remember { mutableStateOf(false) }
    var settingsBusy by remember { mutableStateOf(false) }
    var settingsMessage by remember { mutableStateOf("") }
    var addServerBusy by remember { mutableStateOf(false) }
    var addServerMessage by remember { mutableStateOf("") }
    var pendingDeleteServer by remember { mutableStateOf<String?>(null) }
    var removeServerBusyName by remember { mutableStateOf<String?>(null) }
    var removeServerMessage by remember { mutableStateOf("") }
    val updateBusy = updateController.busy
    val updateMessage = updateController.message
    val updateRelease = updateController.release
    val updateLastAttempt = updateController.lastAttemptMillis
    var hostKeyPrompts by remember { mutableStateOf<List<HostKeyPrompt>>(emptyList()) }
    var hostKeyBusy by remember { mutableStateOf(false) }
    var hostKeyMessage by remember { mutableStateOf("") }
    var saveToast by remember { mutableStateOf("") }
    var startupWallpaperReadyPath by remember { mutableStateOf<String?>(null) }
    var startupMinimumElapsed by remember { mutableStateOf(false) }
    var startupSlowMessageVisible by remember { mutableStateOf(false) }
    var startupError by remember { mutableStateOf("") }
    var startupFinished by remember { mutableStateOf(false) }
    var systemAppsUseLightTheme by remember { mutableStateOf(false) }
    var systemAppearanceLoaded by remember { mutableStateOf(false) }
    var pendingHistoryRangeSave by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(
        config.ui.trayLightweightEnabled,
        config.ui.trayLightweightDelayMinutes,
    ) {
        onTrayLightweightPolicyChanged(
            config.ui.trayLightweightEnabled,
            config.ui.trayLightweightDelayMinutes,
        )
    }

    LaunchedEffect(config.ui.textMode) {
        if (config.ui.textMode == "system") {
            systemAppearanceLoaded = false
            systemAppsUseLightTheme = withContext(Dispatchers.IO) {
                SystemAppearance.appsUseLightTheme()
            }
        }
        systemAppearanceLoaded = true
    }

    LaunchedEffect(apiPort, pendingHistoryRangeSave) {
        val rangeMinutes = pendingHistoryRangeSave ?: return@LaunchedEffect
        delay(120)
        withContext(Dispatchers.IO) {
            MonitorClient.saveGpuHistoryRange(apiPort, rangeMinutes)
        }.onSuccess {
            if (pendingHistoryRangeSave == rangeMinutes) pendingHistoryRangeSave = null
        }.onFailure { error ->
            settingsMessage = "历史范围暂未保存：${error.message ?: "后端未响应"}"
        }
    }

    LaunchedEffect(Unit) {
        delay(700)
        startupMinimumElapsed = true
    }

    LaunchedEffect(Unit) {
        delay(5000)
        startupSlowMessageVisible = true
    }

    LaunchedEffect(
        configLoaded,
        config.ui.wallpaperPath,
        startupWallpaperReadyPath,
        startupMinimumElapsed,
        systemAppearanceLoaded,
    ) {
        if (!startupFinished && isStartupAppearanceReady(
                configLoaded = configLoaded,
                configuredWallpaperPath = config.ui.wallpaperPath,
                readyWallpaperPath = startupWallpaperReadyPath,
                minimumDurationElapsed = startupMinimumElapsed,
                systemAppearanceReady = config.ui.textMode != "system" || systemAppearanceLoaded,
            )
        ) {
            startupFinished = true
            StartupDiagnostics.log("主界面已就绪 backendAvailable=$configAvailable")
        }
    }

    LaunchedEffect(apiPort, configTick) {
        configLoaded = false
        configAvailable = false
        startupError = ""
        val deadline = System.nanoTime() + StartupConfigTimeoutMillis * 1_000_000L
        while (true) {
            val result = withContext(Dispatchers.IO) { MonitorClient.fetchConfig(apiPort) }
            val fresh = result.getOrNull()
            if (fresh == null) {
                if (System.nanoTime() >= deadline) {
                    configLoaded = true
                    startupError = "后端未响应；可在设置中打开日志，或点击右上角状态重试"
                    apiMessage = "后端未连接 · 点击重试"
                    result.exceptionOrNull()?.let {
                        StartupDiagnostics.logException("等待后端配置超时 port=$apiPort", it)
                    }
                    break
                }
                delay(650)
                continue
            }

            val wallpaperResult = withContext(Dispatchers.IO) {
                WallpaperManager.normalizeConfiguredPath(fresh.ui.wallpaperPath)
            }
            val normalizedWallpaper = wallpaperResult.getOrNull()
            val loaded = if (normalizedWallpaper != null && normalizedWallpaper != fresh.ui.wallpaperPath) {
                val migratedUi = fresh.ui.copy(wallpaperPath = normalizedWallpaper)
                val saved = withContext(Dispatchers.IO) {
                    MonitorClient.saveSettings(apiPort, fresh.polling, migratedUi)
                }
                saved.getOrNull()?.config ?: fresh.copy(ui = migratedUi).also {
                    settingsMessage = "壁纸已优化，但路径暂未写回配置"
                }
            } else {
                if (wallpaperResult.isFailure && fresh.ui.wallpaperPath.isNotBlank()) {
                    settingsMessage = "壁纸优化失败：${wallpaperResult.exceptionOrNull()?.message ?: "无法读取图片"}"
                }
                fresh
            }

            config = loaded
            configAvailable = true
            startupError = ""
            StartupDiagnostics.log("后端配置读取成功 port=$apiPort")
            if (!defaultPageApplied) {
                selectedTab = V2Tab.fromKey(loaded.ui.defaultPage)
                defaultPageApplied = true
            }
            configLoaded = true
            configGeneration++
            break
        }
    }

    LaunchedEffect(apiPort, refreshTick, config.polling.gpuActiveSeconds, config.ui.hiddenServers) {
        whileDashboardVisible(isDashboardVisible) {
            while (true) {
                withContext(Dispatchers.IO) { MonitorClient.fetchServers(apiPort) }
                    .onSuccess { fresh ->
                        servers = fresh
                        val visibleFresh = fresh.filterNot { it.name in config.ui.hiddenServers }
                        selectedServerName = when {
                            visibleFresh.isEmpty() -> null
                            selectedServerName == null -> visibleFresh.first().name
                            visibleFresh.none { it.name == selectedServerName } -> visibleFresh.first().name
                            else -> selectedServerName
                        }
                        apiOnline = true
                        apiMessage = if (visibleFresh.isEmpty()) "0/0 在线" else "${visibleFresh.count { it.connected }}/${visibleFresh.size} 在线"
                    }
                    .onFailure { error ->
                        apiOnline = false
                        apiMessage = "后端未连接 · 127.0.0.1:$apiPort"
                        if (servers.isEmpty()) selectedServerName = null
                        if (error.message?.isNotBlank() == true) settingsMessage = settingsMessage.ifBlank { "无法连接后端" }
                    }
                if (apiOnline) {
                    withContext(Dispatchers.IO) { MonitorClient.fetchHostKeyPrompts(apiPort) }
                        .onSuccess { prompts -> hostKeyPrompts = prompts }
                }
                delay(max(1, config.polling.gpuActiveSeconds) * 1000L)
            }
        }
    }

    LaunchedEffect(saveToast) {
        if (saveToast.isNotBlank()) {
            delay(2000)
            saveToast = ""
        }
    }

    val visibleServers = servers.filterNot { it.name in config.ui.hiddenServers }
    val selectedIndex = visibleServers.indexOfFirst { it.name == selectedServerName }.coerceAtLeast(0)
    val visibleApiMessage = if (apiOnline) {
        if (visibleServers.isEmpty()) "0/0 在线"
        else "${visibleServers.count { it.connected }}/${visibleServers.size} 在线"
    } else {
        startupError.ifBlank { apiMessage }
    }
    val hostKeyPrompt = hostKeyPrompts.firstOrNull()
    val baseDensity = LocalDensity.current
    val scaledDensity = dashboardDensity(baseDensity, config.ui.fontScale)
    val useDarkText = textModeUsesDarkText(
        textMode = config.ui.textMode,
        systemAppsUseLightTheme = systemAppsUseLightTheme,
    )

    CompositionLocalProvider(
        androidx.compose.material.LocalTextStyle provides XerverTextStyle,
        LocalDensity provides scaledDensity,
        LocalV2CardBlurLevel provides config.ui.cardBlurLevel,
        LocalV2DarkText provides useDarkText,
        LocalV2TopBarBlurLevel provides config.ui.topBarBlurLevel,
        LocalV2BottomBarBlurLevel provides config.ui.bottomBarBlurLevel,
        LocalV2GlassTint provides config.ui.glassTint,
    ) {
        Box(Modifier.fillMaxSize().background(V2Background)) {
            Box(Modifier.fillMaxSize().layerBackdrop(navigationBackdrop)) {
                V2Backdrop(
                    backdrop = contentBackdrop,
                    wallpaperPath = config.ui.wallpaperPath,
                    onWallpaperReady = { path -> startupWallpaperReadyPath = path },
                )
                when (selectedTab) {
                    V2Tab.Home -> V2HomePage(
                        backdrop = contentBackdrop,
                        servers = visibleServers,
                        onOpenGpu = { name ->
                            selectedServerName = name
                            selectedTab = V2Tab.Gpu
                        },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    )

                    V2Tab.Overview -> V2OverviewPage(
                        backdrop = contentBackdrop,
                        servers = visibleServers,
                        onOpenGpu = { name ->
                            selectedServerName = name
                            selectedTab = V2Tab.Gpu
                        },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    )

                    V2Tab.Gpu -> {
                        val name = visibleServers.getOrNull(selectedIndex)?.name
                        val range = config.ui.gpuHistoryRangeMinutes
                        var history by remember(apiPort, name, range) { mutableStateOf<List<GpuHistorySeries>>(emptyList()) }
                        var paused by remember(apiPort, name, range) { mutableStateOf(false) }
                        if (name != null && !paused) {
                            LaunchedEffect(apiPort, name, range, refreshTick) {
                                whileDashboardVisible(isDashboardVisible) {
                                    observeGpuHistory(
                                        lastUpdate = { servers.firstOrNull { it.name == name }?.lastUpdate.orEmpty() },
                                        intervalMillis = max(2, config.polling.gpuActiveSeconds) * 1000L,
                                    ) {
                                        withContext(Dispatchers.IO) { MonitorClient.fetchHistory(apiPort, name, range) }
                                            .onSuccess { history = it }.isSuccess
                                    }
                                }
                            }
                        }
                        V2GpuPage(
                            backdrop = contentBackdrop,
                            servers = visibleServers,
                            selectedIndex = selectedIndex,
                            history = history,
                            paused = paused,
                            onTogglePause = { paused = !paused },
                            rangeMinutes = range,
                            onSelected = { index -> selectedServerName = visibleServers.getOrNull(index)?.name },
                            onRangeSelected = { requestedMinutes ->
                                val normalizedMinutes = normalizeGpuHistoryRangeMinutes(requestedMinutes)
                                if (normalizedMinutes != config.ui.gpuHistoryRangeMinutes) {
                                    config = config.copy(
                                        ui = config.ui.copy(gpuHistoryRangeMinutes = normalizedMinutes),
                                    )
                                    pendingHistoryRangeSave = normalizedMinutes
                                }
                            },
                            modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                        )
                    }

                    V2Tab.Node -> V2NodePage(
                        backdrop = contentBackdrop,
                        servers = visibleServers,
                        selectedIndex = selectedIndex,
                        onSelected = { index -> selectedServerName = visibleServers.getOrNull(index)?.name },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    )

                    V2Tab.Settings -> V2SettingsPage(
                        backdrop = contentBackdrop,
                        config = config,
                        configGeneration = configGeneration,
                        serverCount = visibleServers.size,
                        serverNames = servers.map { it.name },
                        saveBusy = settingsBusy || !configAvailable,
                        saveMessage = if (configAvailable) settingsMessage else "后端未连接，设置暂不会覆盖已有配置",
                        addBusy = addServerBusy,
                        addMessage = addServerMessage,
                        serverActionMessage = removeServerMessage,
                        updateBusy = updateBusy,
                        updateMessage = updateMessage,
                        updateLastAttempt = updateLastAttempt,
                        apiPort = apiPort,
                        onNetworkIntervalSaved = { hours -> config = config.copy(polling = config.polling.copy(networkIntervalHours = hours)) },
                        codexIdleWatch = codexIdleWatch,
                        idleCards = servers.flatMap { server -> server.gpus.map { IdleCard(server.name, it.index) } },
                        onCheckUpdate = { updateController.check(true) },
                        onWallpaperPreview = { path ->
                            config = config.copy(ui = config.ui.copy(wallpaperPath = path))
                        },
                        onCardBlurLevelPreview = { level ->
                            config = config.copy(ui = config.ui.copy(cardBlurLevel = level))
                        },
                        onTextModePreview = { mode ->
                            config = config.copy(ui = config.ui.copy(textMode = mode))
                        },
                        onTopBarBlurLevelPreview = { level ->
                            config = config.copy(ui = config.ui.copy(topBarBlurLevel = level))
                        },
                        onBottomBarBlurLevelPreview = { level ->
                            config = config.copy(ui = config.ui.copy(bottomBarBlurLevel = level))
                        },
                        onTrayLightweightPreview = { enabled, delayMinutes ->
                            config = config.copy(
                                ui = config.ui.copy(
                                    trayLightweightEnabled = enabled,
                                    trayLightweightDelayMinutes = delayMinutes,
                                )
                            )
                        },
                        onGlassTintPreview = { tint ->
                            config = config.copy(ui = config.ui.copy(glassTint = tint))
                        },
                        onFontScalePreview = { scale ->
                            config = config.copy(ui = config.ui.copy(fontScale = scale))
                        },
                        onHiddenServersPreview = { names ->
                            config = config.copy(ui = config.ui.copy(hiddenServers = names))
                        },
                        onRequestRemoveServer = { name ->
                            removeServerMessage = ""
                            pendingDeleteServer = name
                        },
                        onSave = { polling, ui ->
                            if (!configAvailable) {
                                settingsMessage = "后端未连接，请先点击右上角状态重试"
                            } else {
                                settingsBusy = true
                                settingsMessage = "正在保存…"
                                scope.launch {
                                    val wallpaperResult = withContext(Dispatchers.IO) {
                                        WallpaperManager.normalizeConfiguredPath(ui.wallpaperPath)
                                    }
                                    val managedPath = wallpaperResult.getOrNull()
                                    if (managedPath == null) {
                                        settingsMessage = "壁纸处理失败：${wallpaperResult.exceptionOrNull()?.message ?: "无法读取图片"}"
                                        settingsBusy = false
                                        return@launch
                                    }
                                    val managedUi = ui.copy(wallpaperPath = managedPath)
                                    withContext(Dispatchers.IO) { MonitorClient.saveSettings(apiPort, polling, managedUi) }
                                        .onSuccess { result ->
                                            config = result.config
                                            configGeneration++
                                            settingsMessage = if (result.restartRequired) {
                                                "已保存。通信端口将在重启 Xerver 后生效"
                                            } else {
                                                "设置已保存并生效"
                                            }
                                            saveToast = "设置已保存"
                                        }
                                        .onFailure { settingsMessage = "保存失败：${it.message ?: "未知错误"}" }
                                    settingsBusy = false
                                }
                            }
                        },
                        onAddServer = { draft ->
                            addServerBusy = true
                            addServerMessage = "正在添加并尝试连接…"
                            scope.launch {
                                withContext(Dispatchers.IO) { MonitorClient.addServer(apiPort, draft) }
                                    .onSuccess { name ->
                                        addServerMessage = "已添加 $name"
                                        selectedServerName = name
                                        refreshTick++
                                    }
                                    .onFailure { addServerMessage = "添加失败：${it.message ?: "未知错误"}" }
                                addServerBusy = false
                            }
                        },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
                    )
                }
            }

            Box(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 22.dp),
            ) {
                V2Header(
                    backdrop = navigationBackdrop,
                    page = selectedTab,
                    apiOnline = apiOnline,
                    apiMessage = visibleApiMessage,
                    onRefresh = {
                        refreshTick++
                        configTick++
                        onBackendRetry()
                    },
                )
            }

            Box(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, bottom = 20.dp),
            ) {
                V2BottomBar(navigationBackdrop, selectedTab) { selectedTab = it }
            }

            if (saveToast.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.TopCenter).padding(top = 92.dp),
                ) {
                    V2GlassToast(navigationBackdrop, saveToast)
                }
            }

            AnimatedVisibility(
                visible = !startupFinished,
                modifier = Modifier.fillMaxSize(),
                enter = EnterTransition.None,
                exit = fadeOut(
                    animationSpec = tween(
                        durationMillis = 480,
                        easing = FastOutSlowInEasing,
                    ),
                ),
            ) {
                CompositionLocalProvider(LocalDensity provides baseDensity) {
                    V2StartupScreen(showSlowMessage = startupSlowMessageVisible)
                }
            }

            pendingDeleteServer?.let { name ->
                V2DeleteServerDialog(
                    backdrop = navigationBackdrop,
                    serverName = name,
                    busy = removeServerBusyName == name,
                    message = removeServerMessage,
                    onDismiss = {
                        if (removeServerBusyName == null) pendingDeleteServer = null
                    },
                    onConfirm = {
                        if (removeServerBusyName == null) {
                            removeServerBusyName = name
                            removeServerMessage = "正在删除 $name…"
                            scope.launch {
                                withContext(Dispatchers.IO) { MonitorClient.removeServer(apiPort, name) }
                                    .onSuccess {
                                        config = config.copy(
                                            ui = config.ui.copy(hiddenServers = config.ui.hiddenServers - name)
                                        )
                                        if (selectedServerName == name) selectedServerName = null
                                        removeServerMessage = "已从配置中删除 $name"
                                        pendingDeleteServer = null
                                        refreshTick++
                                    }
                                    .onFailure { error ->
                                        removeServerMessage = "删除失败：${error.message ?: "未知错误"}"
                                    }
                                removeServerBusyName = null
                            }
                        }
                    },
                )
            }

            updateRelease?.let { release ->
                V2UpdateDialog(
                    backdrop = navigationBackdrop,
                    release = release,
                    onDismiss = { updateController.release = null },
                    onOpenRelease = {
                        val url = if (release.updateAvailable) {
                            release.installerUrl ?: release.pageUrl
                        } else {
                            release.pageUrl
                        }
                        UpdateChecker.openInBrowser(url).onFailure { error ->
                            updateController.message = "无法打开浏览器：${error.message ?: "未知错误"}"
                        }
                    },
                )
            }

            hostKeyPrompt?.let { prompt ->
                V2HostKeyDialog(
                    backdrop = navigationBackdrop,
                    prompt = prompt,
                    busy = hostKeyBusy,
                    message = hostKeyMessage,
                    onDecision = { decision ->
                        if (!hostKeyBusy) {
                            hostKeyBusy = true
                            hostKeyMessage = ""
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    MonitorClient.resolveHostKey(apiPort, prompt.serverName, decision)
                                }
                                    .onSuccess {
                                        hostKeyPrompts = hostKeyPrompts.filterNot { it.serverName == prompt.serverName }
                                        refreshTick++
                                    }
                                    .onFailure { error ->
                                        hostKeyMessage = "处理失败：${error.message ?: "未知错误"}"
                                    }
                                hostKeyBusy = false
                            }
                        }
                    },
                )
            }

            if (showCloseDialog) {
                V2CloseApplicationDialog(
                    backdrop = navigationBackdrop,
                    onMinimize = onMinimizeRequest,
                    onExit = onExitRequest,
                    onReturn = onDismissCloseDialog,
                )
            }
        }
    }
}

@Composable
private fun V2StartupScreen(showSlowMessage: Boolean) {
    val transition = rememberInfiniteTransition(label = "startup-transition")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
        ),
        label = "startup-ring-rotation",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "startup-ring-pulse",
    )
    val glide by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "startup-progress-glide",
    )

    Box(
        modifier = Modifier.fillMaxSize().background(
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF07101F),
                    Color(0xFF0A1427),
                    Color(0xFF111026),
                ),
                start = Offset.Zero,
                end = Offset.Infinite,
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(154.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val ringWidth = 1.6.dp.toPx()
                    val inset = 12.dp.toPx()
                    drawCircle(
                        color = Color.White.copy(alpha = 0.055f + pulse * 0.025f),
                        radius = size.minDimension * 0.5f - inset,
                        style = Stroke(width = ringWidth),
                    )
                    rotate(rotation) {
                        drawArc(
                            color = Color(0xFF91B9FF).copy(alpha = 0.72f),
                            startAngle = -72f,
                            sweepAngle = 102f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - inset * 2f, size.height - inset * 2f),
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    drawCircle(
                        color = Color.White.copy(alpha = 0.018f + pulse * 0.018f),
                        radius = size.minDimension * (0.36f + pulse * 0.018f),
                    )
                }
                Box(
                    modifier = Modifier.size(94.dp)
                        .background(
                            color = Color.White.copy(alpha = 0.055f),
                            shape = RoundedCornerShape(29.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource("app-icon.png"),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "XERVER",
                color = Color(0xFFF4F7FF),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(7.dp))
            Box(Modifier.height(16.dp), contentAlignment = Alignment.Center) {
                if (showSlowMessage) {
                    Text(
                        "正在载入个性化设置",
                        color = Color(0xFFB9C7DE),
                        fontSize = 15.sp,
                    )
                }
            }
            Spacer(Modifier.height(19.dp))
            Canvas(Modifier.width(156.dp).height(5.dp)) {
                val radius = size.height * 0.5f
                val segmentWidth = size.width * 0.30f
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.07f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(0xFF7FAEFF).copy(alpha = 0.34f),
                            Color(0xFFC9DDFF).copy(alpha = 0.90f),
                            Color(0xFF7FAEFF).copy(alpha = 0.34f),
                        ),
                    ),
                    topLeft = Offset((size.width - segmentWidth) * glide, 0f),
                    size = Size(segmentWidth, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                )
            }
        }
    }
}

@Composable
internal fun V2HomePage(
    backdrop: Backdrop,
    servers: List<MonitorServer>,
    onOpenGpu: (String) -> Unit,
    modifier: Modifier,
) {
    val online = servers.filter { it.connected }
    val allGpus = online.flatMap { server -> server.gpus.map { server.name to it } }
    val averageGpu = allGpus.map { it.second.utilization }.averageOrZero()
    val hotNodes = online.filter { server ->
        server.diskPercent >= 90.0 || server.gpus.any { it.temperatureC >= 80.0 || it.utilization >= 95.0 }
    }
    val issues = servers.filterNot { it.connected }
    val scroll = rememberScrollState()
    val loadLeadersScroll = rememberScrollState()
    val attentionScroll = rememberScrollState()

    Column(
        modifier = modifier.verticalScroll(scroll).padding(top = 110.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        V2GlassSurface(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), tintAlpha = 0.20f) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("集群状态", color = V2Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (issues.isEmpty()) "运行正常" else "${issues.size} 个节点需检查",
                        color = if (issues.isEmpty()) V2Green else V2Yellow,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    V2SummaryChip("在线服务器", "${online.size}/${servers.size}", if (issues.isEmpty()) V2Green else V2Yellow, Modifier.weight(1f))
                    V2SummaryChip("显卡设备", allGpus.size.toString(), V2Accent, Modifier.weight(1f))
                    V2SummaryChip("平均利用率", "${averageGpu.roundToInt()}%", v2UsageColor(averageGpu), Modifier.weight(1f))
                    V2SummaryChip("运行任务", online.sumOf { it.runningTasks }.toString(), V2Cyan, Modifier.weight(1f))
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            V2GlassSurface(backdrop, Modifier.weight(1.12f).height(300.dp), RoundedCornerShape(24.dp), tintAlpha = 0.20f) {
                Column(Modifier.fillMaxSize().padding(21.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    Text("当前负载最高的设备", color = V2Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (allGpus.isEmpty()) {
                        V2EmptyState("暂无显卡数据")
                    } else {
                        Column(
                            Modifier.fillMaxWidth().weight(1f).verticalScroll(loadLeadersScroll),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            allGpus.sortedByDescending { it.second.utilization }.take(6).forEach { (serverName, gpu) ->
                                Column(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                        .background(Color.White.copy(alpha = 0.035f))
                                        .clickable { onOpenGpu(serverName) }
                                        .padding(horizontal = 13.dp, vertical = 10.dp),
                                ) {
                                    V2UsageBar("$serverName · 显卡 ${gpu.index}", gpu.utilization)
                                }
                            }
                        }
                    }
                }
            }

            V2GlassSurface(backdrop, Modifier.weight(0.88f).height(300.dp), RoundedCornerShape(24.dp), tintAlpha = 0.20f) {
                Column(Modifier.fillMaxSize().padding(21.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("需要关注", color = V2Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val notices = buildList {
                        issues.forEach { add(Triple(it.name, it.error.ifBlank { "连接中断" }, V2Red)) }
                        hotNodes.forEach { server ->
                            val note = when {
                                server.diskPercent >= 90.0 -> "硬盘 ${server.diskPercent.roundToInt()}%"
                                server.gpus.any { it.temperatureC >= 80.0 } -> "显卡温度偏高"
                                else -> "显卡接近满载"
                            }
                            add(Triple(server.name, note, V2Yellow))
                        }
                    }.distinctBy { it.first }
                    if (notices.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = V2Green, modifier = Modifier.size(25.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("没有需要处理的告警", color = V2Dim, fontSize = 16.sp)
                        }
                    } else {
                        Column(
                            Modifier.fillMaxWidth().weight(1f).verticalScroll(attentionScroll),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            notices.forEach { (name, note, color) -> V2NoticeRow(name, note, color) { onOpenGpu(name) } }
                        }
                    }
                }
            }
        }

        V2GlassSurface(backdrop, Modifier.fillMaxWidth().heightIn(min = 154.dp), RoundedCornerShape(24.dp), tintAlpha = 0.18f) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(230.dp)) {
                    Text("集群资源余量", color = V2Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                V2MetricRing("处理器", online.map { it.cpuPercent }.averageOrZero(), "${online.sumOf { it.cpuCores }} 核", Modifier.weight(1f), 86.dp)
                V2MetricRing("内存", online.map { it.memoryPercent }.averageOrZero(), "系统内存", Modifier.weight(1f), 86.dp)
                V2MetricRing("磁盘", online.map { it.diskPercent }.averageOrZero(), "监控目录", Modifier.weight(1f), 86.dp)
                V2MetricRing("显卡", averageGpu, "${allGpus.size} 张", Modifier.weight(1f), 86.dp)
            }
        }
    }
}

@Composable
private fun V2NoticeRow(name: String, note: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Color.White.copy(alpha = 0.035f))
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Warning, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
            Text(note, color = V2Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun V2OverviewPage(
    backdrop: Backdrop,
    servers: List<MonitorServer>,
    onOpenGpu: (String) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(top = 110.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("服务器概览", color = V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("点击查看显卡详情", color = V2Dim, fontSize = 15.sp)
        }
        if (servers.isEmpty()) {
            V2GlassSurface(backdrop, Modifier.fillMaxWidth().height(220.dp)) { V2EmptyState("尚未添加服务器，请前往设置") }
        } else {
            servers.chunked(2).forEach { rowServers ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    rowServers.forEach { server ->
                        V2OverviewCard(backdrop, server, Modifier.weight(1f).heightIn(min = 230.dp)) { onOpenGpu(server.name) }
                    }
                    if (rowServers.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun V2OverviewCard(backdrop: Backdrop, server: MonitorServer, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    V2GlassSurface(backdrop, modifier.clip(shape).clickable(onClick = onClick), shape, tintAlpha = 0.20f) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("●", color = if (server.connected) V2Green else V2Red, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(server.name, color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (server.connected) "${server.gpus.size} 张显卡 · 运行 ${server.runningTasks} · 排队 ${server.queuedTasks}" else server.error.ifBlank { "离线" },
                        color = V2Dim,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text("显卡 ${server.averageGpuPercent.roundToInt()}%", color = v2UsageColor(server.averageGpuPercent), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                V2MetricRing("处理器", server.cpuPercent, "${server.cpuCores} 核", Modifier.weight(1f), 82.dp)
                V2MetricRing("内存", server.memoryPercent, "${server.memoryUsedGb.roundToInt()}/${server.memoryTotalGb.roundToInt()} GB", Modifier.weight(1f), 82.dp)
                V2MetricRing("磁盘", server.diskPercent, "监控目录", Modifier.weight(1f), 82.dp)
                V2MetricRing("显卡", server.averageGpuPercent, "${server.gpus.size} 张", Modifier.weight(1f), 82.dp)
            }
        }
    }
}

@Composable
private fun V2ServerContent(
    backdrop: Backdrop, servers: List<MonitorServer>, selectedIndex: Int,
    onSelected: (Int) -> Unit, modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        val compact = maxWidth < 1100.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!compact) V2ServerSidebar(backdrop, servers, selectedIndex, onSelected,
                Modifier.width(270.dp).fillMaxHeight().padding(top = 110.dp, bottom = 112.dp))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                .padding(top = 110.dp, bottom = 112.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (compact && servers.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val selectorWidth = maxOf(maxWidth, 200.dp * servers.size)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        V2SegmentedSlider(backdrop, servers.map { it.name }, selectedIndex, onSelected,
                            Modifier.width(selectorWidth), height = 48.dp)
                    }
                }
                content()
            }
        }
    }
}

@Composable
internal fun V2GpuPage(
    backdrop: Backdrop,
    servers: List<MonitorServer>,
    selectedIndex: Int,
    history: List<GpuHistorySeries>,
    rangeMinutes: Int,
    onSelected: (Int) -> Unit,
    onRangeSelected: (Int) -> Unit,
    modifier: Modifier,
    paused: Boolean,
    onTogglePause: () -> Unit,
) {
    val selected = servers.getOrNull(selectedIndex)
    val chartEnd = remember(history) { System.currentTimeMillis() / 1000.0 }
    V2ServerContent(backdrop, servers, selectedIndex, onSelected, modifier) {
            if (selected == null) {
                V2GlassSurface(backdrop, Modifier.fillMaxWidth().height(300.dp)) { V2EmptyState("没有可显示的服务器") }
            } else {
                V2GlassSurface(backdrop, Modifier.fillMaxWidth().heightIn(min = 104.dp), RoundedCornerShape(22.dp), tintAlpha = 0.19f) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(selected.name, color = V2Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (selected.connected) "${selected.gpus.size} 张显卡 · 更新于 ${formatLastUpdate(selected.lastUpdate)}" else selected.error.ifBlank { "连接中断" },
                                color = V2Dim,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        V2SummaryChip("平均负载", "${selected.averageGpuPercent.roundToInt()}%", v2UsageColor(selected.averageGpuPercent))
                        Spacer(Modifier.width(10.dp))
                        V2SummaryChip("显存占用", "${selected.gpus.sumOf { it.memoryUsedMib }.div(1024.0).let { "%.1f".format(it) }} GiB", V2Cyan)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("历史范围", color = V2Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    V2ActionButton(if (paused) "继续实时" else "暂停曲线", Icons.Rounded.Refresh, false, onTogglePause)
                }
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = GpuHistoryRangeOptions.map(::gpuHistoryRangeLabel),
                        selectedIndex = GpuHistoryRangeOptions.indexOf(rangeMinutes).coerceAtLeast(0),
                        onSelected = { index -> onRangeSelected(GpuHistoryRangeOptions[index]) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 42.dp,
                    )
                }
                V2GpuDeviceTable(backdrop, selected)
                V2GpuLineChart(backdrop, history, rangeMinutes, Modifier.fillMaxWidth().height(286.dp), windowEndSeconds = chartEnd)
                V2GpuLineChart(backdrop, history, rangeMinutes, Modifier.fillMaxWidth().height(250.dp), memory = true, windowEndSeconds = chartEnd)
                V2GpuHeatmap(backdrop, history, Modifier.fillMaxWidth().height(255.dp))
            }
    }
}

@Composable
private fun V2GpuDeviceTable(backdrop: Backdrop, server: MonitorServer) {
    V2PureGlassSurface(
        backdrop,
        Modifier.fillMaxWidth(),
        RoundedCornerShape(24.dp),
        readabilityAware = true,
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("显卡设备", color = V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (server.gpus.isEmpty()) {
                Text("暂无显卡数据", color = V2Dim, fontSize = 16.sp)
            } else {
                server.gpus.forEach { gpu ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                            .padding(horizontal = 15.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("显卡 ${gpu.index}", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(82.dp))
                        Column(Modifier.weight(1f)) {
                            Text(gpu.name, color = V2Dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "显存 ${"%.1f".format(gpu.memoryUsedMib / 1024.0)} / ${"%.1f".format(gpu.memoryTotalMib / 1024.0)} GiB · ${gpu.memoryPercent.roundToInt()}%",
                                color = if (gpu.memoryPercent >= 90) V2Red else V2Cyan,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(V2Muted.copy(alpha = 0.15f))) {
                                Box(Modifier.fillMaxWidth((gpu.memoryPercent / 100).toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                                    .background(if (gpu.memoryPercent >= 90) V2Red else V2Cyan))
                            }
                            Text("剩余 ${"%.1f".format((gpu.memoryTotalMib - gpu.memoryUsedMib).coerceAtLeast(0.0) / 1024)} GiB", color = V2Dim, fontSize = 14.sp)
                        }
                        Text("${gpu.utilization.roundToInt()}%", color = v2UsageColor(gpu.utilization), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(70.dp))
                        Text("${gpu.temperatureC.roundToInt()}°C", color = if (gpu.temperatureC >= 80) V2Red else V2Dim, fontSize = 15.sp, modifier = Modifier.width(62.dp))
                        Text("${gpu.powerWatts.roundToInt()} W", color = V2Dim, fontSize = 15.sp, modifier = Modifier.width(80.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun V2NodePage(
    backdrop: Backdrop,
    servers: List<MonitorServer>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier,
) {
    val selected = servers.getOrNull(selectedIndex)
    var copyMessage by remember { mutableStateOf("") }
    LaunchedEffect(copyMessage) {
        if (copyMessage.isNotBlank()) {
            delay(1800)
            copyMessage = ""
        }
    }

    V2ServerContent(backdrop, servers, selectedIndex, onSelected, modifier) {
            if (selected == null) {
                V2GlassSurface(backdrop, Modifier.fillMaxWidth().height(300.dp)) {
                    V2EmptyState("没有可显示的服务器")
                }
            } else {
                V2GlassSurface(
                    backdrop,
                    Modifier.fillMaxWidth().heightIn(min = 104.dp),
                    RoundedCornerShape(22.dp),
                    tintAlpha = 0.19f,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(selected.name, color = V2Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text(
                                if (selected.connected) "当前节点 · ${formatLastUpdate(selected.lastUpdate)}" else selected.error.ifBlank { "连接中断" },
                                color = V2Dim,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        V2SummaryChip("挂载盘", selected.disks.size.toString(), V2Accent)
                        Spacer(Modifier.width(10.dp))
                        V2SummaryChip("运行 / 排队", "${selected.runningTasks} / ${selected.queuedTasks}", V2Cyan)
                    }
                }

                V2NetworkPanel(backdrop, selected)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("磁盘与挂载", color = V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    val used = selected.disks.sumOf { it.usedGb }
                    val total = selected.disks.sumOf { it.totalGb }
                    Text(
                        if (selected.disks.isEmpty()) "等待磁盘刷新" else "${formatDiskSize(used)} / ${formatDiskSize(total)}",
                        color = V2Dim,
                        fontSize = 15.sp,
                    )
                }
                if (selected.diskError.isNotBlank()) {
                    Text(
                        "启动时读取挂载盘失败：${selected.diskError} · 将自动重试",
                        color = V2Yellow,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selected.disks.isEmpty()) {
                    V2GlassSurface(backdrop, Modifier.fillMaxWidth().height(160.dp), RoundedCornerShape(22.dp), tintAlpha = 0.17f) {
                        V2EmptyState("该服务器尚未返回 /data* 或 /root/data* 挂载盘")
                    }
                } else {
                    selected.disks.chunked(2).forEach { rowDisks ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            rowDisks.forEach { disk ->
                                V2StorageCard(backdrop, disk, Modifier.weight(1f).heightIn(min = 174.dp))
                            }
                            if (rowDisks.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                V2GlassSurface(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), tintAlpha = 0.18f) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(13.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("当前进程命令", color = V2Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                copyMessage.ifBlank { "点击任务复制命令" },
                                color = if (copyMessage.isBlank()) V2Dim else V2Green,
                                fontSize = 14.sp,
                            )
                        }
                        V2TaskTable(
                            backdrop = backdrop,
                            title = "运行中",
                            tasks = selected.runningCommands,
                            queued = false,
                            onCopy = { task ->
                                copyMessage = if (copyTaskToClipboard(task)) "已复制 PID ${task.pid}" else "复制失败"
                            },
                        )
                        V2TaskTable(
                            backdrop = backdrop,
                            title = "排队中",
                            tasks = selected.queuedCommands,
                            queued = true,
                            onCopy = { task ->
                                copyMessage = if (copyTaskToClipboard(task)) "已复制 PID ${task.pid}" else "复制失败"
                            },
                        )
                    }
                }
            }
    }
}

@Composable
private fun V2StorageCard(backdrop: Backdrop, disk: MonitorDisk, modifier: Modifier) {
    val usageColor = v2UsageColor(disk.percent)
    V2PureGlassSurface(
        backdrop = backdrop,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        readabilityAware = true,
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Storage, null, tint = usageColor, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        disk.path.ifBlank { disk.mount },
                        color = V2Text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${disk.mount} · ${disk.filesystem}",
                        color = V2Muted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("${disk.percent.roundToInt()}%", color = usageColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.07f)),
            ) {
                Box(
                    Modifier.fillMaxWidth((disk.percent / 100.0).toFloat().coerceIn(0f, 1f))
                        .fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(usageColor.copy(alpha = 0.78f)),
                )
            }
            Row(Modifier.fillMaxWidth()) {
                Text("已用 ${formatDiskSize(disk.usedGb)}", color = V2Dim, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text("可用 ${formatDiskSize(disk.availableGb)}", color = V2Dim, fontSize = 14.sp)
            }
            Text("总容量 ${formatDiskSize(disk.totalGb)}", color = V2Muted, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun V2TaskTable(
    backdrop: Backdrop,
    title: String,
    tasks: List<MonitorTask>,
    queued: Boolean,
    onCopy: (MonitorTask) -> Unit,
) {
    Text("$title · ${tasks.size}", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val scale = LocalDensity.current.fontScale
    val ratio = maxOf(1f, scale / 1.35f)
    val pidWidth = (90f * ratio).dp
    val userWidth = (86f * ratio).dp
    val cpuWidth = (62f * ratio).dp
    val memoryWidth = (58f * ratio).dp
    val gpuWidth = (62f * ratio).dp
    val elapsedWidth = (95f * scale + 10f).dp
    val startedWidth = (146f * scale + 8f).dp
    val noteWidth = (150f * ratio).dp
    val tableWidth = maxOf(maxWidth, pidWidth + userWidth + cpuWidth + memoryWidth + gpuWidth +
        elapsedWidth + startedWidth + noteWidth + (320f * ratio).dp + 24.dp)
    val scroll = rememberScrollState()
    Column {
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
    Column(Modifier.width(tableWidth)) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("进程", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(pidWidth).padding(end = 6.dp))
        Text("用户", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(userWidth).padding(end = 6.dp))
        Text("处理器", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(cpuWidth).padding(end = 6.dp))
        Text("内存", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(memoryWidth).padding(end = 6.dp))
        Text(if (queued) "状态" else "显卡", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(gpuWidth).padding(end = 6.dp))
        Text("时长", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(elapsedWidth).padding(end = 6.dp))
        Text("启动时间", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(startedWidth).padding(end = 6.dp))
        Text("命令", color = V2Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("备注", color = V2Muted, fontSize = 13.sp, modifier = Modifier.width(noteWidth).padding(end = 6.dp))
    }
    if (tasks.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.025f))
                .padding(horizontal = 12.dp, vertical = 13.dp),
        ) {
            Text(if (queued) "当前没有排队或暂停任务" else "当前没有运行任务", color = V2Muted, fontSize = 14.sp)
        }
    } else {
        tasks.forEachIndexed { index, task ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = if (index % 2 == 0) 0.040f else 0.024f))
                    .clickable { onCopy(task) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(task.pid, color = V2Text, fontSize = 14.sp, modifier = Modifier.width(pidWidth).padding(end = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(task.user, color = V2Dim, fontSize = 14.sp, modifier = Modifier.width(userWidth).padding(end = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${task.cpuPercent.roundToInt()}%", color = v2UsageColor(task.cpuPercent), fontSize = 14.sp, modifier = Modifier.width(cpuWidth).padding(end = 6.dp))
                Text("${task.memoryPercent.roundToInt()}%", color = V2Dim, fontSize = 14.sp, modifier = Modifier.width(memoryWidth).padding(end = 6.dp))
                Text(
                    if (queued) task.state.ifBlank { "—" } else task.gpu.ifBlank { "—" },
                    color = if (!queued && task.gpu != "—") V2Green else V2Dim,
                    fontSize = 14.sp,
                    modifier = Modifier.width(gpuWidth).padding(end = 6.dp),
                    maxLines = 1,
                )
                Text(task.elapsed, color = V2Dim, fontSize = 14.sp, modifier = Modifier.width(elapsedWidth).padding(end = 6.dp), maxLines = 1)
                Text(task.startedAt.ifBlank { "—" }, color = V2Dim, fontSize = 14.sp, modifier = Modifier.width(startedWidth).padding(end = 6.dp), maxLines = 1)
                TaskCommandTooltip(backdrop, task, Modifier.weight(1f)) {
                    Text(
                        task.command,
                        color = V2Text,
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    task.note.ifBlank { "—" },
                    color = V2Muted,
                    fontSize = 13.sp,
                    modifier = Modifier.width(noteWidth).padding(end = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    }
    }
    if (scroll.maxValue > 0) HorizontalScrollbar(rememberScrollbarAdapter(scroll),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp))
    }
    }
}

@Composable
private fun V2DeleteServerDialog(
    backdrop: Backdrop,
    serverName: String,
    busy: Boolean,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    V2GlassDialogFrame(backdrop, onDismiss) {
        Text("删除服务器", color = V2Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("删除 $serverName？", color = V2Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "这会从 config.json 删除该服务器的地址、登录方式与监控配置。隐藏服务器不会产生这些影响。",
            color = V2Dim,
            fontSize = 15.sp,
        )
        if (message.isNotBlank()) {
            Text(message, color = if (message.startsWith("删除失败")) V2Red else V2Yellow, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "返回",
                color = V2Accent,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = onDismiss,
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = if (busy) "正在删除…" else "确认删除",
                color = V2Red,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = onConfirm,
            )
        }
    }
}

@Composable
private fun V2HostKeyDialog(
    backdrop: Backdrop,
    prompt: HostKeyPrompt,
    busy: Boolean,
    message: String,
    onDecision: (String) -> Unit,
) {
    V2GlassDialogFrame(backdrop, onDismiss = {}) {
        Text("主机密钥", color = V2Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("首次连接需要确认服务器指纹", color = V2Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "请确认下面的服务器主机指纹。未确认前不会继续读取服务器数据。",
            color = V2Dim,
            fontSize = 15.sp,
        )
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                .background(Color.White.copy(alpha = 0.035f)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text("${prompt.serverName} · ${prompt.user}", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
            Text("${prompt.host}:${prompt.port}", color = V2Dim, fontSize = 15.sp)
            Text("密钥类型 · ${prompt.keyType}", color = V2Dim, fontSize = 14.sp)
            Text(
                prompt.fingerprint,
                color = V2Text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (message.isNotBlank()) Text(message, color = V2Red, fontSize = 14.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "接受一次",
                color = V2Accent,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = { onDecision("once") },
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "接受并记住",
                color = V2Green,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = { onDecision("remember") },
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "不接受",
                color = V2Red,
                modifier = Modifier.weight(1f),
                enabled = !busy,
                onClick = { onDecision("reject") },
            )
        }
    }
}

@Composable
private fun V2GlassToast(backdrop: Backdrop, message: String) {
    V2GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.width(144.dp).height(44.dp).clip(RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        blurRadius = 14.dp,
        lensRadius = 28.dp,
        blurLevelOverride = BlurLevelMedium,
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.CheckCircle, null, tint = V2Text, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text(message, color = V2Text, fontSize = 15.sp, fontWeight = FontWeight.Normal)
        }
    }
}

@Composable
private fun V2UpdateDialog(
    backdrop: Backdrop,
    release: GpuMonitorRelease,
    onDismiss: () -> Unit,
    onOpenRelease: () -> Unit,
) {
    V2GlassDialogFrame(backdrop, onDismiss) {
        Text("软件更新", color = V2Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(
            if (release.updateAvailable) "发现新版 ${release.tagName}" else "已经是最新版",
            color = V2Text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "当前 v$GpuMonitorVersion · 最新 ${release.tagName}",
            color = V2Dim,
            fontSize = 15.sp,
        )
        if (release.notes.isNotBlank()) {
            Text(
                release.notes,
                color = V2Muted,
                fontSize = 14.sp,
                lineHeight = 15.sp,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.035f)).padding(13.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            V2GlassDialogButton(
                backdrop = backdrop,
                label = if (release.updateAvailable && release.installerUrl != null) "下载新版" else "查看发布页",
                color = V2Green,
                modifier = Modifier.weight(1f),
                onClick = onOpenRelease,
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "返回",
                color = V2Accent,
                modifier = Modifier.weight(1f),
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun V2CloseApplicationDialog(
    backdrop: Backdrop,
    onMinimize: () -> Unit,
    onExit: () -> Unit,
    onReturn: () -> Unit,
) {
    V2GlassDialogFrame(backdrop, onReturn) {
        Text("关闭软件", color = V2Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text("关闭软件？", color = V2Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "直接关闭会停止监控后端。选择最小化到系统托盘后，程序会继续在后台运行；点击右下角托盘图标即可恢复窗口。",
            color = V2Dim,
            fontSize = 15.sp,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "最小化到系统托盘",
                color = V2Accent,
                modifier = Modifier.weight(1f),
                onClick = {
                    onReturn()
                    onMinimize()
                },
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "直接关闭",
                color = V2Red,
                modifier = Modifier.weight(1f),
                onClick = onExit,
            )
            V2GlassDialogButton(
                backdrop = backdrop,
                label = "返回",
                color = V2Green,
                modifier = Modifier.weight(1f),
                onClick = onReturn,
            )
        }
    }
}

@Composable
private fun V2GlassDialogFrame(
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val outsideInteraction = remember { MutableInteractionSource() }
    val insideInteraction = remember { MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.34f)).clickable(
            interactionSource = outsideInteraction,
            indication = null,
            onClick = onDismiss,
        ),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(30.dp)
        V2GlassSurface(
            backdrop = backdrop,
            modifier = Modifier.width(540.dp).clip(shape).clickable(
                interactionSource = insideInteraction,
                indication = null,
                onClick = {},
            ),
            shape = shape,
            tintColor = Color(0xFF0C162C),
            tintAlpha = 0.30f,
            blurRadius = 22.dp,
            lensRadius = 48.dp,
            blurLevelOverride = BlurLevelMedium,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(25.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun V2GlassDialogButton(
    backdrop: Backdrop,
    label: String,
    color: Color,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(23.dp)
    V2GlassSurface(
        backdrop = backdrop,
        modifier = modifier.height(46.dp).clip(shape).clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        tintColor = color,
        tintAlpha = if (enabled) 0.12f else 0.045f,
        blurRadius = 10.dp,
        lensRadius = 26.dp,
        blurLevelOverride = BlurLevelMedium,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                label,
                color = if (enabled) V2Text else V2Muted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun V2SettingsPage(
    backdrop: Backdrop,
    config: DashboardConfig,
    configGeneration: Int,
    serverCount: Int,
    serverNames: List<String>,
    saveBusy: Boolean,
    saveMessage: String,
    addBusy: Boolean,
    addMessage: String,
    serverActionMessage: String,
    updateBusy: Boolean,
    updateMessage: String,
    updateLastAttempt: Long,
    onCheckUpdate: () -> Unit,
    onWallpaperPreview: (String) -> Unit,
    onCardBlurLevelPreview: (Int) -> Unit,
    onTextModePreview: (String) -> Unit,
    onTopBarBlurLevelPreview: (Int) -> Unit,
    onBottomBarBlurLevelPreview: (Int) -> Unit,
    onTrayLightweightPreview: (Boolean, Int) -> Unit,
    onGlassTintPreview: (String) -> Unit,
    onFontScalePreview: (Double) -> Unit,
    onHiddenServersPreview: (List<String>) -> Unit,
    onRequestRemoveServer: (String) -> Unit,
    onSave: (PollSettings, UiSettings) -> Unit,
    onAddServer: (ServerDraft) -> Unit,
    modifier: Modifier,
    apiPort: Int = config.polling.apiPort,
    onNetworkIntervalSaved: (Int) -> Unit = {},
    codexIdleWatch: CodexIdleWatch? = null,
    idleCards: List<IdleCard> = emptyList(),
) {
    val wallpaperScope = rememberCoroutineScope()
    var wallpaper by remember { mutableStateOf(config.ui.wallpaperPath) }
    var wallpaperBusy by remember { mutableStateOf(false) }
    var wallpaperMessage by remember { mutableStateOf("") }
    var apiPortText by remember { mutableStateOf(config.polling.apiPort.toString()) }
    var activeSeconds by remember { mutableIntStateOf(config.polling.gpuActiveSeconds) }
    var idleSeconds by remember { mutableIntStateOf(config.polling.gpuIdleSeconds) }
    var diskSeconds by remember { mutableIntStateOf(normalizeDiskInterval(config.polling.diskSeconds)) }
    var processSeconds by remember { mutableIntStateOf(config.polling.processSeconds) }
    var idleThreshold by remember { mutableIntStateOf(config.polling.idleThresholdSeconds) }
    var defaultPage by remember { mutableStateOf(config.ui.defaultPage) }
    var autostart by remember { mutableStateOf(config.ui.autostart) }
    var startMinimizedToTray by remember { mutableStateOf(config.ui.startMinimizedToTray) }
    var cardBlurLevel by remember { mutableIntStateOf(config.ui.cardBlurLevel) }
    var textMode by remember { mutableStateOf(config.ui.textMode) }
    var topBarBlurLevel by remember { mutableIntStateOf(config.ui.topBarBlurLevel) }
    var bottomBarBlurLevel by remember { mutableIntStateOf(config.ui.bottomBarBlurLevel) }
    var glassTint by remember { mutableStateOf(config.ui.glassTint) }
    var fontScale by remember { mutableStateOf(config.ui.fontScale) }
    var hiddenServers by remember { mutableStateOf(config.ui.hiddenServers.toSet()) }
    var rememberWindowBounds by remember { mutableStateOf(config.ui.rememberWindowBounds) }
    var trayLightweightEnabled by remember { mutableStateOf(config.ui.trayLightweightEnabled) }
    var trayLightweightDelayMinutes by remember {
        mutableIntStateOf(normalizeTrayLightweightDelayOption(config.ui.trayLightweightDelayMinutes))
    }
    var draft by remember { mutableStateOf(ServerDraft()) }
    var sshText by remember { mutableStateOf("") }
    var sshMessage by remember { mutableStateOf("") }
    var transferBusy by remember { mutableStateOf(false) }
    var transferMessage by remember { mutableStateOf("") }
    var exportPasswords by remember { mutableStateOf(false) }
    var diagnosticsMessage by remember { mutableStateOf("") }
    var networkHours by remember { mutableStateOf(config.polling.networkIntervalHours.toString()) }
    var networkBusy by remember { mutableStateOf(false) }
    var networkMessage by remember { mutableStateOf("") }

    LaunchedEffect(configGeneration) {
        networkHours = config.polling.networkIntervalHours.toString()
        wallpaper = config.ui.wallpaperPath
        apiPortText = config.polling.apiPort.toString()
        activeSeconds = config.polling.gpuActiveSeconds
        idleSeconds = config.polling.gpuIdleSeconds
        diskSeconds = normalizeDiskInterval(config.polling.diskSeconds)
        processSeconds = config.polling.processSeconds
        idleThreshold = config.polling.idleThresholdSeconds
        defaultPage = config.ui.defaultPage
        autostart = config.ui.autostart
        startMinimizedToTray = config.ui.startMinimizedToTray
        cardBlurLevel = config.ui.cardBlurLevel
        textMode = config.ui.textMode
        topBarBlurLevel = config.ui.topBarBlurLevel
        bottomBarBlurLevel = config.ui.bottomBarBlurLevel
        glassTint = config.ui.glassTint
        fontScale = config.ui.fontScale
        hiddenServers = config.ui.hiddenServers.toSet()
        rememberWindowBounds = config.ui.rememberWindowBounds
        trayLightweightEnabled = config.ui.trayLightweightEnabled
        trayLightweightDelayMinutes = normalizeTrayLightweightDelayOption(
            config.ui.trayLightweightDelayMinutes
        )
    }

    fun setServerHidden(name: String, hidden: Boolean) {
        val next = if (hidden) hiddenServers + name else hiddenServers - name
        hiddenServers = next
        onHiddenServersPreview(next.sorted())
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(top = 110.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val settingsRatio = maxOf(1f, LocalDensity.current.fontScale / 1.35f)
        val singleColumn = maxWidth < (1300f * settingsRatio).dp
        val settingsWidth = if (singleColumn) maxWidth else (maxWidth - 16.dp) / 2
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), maxItemsInEachRow = if (singleColumn) 1 else 2) {
            V2SettingsSection(backdrop, "外观", "外观与默认页面", Icons.Rounded.Image, Modifier.width(settingsWidth)) {
                Text("壁纸", color = V2Dim, fontSize = 15.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    V2Field(wallpaper, { wallpaper = it }, "图片路径", Modifier.weight(1f))
                    V2ActionButton("选择", Icons.Rounded.Image, wallpaperBusy) {
                        chooseWallpaper()?.let { selectedPath ->
                            wallpaperBusy = true
                            wallpaperMessage = "正在保留原图并生成 ${WallpaperManager.displayResolutionLabel()} 显示副本…"
                            wallpaperScope.launch {
                                withContext(Dispatchers.IO) { WallpaperManager.importWallpaper(selectedPath) }
                                    .onSuccess { asset ->
                                        wallpaper = asset.displayPath
                                        onWallpaperPreview(asset.displayPath)
                                        wallpaperMessage = "壁纸已更新"
                                    }
                                    .onFailure { error ->
                                        wallpaperMessage = "壁纸处理失败：${error.message ?: "无法读取图片"}"
                                    }
                                wallpaperBusy = false
                            }
                        }
                    }
                    V2ActionButton("清除", Icons.Rounded.Refresh, wallpaperBusy) {
                        wallpaper = ""
                        wallpaperMessage = "已清除预览，保存后生效"
                        onWallpaperPreview("")
                    }
                }
                if (wallpaperMessage.isNotBlank()) Text(
                    wallpaperMessage,
                    color = if (wallpaperMessage.startsWith("壁纸处理失败")) V2Red else V2Muted,
                    fontSize = 13.sp,
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "主题",
                        color = V2Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.weight(1f),
                    )
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = V2TextModeOptions.map { it.second },
                        selectedIndex = V2TextModeOptions.indexOfFirst { it.first == textMode }.coerceAtLeast(0),
                        onSelected = { index ->
                            textMode = V2TextModeOptions[index].first
                            onTextModePreview(textMode)
                        },
                        modifier = Modifier.width(220.dp),
                        height = 34.dp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(128.dp)) {
                        Text("玻璃色调", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    val tintValues = listOf("clear", "ice", "violet", "aqua", "warm")
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = listOf("清透", "冰蓝", "紫晶", "青绿", "暖金"),
                        selectedIndex = tintValues.indexOf(glassTint).coerceAtLeast(0),
                        onSelected = { index ->
                            glassTint = tintValues[index]
                            onGlassTintPreview(glassTint)
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(128.dp)) {
                        Text("字体大小", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    val selectedFontIndex = V2FontScaleOptions.indices.minByOrNull { index ->
                        kotlin.math.abs(V2FontScaleOptions[index] - fontScale)
                    } ?: 2
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = V2FontScaleOptions.map { "${(it / 1.35 * 100).roundToInt()}%" },
                        selectedIndex = selectedFontIndex,
                        onSelected = { index ->
                            fontScale = V2FontScaleOptions[index]
                            onFontScalePreview(fontScale)
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "卡片模糊",
                        color = V2Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.width(128.dp),
                    )
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = V2BlurLevelLabels,
                        selectedIndex = normalizeBlurLevel(cardBlurLevel),
                        onSelected = { index ->
                            cardBlurLevel = index
                            onCardBlurLevelPreview(index)
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "顶栏模糊",
                        color = V2Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.width(128.dp),
                    )
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = V2BlurLevelLabels,
                        selectedIndex = normalizeBlurLevel(topBarBlurLevel),
                        onSelected = { index ->
                            topBarBlurLevel = index
                            onTopBarBlurLevelPreview(index)
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "底栏模糊",
                        color = V2Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.width(128.dp),
                    )
                    V2SegmentedSlider(
                        backdrop = backdrop,
                        labels = V2BlurLevelLabels,
                        selectedIndex = normalizeBlurLevel(bottomBarBlurLevel),
                        onSelected = { index ->
                            bottomBarBlurLevel = index
                            onBottomBarBlurLevelPreview(index)
                        },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                    )
                }
                Text("进入后默认页面", color = V2Dim, fontSize = 15.sp)
                V2SegmentedSlider(
                    backdrop = backdrop,
                    labels = V2Tab.entries.map { it.label },
                    selectedIndex = V2Tab.entries.indexOfFirst { it.key == defaultPage }.coerceAtLeast(0),
                    onSelected = { index -> defaultPage = V2Tab.entries[index].key },
                    modifier = Modifier.fillMaxWidth(),
                    height = 36.dp,
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .clickable { autostart = !autostart }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("开机自启动", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    Switch(
                        checked = autostart,
                        onCheckedChange = { autostart = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = V2AccentStrong, checkedTrackColor = V2AccentStrong.copy(alpha = 0.45f)),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .clickable { startMinimizedToTray = !startMinimizedToTray }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("开机最小化到托盘", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    Switch(
                        checked = startMinimizedToTray,
                        onCheckedChange = { startMinimizedToTray = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = V2AccentStrong, checkedTrackColor = V2AccentStrong.copy(alpha = 0.45f)),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .clickable { rememberWindowBounds = !rememberWindowBounds }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("记忆窗口位置和大小", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    Switch(
                        checked = rememberWindowBounds,
                        onCheckedChange = { rememberWindowBounds = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = V2AccentStrong, checkedTrackColor = V2AccentStrong.copy(alpha = 0.45f)),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                        .clickable {
                            trayLightweightEnabled = !trayLightweightEnabled
                            onTrayLightweightPreview(trayLightweightEnabled, trayLightweightDelayMinutes)
                        }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("托盘轻量化", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    }
                    Switch(
                        checked = trayLightweightEnabled,
                        onCheckedChange = { enabled ->
                            trayLightweightEnabled = enabled
                            onTrayLightweightPreview(enabled, trayLightweightDelayMinutes)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = V2AccentStrong, checkedTrackColor = V2AccentStrong.copy(alpha = 0.45f)),
                    )
                }
                if (trayLightweightEnabled) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.035f))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "进入时间",
                            color = V2Text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Normal,
                            modifier = Modifier.width(128.dp),
                        )
                        V2SegmentedSlider(
                            backdrop = backdrop,
                            labels = V2TrayLightweightDelayOptions.map { "${it}分钟" },
                            selectedIndex = V2TrayLightweightDelayOptions.indexOf(trayLightweightDelayMinutes)
                                .coerceAtLeast(0),
                            onSelected = { index ->
                                trayLightweightDelayMinutes = V2TrayLightweightDelayOptions[index]
                                onTrayLightweightPreview(
                                    trayLightweightEnabled,
                                    trayLightweightDelayMinutes,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            height = 34.dp,
                        )
                    }
                }
            }

            Column(Modifier.width(settingsWidth), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            V2SettingsSection(backdrop, "通信", "通信与刷新频率", Icons.Rounded.Refresh, Modifier.fillMaxWidth(), compact = true) {
                V2Field(apiPortText, { apiPortText = it.filter(Char::isDigit).take(5) }, "前后端通信端口", Modifier.fillMaxWidth())
                V2IntervalRow(backdrop, "显卡活跃时", activeSeconds, listOf(1, 3, 5, 10)) { activeSeconds = it }
                V2IntervalRow(backdrop, "显卡空闲时", idleSeconds, listOf(30, 60, 120, 300)) { idleSeconds = it }
                V2IntervalRow(
                    backdrop = backdrop,
                    label = "硬盘",
                    selected = diskSeconds,
                    options = V2DiskIntervalOptions.map { it.first },
                    displayLabels = V2DiskIntervalOptions.map { it.second },
                ) { diskSeconds = it }
                V2IntervalRow(backdrop, "任务列表", processSeconds, listOf(3, 6, 10, 30, 60)) { processSeconds = it }
                V2IntervalRow(backdrop, "空闲判定", idleThreshold, listOf(300, 600, 1200, 1800), "秒") { idleThreshold = it }
                androidx.compose.material.Divider(color = V2Muted.copy(alpha = 0.20f), modifier = Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("网络检测", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
                    V2ActionButton("立即检测", Icons.Rounded.Refresh, networkBusy) {
                        networkBusy = true
                        wallpaperScope.launch {
                            withContext(Dispatchers.IO) { MonitorClient.refreshNetwork(apiPort) }
                                .onSuccess { networkMessage = if (it > 0) "已开始检测，同一IP只检测一次" else "没有已连接的服务器" }
                                .onFailure { networkMessage = "检测失败：${it.message.orEmpty()}" }
                            networkBusy = false
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("间隔", color = V2Dim, fontSize = 14.sp)
                    V2Field(networkHours, { networkHours = it.filter(Char::isDigit).take(3) }, "12–168", Modifier.width((110f * settingsRatio).dp))
                    Text("小时", color = V2Dim, fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    V2ActionButton("保存间隔", Icons.Rounded.Save, networkBusy) {
                        val hours = networkHours.toIntOrNull()
                        if (hours != null && hours in 12..168) {
                            networkBusy = true
                            wallpaperScope.launch {
                                withContext(Dispatchers.IO) { MonitorClient.saveNetworkInterval(apiPort, hours) }
                                    .onSuccess { onNetworkIntervalSaved(hours); networkMessage = "检测间隔已保存" }
                                    .onFailure { networkMessage = "保存失败：${it.message.orEmpty()}" }
                                networkBusy = false
                            }
                        }
                    }
                }
                V2SegmentedSlider(backdrop, listOf("12小时", "每天", "每3天", "每周"), listOf(12,24,72,168).indexOf(networkHours.toIntOrNull()),
                    { networkHours = listOf(12,24,72,168)[it].toString() }, Modifier.fillMaxWidth(), height = 38.dp)
                if (networkHours.toIntOrNull()?.let { it in 12..168 } != true) Text("间隔须为12至168小时", color = V2Red, fontSize = 14.sp)
                if (networkMessage.isNotBlank()) Text(networkMessage, color = V2Dim, fontSize = 14.sp)

            }
            if (codexIdleWatch != null) V2CodexIdleSettings(backdrop, codexIdleWatch, idleCards, apiPort, compact = true)
            }
        }

        }
        V2GlassSurface(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp), tintAlpha = 0.20f) {
            Column(Modifier.fillMaxWidth().padding(21.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, null, tint = V2AccentStrong, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.width(9.dp))
                    Column {
                        Text("添加服务器", color = V2Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    Text("当前 $serverCount 台", color = V2Dim, fontSize = 15.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    V2Field(sshText, { sshText = it }, "粘贴 SSH 地址，如 ssh -p 2222 root@主机", Modifier.weight(1f))
                    V2ActionButton("识别", Icons.Rounded.CheckCircle, false) {
                        runCatching { parseSshAddress(sshText) }.onSuccess { parsed ->
                            draft = draft.copy(host = parsed.host, port = parsed.port.toString(), user = parsed.user,
                                keyFile = parsed.key.ifBlank { draft.keyFile })
                            sshMessage = "已填入连接信息，请补名称和密码"
                        }.onFailure { sshMessage = it.message.orEmpty() }
                    }
                }
                if (sshMessage.isNotBlank()) Text(sshMessage, color = V2Dim, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    V2Field(draft.name, { draft = draft.copy(name = it) }, "显示名称", Modifier.weight(1f))
                    V2Field(draft.host, { draft = draft.copy(host = it) }, "服务器地址", Modifier.weight(1.2f))
                    V2Field(draft.port, { draft = draft.copy(port = it.filter(Char::isDigit).take(5)) }, "连接端口", Modifier.width(120.dp))
                    V2Field(draft.user, { draft = draft.copy(user = it) }, "用户名", Modifier.weight(0.8f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    V2Field(draft.password, { draft = draft.copy(password = it) }, "密码（可留空）", Modifier.weight(1f), secret = true)
                    V2Field(draft.keyFile, { draft = draft.copy(keyFile = it) }, "私钥路径（可选）", Modifier.weight(1.2f))
                    V2Field(draft.diskPath, { draft = draft.copy(diskPath = it) }, "监控硬盘路径", Modifier.weight(0.8f))
                    V2ActionButton("添加服务器", Icons.Rounded.Add, addBusy) {
                        if (draft.name.isNotBlank() && draft.host.isNotBlank() && draft.user.isNotBlank()) onAddServer(draft)
                    }
                }
                Text("密码仅写入本机 config.json；安全性要求高时建议使用 SSH 私钥。", color = V2Muted, fontSize = 13.sp)
                if (addMessage.isNotBlank()) Text(addMessage, color = if (addMessage.startsWith("添加失败")) V2Red else V2Green, fontSize = 15.sp)
            }
        }

        V2SettingsSection(
            backdrop,
            "服务器管理",
            "服务器显示与删除",
            Icons.Rounded.Computer,
            Modifier.fillMaxWidth(),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                V2ActionButton("导出配置", Icons.Rounded.Save, transferBusy) {
                    chooseServerConfig(save = true)?.let { file ->
                        transferBusy = true
                        wallpaperScope.launch {
                            runCatching { withContext(Dispatchers.IO) {
                                ServerTransfer.export(MonitorClient.serverConfigFile(apiPort).getOrThrow(), file, exportPasswords)
                            } }.onSuccess { transferMessage = "已导出 $it 台服务器" }
                                .onFailure { transferMessage = "导出失败：${it.message.orEmpty()}" }
                            transferBusy = false
                        }
                    }
                }
                V2ActionButton("导入配置", Icons.Rounded.FolderOpen, transferBusy) {
                    chooseServerConfig(save = false)?.let { file ->
                        transferBusy = true
                        wallpaperScope.launch {
                            runCatching { withContext(Dispatchers.IO) {
                                MonitorClient.importServers(apiPort, ServerTransfer.read(file)).getOrThrow()
                            } }.onSuccess { (added, skipped) -> transferMessage = "已导入 $added 台，跳过 $skipped 台重复地址" }
                                .onFailure { transferMessage = "导入失败：${it.message.orEmpty()}" }
                            transferBusy = false
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(exportPasswords, { exportPasswords = it }, enabled = !transferBusy,
                        colors = CheckboxDefaults.colors(checkedColor = V2Accent))
                    Text("包含密码（文件明文保存）", color = V2Dim, fontSize = 14.sp)
                }
            }
            if (transferMessage.isNotBlank()) Text(transferMessage, color = V2Text, fontSize = 14.sp)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "隐藏只影响界面与统计；删除会从 config.json 移除服务器。",
                    color = V2Muted,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "显示 $serverCount / ${serverNames.size}",
                    color = V2Dim,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                )
            }
            if (serverNames.isEmpty()) {
                Text("尚未添加服务器", color = V2Muted, fontSize = 15.sp)
            } else {
                serverNames.chunked(2).forEach { rowNames ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowNames.forEach { name ->
                            val hidden = name in hiddenServers
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                                    .background(Color.White.copy(alpha = 0.035f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                                    Text(
                                        if (hidden) "已隐藏 · 不参与界面统计" else "显示中 · 参与界面统计",
                                        color = if (hidden) V2Yellow else V2Muted,
                                        fontSize = 13.sp,
                                    )
                                }
                                Switch(
                                    checked = hidden,
                                    onCheckedChange = { checked -> setServerHidden(name, checked) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = V2Yellow,
                                        checkedTrackColor = V2Yellow.copy(alpha = 0.38f),
                                    ),
                                )
                                Spacer(Modifier.width(9.dp))
                                Box(
                                    Modifier.clip(RoundedCornerShape(13.dp))
                                        .background(V2Red.copy(alpha = 0.11f))
                                        .clickable { onRequestRemoveServer(name) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("删除", color = V2Red, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                                }
                            }
                        }
                        if (rowNames.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (serverActionMessage.isNotBlank()) {
                Text(
                    serverActionMessage,
                    color = if (serverActionMessage.startsWith("删除失败")) V2Red else V2Green,
                    fontSize = 15.sp,
                )
            }
        }

        V2SettingsSection(
            backdrop,
            "诊断",
            "错误日志",
            Icons.Rounded.FolderOpen,
            Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("界面日志与后台日志", color = V2Text, fontSize = 15.sp)
                    Text(StartupDiagnostics.logDirectory().absolutePath, color = V2Muted, fontSize = 14.sp)
                }
                V2ActionButton("打开日志文件夹", Icons.Rounded.FolderOpen, false) {
                    StartupDiagnostics.openLogDirectory()
                        .onSuccess { diagnosticsMessage = "日志仅保存在本机，不会自动上传。" }
                        .onFailure { diagnosticsMessage = "无法打开日志文件夹：${it.message.orEmpty()}" }
                }
            }
            if (diagnosticsMessage.isNotBlank()) {
                Text(diagnosticsMessage, color = V2Muted, fontSize = 14.sp)
            }
        }

        V2SettingsSection(
            backdrop,
            "软件更新",
            "软件更新",
            Icons.Rounded.CheckCircle,
            Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("当前版本 · v$GpuMonitorVersion", color = V2Text, fontSize = 16.sp, fontWeight = FontWeight.Normal)
                    Text(
                        "手动检查最新版本",
                        color = V2Muted,
                        fontSize = 13.sp,
                    )
                }
                V2ActionButton("立即检查", Icons.Rounded.Refresh, updateBusy, onCheckUpdate)
            }
            if (updateLastAttempt > 0) {
                Text("上次检查：${java.text.SimpleDateFormat("MM-dd HH:mm").format(java.util.Date(updateLastAttempt))}", color = V2Muted, fontSize = 14.sp)
            }
            if (updateMessage.isNotBlank()) {
                Text(
                    updateMessage,
                    color = when {
                        updateMessage.startsWith("检查失败") || updateMessage.startsWith("无法打开") -> V2Red
                        updateMessage.startsWith("发现新版") -> V2Yellow
                        else -> V2Green
                    },
                    fontSize = 14.sp,
                )
                if (updateMessage.startsWith("检查失败")) {
                    var openFailed by remember(updateMessage) { mutableStateOf(false) }
                    V2ActionButton("打开发布页", Icons.AutoMirrored.Rounded.OpenInNew, updateBusy) {
                        openFailed = UpdateChecker.openInBrowser("$GpuMonitorReleasesUrl/latest").isFailure
                    }
                    if (openFailed) {
                        Text("请用浏览器访问 $GpuMonitorReleasesUrl/latest", color = V2Muted, fontSize = 14.sp)
                    }
                }
            }
        }

        V2GlassSurface(backdrop, Modifier.fillMaxWidth().height(82.dp), RoundedCornerShape(22.dp), tintAlpha = 0.18f) {
            Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Computer, null, tint = V2Accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("保存设置", color = V2Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(saveMessage.ifBlank { "设置保存在 %APPDATA%\\Xerver\\config.json" }, color = V2Dim, fontSize = 14.sp)
                }
                V2ActionButton("保存并应用", Icons.Rounded.Save, saveBusy) {
                    val networkInterval = networkHours.toIntOrNull()
                    if (networkInterval == null || networkInterval !in 12..168) return@V2ActionButton
                    val port = apiPortText.toIntOrNull()?.coerceIn(1024, 65535) ?: DefaultApiPort
                    onSave(
                        PollSettings(activeSeconds, idleSeconds, diskSeconds, processSeconds, idleThreshold, port, networkInterval),
                        UiSettings(
                            wallpaperPath = wallpaper,
                            defaultPage = defaultPage,
                            autostart = autostart,
                            startMinimizedToTray = startMinimizedToTray,
                            cardBlurLevel = cardBlurLevel,
                            textMode = textMode,
                            topBarBlurLevel = topBarBlurLevel,
                            bottomBarBlurLevel = bottomBarBlurLevel,
                            glassTint = glassTint,
                            fontScale = fontScale,
                            hiddenServers = hiddenServers.sorted(),
                            rememberWindowBounds = rememberWindowBounds,
                            trayLightweightEnabled = trayLightweightEnabled,
                            trayLightweightDelayMinutes = trayLightweightDelayMinutes,
                            gpuHistoryRangeMinutes = config.ui.gpuHistoryRangeMinutes,
                            windowBounds = config.ui.windowBounds,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun V2SettingsSection(
    backdrop: Backdrop,
    eyebrow: String,
    title: String,
    icon: ImageVector,
    modifier: Modifier,
    headerAction: (@Composable () -> Unit)? = null,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    V2GlassSurface(backdrop, modifier, RoundedCornerShape(24.dp), tintAlpha = 0.20f) {
        Column(Modifier.fillMaxWidth().padding(if (compact) 18.dp else 21.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = V2AccentStrong, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(9.dp))
                Text(title, color = V2Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (headerAction != null) {
                    Spacer(Modifier.width(10.dp))
                    headerAction()
                }
            }
            content()
        }
    }
}

@Composable
private fun V2IntervalRow(
    backdrop: Backdrop,
    label: String,
    selected: Int,
    options: List<Int>,
    suffix: String = "秒",
    displayLabels: List<String>? = null,
    onSelected: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = V2Dim, fontSize = 15.sp, modifier = Modifier.width((110f * maxOf(1f, LocalDensity.current.fontScale / 1.35f)).dp))
        V2SegmentedSlider(
            backdrop = backdrop,
            labels = displayLabels?.takeIf { it.size == options.size }
                ?: options.map { value -> "$value$suffix" },
            selectedIndex = options.indexOf(selected).coerceAtLeast(0),
            onSelected = { index -> onSelected(options[index]) },
            modifier = Modifier.weight(1f),
            height = 34.dp,
        )
    }
}

@Composable
private fun V2ActionButton(label: String, icon: ImageVector, busy: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(15.dp)).background(V2AccentStrong.copy(alpha = if (busy) 0.10f else 0.20f))
            .clickable(enabled = !busy, onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (busy) Icons.Rounded.Refresh else icon, null, tint = if (busy) V2Muted else V2Accent, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(7.dp))
        Text(if (busy) "请稍候" else label, color = if (busy) V2Muted else V2Text, fontSize = 15.sp, fontWeight = FontWeight.Normal)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun V2CodexIdleSettings(backdrop: Backdrop, watcher: CodexIdleWatch, detected: List<IdleCard>, port: Int, compact: Boolean = false) {
    val saved = watcher.rule
    var showHelp by remember { mutableStateOf(false) }
    var cards by remember(saved) { mutableStateOf(saved.cards) }
    var util by remember(saved) { mutableStateOf(saved.utilization.toString().removeSuffix(".0")) }
    var memory by remember(saved) { mutableStateOf(saved.memoryMib.toString()) }
    var seconds by remember(saved) { mutableStateOf(saved.seconds.toString()) }
    var thread by remember(saved) { mutableStateOf(saved.thread) }
    var executable by remember(saved) { mutableStateOf(saved.executable) }
    var showExecutable by remember { mutableStateOf(saved.executable.isNotBlank()) }
    var message by remember(saved) { mutableStateOf(saved.message) }
    var repeatAlerts by remember(saved) { mutableStateOf(saved.repeatAlerts) }
    val active = watcher.running
    val available = (detected + saved.cards + cards).distinct()
    if (showHelp) V2CodexIdleHelp { showHelp = false }
    V2SettingsSection(backdrop, "Codex", "显卡空闲提醒 · Codex", Icons.Rounded.Memory, Modifier.fillMaxWidth(),
        headerAction = { V2ActionButton("使用方法", Icons.Rounded.HelpOutline, false) { showHelp = true } }, compact = compact,
    ) {
        if (!compact) Text("选择要监控的显卡", color = V2Text, fontSize = 16.sp)
        if (available.isEmpty()) Text("服务器连通后，显卡会显示在这里。", color = V2Dim, fontSize = 14.sp)
        for ((node, nodeCards) in available.groupBy { it.node }) {
            if (!compact) Text(node, color = V2Text, fontSize = 16.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.Center) {
                if (compact) Text(node, color = V2Text, fontSize = 16.sp, modifier = Modifier.align(Alignment.CenterVertically))
                for (card in nodeCards.sortedBy { it.index }) {
                    val toggle = { checked: Boolean -> cards = if (checked) (cards + card).distinct() else cards - card }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(card in cards, toggle, enabled = !active, colors = CheckboxDefaults.colors(checkedColor = V2Accent))
                        Text("${card.index} 号卡", color = V2Text, fontSize = 15.sp,
                            modifier = Modifier.clickable(enabled = !active) { toggle(card !in cards) })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            V2Field(util, { util = it }, "利用率 ≤ %", Modifier.weight(1f), enabled = !active)
            V2Field(memory, { memory = it }, "显存 < MiB", Modifier.weight(1f), enabled = !active)
            V2Field(seconds, { seconds = it }, "持续（秒）", Modifier.weight(1f), enabled = !active)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            V2Field(thread, { thread = it }, "Codex 对话 ID（留空则本地试跑）", Modifier.weight(1f), enabled = !active)
            if (compact && thread.isNotBlank()) V2ActionButton("CLI 路径", Icons.Rounded.FolderOpen, false) { showExecutable = !showExecutable }
        }
        if (thread.isNotBlank()) {
            if (!compact || showExecutable) V2Field(executable, { executable = it }, "本机 codex.exe 路径（可自动查找）", Modifier.fillMaxWidth(), enabled = !active)
            OutlinedTextField(message, { message = it.take(4000) }, enabled = !active,
                label = { Text("发送给 Codex 的消息") }, modifier = Modifier.fillMaxWidth(),
                textStyle = XerverTextStyle.copy(color = V2Text), minLines = if (compact) 2 else 3, maxLines = if (compact) 3 else 6,
                colors = TextFieldDefaults.outlinedTextFieldColors(textColor = V2Text, focusedLabelColor = V2Accent,
                    unfocusedLabelColor = V2Dim, cursorColor = V2Accent))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(repeatAlerts, { repeatAlerts = it }, enabled = !active,
                colors = CheckboxDefaults.colors(checkedColor = V2Accent))
            Text("持续监控：再次从忙变闲时提醒", color = V2Text, fontSize = 15.sp)
        }
        if (!compact) Text("任一卡达标且节点无排队任务才提醒；默认提醒一次后停止。", color = V2Dim, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            V2ActionButton(if (active) "停止监控" else if (thread.isBlank()) "本地试跑" else "启动并发送提醒",
                Icons.Rounded.Refresh, false) {
                if (active) watcher.stop() else watcher.start(port, IdleRule(cards, util.toDoubleOrNull() ?: -1.0,
                    memory.toIntOrNull() ?: 0, seconds.toIntOrNull() ?: 0, thread, executable, message, repeatAlerts))
            }
            Text(watcher.status, color = V2Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun V2CodexIdleHelp(onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    val panel = if (LocalV2DarkText.current) Color(0xFFF8FAFF) else Color(0xFF172033)
    Dialog(onDismissRequest = onClose) {
        Surface(
            modifier = Modifier.widthIn(max = 670.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp), color = panel, elevation = 12.dp,
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Codex 空闲提醒 · 使用方法", color = V2Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        V2CodexHelpStep("1. 获取对话 ID",
                            "在本机桌面 Codex 打开目标对话，问「帮我查这条对话的 ID，我要填到 Xerver」。把返回的 UUID 复制到 Xerver 的「Codex 对话 ID」。")
                        V2CodexHelpStep("2. 安装完整版 Codex CLI",
                            "打开下方官方说明，按 Windows 的安装步骤操作，不要只从桌面端目录复制一个 codex.exe。安装后重新打开 PowerShell，运行 codex --version 检查，再运行 codex 登录同一个账号。")
                        Text("(Get-Command codex.exe).Source", color = V2Accent, fontSize = 15.sp)
                        Text("如果 Xerver 未自动找到完整版，把上面命令返回的 codex.exe 完整路径填入 Xerver。", color = V2Dim, fontSize = 15.sp)
                        V2CodexHelpStep("3. 完全退出桌面 Codex，再启动监控",
                            "先退出桌面 Codex（仅关窗口可能不够），并退出打开了同一对话的交互式 CLI。回到 Xerver，勾选显卡、设定阈值和持续时间，填提醒消息，再点「启动并发送提醒」。Xerver 会在达标时自动调用 CLI。")
                        V2CodexHelpStep("4. 先停止监控，再打开桌面 Codex",
                            "如果正在发送，先等 Xerver 显示发送结果；持续监控模式下再点「停止监控」，确认已停止后才重新打开桌面 Codex。否则两个进程可能争用同一对话，导致消息到达却没有回复。")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                    V2ActionButton("官方安装说明", Icons.Rounded.FolderOpen, false) {
                        runCatching { uri.openUri("https://github.com/openai/codex#installing-and-running-codex-cli") }
                    }
                    V2ActionButton("关闭", Icons.Rounded.CheckCircle, false, onClose)
                }
            }
        }
    }
}

@Composable
private fun V2CodexHelpStep(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = V2Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(description, color = V2Dim, fontSize = 15.sp)
    }
}

@Composable
private fun V2Field(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    secret: Boolean = false,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        enabled = enabled,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 14.sp) },
        modifier = modifier,
        singleLine = true,
        textStyle = XerverTextStyle.copy(fontSize = 16.sp, color = V2Text),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = TextFieldDefaults.outlinedTextFieldColors(
            textColor = V2Text,
            cursorColor = V2Accent,
            focusedBorderColor = V2Accent.copy(alpha = 0.75f),
            unfocusedBorderColor = Color.White.copy(alpha = 0.11f),
            focusedLabelColor = V2Accent,
            unfocusedLabelColor = V2Muted,
            backgroundColor = Color.White.copy(alpha = 0.025f),
        ),
    )
}

@Composable
private fun V2EmptyState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = V2Muted, fontSize = 16.sp)
    }
}

private fun List<Double>.averageOrZero(): Double = if (isEmpty()) 0.0 else average()

private fun formatDiskSize(gigabytes: Double): String = when {
    gigabytes >= 1024.0 -> "%.2f TB".format(gigabytes / 1024.0)
    else -> "%.1f GB".format(gigabytes)
}

private fun copyTaskToClipboard(task: MonitorTask): Boolean = runCatching {
    val text = listOf(
        "PID: ${task.pid}",
        "User: ${task.user}",
        "CPU%: ${task.cpuPercent}",
        "Mem%: ${task.memoryPercent}",
        "GPU: ${task.gpu}",
        "State: ${task.state}",
        "Command: ${task.command}",
        "Time: ${task.elapsed}",
        "Started at (server time): ${task.startedAt}",
        "Note: ${task.note}",
    ).joinToString("\n")
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    true
}.getOrDefault(false)

private fun chooseWallpaper(): String? {
    val dialog = FileDialog(null as Frame?, "选择 Xerver 壁纸", FileDialog.LOAD)
    dialog.filenameFilter = java.io.FilenameFilter { _, name ->
        name.lowercase().endsWith(".png") || name.lowercase().endsWith(".jpg") || name.lowercase().endsWith(".jpeg") || name.lowercase().endsWith(".webp")
    }
    dialog.isVisible = true
    val file = dialog.file ?: return null
    return File(dialog.directory, file).absolutePath
}

private fun chooseServerConfig(save: Boolean): File? {
    val dialog = FileDialog(null as Frame?, if (save) "导出服务器配置" else "导入服务器配置",
        if (save) FileDialog.SAVE else FileDialog.LOAD)
    if (save) dialog.file = "xerver-servers.json"
    dialog.filenameFilter = java.io.FilenameFilter { _, name -> name.endsWith(".json", true) }
    return try {
        dialog.isVisible = true
        dialog.file?.let { File(dialog.directory, it) }
    } finally { dialog.dispose() }
}
