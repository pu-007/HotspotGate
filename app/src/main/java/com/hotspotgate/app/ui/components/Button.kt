package com.hotspotgate.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

enum class HgButtonStyle {
    /** 品牌深青底，一屏最多一个。 */
    Primary,
    /** 白底描边，默认选择。 */
    Secondary,
    /** 浅青底，次要但想被注意到的动作。 */
    Tonal,
    Ghost,
    Danger,
    DangerSoft,
    /** 英雄卡这类品牌色底上的主按钮：白底深青字。 */
    OnBrand,
    /** 品牌色底上的次按钮：半透明白。 */
    OnBrandGhost,
}

enum class HgButtonSize(val height: Dp, val horizontalPadding: Dp, val iconSize: Dp, val gap: Dp) {
    Large(52.dp, 22.dp, 20.dp, 8.dp),
    Medium(44.dp, 18.dp, 18.dp, 7.dp),
    Small(36.dp, 14.dp, 16.dp, 6.dp),
}

private data class ButtonColors(val container: Color, val pressed: Color, val content: Color, val border: Color?)

@Composable
private fun colorsFor(style: HgButtonStyle): ButtonColors {
    val c = HgTheme.colors
    return when (style) {
        HgButtonStyle.Primary -> ButtonColors(c.brand, c.brandHover, c.onBrand, null)
        HgButtonStyle.Secondary -> ButtonColors(c.surface, c.hover, c.text, c.borderStrong)
        HgButtonStyle.Tonal -> ButtonColors(c.accentSoft, c.accentSoft.copy(alpha = 0.7f), c.accentText, null)
        HgButtonStyle.Ghost -> ButtonColors(Color.Transparent, c.hover, c.text2, null)
        HgButtonStyle.Danger -> ButtonColors(c.danger, c.danger.copy(alpha = 0.88f), Color.White, null)
        HgButtonStyle.DangerSoft -> ButtonColors(c.dangerSoft, c.dangerSoft.copy(alpha = 0.7f), c.dangerText, null)
        HgButtonStyle.OnBrand -> ButtonColors(Color.White, Color.White.copy(alpha = 0.9f), c.brand, null)
        HgButtonStyle.OnBrandGhost -> ButtonColors(
            Color.White.copy(alpha = 0.14f),
            Color.White.copy(alpha = 0.22f),
            Color.White,
            null,
        )
    }
}

/**
 * 按钮。
 *
 * loading 时图标位置换成转圈、文字保留——按钮宽度不跳，用户也还看得到自己点的是什么。
 */
@Composable
fun HgButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: HgButtonStyle = HgButtonStyle.Secondary,
    size: HgButtonSize = HgButtonSize.Medium,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    fill: Boolean = false,
    shape: Shape = if (size == HgButtonSize.Small) HgShapes.controlSmall else HgShapes.control,
) {
    val palette = colorsFor(style)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val container by animateColorAsState(
        if (pressed) palette.pressed else palette.container,
        tween(if (pressed) 60 else 200),
        label = "button-bg",
    )
    val active = enabled && !loading
    val textStyle: TextStyle = when (size) {
        HgButtonSize.Large -> HgTheme.type.bodyStrong
        HgButtonSize.Medium -> HgTheme.type.calloutStrong
        HgButtonSize.Small -> HgTheme.type.captionStrong.copy(fontSize = HgTheme.type.callout.fontSize)
    }

    Row(
        modifier = modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .defaultMinSize(minHeight = size.height)
            .height(size.height)
            .alpha(if (enabled) 1f else 0.45f)
            .pressable(enabled = active, interactionSource = source, onClick = onClick)
            .clip(shape)
            .background(container)
            .then(if (palette.border != null) Modifier.border(1.dp, palette.border, shape) else Modifier)
            .padding(horizontal = size.horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(size.gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading || icon != null) {
            AnimatedContent(
                targetState = loading,
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.6f)) togetherWith fadeOut() },
                label = "button-icon",
            ) { busy ->
                if (busy) {
                    Spinner(color = palette.content, size = size.iconSize)
                } else if (icon != null) {
                    Icon(icon, contentDescription = null, tint = palette.content, modifier = Modifier.size(size.iconSize))
                }
            }
        }
        Text(text = text, style = textStyle, color = palette.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

enum class HgIconButtonStyle { Ghost, Surface, Sunken, OnBrand }

/** 圆形图标按钮。 */
@Composable
fun HgIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: HgIconButtonStyle = HgIconButtonStyle.Surface,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    val c = HgTheme.colors
    val (bg, fg, border) = when (style) {
        HgIconButtonStyle.Ghost -> Triple(Color.Transparent, c.text2, null)
        HgIconButtonStyle.Surface -> Triple(c.surface, c.text, c.border)
        HgIconButtonStyle.Sunken -> Triple(c.sunken, c.text2, null)
        HgIconButtonStyle.OnBrand -> Triple(Color.White.copy(alpha = 0.14f), Color.White, null)
    }
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.45f)
            .pressable(enabled = enabled, pressedScale = 0.92f, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .clip(CircleShape)
            .background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: fg, modifier = Modifier.size(iconSize))
    }
}

/** 转圈。四分之三圆弧匀速转，比系统那个忽长忽短的更安静。 */
@Composable
fun Spinner(color: Color, size: Dp = 18.dp, strokeWidth: Dp = 2.dp) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart),
        label = "spinner-angle",
    )
    Canvas(Modifier.size(size)) {
        val stroke = strokeWidth.toPx()
        rotate(angle) {
            drawArc(
                color = color.copy(alpha = 0.22f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(stroke),
                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
            )
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 100f,
                useCenter = false,
                style = Stroke(stroke, cap = StrokeCap.Round),
                topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
            )
        }
    }
}
