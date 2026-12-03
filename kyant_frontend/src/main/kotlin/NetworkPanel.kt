import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun V2NetworkPanel(backdrop: Backdrop, server: MonitorServer) {
    val darkText = LocalV2DarkText.current
    val good = if (darkText) Color(0xFF087D53) else V2Green
    val warning = if (darkText) Color(0xFF915B00) else V2Yellow
    val bad = if (darkText) Color(0xFFB51F43) else V2Red
    val age = networkAgeLabel(System.currentTimeMillis() / 1000.0 - server.networkCheckedAt)
    val stale = !server.connected || System.currentTimeMillis() / 1000.0 > (server.networkNextCheckAt.takeIf { it > 0 } ?: (server.networkCheckedAt + 24 * 3600))
    V2GlassSurface(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("网络连通性", color = V2Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    if (server.networkCheckedAt == 0.0) "等待首轮检测"
                    else if (stale) "历史结果 · $age" else age,
                    color = if (stale) warning else good, fontSize = 13.sp,
                )
            }
            if (server.networkError.isNotBlank()) {
                Text(server.networkError, color = warning, fontSize = 15.sp)
            }
            if (server.network.isEmpty()) {
                Text(if (server.connected) "正在检测百度、GitHub、清华 PyPI 和 PyTorch 官方源…" else "服务器连接后开始检测", color = V2Muted, fontSize = 15.sp)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = networkColumns(maxWidth.value, LocalDensity.current.fontScale)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    server.network.chunked(columns).forEach { probes ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            probes.forEach { probe ->
                                val ping = when (probe.pingStatus) {
                                    "ok" -> "${probe.pingMs?.roundToInt() ?: "—"} ms"
                                    "timeout" -> "超时"
                                    else -> "不可用"
                                }
                                val https = when (probe.httpsStatus) {
                                    "ok" -> "${probe.httpsMs?.roundToInt() ?: "—"} ms"
                                    "http_error" -> "状态 ${probe.httpCode}"
                                    "unavailable" -> "工具不可用"
                                    else -> "连接失败"
                                }
                                val dot = if (stale) V2Muted else when (probe.httpsStatus) {
                                    "ok" -> good
                                    "unavailable" -> warning
                                    else -> bad
                                }
                                TooltipArea(
                                    modifier = Modifier.weight(1f),
                                    tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(12.dp, 16.dp)),
                                    tooltip = {
                                        V2GlassSurface(backdrop, Modifier, RoundedCornerShape(12.dp), tintAlpha = 0.30f, blurRadius = 22.dp, blurLevelOverride = BlurLevelMedium) {
                                            Column(Modifier.padding(12.dp).widthIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Text(probe.label, color = V2Text, fontSize = 16.sp)
                                                Text(probe.url.ifBlank { probe.host }, color = V2Dim, fontSize = 14.sp)
                                                Text("连通检测：$ping    网站响应：$https", color = V2Text, fontSize = 14.sp)
                                            }
                                        }
                                    },
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .background(V2Muted.copy(alpha = 0.07f)).padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(dot))
                                            Spacer(Modifier.width(7.dp))
                                            Text(probe.label, color = V2Text, fontSize = 15.sp,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("连通：$ping", color = if (probe.pingStatus == "ok") V2Dim else warning, fontSize = 14.sp)
                                        Text("响应：$https", color = if (!stale && probe.httpsStatus == "ok") good else warning, fontSize = 14.sp)
                                    }
                                }
                            }
                            repeat(columns - probes.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

internal fun networkColumns(widthDp: Float, fontScale: Float): Int =
    if (widthDp >= 1100f * maxOf(1f, fontScale / 1.35f)) 4 else 2

internal fun networkAgeLabel(ageSeconds: Double): String =
    if (!ageSeconds.isFinite() || ageSeconds < 60) "刚刚" else "${(ageSeconds / 60).toLong()} 分钟前"
