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
 * shadcn/ui 的默认图标库就是 Lucide，Web 端已经在用 lucide-react；这里把同样的 SVG
 * 路径搬到 Compose，让 App 和 Web 两端的图标完全同源——线性、2px 描边、圆头线帽，
 * 正好对上需求 4.2 的「线性、细描边」。
 *
 * 直接喂原始 SVG path 字符串给 [PathParser]，不手工翻译成 PathBuilder 调用，
 * 这样从 lucide.dev 复制过来的路径可以原样使用，不容易抄错。
 */
object LucideIcons {

    val Wifi: ImageVector by lazy {
        icon(
            "Wifi",
            "M2 8.82a15 15 0 0 1 20 0",
            "M5 12.859a10 10 0 0 1 14 0",
            "M8.5 16.429a5 5 0 0 1 7 0",
            dots = listOf(12f to 20f),
        )
    }

    val WifiOff: ImageVector by lazy {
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

    val MonitorSmartphone: ImageVector by lazy {
        icon(
            "MonitorSmartphone",
            "M18 8V6a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h8",
            "M10 19v-4",
            "M7 19h5",
            roundRect(x = 16f, y = 12f, width = 6f, height = 10f, radius = 2f),
        )
    }

    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            "M20 7h-9",
            "M14 17H5",
            circle(cx = 17f, cy = 17f, r = 3f),
            circle(cx = 7f, cy = 7f, r = 3f),
        )
    }

    val Copy: ImageVector by lazy {
        icon(
            "Copy",
            roundRect(x = 8f, y = 8f, width = 14f, height = 14f, radius = 2f),
            "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2",
        )
    }

    val Share: ImageVector by lazy {
        icon(
            "Share2",
            circle(cx = 18f, cy = 5f, r = 3f),
            circle(cx = 6f, cy = 12f, r = 3f),
            circle(cx = 18f, cy = 19f, r = 3f),
            "M8.59 13.51 15.42 17.49",
            "M15.41 6.51 8.59 10.49",
        )
    }

    val QrCode: ImageVector by lazy {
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

    val Signal: ImageVector by lazy {
        icon(
            "Signal",
            "M2 20h.01",
            "M7 20v-4",
            "M12 20v-8",
            "M17 20V8",
            "M22 4v16",
        )
    }

    val Check: ImageVector by lazy {
        icon("Check", "M20 6 9 17l-5-5")
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown", "m6 9 6 6 6-6")
    }

    val Close: ImageVector by lazy {
        icon("X", "M18 6 6 18", "m6 6 12 12")
    }

    val Pencil: ImageVector by lazy {
        icon(
            "Pencil",
            "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
            "m15 5 4 4",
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
                pathData = PathParser().parsePathString(circle(cx, cy, STROKE_WIDTH / 2)).toNodes(),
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

    private const val STROKE_WIDTH = 2f
}
