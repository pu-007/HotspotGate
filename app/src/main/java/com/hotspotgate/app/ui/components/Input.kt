package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * shadcn 风格输入框。
 *
 * 关键是那圈 focus ring：`ring-2 ring-ring ring-offset-2`。这里用外层 padding 预留出
 * offset 空间，再用 drawBehind 在最外缘描一圈，聚焦时不会引起布局抖动。
 */
@Composable
fun HgInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helperText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography
    var focused by remember { mutableStateOf(false) }
    val hasError = errorText != null

    val borderColor by animateColorAsState(
        targetValue = when {
            hasError -> colors.destructive
            focused -> colors.foreground
            else -> colors.input
        },
        label = "inputBorder",
    )
    val ringColor = if (hasError) colors.destructive.copy(alpha = 0.35f) else colors.ring.copy(alpha = 0.5f)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(text = label, style = typography.label, color = colors.foreground)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (!focused) return@drawBehind
                    val stroke = HgSize.focusRingWidth.toPx()
                    val inset = stroke / 2
                    drawRoundRect(
                        color = ringColor,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(10.dp.toPx()),
                        style = Stroke(width = stroke),
                    )
                }
                .padding(HgSize.focusRingGap)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HgRadius.lg)
                    .background(if (enabled) colors.card else colors.muted)
                    .border(HgSize.borderWidth, borderColor, HgRadius.lg)
                    .defaultMinSize(minHeight = HgSize.control)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focused = it.isFocused },
                        enabled = enabled,
                        singleLine = singleLine,
                        textStyle = typography.body.copy(
                            color = if (enabled) colors.foreground else colors.mutedForeground
                        ),
                        keyboardOptions = keyboardOptions,
                        visualTransformation = visualTransformation,
                        cursorBrush = SolidColor(colors.foreground),
                    )
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = typography.body,
                            color = colors.mutedForeground,
                        )
                    }
                }
                trailing?.invoke()
            }
        }

        val bottomText = errorText ?: helperText
        if (bottomText != null) {
            Text(
                text = bottomText,
                style = typography.caption,
                color = if (hasError) colors.destructive else colors.mutedForeground,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/** 带「显示/隐藏」切换的密码输入框（需求 F-22）。 */
@Composable
fun HgPasswordInput(
    value: String,
    onValueChange: (String) -> Unit,
    revealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helperText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
) {
    HgInput(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        helperText = helperText,
        errorText = errorText,
        enabled = enabled,
        visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            val interactionSource = remember { MutableInteractionSource() }
            Text(
                text = if (revealed) "隐藏" else "显示",
                style = LocalTextStyle.current.copy(
                    fontSize = HgTheme.typography.caption.fontSize,
                ),
                color = HgTheme.colors.mutedForeground,
                modifier = Modifier
                    .clip(HgRadius.sm)
                    .hgClickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        onClick = { onRevealChange(!revealed) },
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        },
    )
}
