package com.hotspotgate.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.data.RateSample
import com.hotspotgate.app.data.db.TrafficPoint
import com.hotspotgate.app.ui.theme.HgMotion
import com.hotspotgate.app.ui.theme.HgTheme
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 单调三次插值（Fritsch–Carlson）。
 *
 * 普通的样条在尖峰两边会冲过头——网速从 0 跳到 5 MB/s 再回 0，曲线会在 0 下面画出一个负的坑，
 * 像是流量是负的。单调插值保证每一段都不越过两端点，平滑又不撒谎。
 */
fun monotonePath(xs: FloatArray, ys: FloatArray, path: Path = Path()): Path {
    path.reset()
    val n = xs.size
    if (n == 0) return path
    path.moveTo(xs[0], ys[0])
    if (n == 1) return path
    if (n == 2) {
        path.lineTo(xs[1], ys[1])
        return path
    }

    val slopes = FloatArray(n - 1) { i -> (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]) }
    val tangents = FloatArray(n)
    tangents[0] = slopes[0]
    tangents[n - 1] = slopes[n - 2]
    for (i in 1 until n - 1) {
        tangents[i] = if (slopes[i - 1] * slopes[i] <= 0f) 0f else (slopes[i - 1] + slopes[i]) / 2f
    }
    for (i in 0 until n - 1) {
        if (slopes[i] == 0f) {
            tangents[i] = 0f
            tangents[i + 1] = 0f
            continue
        }
        val a = tangents[i] / slopes[i]
        val b = tangents[i + 1] / slopes[i]
        val sum = a * a + b * b
        if (sum > 9f) {
            val t = 3f / sqrt(sum)
            tangents[i] = t * a * slopes[i]
            tangents[i + 1] = t * b * slopes[i]
        }
    }
    for (i in 0 until n - 1) {
        val h = xs[i + 1] - xs[i]
        path.cubicTo(
            xs[i] + h / 3f, ys[i] + tangents[i] * h / 3f,
            xs[i + 1] - h / 3f, ys[i + 1] - tangents[i + 1] * h / 3f,
            xs[i + 1], ys[i + 1],
        )
    }
    return path
}

/**
 * 英雄卡上的实时网速波形。
 *
 * **曲线的位置完全由时间决定**：每个采样点的横坐标 = 右边缘 −（现在 − 采样时刻 − 一个采样间隔）× 每毫秒的像素数。
 * 新点刚到时在右边缘外一格，一个采样间隔后正好走到右边缘；整条线跟着时钟匀速向左流，
 * 数据什么时候到、到得早还是晚，都不会让线跳一下。
 *
 * 上一版是「新数据到了 → 把平移动画重置一格」：可数据更新和动画重置不在同一帧，
 * 中间那一帧整条线先左跳一格再弹回来，每两秒抖一次——这就是之前看到的抖动。
 *
 * 纵轴按「1、1.5、2、3、4、5、6、8 × 10ⁿ」分档，只有峰值跨档时才慢慢缩放；
 * 连续跟着峰值走的话，整条线会一直上下「呼吸」。
 */
