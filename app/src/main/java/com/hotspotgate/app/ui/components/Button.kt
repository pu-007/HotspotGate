package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/** 对应 shadcn 的 button variants。 */
enum class HgButtonVariant { Default, Secondary, Outline, Ghost, Destructive }

/** 对应 shadcn 的 button sizes。 */
enum class HgButtonSize { Default, Small, Large }

/**
 * shadcn 风格按钮。
 *
 * 移动端没有 hover，所以把 shadcn 的 `hover:bg-primary/90` 映射成按下时的压深效果。
 */
@Composable
fun HgButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: HgButtonVariant = HgButtonVariant.Default,
    size: HgButtonSize = HgButtonSize.Default,
    enabled: Boolean = true,
    loading: Boolean = false,
    fillMaxWidth: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val active = enabled && !loading

    val container = when (variant) {
        HgButtonVariant.Default -> colors.primary
        HgButtonVariant.Secondary -> colors.secondary
        HgButtonVariant.Outline -> colors.card
        HgButtonVariant.Ghost -> Color.Transparent
        HgButtonVariant.Destructive -> colors.destructive
    }
    val contentColor = when (variant) {
        HgButtonVariant.Default -> colors.primaryForeground
        HgButtonVariant.Secondary -> colors.secondaryForeground
        HgButtonVariant.Outline -> colors.foreground
        HgButtonVariant.Ghost -> colors.foreground
        HgButtonVariant.Destructive -> colors.destructiveForeground
    }

    // 按下时：实心按钮压深一档，透明/描边按钮铺一层 accent。
    val pressedContainer = when (variant) {
        HgButtonVariant.Outline, HgButtonVariant.Ghost -> colors.accent
        else -> Color.Black.copy(alpha = 0.12f).compositeOver(container)
    }
    val background by animateColorAsState(
        targetValue = if (pressed && active) pressedContainer else container,
        label = "buttonBackground",
    )

    val height = when (size) {
        HgButtonSize.Small -> HgSize.controlSm
        HgButtonSize.Default -> HgSize.control
        HgButtonSize.Large -> HgSize.controlLg
    }
    val horizontalPadding = when (size) {
        HgButtonSize.Small -> 12.dp
        HgButtonSize.Default -> 16.dp
        HgButtonSize.Large -> 22.dp
    }
    val textStyle = if (size == HgButtonSize.Small) typography.small else typography.bodyMedium

    Box(
        modifier = modifier
            .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = height)
            // 对齐 shadcn 的 `disabled:opacity-50`：整体变淡，而不是只把背景调浅——
            // 后者会留下纯白文字压在浅灰底上，看着发脏。
            .alpha(if (active) 1f else 0.5f)
            .clip(HgRadius.lg)
            .background(background)
            .then(
                if (variant == HgButtonVariant.Outline) {
                    Modifier.border(HgSize.borderWidth, colors.border, HgRadius.lg)
                } else {
                    Modifier
                }
            )
            .hgClickable(
                enabled = active,
                interactionSource = interactionSource,
                onClick = onClick,
            )
            .padding(PaddingValues(horizontal = horizontalPadding, vertical = 0.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = contentColor,
                    strokeWidth = 1.8.dp,
                )
            } else {
                leadingIcon?.invoke()
            }
            ProvideHgContentColor(contentColor) {
                ProvideHgTextStyle(textStyle) { content() }
            }
        }
    }
}

/** 纯文字按钮的便捷重载。 */
@Composable
fun HgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: HgButtonVariant = HgButtonVariant.Default,
    size: HgButtonSize = HgButtonSize.Default,
    enabled: Boolean = true,
    loading: Boolean = false,
    fillMaxWidth: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    HgButton(
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = size,
        enabled = enabled,
        loading = loading,
        fillMaxWidth = fillMaxWidth,
        leadingIcon = leadingIcon,
    ) {
        Text(text)
    }
}

/** 方形图标按钮，对应 shadcn 的 `size="icon"`。 */
@Composable
fun HgIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: HgButtonVariant = HgButtonVariant.Ghost,
    shape: RoundedCornerShape = HgRadius.lg,
    content: @Composable () -> Unit,
) {
    val colors = HgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val container = when (variant) {
        HgButtonVariant.Ghost -> if (pressed) colors.accent else Color.Transparent
        HgButtonVariant.Outline -> if (pressed) colors.accent else colors.card
        else -> if (pressed) Color.Black.copy(alpha = 0.12f).compositeOver(colors.primary) else colors.primary
    }

    Box(
        modifier = modifier
            .size(HgSize.control)
            .clip(shape)
            .background(container)
            .then(
                if (variant == HgButtonVariant.Outline) {
                    Modifier.border(HgSize.borderWidth, colors.border, shape)
                } else {
                    Modifier
                }
            )
            .hgClickable(enabled = enabled, interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (variant == HgButtonVariant.Default) colors.primaryForeground else colors.foreground
        ProvideHgContentColor(if (enabled) tint else tint.copy(alpha = 0.4f)) { content() }
    }
}
