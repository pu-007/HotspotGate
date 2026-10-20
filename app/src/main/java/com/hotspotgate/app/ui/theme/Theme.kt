package com.hotspotgate.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.hotspotgate.app.data.ThemeMode

/** 取当前主题 token 的快捷入口。 */
object HgTheme {
    val colors: HgColors
        @Composable @ReadOnlyComposable get() = LocalHgColors.current

    val type: HgTypography
        @Composable @ReadOnlyComposable get() = LocalHgTypography.current
}

/**
 * 应用主题。
 *
 * 仍然套了一层 MaterialTheme——底部弹窗这类现成组件要用——但 colorScheme 全部改写成自己的 token，
 * 堵住 Material 默认的紫色从任何内置组件里渗出来。
 */
@Composable
fun HotspotGateTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colors = if (dark) DarkColors else LightColors
    val typography = HgTypography()

    // 状态栏和导航栏的图标颜色跟着深浅走，否则浅底上是白图标、深底上是黑图标，都看不见
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.brand,
            onPrimary = colors.onBrand,
            secondary = colors.accent,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.sunken,
            onSurfaceVariant = colors.text2,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            error = colors.danger,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            scrim = colors.scrim,
        )
    } else {
        lightColorScheme(
            primary = colors.brand,
            onPrimary = colors.onBrand,
            secondary = colors.accent,
            background = colors.bg,
            onBackground = colors.text,
            surface = colors.surface,
            onSurface = colors.text,
            surfaceVariant = colors.sunken,
            onSurfaceVariant = colors.text2,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            error = colors.danger,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            scrim = colors.scrim,
        )
    }

    CompositionLocalProvider(
        LocalHgColors provides colors,
        LocalHgTypography provides typography,
        LocalTextStyle provides typography.body,
        LocalContentColor provides colors.text,
    ) {
        MaterialTheme(colorScheme = scheme) {
            // MaterialTheme 会把 LocalContentColor 重设成 onSurface，这里再压回来
            CompositionLocalProvider(
                LocalContentColor provides colors.text,
                LocalTextStyle provides typography.body,
                content = content,
            )
        }
    }
}
