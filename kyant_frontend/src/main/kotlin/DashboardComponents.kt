import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val V2Background = Color(0xFF070C17)
internal val V2Accent
    @Composable get() = if (LocalV2DarkText.current) Color(0xFF1D5FAD) else Color(0xFF91B9FF)
internal val V2AccentStrong
    @Composable get() = if (LocalV2DarkText.current) Color(0xFF0867D1) else Color(0xFF64A0FF)
internal val V2Green
    @Composable get() = if (LocalV2DarkText.current) Color(0xFF087947) else Color(0xFF61E4A6)
internal val V2Yellow
    @Composable get() = if (LocalV2DarkText.current) Color(0xFF84520A) else Color(0xFFFFC76A)
internal val V2Red
    @Composable get() = if (LocalV2DarkText.current) Color(0xFFB82642) else Color(0xFFFF778D)
internal val V2Cyan
    @Composable get() = if (LocalV2DarkText.current) Color(0xFF006875) else Color(0xFF66DFE8)
internal val LocalV2CardBlurLevel = staticCompositionLocalOf { BlurLevelOff }
internal val LocalV2DarkText = staticCompositionLocalOf { false }
internal val LocalV2TopBarBlurLevel = staticCompositionLocalOf { BlurLevelMedium }
internal val LocalV2BottomBarBlurLevel = staticCompositionLocalOf { BlurLevelMedium }
internal val LocalV2GlassTint = staticCompositionLocalOf { "clear" }

internal fun blurRadiusForLevel(baseRadius: Dp, level: Int): Dp =
    (baseRadius.value * blurScaleForLevel(level)).dp

internal val V2Text: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalV2DarkText.current) Color(0xFF111827) else Color(0xFFF4F7FF)

internal val V2Dim: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalV2DarkText.current) Color(0xFF1F2937) else Color(0xFFDCE5F4)

internal val V2Muted: Color
    @Composable
    @ReadOnlyComposable
    get() = if (LocalV2DarkText.current) Color(0xFF374151) else Color(0xFFC3D0E5)

private val chartColors = listOf(
    Color(0xFF72A8FF),
    Color(0xFF63E0B0),
    Color(0xFFFFC568),
    Color(0xFFFF7E96),
    Color(0xFFC18BFF),
    Color(0xFF57D7E6),
    Color(0xFFFF9E64),
    Color(0xFF9ADB70),
)

private data class V2WallpaperFrame(
    val path: String?,
    val bitmap: ImageBitmap?,
)

@Composable
internal fun V2Backdrop(
    backdrop: LayerBackdrop,
    wallpaperPath: String,
    onWallpaperReady: (String) -> Unit = {},
) {
    val darkText = LocalV2DarkText.current
    val latestOnWallpaperReady by rememberUpdatedState(onWallpaperReady)
    val wallpaperFrame by produceState(
        initialValue = V2WallpaperFrame(path = null, bitmap = null),
        wallpaperPath,
    ) {
        val requestedPath = wallpaperPath
        value = V2WallpaperFrame(path = null, bitmap = null)
        val bitmap = if (requestedPath.isBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    org.jetbrains.skia.Image.makeFromEncoded(File(requestedPath).readBytes()).toComposeImageBitmap()
                }.getOrNull()
            }
        }
        value = V2WallpaperFrame(path = requestedPath, bitmap = bitmap)
    }
    LaunchedEffect(wallpaperFrame.path, wallpaperPath) {
        if (wallpaperFrame.path == wallpaperPath) {
            latestOnWallpaperReady(wallpaperPath)
        }
    }
    val loadedWallpaper = wallpaperFrame.bitmap
    Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
        if (loadedWallpaper != null) {
            Image(
                bitmap = loadedWallpaper,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            if (loadedWallpaper == null) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = if (darkText) {
                            listOf(Color(0xFFE5EDF8), Color(0xFFD7E2F1), Color(0xFFF0E5F7))
                        } else {
                            listOf(Color(0xFF11233F), V2Background, Color(0xFF20122F))
                        },
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    )
                )
                drawRect(Brush.radialGradient(
                    listOf(Color(0xFF4E84FF).copy(alpha = if (darkText) 0.20f else 0.32f), Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.16f), radius = size.minDimension * 0.65f,
                ))
                drawRect(Brush.radialGradient(
                    listOf(Color(0xFFB765FF).copy(alpha = if (darkText) 0.17f else 0.27f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.80f), radius = size.minDimension * 0.60f,
                ))
                drawRect(Brush.radialGradient(
                    listOf(Color(0xFF35E4BB).copy(alpha = if (darkText) 0.10f else 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.62f, size.height * 0.18f), radius = size.minDimension * 0.42f,
                ))
            }
        }
    }
}