@Composable
fun LiveWave(
    samples: List<RateSample>,
    modifier: Modifier = Modifier,
    lineColor: Color,
    fillColor: Color = lineColor,
    secondaryColor: Color? = null,
    windowMs: Long = 120_000L,
    minScale: Float = 96f * 1024,
) {
    // 帧时钟。只在 Canvas 的绘制阶段读它，所以每帧只是重画，不会重组
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) withFrameMillis { now = System.currentTimeMillis() }
    }

    val interval = remember(samples) { averageInterval(samples) }
    val latestAt = samples.lastOrNull()?.at ?: 0L
    val peak = samples.asSequence()
        .filter { it.at >= latestAt - windowMs }
        .maxOfOrNull { max(it.rx, it.tx) } ?: 0L
    val targetScale = niceScale(max(peak.toFloat(), minScale) * 1.15f)
    val scale = remember { Animatable(targetScale) }
    LaunchedEffect(targetScale) {
        scale.animateTo(targetScale, tween(900, easing = HgMotion.Emphasized))
    }

    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val secondaryPath = remember { Path() }

    Canvas(modifier) {
        if (samples.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val pxPerMs = w / windowMs
        val clock = now
        val top = 6.dp.toPx()
        val usable = h - top - 2.dp.toPx()
        val currentScale = scale.value

        fun xOf(at: Long) = w - (clock - interval - at) * pxPerMs
        fun yOf(value: Long) = h - 1.dp.toPx() - (value / currentScale).coerceIn(0f, 1f) * usable

        // 只取看得见的那一段，左边多留一个点让线从画布外进来
        var start = samples.indexOfFirst { xOf(it.at) >= 0f }
        if (start < 0) start = samples.lastIndex
        start = (start - 1).coerceAtLeast(0)
        val count = samples.size - start
        // 下一帧数据迟到时，最后一个点已经走进画布了：水平延到右边缘，别让线在半空断掉
        val lastX = xOf(samples.last().at)
        val extend = lastX < w
        val n = count + if (extend) 1 else 0
        if (n < 2) return@Canvas

        val xs = FloatArray(n)
        val ys = FloatArray(n)
        val txs = FloatArray(n)
        for (i in 0 until count) {
            val sample = samples[start + i]
            xs[i] = xOf(sample.at)
            ys[i] = yOf(sample.rx)
            txs[i] = yOf(sample.tx)
        }
        if (extend) {
            xs[n - 1] = w + 4.dp.toPx()
            ys[n - 1] = ys[n - 2]
            txs[n - 1] = txs[n - 2]
        }

        // 只裁左右，切掉伸出画布的线头。上下不裁：网速为零时线贴着底边，裁了会切掉半根线
        clipRect(left = 0f, top = -h, right = w, bottom = h * 2) {
            if (secondaryColor != null) {
                monotonePath(xs, txs, secondaryPath)
                drawPath(
                    secondaryPath,
                    color = secondaryColor,
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            monotonePath(xs, ys, linePath)
            fillPath.reset()
            fillPath.addPath(linePath)
            fillPath.lineTo(xs.last(), h)
            fillPath.lineTo(xs.first(), h)
            fillPath.close()
            drawPath(
                fillPath,
                brush = Brush.verticalGradient(
                    0f to fillColor.copy(alpha = 0.34f),
                    1f to fillColor.copy(alpha = 0f),
                    startY = top,
                    endY = h,
                ),
            )
            drawPath(
                linePath,
                color = lineColor,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // 「此刻」的点：钉在右边缘内侧，高度取曲线在那个位置的值。
        // 不放进上面的裁剪：网速为零时它贴着底边，以前被切掉下半截，看着像一小团云
        val cx = w - 4.dp.toPx()
        val k = xs.indexOfFirst { it >= cx }
        val edgeY = when {
            k <= 0 -> ys.first()
            else -> {
                val t = ((cx - xs[k - 1]) / (xs[k] - xs[k - 1])).coerceIn(0f, 1f)
                ys[k - 1] + (ys[k] - ys[k - 1]) * t
            }
        }
        drawCircle(lineColor.copy(alpha = 0.22f), radius = 7.dp.toPx(), center = Offset(cx, edgeY))
        drawCircle(lineColor, radius = 3.2.dp.toPx(), center = Offset(cx, edgeY))
    }
}

/** 最近几个点的平均采样间隔：新点从右边缘外滑进来要花的时间。 */
private fun averageInterval(samples: List<RateSample>): Long {
    if (samples.size < 2) return 2_000L
    val recent = samples.takeLast(6)
    val span = recent.last().at - recent.first().at
    return (span / (recent.size - 1)).coerceIn(800L, 10_000L)
}

/** 纵轴分档：1、1.5、2、3、4、5、6、8 × 10ⁿ。 */
private fun niceScale(value: Float): Float {
    if (value <= 0f) return 1f
    val base = 10.0.pow(floor(log10(value.toDouble()))).toFloat()
    val normalized = value / base
    val step = listOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 8f, 10f).first { normalized <= it + 1e-4f }
    return step * base
}

/**
 * 流量趋势面积图。下行是实心面积，上行是一条虚线。
 *
 * 在图上横向拖能看每个桶的具体数值；数据换了（切换时间范围）时曲线从底部长出来。
 * 只认横向拖动：图放在可以上下滚的列表里，竖着划是在翻页，不该弹出读数。
 */
@Composable
fun AreaChart(
    points: List<TrafficPoint>,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 168.dp,
    lineColor: Color = HgTheme.colors.accent,
    showTx: Boolean = true,
    xLabel: (Long) -> String,
    tooltipTitle: (TrafficPoint) -> String,
    compact: Boolean = false,
) {
    val c = HgTheme.colors
    val haptics = LocalHapticFeedback.current
    val reveal = remember { Animatable(0f) }
    val signature = points.firstOrNull()?.bucketStart to points.size
    LaunchedEffect(signature) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(HgMotion.SLOW + 260, easing = HgMotion.Emphasized))
    }

    val peak = points.maxOfOrNull { max(it.rxBytes, if (showTx) it.txBytes else 0L) } ?: 0L
    val scale = niceCeiling(max(peak, 1024L))
    var scrub by remember { mutableStateOf<Int?>(null) }
    var widthPx by remember { mutableStateOf(0f) }
    val density = LocalDensity.current

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .onSizeChanged { widthPx = it.width.toFloat() }
                .pointerInput(points) {
                    fun indexAt(x: Float): Int? {
                        if (points.isEmpty()) return null
                        val step = size.width.toFloat() / (points.size - 1).coerceAtLeast(1)
                        return (x / step).roundToInt().coerceIn(0, points.lastIndex)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { scrub = indexAt(it.x) },
                        onDragEnd = { scrub = null },
                        onDragCancel = { scrub = null },
                    ) { change, _ ->
                        val next = indexAt(change.position.x)
                        if (next != scrub) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            scrub = next
                        }
                    }
                }
        ) {
            val rxPath = remember { Path() }
            val fillPath = remember { Path() }
            val txPath = remember { Path() }
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val top = if (compact) 4.dp.toPx() else 18.dp.toPx()
                val usable = h - top - 1.dp.toPx()

                // 网格：0、一半、顶，三条极淡的虚线
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                if (!compact) {
                    listOf(0f, 0.5f, 1f).forEach { fraction ->
                        val y = h - 1.dp.toPx() - usable * fraction
                        drawLine(c.border, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx(), pathEffect = if (fraction == 0f) null else dash)
                    }
                }
                if (points.size < 2) return@Canvas

                val step = w / (points.size - 1)
                val xs = FloatArray(points.size) { it * step }
                fun yOf(value: Long) = h - 1.dp.toPx() - (value.toFloat() / scale).coerceIn(0f, 1f) * usable * reveal.value

                if (showTx) {
                    monotonePath(xs, FloatArray(points.size) { yOf(points[it].txBytes) }, txPath)
                    drawPath(
                        txPath,
                        color = c.text4,
                        style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                    )
                }

                val ys = FloatArray(points.size) { yOf(points[it].rxBytes) }
                monotonePath(xs, ys, rxPath)
                fillPath.reset()
                fillPath.addPath(rxPath)
                fillPath.lineTo(w, h)
                fillPath.lineTo(0f, h)
                fillPath.close()
                drawPath(
                    fillPath,
                    brush = Brush.verticalGradient(
                        0f to lineColor.copy(alpha = 0.24f),
                        1f to lineColor.copy(alpha = 0f),
                        startY = top,
                        endY = h,
                    ),
                )
                drawPath(rxPath, lineColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                scrub?.let { index ->
                    val x = xs[index]
                    drawLine(c.text3.copy(alpha = 0.5f), Offset(x, top - 6.dp.toPx()), Offset(x, h), strokeWidth = 1.dp.toPx())
                    drawCircle(c.surface, radius = 6.dp.toPx(), center = Offset(x, ys[index]))
                    drawCircle(lineColor, radius = 4.dp.toPx(), center = Offset(x, ys[index]))
                }
            }

            if (!compact) {
                Text(
                    text = formatBytes(scale),
                    style = HgTheme.type.micro,
                    color = c.text4,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }

            scrub?.let { index ->
                val point = points.getOrNull(index) ?: return@let
                val tooltipWidth = 148.dp
                val step = if (points.size > 1) widthPx / (points.size - 1) else 0f
                val xDp = with(density) { (index * step).toDp() }
                val maxX = with(density) { widthPx.toDp() } - tooltipWidth
                val left = (xDp - tooltipWidth / 2).coerceIn(0.dp, maxX.coerceAtLeast(0.dp))
                ChartTooltip(
                    title = tooltipTitle(point),
                    rx = point.rxBytes,
                    tx = if (showTx) point.txBytes else null,
                    color = lineColor,
                    modifier = Modifier
                        .width(tooltipWidth)
                        .offset { IntOffset(with(density) { left.roundToPx() }, 0) },
                )
            }
        }

        if (!compact && points.size >= 2) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val first = points.first().bucketStart
                val middle = points[points.size / 2].bucketStart
                val last = points.last().bucketStart
                listOf(first, middle, last).forEach {
                    Text(xLabel(it), style = HgTheme.type.micro, color = c.text4)
                }
            }
        }
    }
}

