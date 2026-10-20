package com.hotspotgate.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Lucide 图标（ISC License）。
 *
 * Web 端用的是 lucide-react，这里把同样的 SVG 路径搬到 Compose，两端的图标完全同源。
 *
 * 直接喂原始 SVG path 字符串给 [PathParser]，不手工翻译成 PathBuilder 调用，
 * 这样从 lucide.dev 复制过来的路径可以原样使用，不容易抄错。
 */
object LucideIcons {

    // —— 导航 ——

    val Gauge by lazy { icon("Gauge", "m12 14 4-4", "M3.34 19a10 10 0 1 1 17.32 0") }

    val MonitorSmartphone by lazy {
        icon(
            "MonitorSmartphone",
            "M18 8V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h8",
            "M10 19v-4",
            "M7 19h5",
            roundRect(x = 16f, y = 12f, width = 6f, height = 10f, radius = 2f),
        )
    }

    val CardSim by lazy {
        icon(
            "CardSim",
            "M12 14v4",
            "M14.172 2a2 2 0 0 1 1.414.586l3.828 3.828A2 2 0 0 1 20 7.828V20a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z",
            "M8 14h8",
            roundRect(x = 8f, y = 10f, width = 8f, height = 8f, radius = 1f),
        )
    }

    val Gear by lazy {
        icon(
            "Settings",
            "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",
            circle(cx = 12f, cy = 12f, r = 3f),
        )
    }

    // —— 网络与设备 ——

    val Wifi by lazy {
        icon(
            "Wifi",
            "M2 8.82a15 15 0 0 1 20 0",
            "M5 12.859a10 10 0 0 1 14 0",
            "M8.5 16.429a5 5 0 0 1 7 0",
            dots = listOf(12f to 20f),
        )
    }

    val WifiOff by lazy {
        icon(
            "WifiOff",
            "M8.5 16.429a5 5 0 0 1 7 0",
            "M5 12.859a10 10 0 0 1 5.17-2.69",
            "M19 12.859a10 10 0 0 0-2.007-1.523",
            "M2 8.82a15 15 0 0 1 4.177-2.643",
            "M22 8.82a15 15 0 0 0-11.288-3.764",
            "m2 2 20 20",
            dots = listOf(12f to 20f),
        )
    }

    val Signal by lazy {
        icon("Signal", "M7 20v-4", "M12 20v-8", "M17 20V8", "M22 4v16", dots = listOf(2f to 20f))
    }

    val Radio by lazy {
        icon(
            "Radio",
            "M4.9 19.1C1 15.2 1 8.8 4.9 4.9",
            "M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5",
            circle(cx = 12f, cy = 12f, r = 2f),
            "M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5",
            "M19.1 4.9C23 8.8 23 15.1 19.1 19",
        )
    }

    val Globe by lazy {
        icon(
            "Globe",
            circle(cx = 12f, cy = 12f, r = 10f),
            "M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20",
            "M2 12h20",
        )
    }

    val Link by lazy {
        icon(
            "Link",
            "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
            "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
        )
    }

    val Network by lazy {
        icon(
            "Network",
            roundRect(x = 16f, y = 16f, width = 6f, height = 6f, radius = 1f),
            roundRect(x = 2f, y = 16f, width = 6f, height = 6f, radius = 1f),
            roundRect(x = 9f, y = 2f, width = 6f, height = 6f, radius = 1f),
            "M5 16v-3a1 1 0 0 1 1-1h12a1 1 0 0 1 1 1v3",
            "M12 12V8",
        )
    }

    val Hash by lazy { icon("Hash", "M4 9h16", "M4 15h16", "M10 3 8 21", "M16 3l-2 18") }

    val Smartphone by lazy {
        icon(
            "Smartphone",
            roundRect(x = 5f, y = 2f, width = 14f, height = 20f, radius = 2f),
            dots = listOf(12f to 18f),
        )
    }

