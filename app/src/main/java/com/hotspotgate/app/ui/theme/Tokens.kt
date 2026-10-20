package com.hotspotgate.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hotspotgate.app.data.db.DeviceKind

/**
 * 「潮汐」设计 token。
 *
 * 跟 Web 后台（web/src/index.css）是同一份值，规范见 docs/design-system.md。
 * 改这里就要改那边，两端看上去才是同一个产品。
 */
@Immutable
data class HgColors(
    val isDark: Boolean,
    /** 页面底色。 */
    val bg: Color,
    /** 卡片。 */
    val surface: Color,
    /** 凹陷区：分段控件轨道、输入框底、进度条轨道。 */
    val sunken: Color,
    /** 行按压底色。 */
    val hover: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val text4: Color,
    /** 品牌深青：英雄卡、主按钮、开关开启态。全屏只该有一块大面积的它。 */
    val brand: Color,
    val brandHover: Color,
    val onBrand: Color,
    val onBrand2: Color,
    /** 薄荷青：波形线、品牌底上的高亮。 */
    val glow: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val success: Color,
    val successSoft: Color,
    val successText: Color,
    val warning: Color,
    val warningSoft: Color,
    val warningText: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerText: Color,
    /** 「运行中」的呼吸点。 */
    val live: Color,
    /** 遮罩。 */
    val scrim: Color,
    /** 开关打开时的轨道。深色下品牌深青跟关着的灰几乎一样暗，得换亮一点的强调色。 */
    val controlOn: Color,
    /** 分段控件的选中块：要比轨道「亮」才像被选中。 */
    val thumb: Color,
    /** 底部导航选中项。深色下深青当文字对比度不够。 */
    val navActive: Color,
) {
    /** 设备头像的类型色。 */
    fun deviceTint(kind: DeviceKind): DeviceTint = when (kind) {
        DeviceKind.MAC -> if (isDark) DeviceTint(Color(0xFF0E2B29), Color(0xFF5FD4C4))
        else DeviceTint(Color(0xFFDDF3F0), Color(0xFF0F766E))

        DeviceKind.IPHONE, DeviceKind.IPAD, DeviceKind.APPLE_OTHER ->
            if (isDark) DeviceTint(Color(0xFF1B1E3D), Color(0xFFA5B0FA))
            else DeviceTint(Color(0xFFE7EAFE), Color(0xFF4338CA))

        DeviceKind.ANDROID -> if (isDark) DeviceTint(Color(0xFF0F2A17), Color(0xFF6FD58E))
        else DeviceTint(Color(0xFFE2F5E4), Color(0xFF15803D))

        DeviceKind.WINDOWS -> if (isDark) DeviceTint(Color(0xFF0C2533), Color(0xFF6CC4F0))
        else DeviceTint(Color(0xFFDFF1FC), Color(0xFF0369A1))

        DeviceKind.LINUX -> if (isDark) DeviceTint(Color(0xFF2B2110), Color(0xFFEBC06A))
        else DeviceTint(Color(0xFFFCF0D7), Color(0xFFA16207))

        DeviceKind.UNKNOWN -> if (isDark) DeviceTint(Color(0xFF1A242B), Color(0xFFA0AEB9))
        else DeviceTint(Color(0xFFECEFF3), Color(0xFF475569))
    }
}

@Immutable
data class DeviceTint(val bg: Color, val fg: Color)

val LightColors = HgColors(
    isDark = false,
    bg = Color(0xFFF2F5F7),
    surface = Color(0xFFFFFFFF),
    sunken = Color(0xFFEBF0F3),
    hover = Color(0xFFF5F8FA),
    border = Color(0xFFE3E9EE),
    borderStrong = Color(0xFFD2DBE2),
    text = Color(0xFF0E1726),
    text2 = Color(0xFF4A5868),
    text3 = Color(0xFF7A8796),
    text4 = Color(0xFFA6B1BC),
    brand = Color(0xFF0B3D4A),
    brandHover = Color(0xFF0F4B5B),
    onBrand = Color(0xFFFFFFFF),
    onBrand2 = Color(0xFFA8D9E0),
    glow = Color(0xFF5EEAD4),
    accent = Color(0xFF0E7490),
    accentSoft = Color(0xFFE1F1F4),
    accentText = Color(0xFF0B5E73),
    success = Color(0xFF12A150),
    successSoft = Color(0xFFE3F6EA),
    successText = Color(0xFF0B7A3B),
    warning = Color(0xFFD27A06),
    warningSoft = Color(0xFFFDF1DC),
    warningText = Color(0xFF8A4F04),
    danger = Color(0xFFD93025),
    dangerSoft = Color(0xFFFCE8E6),
    dangerText = Color(0xFFA1231B),
    live = Color(0xFF34D399),
    scrim = Color(0x520E1726),
    controlOn = Color(0xFF0B3D4A),
    thumb = Color(0xFFFFFFFF),
    navActive = Color(0xFF0B3D4A),
)