@Composable
private fun ChartTooltip(title: String, rx: Long, tx: Long?, color: Color, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    val bg = if (c.isDark) Color(0xFFE7EEF2) else Color(0xFF0E1726)
    val fg = if (c.isDark) Color(0xFF0E1726) else Color.White
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, style = HgTheme.type.micro, color = fg.copy(alpha = 0.7f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(if (c.isDark) color else Color(0xFF5EEAD4)))
            Text("↓ ${formatBytes(rx)}", style = HgTheme.type.captionStrong, color = fg)
        }
        if (tx != null) {
            Text("↑ ${formatBytes(tx)}", style = HgTheme.type.caption, color = fg.copy(alpha = 0.75f))
        }
    }
}

/** 把纵轴上限取到一个好读的整数：1、2、5 × 10ⁿ，按 1024 进制。 */
private fun niceCeiling(value: Long): Long {
    val units = listOf(1L, 1024L, 1024L * 1024, 1024L * 1024 * 1024, 1024L * 1024 * 1024 * 1024)
    val unit = units.lastOrNull { value >= it } ?: 1L
    val scaled = value.toDouble() / unit
    val magnitude = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(scaled)))
    val normalized = scaled / magnitude
    val nice = when {
        normalized <= 1 -> 1.0
        normalized <= 2 -> 2.0
        normalized <= 5 -> 5.0
        else -> 10.0
    }
    return (nice * magnitude * unit).toLong().coerceAtLeast(1L)
}