    val Laptop by lazy {
        icon(
            "Laptop",
            "M20 16V7a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v9m16 0H4m16 0 1.28 2.55a1 1 0 0 1-.9 1.45H3.62a1 1 0 0 1-.9-1.45L4 16",
        )
    }

    val Monitor by lazy {
        icon(
            "Monitor",
            roundRect(x = 2f, y = 3f, width = 20f, height = 14f, radius = 2f),
            "M8 21h8",
            "M12 17v4",
        )
    }

    // —— 安全 ——

    val Lock by lazy {
        icon(
            "Lock",
            roundRect(x = 3f, y = 11f, width = 18f, height = 11f, radius = 2f),
            "M7 11V7a5 5 0 0 1 10 0v4",
        )
    }

    val KeyRound by lazy {
        icon(
            "KeyRound",
            "M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.172a2 2 0 0 0 1.414-.586l.814-.814a6.5 6.5 0 1 0-4-4z",
            dots = listOf(16.5f to 7.5f),
        )
    }

    val ShieldCheck by lazy {
        icon(
            "ShieldCheck",
            "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
            "m9 12 2 2 4-4",
        )
    }

    val Eye by lazy {
        icon(
            "Eye",
            "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0",
            circle(cx = 12f, cy = 12f, r = 3f),
        )
    }

    val EyeOff by lazy {
        icon(
            "EyeOff",
            "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49",
            "M14.084 14.158a3 3 0 0 1-4.242-4.242",
            "M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143",
            "m2 2 20 20",
        )
    }

    // —— 动作 ——

    val Copy by lazy {
        icon(
            "Copy",
            roundRect(x = 8f, y = 8f, width = 14f, height = 14f, radius = 2f),
            "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2",
        )
    }

    val Share by lazy {
        icon(
            "Share2",
            circle(cx = 18f, cy = 5f, r = 3f),
            circle(cx = 6f, cy = 12f, r = 3f),
            circle(cx = 18f, cy = 19f, r = 3f),
            "M8.59 13.51 15.42 17.49",
            "M15.41 6.51 8.59 10.49",
        )
    }

    val QrCode by lazy {
        icon(
            "QrCode",
            roundRect(x = 3f, y = 3f, width = 5f, height = 5f, radius = 1f),
            roundRect(x = 16f, y = 3f, width = 5f, height = 5f, radius = 1f),
            roundRect(x = 3f, y = 16f, width = 5f, height = 5f, radius = 1f),
            "M21 16h-3a2 2 0 0 0-2 2v3",
            "M12 7v3a2 2 0 0 1-2 2H7",
            "M16 12h1",
            "M12 21v-1",
            dots = listOf(21f to 21f, 3f to 12f, 12f to 3f, 12f to 16f, 21f to 12f),
        )
    }

    val ScanLine by lazy {
        icon(
            "ScanLine",
            "M3 7V5a2 2 0 0 1 2-2h2",
            "M17 3h2a2 2 0 0 1 2 2v2",
            "M21 17v2a2 2 0 0 1-2 2h-2",
            "M7 21H5a2 2 0 0 1-2-2v-2",
            "M7 12h10",
        )
    }

    val Power by lazy { icon("Power", "M12 2v10", "M18.4 6.6a9 9 0 1 1-12.77.04") }

    val RotateCw by lazy {
        icon("RotateCw", "M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8", "M21 3v5h-5")
    }

    val RefreshCw by lazy {
        icon(
            "RefreshCw",
            "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
            "M21 3v5h-5",
            "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
            "M8 16H3v5",
        )
    }

    val Pencil by lazy {
        icon(
            "Pencil",
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            "m15 5 4 4",
        )
    }

    val Trash by lazy {
        icon(
            "Trash2",
            "M3 6h18",
            "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6",
            "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",
            "M10 11v6",
            "M14 11v6",
        )
    }

    val Plus by lazy { icon("Plus", "M5 12h14", "M12 5v14") }