val DarkColors = HgColors(
    isDark = true,
    bg = Color(0xFF0A1116),
    surface = Color(0xFF111B21),
    sunken = Color(0xFF18242B),
    hover = Color(0xFF16222A),
    border = Color(0xFF1E2B33),
    borderStrong = Color(0xFF2B3B45),
    text = Color(0xFFE7EEF2),
    text2 = Color(0xFFA9B7C1),
    text3 = Color(0xFF7D8D98),
    text4 = Color(0xFF55646E),
    brand = Color(0xFF0F4F5F),
    brandHover = Color(0xFF145C6E),
    onBrand = Color(0xFFFFFFFF),
    onBrand2 = Color(0xFF9ED5DD),
    glow = Color(0xFF5EEAD4),
    accent = Color(0xFF2BB3C9),
    accentSoft = Color(0xFF0F2B33),
    accentText = Color(0xFF7FD3E0),
    success = Color(0xFF2BC46B),
    successSoft = Color(0xFF0E2A1B),
    successText = Color(0xFF6EE2A0),
    warning = Color(0xFFE8A23A),
    warningSoft = Color(0xFF2C2110),
    warningText = Color(0xFFF2C27A),
    danger = Color(0xFFF0645A),
    dangerSoft = Color(0xFF301614),
    dangerText = Color(0xFFF5A39C),
    live = Color(0xFF34D399),
    scrim = Color(0x8F000000),
    controlOn = Color(0xFF2BB3C9),
    thumb = Color(0xFF23323B),
    navActive = Color(0xFF7FD3E0),
)

/**
 * 字体层级。
 *
 * 数字一律开 `tnum`（等宽数字）：网速、流量这些读数两秒一变，
 * 比例数字的话「1」比「8」窄，整行会跟着左右抖。
 */
@Immutable
data class HgTypography(
    val display: TextStyle = style(40.sp, FontWeight.SemiBold, 44.sp, (-1.2).sp, numeric = true),
    val h1: TextStyle = style(26.sp, FontWeight.Bold, 32.sp, (-0.4).sp),
    val h2: TextStyle = style(20.sp, FontWeight.SemiBold, 26.sp, (-0.2).sp),
    val h3: TextStyle = style(16.sp, FontWeight.SemiBold, 22.sp),
    val body: TextStyle = style(15.sp, FontWeight.Normal, 22.sp),
    val bodyStrong: TextStyle = style(15.sp, FontWeight.Medium, 22.sp),
    val callout: TextStyle = style(14.sp, FontWeight.Normal, 20.sp),
    val calloutStrong: TextStyle = style(14.sp, FontWeight.Medium, 20.sp),
    val caption: TextStyle = style(12.sp, FontWeight.Normal, 16.sp),
    val captionStrong: TextStyle = style(12.sp, FontWeight.Medium, 16.sp),
    val micro: TextStyle = style(11.sp, FontWeight.Medium, 14.sp, 0.2.sp, numeric = true),
    val metric: TextStyle = style(22.sp, FontWeight.SemiBold, 28.sp, (-0.4).sp, numeric = true),
    val number: TextStyle = style(15.sp, FontWeight.Medium, 22.sp, numeric = true),
    val mono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
) {
    companion object {
        private fun style(
            size: TextUnit,
            weight: FontWeight,
            lineHeight: TextUnit,
            letterSpacing: TextUnit = 0.sp,
            numeric: Boolean = false,
        ) = TextStyle(
            fontFamily = FontFamily.Default,
            fontSize = size,
            fontWeight = weight,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
            fontFeatureSettings = if (numeric) "tnum" else null,
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None,
            ),
        )
    }
}

/** 圆角。 */
object HgShapes {
    val hero = RoundedCornerShape(28.dp)
    val card = RoundedCornerShape(22.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dialog = RoundedCornerShape(26.dp)
    val control = RoundedCornerShape(14.dp)
    val controlSmall = RoundedCornerShape(12.dp)
    val inner = RoundedCornerShape(12.dp)
    val iconTile = RoundedCornerShape(9.dp)
    val pill = RoundedCornerShape(percent = 50)
}

/** 间距。 */
object HgSpace {
    val page = 16.dp
    val cardPadding = 18.dp
    val cardGap = 12.dp
}

/** 动效。 */
object HgMotion {
    const val FAST = 120
    const val BASE = 220
    const val SLOW = 360
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Emphasized = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val Exit = CubicBezierEasing(0.4f, 0f, 1f, 1f)
}

val LocalHgColors = staticCompositionLocalOf { LightColors }
val LocalHgTypography = staticCompositionLocalOf { HgTypography() }
