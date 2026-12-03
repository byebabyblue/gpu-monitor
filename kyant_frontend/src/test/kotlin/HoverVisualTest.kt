import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import java.io.File
import javax.swing.SwingUtilities
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.*

class HoverVisualTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun actualPointerShowsChartValuesAndFullCommand() {
        val output = System.getenv("XERVER_HOVER_QA_DIR")?.let(::File) ?: return
        output.mkdirs()
        val command = "python train.py --config configs/long-training-config.yaml --dataset /data/datasets/example --output /data/results/test --batch-size 128 --epochs 100"
        for (light in listOf(true, false)) {
            for (page in listOf("chart", "command")) {
                lateinit var scene: ImageComposeScene
                var frame = 0L
                fun render() { scene.render(frame++ * 16_666_667L).close() }
                fun nodeTexts(node: SemanticsNode): List<String> =
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.children.flatMap(::nodeTexts)
                fun texts() = scene.semanticsOwners.flatMap { nodeTexts(it.unmergedRootSemanticsNode) }
                SwingUtilities.invokeAndWait {
                    scene = ImageComposeScene(width = 900, height = 440, density = Density(1f, 1.35f)) {
                        CompositionLocalProvider(androidx.compose.material.LocalTextStyle provides XerverTextStyle, LocalV2DarkText provides light) {
                            val backdrop = rememberLayerBackdrop()
                            Box(Modifier.fillMaxSize()) {
                                Canvas(Modifier.fillMaxSize().layerBackdrop(backdrop)) { drawRect(if (light) Color(0xFFC8DFF1) else Color(0xFF101D31)) }
                                if (page == "chart") V2GpuLineChart(backdrop,
                                    listOf(
                                        GpuHistorySeries(0,"Test",listOf(HistoryPoint(1000.0,10.0), HistoryPoint(4600.0,90.0))),
                                        GpuHistorySeries(1,"Test",listOf(HistoryPoint(1000.0,80.0), HistoryPoint(4600.0,20.0))),
                                    ), 60, Modifier.fillMaxSize().padding(24.dp), windowEndSeconds = 4600.0)
                                else Box(Modifier.padding(40.dp)) {
                                    TaskCommandTooltip(backdrop, MonitorTask("1234","root",12.0,4.0,"●","S",command,"02:10:30","", "2026-12-02 10:20:30"), Modifier.width(700.dp)) {
                                        Text(command.take(40)+"…", fontSize=16.sp, color=V2Text)
                                    }
                                }
                            }
                        }
                    }
                    repeat(4) { render() }
                    scene.sendPointerEvent(PointerEventType.Move, if (page == "chart") Offset(460f,180f) else Offset(180f,55f))
                }
                try {
                    repeat(30) {
                        Thread.sleep(20)
                        SwingUtilities.invokeAndWait { render() }
                    }
                    SwingUtilities.invokeAndWait {
                        val content = texts()
                        if (page == "chart") {
                            assertTrue(content.any { it.contains("纵坐标") }, content.joinToString())
                            assertTrue(content.any { it.contains("显卡 0：") })
                            assertTrue(content.any { it.contains("时间：") })
                        } else {
                            assertTrue(command in content, content.joinToString())
                            assertTrue(content.none { it.contains("运行账号") })
                            assertTrue(content.any { it.contains("2026-12-02 10:20:30") })
                        }
                        scene.render(frame++ * 16_666_667L).use { img ->
                            img.encodeToData(EncodedImageFormat.PNG)!!.use { file ->
                                output.resolve("$page-" + (if (light) "light" else "dark") + ".png").writeBytes(file.bytes)
                            }
                        }
                        scene.sendPointerEvent(PointerEventType.Exit, Offset(-10f,-10f))
                    }
                    Thread.sleep(50)
                    SwingUtilities.invokeAndWait {
                        render()
                        if (page == "chart") assertTrue(texts().none { it.contains("纵坐标") })
                    }
                } finally { SwingUtilities.invokeAndWait { scene.close() } }
            }
        }
    }
}