    val Search by lazy { icon("Search", circle(cx = 11f, cy = 11f, r = 8f), "m21 21-4.3-4.3") }

    val Sparkles by lazy {
        icon(
            "Sparkles",
            "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z",
            "M20 3v4",
            "M22 5h-4",
        )
    }

    val ExternalLink by lazy {
        icon(
            "ExternalLink",
            "M15 3h6v6",
            "M10 14 21 3",
            "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
        )
    }

    // —— 箭头 ——

    val Check by lazy { icon("Check", "M20 6 9 17l-5-5") }
    val Close by lazy { icon("X", "M18 6 6 18", "m6 6 12 12") }
    val ChevronDown by lazy { icon("ChevronDown", "m6 9 6 6 6-6") }
    val ChevronRight by lazy { icon("ChevronRight", "m9 18 6-6-6-6") }
    val ChevronLeft by lazy { icon("ChevronLeft", "m15 18-6-6 6-6") }
    val ArrowDown by lazy { icon("ArrowDown", "M12 5v14", "m19 12-7 7-7-7") }
    val ArrowUp by lazy { icon("ArrowUp", "m5 12 7-7 7 7", "M12 19V5") }
    val ArrowLeft by lazy { icon("ArrowLeft", "m12 19-7-7 7-7", "M19 12H5") }

    val Ellipsis by lazy {
        icon(
            "Ellipsis",
            circle(cx = 12f, cy = 12f, r = 1f),
            circle(cx = 19f, cy = 12f, r = 1f),
            circle(cx = 5f, cy = 12f, r = 1f),
        )
    }

    // —— 状态 ——

    val Info by lazy {
        icon("Info", circle(cx = 12f, cy = 12f, r = 10f), "M12 16v-4", dots = listOf(12f to 8f))
    }

    val CircleAlert by lazy {
        icon("CircleAlert", circle(cx = 12f, cy = 12f, r = 10f), "M12 8v4", dots = listOf(12f to 16f))
    }

    val CircleCheck by lazy {
        icon("CircleCheck", circle(cx = 12f, cy = 12f, r = 10f), "m9 12 2 2 4-4")
    }

    val TriangleAlert by lazy {
        icon(
            "TriangleAlert",
            "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3",
            "M12 9v4",
            dots = listOf(12f to 17f),
        )
    }

    val Clock by lazy { icon("Clock", circle(cx = 12f, cy = 12f, r = 10f), "M12 6v6l4 2") }

    val Timer by lazy { icon("Timer", "M10 2h4", "M12 14l3-3", circle(cx = 12f, cy = 14f, r = 8f)) }

    val CalendarDays by lazy {
        icon(
            "Calendar",
            "M8 2v4",
            "M16 2v4",
            roundRect(x = 3f, y = 4f, width = 18f, height = 18f, radius = 2f),
            "M3 10h18",
        )
    }

    val Activity by lazy {
        icon(
            "Activity",
            "M22 12h-2.48a2 2 0 0 0-1.93 1.46l-2.35 8.36a.25.25 0 0 1-.48 0L9.24 2.18a.25.25 0 0 0-.48 0l-2.35 8.36A2 2 0 0 1 4.49 12H2",
        )
    }

    val ChartColumn by lazy {
        icon("ChartColumn", "M3 3v16a2 2 0 0 0 2 2h16", "M18 17V9", "M13 17V5", "M8 17v-3")
    }

    val Zap by lazy {
        icon(
            "Zap",
            "M4 14a1 1 0 0 1-.78-1.63l9.9-10.2a.5.5 0 0 1 .86.46l-1.92 6.02A1 1 0 0 0 13 10h7a1 1 0 0 1 .78 1.63l-9.9 10.2a.5.5 0 0 1-.86-.46l1.92-6.02A1 1 0 0 0 11 14z",
        )
    }

