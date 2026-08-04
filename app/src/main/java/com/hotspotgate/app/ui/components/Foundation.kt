package com.hotspotgate.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * 点击行为。
 *
 * 刻意不带 ripple：shadcn 的反馈是「按下时背景变一档」，涟漪会破坏那种克制的观感，
 * 所以 indication 传 null，由各组件自己用 interactionSource 换色。
 */
fun Modifier.hgClickable(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
): Modifier = clickable(
    interactionSource = interactionSource,
    indication = null,
    enabled = enabled,
    onClick = onClick,
)

@Composable
fun ProvideHgContentColor(color: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides color, content = content)
}

@Composable
fun ProvideHgTextStyle(style: TextStyle, content: @Composable () -> Unit) {
    val merged = style.copy(color = LocalContentColor.current)
    CompositionLocalProvider(LocalTextStyle provides merged, content = content)
}
