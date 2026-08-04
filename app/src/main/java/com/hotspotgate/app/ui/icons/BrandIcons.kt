package com.hotspotgate.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.data.db.DeviceKind

/**
 * 设备平台图标。
 *
 * 用品牌标志而不是设备轮廓——用户想一眼看出的是「这台是苹果还是安卓」，
 * 至于是 iPhone 还是 iPad，旁边的文字已经写清楚了。
 *
 * Apple 与 Android 的路径取自 Simple Icons（CC0）。Windows 那套图标已经被
 * Simple Icons 下架，这里用通用的四窗格几何造型自绘，辨识度够用也不牵扯品牌素材。
 */
object BrandIcons {

    private const val APPLE_PATH =
        "M12.152 6.896c-.948 0-2.415-1.078-3.96-1.04-2.04.027-3.91 1.183-4.961 3.014-2.117 " +
            "3.675-.546 9.103 1.519 12.09 1.013 1.454 2.208 3.09 3.792 3.039 1.52-.065 " +
            "2.09-.987 3.935-.987 1.831 0 2.35.987 3.96.948 1.637-.026 2.676-1.48 " +
            "3.676-2.948 1.156-1.688 1.636-3.325 1.662-3.415-.039-.013-3.182-1.221-3.22-4.857" +
            "-.026-3.04 2.48-4.494 2.597-4.559-1.429-2.09-3.623-2.324-4.39-2.376-2-.156-3.675 " +
            "1.09-4.61 1.09zM15.53 3.83c.843-1.012 1.4-2.427 1.245-3.83-1.207.052-2.662.805-3.532 " +
            "1.818-.78.896-1.454 2.338-1.273 3.714 1.338.104 2.715-.688 3.559-1.701"

    private const val ANDROID_PATH =
        "M18.4395 5.5586c-.675 1.1664-1.352 2.3318-2.0274 3.498-.0366-.0155-.0742-.0286-.1113-.043" +
            "-1.8249-.6957-3.484-.8-4.42-.787-1.8551.0185-3.3544.4643-4.2597.8203-.084-.1494-1.7526" +
            "-3.021-2.0215-3.4864a1.1451 1.1451 0 0 0-.1406-.1914c-.3312-.364-.9054-.4859-1.379-.203" +
            "-.475.282-.7136.9361-.3886 1.5019 1.9466 3.3696-.0966-.2158 1.9473 3.3593.0172.031" +
            "-.4946.2642-1.3926 1.0177C2.8987 12.176.452 14.772 0 18.9902h24c-.119-1.1108-.3686-2.099" +
            "-.7461-3.0683-.7438-1.9118-1.8435-3.2928-2.7402-4.1836a12.1048 12.1048 0 0 0-2.1309-1.6875" +
            "c.6594-1.122 1.312-2.2559 1.9649-3.3848.2077-.3615.1886-.7956-.0079-1.1191a1.1001 1.1001 " +
            "0 0 0-.8515-.5332c-.5225-.0536-.9392.3128-1.0488.5449zm-.0391 8.461c.3944.5926.324 1.3306" +
            "-.1563 1.6503-.4799.3197-1.188.0985-1.582-.4941-.3944-.5927-.324-1.3307.1563-1.6504.4727" +
            "-.315 1.1812-.1086 1.582.4941zM7.207 13.5273c.4803.3197.5506 1.0577.1563 1.6504-.394.5926" +
            "-1.1038.8138-1.584.4941-.48-.3197-.5503-1.0577-.1563-1.6504.4008-.6021 1.1087-.8106 1.584" +
            "-.4941z"

    /** 经典四窗格。左上、右上、左下、右下各一块，中间留缝。 */
    private const val WINDOWS_PATH =
        "M0 3.449 9.75 2.1v9.451H0zM10.949 1.949 24 0v11.4H10.949zM0 12.6h9.75v9.451L0 20.699z" +
            "M10.949 12.6H24V24l-13.051-1.801z"

    val Apple: ImageVector by lazy { filled("Apple", APPLE_PATH) }
    val Android: ImageVector by lazy { filled("Android", ANDROID_PATH) }
    val Windows: ImageVector by lazy { filled("Windows", WINDOWS_PATH) }

    /** 按设备类型取图标。Linux 和未知设备回落到 Lucide 的线性图标。 */
    fun forKind(kind: DeviceKind): ImageVector = when (kind) {
        DeviceKind.IPHONE, DeviceKind.IPAD, DeviceKind.MAC, DeviceKind.APPLE_OTHER -> Apple
        DeviceKind.ANDROID -> Android
        DeviceKind.WINDOWS -> Windows
        DeviceKind.LINUX -> LucideIcons.MonitorSmartphone
        DeviceKind.UNKNOWN -> LucideIcons.MonitorSmartphone
    }

    private fun filled(name: String, pathData: String): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            // 颜色随便给，Icon 会用 ColorFilter.tint 整体染色
            fill = SolidColor(Color.Black),
        )
    }.build()
}