    val HeartPulse by lazy {
        icon(
            "HeartPulse",
            "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z",
            "M3.22 12H9.5l.5-1 2 4.5 2-7 1.5 3.5h5.27",
        )
    }

    val Contrast by lazy {
        icon("Contrast", circle(cx = 12f, cy = 12f, r = 10f), "M12 18a6 6 0 0 0 0-12v12z")
    }

    val Moon by lazy { icon("Moon", "M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z") }

    val Sun by lazy {
        icon(
            "Sun",
            circle(cx = 12f, cy = 12f, r = 4f),
            "M12 2v2", "M12 20v2",
            "m4.93 4.93 1.41 1.41", "m17.66 17.66 1.41 1.41",
            "M2 12h2", "M20 12h2",
            "m6.34 17.66-1.41 1.41", "m19.07 4.93-1.41 1.41",
        )
    }

    val Tag by lazy {
        icon(
            "Tag",
            "M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z",
            dots = listOf(7.5f to 7.5f),
        )
    }

    val Folder by lazy {
        icon(
            "Folder",
            "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
        )
    }

    val TrendingUp by lazy { icon("TrendingUp", "M16 7h6v6", "m22 7-8.5 8.5-5-5L2 17") }
    val TrendingDown by lazy { icon("TrendingDown", "M16 17h6v-6", "m22 17-8.5-8.5-5 5L2 7") }

    val Fingerprint by lazy {
        icon(
            "Fingerprint",
            "M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4",
            "M14 13.12c0 2.38 0 6.38-1 8.88",
            "M17.29 21.02c.12-.6.43-2.3.5-3.02",
            "M2 12a10 10 0 0 1 18-6",
            "M2 16h.01",
            "M21.8 16c.2-2 .131-5.354 0-6",
            "M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2",
            "M8.65 22c.21-.66.45-1.32.57-2",
            "M9 6.8a6 6 0 0 1 9 5.2v2",
        )
    }

    /**
     * 构建一个 Lucide 图标。
     *
     * @param paths 原始 SVG path 的 `d` 属性
     * @param dots Lucide 里形如 `M12 20h.01` 的「点」。零长度线段在 Compose 上不渲染，
     *             所以单独收集起来画成实心圆，直径与描边宽度一致，视觉上等价。
     */
    private fun icon(
        name: String,
        vararg paths: String,
        dots: List<Pair<Float, Float>> = emptyList(),
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { data ->
            addPath(
                pathData = PathParser().parsePathString(data).toNodes(),
                // 颜色随便给，Icon 会用 ColorFilter.tint 整体染色
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE_WIDTH,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        dots.forEach { (cx, cy) ->
            addPath(
                pathData = PathParser().parsePathString(circle(cx, cy, DOT_RADIUS)).toNodes(),
                fill = SolidColor(Color.Black),
            )
        }
    }.build()

    /** SVG 的 `<circle>` 转成等价的 path。 */
    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${r * 2} 0a$r $r 0 1 0 ${-r * 2} 0"

    /** SVG 的 `<rect rx>` 转成等价的 path。 */
    private fun roundRect(x: Float, y: Float, width: Float, height: Float, radius: Float): String {
        val innerWidth = width - radius * 2
        val innerHeight = height - radius * 2
        return buildString {
            append("M${x + radius} $y")
            append("h$innerWidth")
            append("a$radius $radius 0 0 1 $radius $radius")
            append("v$innerHeight")
            append("a$radius $radius 0 0 1 ${-radius} $radius")
            append("h${-innerWidth}")
            append("a$radius $radius 0 0 1 ${-radius} ${-radius}")
            append("v${-innerHeight}")
            append("a$radius $radius 0 0 1 $radius ${-radius}")
            append("z")
        }
    }

    /** 比 Lucide 默认的 2 略细：手机上图标多在 18–22dp，2 的线宽显得粗笨。 */
    private const val STROKE_WIDTH = 1.8f
    private const val DOT_RADIUS = 1.1f
}