/** 圆环进度。中间放内容。 */
@Composable
fun RingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    stroke: Dp = 10.dp,
    color: Color = HgTheme.colors.accent,
    trackColor: Color = HgTheme.colors.sunken,
    content: @Composable () -> Unit = {},
) {
    val animated by animateFloatAsState(
        progress.coerceIn(0f, 1f),
        tween(900, easing = HgMotion.Emphasized),
        label = "ring",
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            val topLeft = Offset(s / 2, s / 2)
            drawArc(trackColor, -90f, 360f, false, topLeft, arcSize, style = Stroke(s))
            if (animated > 0.002f) {
                drawArc(color, -90f, 360f * animated, false, topLeft, arcSize, style = Stroke(s, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** 线性进度条。 */
@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = HgTheme.colors.accent,
    trackColor: Color = HgTheme.colors.sunken,
    height: Dp = 6.dp,
) {
    val animated by animateFloatAsState(
        progress.coerceIn(0f, 1f),
        tween(800, easing = HgMotion.Emphasized),
        label = "bar",
    )
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(trackColor, cornerRadius = r)
        if (animated > 0f) {
            // 有用量就至少露出一个圆点，免得 0.3% 看上去像 0
            val w = max(size.width * animated, size.height)
            drawRoundRect(color, size = Size(w, size.height), cornerRadius = r)
        }
    }
}

/** 四格信号。 */
@Composable
fun SignalBars(
    level: Int,
    modifier: Modifier = Modifier,
    activeColor: Color = HgTheme.colors.text,
    idleColor: Color = HgTheme.colors.borderStrong,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        (1..4).forEach { bar ->
            Box(
                Modifier
                    .width(4.dp)
                    .height((4 + bar * 3).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(if (bar <= level) activeColor else idleColor)
            )
        }
    }
}
