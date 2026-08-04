package com.hotspotgate.app.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/** 取当前主题 token 的快捷入口。 */
object HgTheme {
    val colors: HgColors
        @Composable @ReadOnlyComposable get() = LocalHgColors.current

    val typography: HgTypography
        @Composable @ReadOnlyComposable get() = LocalHgTypography.current
}

/**
 * 应用主题。
 *
 * 这里仍然套了一层 MaterialTheme，但把 colorScheme 全部改写成我们自己的 token——
 * 目的是堵住 Material 默认紫色从任何内置组件里渗出来（需求 11.4）。
 */
@Composable
fun HotspotGateTheme(content: @Composable () -> Unit) {
    val colors = HgColors()
    val typography = HgTypography()

    val materialScheme = lightColorScheme(
        primary = colors.primary,
        onPrimary = colors.primaryForeground,
        primaryContainer = colors.secondary,
        onPrimaryContainer = colors.secondaryForeground,
        secondary = colors.secondary,
        onSecondary = colors.secondaryForeground,
        background = colors.background,
        onBackground = colors.foreground,
        surface = colors.card,
        onSurface = colors.cardForeground,
        surfaceVariant = colors.muted,
        onSurfaceVariant = colors.mutedForeground,
        error = colors.destructive,
        onError = colors.destructiveForeground,
        outline = colors.border,
        outlineVariant = colors.border,
    )

    CompositionLocalProvider(
        LocalHgColors provides colors,
        LocalHgTypography provides typography,
        LocalTextStyle provides typography.body,
    ) {
        MaterialTheme(colorScheme = materialScheme, content = content)
    }
}
