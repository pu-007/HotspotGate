package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgMotion
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 开关。52×32 的轨道，开是品牌色（深色主题下换成亮一点的强调青），关是灰。
 *
 * 按住时滑块会横向拉长一点，松手再缩回去——跟 iOS 一样的「按进去」的手感，
 * 比单纯换个颜色更像个实体开关。
 */
@Composable
fun HgSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = HgTheme.colors
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    val track by animateColorAsState(
        if (checked) c.controlOn else c.borderStrong,
        tween(HgMotion.BASE),
        label = "switch-track",
    )
    val knobWidth by animateDpAsState(
        if (pressed) KNOB + 6.dp else KNOB,
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
        label = "switch-knob-width",
    )
    // 滑块左边缘的位置：开的时候贴右，按住时往里收，保证拉长后仍贴着右边
    val knobStart by animateDpAsState(
        if (checked) TRACK_WIDTH - PAD - knobWidth else PAD,
        spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "switch-knob-offset",
    )

    val interactive = onCheckedChange != null && enabled
    Box(
        modifier = modifier
            .size(TRACK_WIDTH, TRACK_HEIGHT)
            .alpha(if (enabled) 1f else 0.45f)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .clip(CircleShape)
            .background(track)
            .then(
                if (interactive) {
                    Modifier.clickable(source, indication = null) {
                        haptics.performHapticFeedback(
                            if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn
                        )
                        onCheckedChange?.invoke(!checked)
                    }
                } else {
                    Modifier
                }
            ),
    ) {
        Box(
            Modifier
                .offset(x = knobStart, y = PAD)
                .size(knobWidth, KNOB)
                .shadow(2.dp, CircleShape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

private val TRACK_WIDTH = 52.dp
private val TRACK_HEIGHT = 32.dp
private val KNOB = 26.dp
private val PAD = 3.dp

enum class HgSegmentedStyle { Default, OnBrand }

/**
 * 分段控件。选中块在选项之间滑过去，而不是瞬间跳过去。
 *
 * 选项等宽：分段控件里的选项本来就是同等地位，等宽也让滑块的位置可以直接算出来。
 */
@Composable
fun <T> HgSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    style: HgSegmentedStyle = HgSegmentedStyle.Default,
    height: Dp = 40.dp,
    enabled: Boolean = true,
) {
    val c = HgTheme.colors
    val haptics = LocalHapticFeedback.current
    val (trackColor, thumbColor, selectedText, idleText) = when (style) {
        HgSegmentedStyle.Default -> listOf(c.sunken, c.thumb, c.text, c.text2)
        HgSegmentedStyle.OnBrand -> listOf(Color.White.copy(alpha = 0.12f), Color.White, c.brand, Color.White.copy(alpha = 0.78f))
    }
    val index = options.indexOf(selected).coerceAtLeast(0)
    val trackShape = RoundedCornerShape(13.dp)
    val thumbShape = RoundedCornerShape(10.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(trackShape)
            .background(trackColor)
            .padding(3.dp),
    ) {
        val itemWidth = maxWidth / options.size.coerceAtLeast(1)
        val thumbOffset by animateDpAsState(
            itemWidth * index,
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "segment-thumb",
        )
        Box(
            Modifier
                .offset(x = thumbOffset)
                .width(itemWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (style == HgSegmentedStyle.Default && !c.isDark) 1.5.dp else 0.dp,
                    shape = thumbShape,
                    ambientColor = Color.Black.copy(alpha = 0.2f),
                    spotColor = Color.Black.copy(alpha = 0.2f),
                )
                .clip(thumbShape)
                .background(thumbColor)
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            options.forEachIndexed { i, option ->
                val isSelected = i == index
                val textColor by animateColorAsState(
                    if (isSelected) selectedText else idleText,
                    tween(HgMotion.BASE),
                    label = "segment-text",
                )
                Box(
                    modifier = Modifier
                        .width(itemWidth)
                        .fillMaxHeight()
                        .semantics {
                            this.selected = isSelected
                            role = Role.Tab
                            stateDescription = if (isSelected) "已选中" else ""
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = enabled && !isSelected,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(option)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(option),
                        style = if (height < 36.dp) HgTheme.type.captionStrong else HgTheme.type.calloutStrong,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}
