package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * shadcn 风格开关：44×24 的轨道 + 20×20 的滑块。
 * 比 Material 的 Switch 更小更方正，关掉时是中性灰而不是彩色。
 */
@Composable
fun HgSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = HgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.muted
            checked -> colors.primary
            else -> colors.border
        },
        label = "switchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 900f),
        label = "switchThumb",
    )

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(HgRadius.pill)
            .background(trackColor)
            .hgClickable(
                enabled = enabled,
                interactionSource = interactionSource,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(20.dp)
                .clip(CircleShape)
                .background(colors.card)
        )
    }
}

/**
 * 一行「标题 + 说明 + 开关」的设置项。设置页里最常用的形态。
 */
@Composable
fun HgSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HgRadius.lg)
            .hgClickable(
                enabled = enabled,
                interactionSource = interactionSource,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = typography.bodyMedium,
                color = if (enabled) colors.foreground else colors.mutedForeground,
            )
            if (description != null) {
                Text(text = description, style = typography.caption, color = colors.mutedForeground)
            }
        }
        HgSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** 只读的「标签 + 值」行，用于展示网关 IP、Web 地址这类信息。 */
@Composable
fun HgInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = label, style = typography.small, color = colors.mutedForeground)
        Box(modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = if (mono) typography.mono else typography.bodyMedium,
            color = colors.foreground,
        )
        trailing?.invoke()
    }
}

/**
 * 大号数字读数，用于流量与设备数。
 *
 * [unit] 跟数字同一行（「2 台」），[caption] 另起一行做补充说明。
 * 单位挤在下一行会让一格读数看起来像两条信息。
 */
@Composable
fun HgMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    caption: String? = null,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(text = label, style = typography.caption, color = colors.mutedForeground)
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(text = value, style = typography.metric, color = colors.foreground)
            if (unit != null) {
                Text(
                    text = unit,
                    style = typography.small,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        if (caption != null) {
            Text(text = caption, style = typography.caption, color = colors.mutedForeground)
        }
    }
}

/** 骨架屏占位。 */
@Composable
fun HgSkeleton(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(HgRadius.md)
            .background(HgTheme.colors.muted)
            .border(HgSize.borderWidth, HgTheme.colors.border.copy(alpha = 0.4f), HgRadius.md)
    )
}
