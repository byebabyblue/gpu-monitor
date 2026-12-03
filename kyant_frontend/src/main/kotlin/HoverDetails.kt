import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import com.kyant.backdrop.Backdrop
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TaskCommandTooltip(backdrop: Backdrop, task: MonitorTask, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    TooltipArea(
        modifier = modifier,
        delayMillis = 350,
        tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(12.dp, 18.dp)),
        tooltip = { TaskCommandDetails(backdrop, task) },
        content = content,
    )
}

@Composable
internal fun TaskCommandDetails(backdrop: Backdrop, task: MonitorTask) {
    V2GlassSurface(
        backdrop = backdrop,
        shape = RoundedCornerShape(14.dp),
        tintAlpha = 0.30f,
        blurRadius = 22.dp, blurLevelOverride = BlurLevelMedium,
        modifier = Modifier.widthIn(max = 720.dp).heightIn(max = 440.dp),
    ) {
        SelectionContainer {
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("完整命令 · PID：${task.pid}", color = V2Text, fontSize = 16.sp)
                val gpu = when (task.gpu) {
                    "●" -> "显卡任务（未提供卡号）"
                    "", "—" -> "未关联显卡"
                    else -> "显卡：${task.gpu}"
                }
                Text("$gpu    时长：${task.elapsed.ifBlank { "未知" }}    状态：${task.state.ifBlank { "未知" }}",
                    color = V2Dim, fontSize = 14.sp)
                Text("启动时间（服务器时间）：${task.startedAt.ifBlank { "未提供" }}", color = V2Dim, fontSize = 14.sp)
                Text(task.command.ifBlank { "命令不可用" }, color = V2Text, fontSize = 15.sp, softWrap = true)
            }
        }
    }
}

internal data class GpuChartCursor(val timestampSeconds: Double, val percent: Double, val xFraction: Float, val yFraction: Float)

internal fun gpuChartCursor(
    x: Float, y: Float, width: Float, height: Float, density: Float,
    windowEndSeconds: Double, rangeMinutes: Int,
): GpuChartCursor? {
    val left = 42f * density
    val top = 8f * density
    val right = width - 5f * density
    val bottom = height - 8f * density
    if (!x.isFinite() || !y.isFinite() || right <= left || bottom <= top ||
        x !in left..right || y !in top..bottom || !windowEndSeconds.isFinite()) return null
    val fx = (x - left) / (right - left)
    val fy = (bottom - y) / (bottom - top)
    return GpuChartCursor(windowEndSeconds - (1.0 - fx) * rangeMinutes.coerceAtLeast(1) * 60.0,
        fy * 100.0, fx, fy)
}

/** Returns the ordinate of the drawn straight-line segment, never extrapolating beyond samples. */
internal fun gpuChartValueAt(points: List<HistoryPoint>, timestampSeconds: Double): Double? {
    if (!timestampSeconds.isFinite() || points.isEmpty()) return null
    var low = 0
    var high = points.lastIndex
    if (timestampSeconds < points.first().timestampSeconds || timestampSeconds > points.last().timestampSeconds) return null
    while (low <= high) {
        val mid = (low + high).ushr(1)
        val point = points[mid]
        when {
            point.timestampSeconds < timestampSeconds -> low = mid + 1
            point.timestampSeconds > timestampSeconds -> high = mid - 1
            else -> return point.value.coerceIn(0.0, 100.0)
        }
    }
    if (high < 0 || low >= points.size) return null
    val a = points[high]
    val b = points[low]
    val fraction = (timestampSeconds - a.timestampSeconds) / (b.timestampSeconds - a.timestampSeconds)
    return a.value.coerceIn(0.0, 100.0) + fraction * (b.value.coerceIn(0.0, 100.0) - a.value.coerceIn(0.0, 100.0))
}

internal data class ChartTimeTick(val timestampSeconds: Double, val label: String)

internal fun gpuChartTimeTicks(end: Double, rangeMinutes: Int, widthDp: Float, fontScale: Float): List<ChartTimeTick> {
    if (!end.isFinite() || widthDp <= 0) return emptyList()
    val duration = rangeMinutes.coerceAtLeast(1) * 60.0
    val start = end - duration
    val options = when {
        rangeMinutes >= 1440 -> listOf(7200, 14400, 21600, 43200, 86400)
        rangeMinutes >= 360 -> listOf(3600, 7200, 10800, 21600)
        rangeMinutes >= 60 -> listOf(600, 900, 1200, 1800, 3600)
        else -> listOf(180, 300, 600, 900)
    }
    // End labels shift half a label into the plot; leave room for that shift too.
    val spacing = maxOf(48f, 37f * fontScale) * 1.5f + 8f
    val step = (options.firstOrNull { duration / it * spacing <= widthDp } ?: options.last()).toDouble()
    val zone = java.time.ZoneId.systemDefault()
    val midnight = java.time.Instant.ofEpochSecond(end.toLong()).atZone(zone).toLocalDate().atStartOfDay(zone).toEpochSecond().toDouble()
    val first = midnight + kotlin.math.ceil((start - midnight) / step) * step
    val formatter = java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
    val ticks = mutableListOf<ChartTimeTick>()
    var stamp = first
    while (stamp <= end && ticks.size < 32) {
        ticks += ChartTimeTick(stamp, formatter.format(java.time.Instant.ofEpochSecond(stamp.toLong())))
        stamp += step
    }
    return ticks
}