@Composable
internal fun V2GlassSurface(
    backdrop: Backdrop,
    modifier: Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    tintColor: Color? = null,
    tintAlpha: Float = 0.25f,
    blurRadius: Dp = 14.dp,
    lensRadius: Dp = 29.dp,
    lensAmount: Dp? = null,
    lensDepthEffect: Boolean = false,
    blurLevelOverride: Int? = null,
    content: @Composable () -> Unit,
) {
    val darkText = LocalV2DarkText.current
    val surfaceBlurRadius = blurRadiusForLevel(
        baseRadius = blurRadius,
        level = blurLevelOverride ?: LocalV2CardBlurLevel.current,
    )
    val tintMode = LocalV2GlassTint.current
    val themedTint = when (tintMode) {
        "ice" -> Color(0xFF4897F5)
        "violet" -> Color(0xFFA16DE8)
        "aqua" -> Color(0xFF27B99E)
        "warm" -> Color(0xFFF0AA45)
        else -> Color.White
    }
    val explicitTint = tintColor != null && tintColor != Color.White
    val pureGlass = tintMode == "clear" && !explicitTint
    val tintStrength = (tintAlpha / 0.20f).coerceIn(0.65f, 1.35f)
    val themedAlpha = when (tintMode) {
        "clear" -> if (darkText) 0.025f else 0.012f
        else -> if (darkText) 0.24f else 0.20f
    } * tintStrength
    val surfaceTint = if (explicitTint) tintColor else themedTint
    val surfaceAlpha = if (explicitTint) tintAlpha else themedAlpha
    val gradientTint = if (explicitTint) Color(0xFF8DB7FF) else themedTint
    val gradientTintAlpha = if (explicitTint) 0.055f else if (tintMode == "clear") 0.006f else 0.10f
    Box(
        modifier = modifier
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    if (surfaceBlurRadius > 0.dp) blur(surfaceBlurRadius.toPx())
                    val resolvedLensHeight = if (pureGlass) 24.dp else lensRadius
                    val resolvedLensAmount = if (pureGlass) {
                        10.dp
                    } else {
                        lensAmount ?: (lensRadius.value * 0.72f).dp
                    }
                    lens(
                        resolvedLensHeight.toPx(),
                        resolvedLensAmount.toPx(),
                        lensDepthEffect,
                        false,
                    )
                },
                highlight = { Highlight.Ambient },
                onDrawSurface = {
                    if (pureGlass) {
                        drawRect((if (darkText) Color.White else Color(0xFF101A2A)).copy(alpha = if (darkText) 0.16f else 0.42f))
                        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.035f), Color.Transparent)))
                    } else {
                        drawRect(surfaceTint.copy(alpha = surfaceAlpha))
                        if (!darkText) drawRect(Color(0xFF08121F).copy(alpha = 0.32f))
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (explicitTint) 0.105f else 0.050f),
                                    gradientTint.copy(alpha = gradientTintAlpha),
                                    Color.Transparent,
                                ),
                                start = Offset.Zero,
                                end = Offset(size.width, size.height),
                            )
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (explicitTint) 0.045f else 0.025f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = if (explicitTint) 0.075f else 0.035f),
                                )
                            )
                        )
                    }
                },
            ),
        content = { content() },
    )
}

