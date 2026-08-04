package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * shadcn 风格下拉选择。
 *
 * 没有用 Material 的 DropdownMenu/ExposedDropdownMenuBox——那套的圆角、阴影和高亮都是
 * Material 观感。这里用 Popup 自己画：白底、1px 描边、选中项右侧打勾。
 */
@Composable
fun <T> HgSelect(
    value: T,
    options: List<T>,
    onValueChange: (T) -> Unit,
    labelOf: (T) -> String,
    modifier: Modifier = Modifier,
    label: String? = null,
    helperText: String? = null,
    enabled: Boolean = true,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography
    var expanded by remember { mutableStateOf(false) }
    var triggerWidth by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val borderColor by animateColorAsState(
        targetValue = if (expanded) colors.foreground else colors.input,
        label = "selectBorder",
    )
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "selectArrow",
    )

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(text = label, style = typography.label, color = colors.foreground)
        }

        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        triggerWidth = with(density) { coordinates.size.width.toDp() }
                    }
                    .clip(HgRadius.lg)
                    .background(
                        when {
                            !enabled -> colors.muted
                            pressed -> colors.accent
                            else -> colors.card
                        }
                    )
                    .border(HgSize.borderWidth, borderColor, HgRadius.lg)
                    .hgClickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        onClick = { expanded = true },
                    )
                    .defaultMinSize(minHeight = HgSize.control)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = labelOf(value),
                    style = typography.body,
                    color = if (enabled) colors.foreground else colors.mutedForeground,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = LucideIcons.ChevronDown,
                    contentDescription = null,
                    tint = colors.mutedForeground,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(arrowRotation),
                )
            }

            if (expanded) {
                Popup(
                    onDismissRequest = { expanded = false },
                    offset = with(density) {
                        androidx.compose.ui.unit.IntOffset(0, (HgSize.control + 6.dp).roundToPx())
                    },
                    properties = PopupProperties(focusable = true),
                ) {
                    SelectContent(
                        options = options,
                        selected = value,
                        labelOf = labelOf,
                        width = triggerWidth,
                        onPick = {
                            onValueChange(it)
                            expanded = false
                        },
                    )
                }
            }
        }

        if (helperText != null) {
            Text(
                text = helperText,
                style = typography.caption,
                color = colors.mutedForeground,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun <T> SelectContent(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    width: androidx.compose.ui.unit.Dp,
    onPick: (T) -> Unit,
) {
    val colors = HgTheme.colors
    Column(
        modifier = Modifier
            // 弹层宽度对齐触发器，视觉上是同一个控件展开的。
            .then(if (width > 0.dp) Modifier.width(width) else Modifier.fillMaxWidth())
            .heightIn(max = 280.dp)
            .clip(HgRadius.xl)
            .background(colors.popover)
            .border(HgSize.borderWidth, colors.border, HgRadius.xl)
            .verticalScroll(rememberScrollState())
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        options.forEach { option ->
            SelectItem(
                text = labelOf(option),
                selected = option == selected,
                onClick = { onPick(option) },
            )
        }
    }
}

@Composable
private fun SelectItem(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = HgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HgRadius.md)
            .background(if (pressed || selected) colors.accent else Color.Transparent)
            .hgClickable(interactionSource = interactionSource, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = HgTheme.typography.body,
            color = colors.foreground,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = LucideIcons.Check,
                contentDescription = null,
                tint = colors.foreground,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
