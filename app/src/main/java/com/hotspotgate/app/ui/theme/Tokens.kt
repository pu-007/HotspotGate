package com.hotspotgate.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * shadcn/ui 的设计 token，base color 取 stone。
 *
 * 需求文档 4.2 给的那组颜色（#FAFAF9 / #E7E5E4 / #1C1917 / #78716C / #F5F5F4）
 * 恰好就是 Tailwind 的 stone 色阶，所以这里直接沿用 shadcn 的语义命名，
 * App 和 Web 两端共享同一套值。
 */
@Immutable
data class HgColors(
    /** 页面底色，比卡片略暗一点，用于把卡片「托」出来。 */
    val background: Color = Color(0xFFFAFAF9),
    val foreground: Color = Color(0xFF1C1917),
    val card: Color = Color(0xFFFFFFFF),
    val cardForeground: Color = Color(0xFF1C1917),
    val popover: Color = Color(0xFFFFFFFF),
    val popoverForeground: Color = Color(0xFF1C1917),
    /** 主按钮：深灰接近黑，避免 Material 默认的紫色。 */
    val primary: Color = Color(0xFF1C1917),
    val primaryForeground: Color = Color(0xFFFAFAF9),
    val secondary: Color = Color(0xFFF5F5F4),
    val secondaryForeground: Color = Color(0xFF1C1917),
    val muted: Color = Color(0xFFF5F5F4),
    val mutedForeground: Color = Color(0xFF78716C),
    val accent: Color = Color(0xFFF5F5F4),
    val accentForeground: Color = Color(0xFF1C1917),
    val destructive: Color = Color(0xFFDC2626),
    val destructiveForeground: Color = Color(0xFFFAFAF9),
    val border: Color = Color(0xFFE7E5E4),
    val input: Color = Color(0xFFE7E5E4),
    val ring: Color = Color(0xFFA8A29E),
    /** 状态点：绿=正常，琥珀=警告，红=错误。刻意压低饱和度，不刺眼。 */
    val success: Color = Color(0xFF16A34A),
    val warning: Color = Color(0xFFD97706),
    val danger: Color = Color(0xFFDC2626),
    val successSoft: Color = Color(0xFFF0FDF4),
    val warningSoft: Color = Color(0xFFFFFBEB),
    val dangerSoft: Color = Color(0xFFFEF2F2),
)

/** shadcn 的排版：正文 14sp 起步，标题克制，数字加一点字重。 */
@Immutable
data class HgTypography(
    val displayLarge: TextStyle = base(30.sp, FontWeight.SemiBold, 36.sp, (-0.4).sp),
    val title: TextStyle = base(20.sp, FontWeight.SemiBold, 28.sp, (-0.2).sp),
    val cardTitle: TextStyle = base(15.sp, FontWeight.SemiBold, 20.sp),
    val body: TextStyle = base(14.sp, FontWeight.Normal, 20.sp),
    val bodyMedium: TextStyle = base(14.sp, FontWeight.Medium, 20.sp),
    val small: TextStyle = base(13.sp, FontWeight.Normal, 18.sp),
    val caption: TextStyle = base(12.sp, FontWeight.Normal, 16.sp),
    val label: TextStyle = base(13.sp, FontWeight.Medium, 18.sp),
    /** 数字读数用等宽感的字重强调，方便快速扫读。 */
    val metric: TextStyle = base(22.sp, FontWeight.SemiBold, 28.sp, (-0.3).sp),
    val mono: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
) {
    companion object {
        private fun base(
            size: androidx.compose.ui.unit.TextUnit,
            weight: FontWeight,
            lineHeight: androidx.compose.ui.unit.TextUnit,
            letterSpacing: androidx.compose.ui.unit.TextUnit = 0.sp,
        ) = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = size,
            fontWeight = weight,
            lineHeight = lineHeight,
            letterSpacing = letterSpacing,
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None,
            ),
        )
    }
}

/** 圆角：对应 shadcn 的 --radius: 0.5rem 体系。 */
object HgRadius {
    val sm = RoundedCornerShape(4.dp)
    val md = RoundedCornerShape(6.dp)
    val lg = RoundedCornerShape(8.dp)
    val xl = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(14.dp)
    val pill = RoundedCornerShape(999.dp)
}

/** 常用尺寸，跟 Tailwind 的 h-8 / h-9 / h-10 对齐。 */
object HgSize {
    val controlSm = 32.dp
    val control = 38.dp
    val controlLg = 44.dp
    val borderWidth = 1.dp
    val focusRingWidth = 2.dp
    /** focus ring 需要的外扩空间，布局时预留出来避免抖动。 */
    val focusRingGap = 3.dp
}

val LocalHgColors = staticCompositionLocalOf { HgColors() }
val LocalHgTypography = staticCompositionLocalOf { HgTypography() }