@Composable
internal fun V2PureGlassSurface(
    backdrop: Backdrop,
    modifier: Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    readabilityAware: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkText = LocalV2DarkText.current
    val tintMode = LocalV2GlassTint.current
    if (tintMode != "clear") {
        V2GlassSurface(
            backdrop = backdrop,
            modifier = modifier,
            shape = shape,
            tintAlpha = 0.20f,
            blurLevelOverride = if (readabilityAware) null else BlurLevelOff,
            content = content,
        )
        return
    }
    val cardBlurRadius = blurRadiusForLevel(
        baseRadius = 14.dp,
        level = if (readabilityAware) LocalV2CardBlurLevel.current else BlurLevelOff,
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    if (cardBlurRadius > 0.dp) blur(cardBlurRadius.toPx())
                    lens(24.dp.toPx(), 10.dp.toPx())
                },
                highlight = { Highlight.Ambient },
                onDrawSurface = {
                    drawRect((if (darkText) Color.White else Color(0xFF101A2A)).copy(alpha = if (darkText) 0.16f else 0.42f))
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.035f), Color.Transparent)))
                },
            ),
        content = { content() },
    )
}

@Composable
internal fun V2Header(
    backdrop: Backdrop,
    page: V2Tab,
    apiOnline: Boolean,
    apiMessage: String,
    onRefresh: () -> Unit,
) {
    val topBarBlurLevel = LocalV2TopBarBlurLevel.current
    V2GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        shape = RoundedCornerShape(32.dp),
        tintColor = null,
        tintAlpha = 0.055f,
        blurRadius = 13.dp,
        lensRadius = 38.dp,
        blurLevelOverride = topBarBlurLevel,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 23.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = page.icon,
                contentDescription = null,
                tint = V2AccentStrong,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(13.dp))
            Column {
                Text(page.label, color = V2Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            V2StatusPill(apiOnline, apiMessage, onRefresh)
        }
    }
}

@Composable
private fun V2StatusPill(online: Boolean, message: String, onRefresh: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(15.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(onClick = onRefresh)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("●", color = if (online) V2Green else V2Yellow, fontSize = 14.sp)
        Spacer(Modifier.width(7.dp))
        Text(message, color = V2Dim, fontSize = 15.sp)
    }
}

