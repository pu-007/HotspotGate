package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgMotion
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 可按压：按下时缩一点，松手弹回。
 *
 * 不用 Material 的涟漪——那一圈水波跟这套安静的视觉不搭。反馈靠的是形体本身的轻微收缩，
 * 弹簧阻尼取 0.6，松手时有一点点回弹，手感是「按进去又弹出来」而不是「闪一下」。
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    role: Role? = Role.Button,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "press-scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}

/**
 * 列表行的按压反馈：按下时底色变一档。
 *
 * 行是贴着卡片边的，缩放会露出缝，所以行用换底色而不是缩放。
 */
fun Modifier.pressHighlight(
    shape: Shape? = null,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val target = if (pressed && enabled) HgTheme.colors.hover else Color.Transparent
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(if (pressed) 60 else HgMotion.BASE),
        label = "press-highlight",
    )
    val base = if (shape != null) background(color, shape) else background(color)
    base.clickable(
        interactionSource = source,
        indication = null,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

/** 1px 分隔线。[inset] 是左侧缩进，列表里从文字起点开始画，图标那一列不画。 */
@Composable
fun HgDivider(modifier: Modifier = Modifier, inset: Dp = 0.dp, color: Color = HgTheme.colors.border) {
    Box(
        modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

@Composable
fun VSpace(height: Dp) = Spacer(Modifier.height(height))

@Composable
fun HSpace(width: Dp) = Spacer(Modifier.width(width))