@Composable
internal fun V2BottomBar(
    backdrop: Backdrop,
    selectedTab: V2Tab,
    onSelected: (V2Tab) -> Unit,
) {
    val bottomBarBlurLevel = LocalV2BottomBarBlurLevel.current
    val bottomSliderBlurRadius = blurRadiusForLevel(10.dp, bottomBarBlurLevel)
    val clickBlocker = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 110.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        V2GlassSurface(
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().height(76.dp),
            shape = RoundedCornerShape(38.dp),
            tintColor = null,
            tintAlpha = 0.055f,
            blurRadius = 13.dp,
            lensRadius = 20.dp,
            lensAmount = 12.dp,
            lensDepthEffect = true,
            blurLevelOverride = bottomBarBlurLevel,
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().clickable(
                        interactionSource = clickBlocker,
                        indication = null,
                        onClick = {},
                    )
                )
                BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
                val tabs = V2Tab.entries
                val itemWidth = maxWidth / tabs.size.toFloat()
                val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
                val sliderOffset by animateDpAsState(
                    targetValue = itemWidth * selectedIndex.toFloat(),
                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 330f),
                    label = "v2-bottom-slider",
                )
                val sliderShape = RoundedCornerShape(30.dp)
                Box(
                    modifier = Modifier
                        .offset(x = sliderOffset)
                        .width(itemWidth)
                        .fillMaxHeight()
                        .clip(sliderShape)
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { sliderShape },
                            effects = {
                                vibrancy()
                                if (bottomSliderBlurRadius > 0.dp) blur(bottomSliderBlurRadius.toPx())
                                lens(16.dp.toPx(), 10.dp.toPx(), true, false)
                            },
                            highlight = { Highlight.Ambient },
                            onDrawSurface = {
                                drawRect(Color.White.copy(alpha = 0.075f))
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.11f),
                                            Color.White.copy(alpha = 0.02f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width * 0.24f, 0f),
                                        radius = size.width * 0.92f,
                                    )
                                )
                            },
                    )
                )
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEach { tab ->
                        val selected = tab == selectedTab
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(30.dp))
                                .clickable { onSelected(tab) }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) V2Text else V2Dim,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                tab.label,
                                color = if (selected) V2Text else V2Dim,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun V2SegmentedSlider(
    backdrop: Backdrop,
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
) {
    if (labels.isEmpty()) return
    val controlHeight = maxOf(height.value, 24f * LocalDensity.current.fontScale + 12f).dp
    val selectedSurface = if (LocalV2DarkText.current) Color(0xFF0867D1).copy(alpha = 0.16f) else Color(0xFF081B35).copy(alpha = 0.50f)
    val sliderBlurRadius = blurRadiusForLevel(8.dp, LocalV2CardBlurLevel.current)
    val safeIndex = selectedIndex.coerceIn(0, labels.lastIndex)
    val shape = RoundedCornerShape(controlHeight / 2)
    BoxWithConstraints(
        modifier = modifier.height(controlHeight).clip(shape)
            .background(Color.White.copy(alpha = 0.045f)),
    ) {
        val itemWidth = maxWidth / labels.size.toFloat()
        val sliderOffset by animateDpAsState(
            targetValue = itemWidth * safeIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.76f, stiffness = 360f),
            label = "v2-segment-slider",
        )
        if (selectedIndex >= 0) Box(
            Modifier.offset(x = sliderOffset).width(itemWidth).fillMaxHeight()
                .clip(shape)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        vibrancy()
                        if (sliderBlurRadius > 0.dp) blur(sliderBlurRadius.toPx())
                        lens(24.dp.toPx(), 17.dp.toPx())
                    },
                    highlight = { Highlight.Ambient },
                    onDrawSurface = {
                        drawRect(selectedSurface)
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.12f),
                                    Color.White.copy(alpha = 0.025f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.26f, 0f),
                                radius = size.width,
                            )
                        )
                    },
                )
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape).clickable { onSelected(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (selectedIndex >= 0 && index == safeIndex) V2Text else V2Dim,
                        fontSize = 14.sp,
                        fontWeight = if (index == safeIndex) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun V2SummaryChip(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.045f))
            .padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Text(title, color = V2Muted, fontSize = 14.sp)
        Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun V2MetricRing(
    title: String,
    value: Double,
    subtitle: String,
    modifier: Modifier = Modifier,
    diameter: Dp = 96.dp,
) {
    val usageColor = v2UsageColor(value)
    val trackColor = V2Muted.copy(alpha = 0.15f)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 7.dp.toPx()
                val inset = stroke / 2f + 3.dp.toPx()
                val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                drawArc(
                    trackColor, -90f, 360f, false,
                    Offset(inset, inset), arcSize, style = Stroke(stroke),
                )
                drawArc(
                    usageColor, -90f,
                    value.coerceIn(0.0, 100.0).toFloat() * 3.6f, false,
                    Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Text("${value.roundToInt()}%", color = V2Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, color = V2Dim, fontSize = 16.sp, fontWeight = FontWeight.Normal)
        Text(
            subtitle,
            color = V2Muted,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun V2UsageBar(label: String, value: Double, color: Color = v2UsageColor(value)) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = V2Dim, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Text("${value.roundToInt()}%", color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Box(
            Modifier.fillMaxWidth().height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.07f))
        ) {
            Box(
                Modifier.fillMaxWidth(value.coerceIn(0.0, 100.0).toFloat() / 100f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
    }
}

@Composable
internal fun V2ServerSidebar(
    backdrop: Backdrop,
    servers: List<MonitorServer>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier,
) {
    val sliderBlurRadius = blurRadiusForLevel(9.dp, LocalV2CardBlurLevel.current)
    val itemHeight = maxOf(76f, 48f * LocalDensity.current.fontScale + 22f).dp
    val itemSpacing = 8.dp
    val sliderOffset by animateDpAsState(
        targetValue = (itemHeight + itemSpacing) * selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 330f),
        label = "v2-server-slider",
    )
    val sliderShape = RoundedCornerShape(17.dp)
    val scroll = rememberScrollState()
    val sidebarDensity = LocalDensity.current.density
    LaunchedEffect(selectedIndex, itemHeight, sidebarDensity) {
        val approximate = (selectedIndex * (itemHeight.value + itemSpacing.value) * sidebarDensity).toInt()
        if (approximate < scroll.value || approximate > scroll.value + 420) {
            scroll.animateScrollTo(max(0, approximate - 110))
        }
    }
    V2GlassSurface(backdrop, modifier, RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Text("服务器", color = V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                Box(
                    Modifier.offset(y = sliderOffset).fillMaxWidth().height(itemHeight)
                        .clip(sliderShape)
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { sliderShape },
                            effects = {
                                vibrancy()
                                if (sliderBlurRadius > 0.dp) blur(sliderBlurRadius.toPx())
                                lens(27.dp.toPx(), 19.dp.toPx())
                            },
                            highlight = { Highlight.Ambient },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = 0.085f)) },
                        )
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(itemSpacing)) {
                    servers.forEachIndexed { index, server ->
                        Column(
                            Modifier.fillMaxWidth().height(itemHeight)
                                .clip(RoundedCornerShape(17.dp))
                                .clickable { onSelected(index) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "●",
                                    color = when {
                                        server.isShowcase -> V2AccentStrong
                                        server.connected -> V2Green
                                        else -> V2Red
                                    },
                                    fontSize = 14.sp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    server.name,
                                    color = V2Text,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                if (server.isShowcase) "演示数据"
                                else "显卡 ${server.averageGpuPercent.roundToInt()}% · ${server.gpus.size} 张",
                                color = if (index == selectedIndex) V2Accent else V2Dim,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun V2GpuLineChart(
    backdrop: Backdrop,
    history: List<GpuHistorySeries>,
    rangeMinutes: Int,
    modifier: Modifier = Modifier,
    memory: Boolean = false,
    windowEndSeconds: Double = remember(history) { System.currentTimeMillis() / 1000.0 },
) {
    val windowStartSeconds = windowEndSeconds - rangeMinutes.coerceAtLeast(1) * 60.0
    val visible = remember(history, memory, rangeMinutes, windowEndSeconds) { history.take(8).map { series ->
        series.copy(
            points = series.points.mapNotNull { point ->
                if (memory) point.memoryPercent?.let { point.copy(value = it) } else point
            }.filter { point ->
                point.timestampSeconds.isFinite() && point.value.isFinite() && point.timestampSeconds in windowStartSeconds..windowEndSeconds
            }.sortedBy { it.timestampSeconds }.distinctBy { it.timestampSeconds },
        )
    } }
    var pointer by remember(rangeMinutes, memory) { mutableStateOf<Offset?>(null) }
    var plotSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val cursor = pointer?.let {
        gpuChartCursor(it.x, it.y, plotSize.width.toFloat(), plotSize.height.toFloat(), density, windowEndSeconds, rangeMinutes)
    }
    val cursorValues = cursor?.let { c -> visible.map { series -> gpuChartValueAt(series.points, c.timestampSeconds) } }.orEmpty()
    val ink = V2Muted
    val tooltipColor = if (LocalV2DarkText.current) Color(0xFFF6F8FE) else Color(0xFF162234)
    val lineColors = if (LocalV2DarkText.current) listOf(Color(0xFF0867D1), Color(0xFF087947), Color(0xFF84520A), Color(0xFFB82642), Color(0xFF7839B3), Color(0xFF006875), Color(0xFFAA5915), Color(0xFF59761A)) else chartColors
    V2GlassSurface(backdrop, modifier, RoundedCornerShape(22.dp), tintAlpha = 0.20f) {
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(if (memory) "显存占用历史" else "显卡利用率历史", color = if (memory) V2Cyan else V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    visible.take(8).forEachIndexed { index, series ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(lineColors[index % lineColors.size]))
                            Spacer(Modifier.width(4.dp))
                            Text("${series.index}", color = V2Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                TooltipArea(
                    modifier = Modifier.fillMaxSize().onSizeChanged { plotSize = it }
                        .onPointerEvent(PointerEventType.Move) { pointer = it.changes.firstOrNull()?.position }
                        .onPointerEvent(PointerEventType.Enter) { pointer = it.changes.firstOrNull()?.position }
                        .onPointerEvent(PointerEventType.Exit) { pointer = null },
                    delayMillis = 0,
                    tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(14.dp, 16.dp)),
                    tooltip = {
                        if (cursor != null) V2GlassSurface(backdrop, Modifier, RoundedCornerShape(12.dp), tintAlpha = 0.30f, blurRadius = 22.dp, blurLevelOverride = BlurLevelMedium) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("时间：${gpuChartTime(cursor.timestampSeconds)}", color = V2Text, fontSize = 14.sp)
                                Text("纵坐标：${"%.1f".format(cursor.percent)}%", color = V2Dim, fontSize = 14.sp)
                                visible.forEachIndexed { i, series ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(7.dp).background(lineColors[i]))
                                        Spacer(Modifier.width(6.dp))
                                        Text("显卡 ${series.index}：${cursorValues.getOrNull(i)?.let { "%.1f%%".format(it) } ?: "该时刻无数据"}",
                                            color = V2Text, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    },
                ) {
                Canvas(Modifier.fillMaxSize()) {
                    val left = 42.dp.toPx()
                    val top = 8.dp.toPx()
                    val right = size.width - 5.dp.toPx()
                    val bottom = size.height - 8.dp.toPx()
                    for (step in 0..4) {
                        val y = top + (bottom - top) * step / 4f
                        drawLine(
                            ink.copy(alpha = 0.16f),
                            Offset(left, y), Offset(right, y), 1.dp.toPx(),
                        )
                    }
                    if (visible.any { it.points.isNotEmpty() }) {
                        visible.take(8).forEachIndexed { index, series ->
                            if (series.points.size < 2) return@forEachIndexed
                            val path = Path()
                            series.points.forEachIndexed { pointIndex, point ->
                                val x = left + gpuHistoryWindowFraction(
                                    timestampSeconds = point.timestampSeconds,
                                    windowEndSeconds = windowEndSeconds,
                                    rangeMinutes = rangeMinutes,
                                ) * (right - left)
                                val y = bottom - (point.value.coerceIn(0.0, 100.0).toFloat() / 100f) * (bottom - top)
                                if (pointIndex == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path,
                                color = lineColors[index % lineColors.size],
                                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    if (cursor != null) {
                        val x = left + cursor.xFraction * (right - left)
                        val y = bottom - cursor.yFraction * (bottom - top)
                        drawLine(ink.copy(alpha = 0.85f), Offset(x, top), Offset(x, bottom), 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                        drawLine(ink.copy(alpha = 0.55f), Offset(left, y), Offset(right, y), 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                        cursorValues.forEachIndexed { i, value ->
                            if (value != null) {
                                val dot = Offset(x, bottom - value.toFloat() / 100f * (bottom - top))
                                drawCircle(tooltipColor, 5.dp.toPx(), dot)
                                drawCircle(lineColors[i], 3.dp.toPx(), dot)
                            }
                        }
                    }
                }
                }
                Column(Modifier.fillMaxHeight().padding(vertical = 1.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("100%", color = ink, fontSize = 12.sp)
                    Text("50%", color = ink, fontSize = 12.sp)
                    Text("0%", color = ink, fontSize = 12.sp)
                }
                if (visible.none { it.points.size >= 2 }) {
                    Text(
                        "正在积累历史数据",
                        color = V2Muted,
                        fontSize = 16.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 42.dp, end = 5.dp)) {
                val tickFontScale = LocalDensity.current.fontScale
                val ticks = gpuChartTimeTicks(windowEndSeconds, rangeMinutes, maxWidth.value, tickFontScale)
                val labelWidth = maxOf(48f, 37f * tickFontScale).dp
                val textWidth = maxWidth
                Box(Modifier.fillMaxWidth().height((20f * tickFontScale).dp)) {
                    ticks.forEach { tick ->
                        val center = textWidth * gpuHistoryWindowFraction(tick.timestampSeconds, windowEndSeconds, rangeMinutes)
                        Text(tick.label, color = V2Muted, fontSize = 12.sp, maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.offset(x = (center - labelWidth / 2).coerceIn(0.dp, (textWidth - labelWidth).coerceAtLeast(0.dp)))
                                .width(labelWidth))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 42.dp, end = 5.dp)) {
                Text(gpuChartTime(windowStartSeconds).substringBefore(' '), color = V2Muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(gpuChartTime(windowEndSeconds).substringBefore(' '), color = V2Muted, fontSize = 12.sp)
            }
        }
    }
}

internal fun gpuChartTime(timestampSeconds: Double): String = runCatching {
    DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli((timestampSeconds * 1000).roundToLong()))
}.getOrDefault("时间未知")

internal fun gpuHistoryRangeLabel(rangeMinutes: Int): String = when (rangeMinutes) {
    15 -> "15分钟"
    60 -> "1小时"
    6 * 60 -> "6小时"
    24 * 60 -> "24小时"
    else -> if (rangeMinutes % 60 == 0) "${rangeMinutes / 60}小时" else "${rangeMinutes}分钟"
}

internal fun gpuHistoryWindowFraction(
    timestampSeconds: Double,
    windowEndSeconds: Double,
    rangeMinutes: Int,
): Float {
    val windowSeconds = rangeMinutes.coerceAtLeast(1) * 60.0
    val windowStartSeconds = windowEndSeconds - windowSeconds
    return ((timestampSeconds - windowStartSeconds) / windowSeconds).toFloat().coerceIn(0f, 1f)
}

@Composable
internal fun V2GpuHeatmap(
    backdrop: Backdrop,
    history: List<GpuHistorySeries>,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(history) { hourlyMatrix(history) }
    V2GlassSurface(backdrop, modifier, RoundedCornerShape(22.dp), tintAlpha = 0.19f) {
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column {
                    Text("每小时显卡负载", color = V2Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("空闲", color = V2Muted, fontSize = 13.sp)
                    listOf(15.0, 45.0, 75.0, 95.0).forEach { value ->
                        Box(
                            Modifier.size(11.dp).clip(RoundedCornerShape(3.dp))
                                .background(heatColor(value))
                        )
                    }
                    Text("繁忙", color = V2Muted, fontSize = 13.sp)
                }
            }
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val rows = max(1, matrix.size)
                val columns = 24
                val gap = 3.dp.toPx()
                val labelWidth = 36.dp.toPx()
                val cellWidth = (size.width - labelWidth - gap * (columns - 1)) / columns
                val cellHeight = (size.height - gap * (rows - 1)) / rows
                for (row in 0 until rows) {
                    for (column in 0 until columns) {
                        val value = matrix.getOrNull(row)?.getOrNull(column) ?: Double.NaN
                        val x = labelWidth + column * (cellWidth + gap)
                        val y = row * (cellHeight + gap)
                        val color = if (value.isNaN()) Color.White.copy(alpha = 0.035f) else heatColor(value)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, y),
                            size = Size(cellWidth.coerceAtLeast(1f), cellHeight.coerceAtLeast(1f)),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                        )
                        drawLine(
                            Color.White.copy(alpha = if (value.isNaN()) 0.025f else 0.10f),
                            Offset(x + 2.dp.toPx(), y + 1.dp.toPx()),
                            Offset(x + cellWidth - 2.dp.toPx(), y + 1.dp.toPx()),
                            0.7.dp.toPx(),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 36.dp)) {
                Text("24小时前", color = V2Muted, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text("12小时前", color = V2Muted, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text("现在", color = V2Muted, fontSize = 13.sp)
            }
        }
    }
}

private fun hourlyMatrix(history: List<GpuHistorySeries>): List<List<Double>> {
    if (history.isEmpty()) return emptyList()
    val endHour = floor(System.currentTimeMillis() / 1000.0 / 3600.0) * 3600.0 + 3600.0
    val startHour = endHour - 24 * 3600.0
    return history.take(8).map { series ->
        val buckets = Array(24) { mutableListOf<Double>() }
        series.dailyPoints.ifEmpty { series.points }.forEach { point ->
            val index = floor((point.timestampSeconds - startHour) / 3600.0).toInt()
            if (index in 0..23) buckets[index].add(point.value)
        }
        buckets.map { values -> if (values.isEmpty()) Double.NaN else values.average() }
    }
}

private fun heatColor(value: Double): Color {
    val fraction = value.coerceIn(0.0, 100.0).toFloat() / 100f
    val base = when {
        value >= 85.0 -> Color(0xFFFF778D)
        value >= 60.0 -> Color(0xFFFFC76A)
        value >= 30.0 -> Color(0xFF66DFE8)
        else -> Color(0xFF64A0FF)
    }
    return base.copy(alpha = 0.16f + fraction * 0.72f)
}

@Composable
internal fun v2UsageColor(value: Double): Color = when {
    value >= 85.0 -> V2Red
    value >= 60.0 -> V2Yellow
    else -> V2Green
}
