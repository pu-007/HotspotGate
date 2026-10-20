package com.hotspotgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgMotion
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 输入框。
 *
 * 平时是一块浅灰的凹槽，不描边；聚焦时变白、描一圈强调色——
 * 一屏好几个输入框时，只有正在填的那个是「亮」的。
 */
@Composable
fun HgTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    mono: Boolean = false,
    enabled: Boolean = true,
) {
    val c = HgTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hasError = error != null

    val container by animateColorAsState(
        if (focused || hasError) c.surface else c.sunken,
        tween(HgMotion.BASE),
        label = "field-bg",
    )
    val outline by animateColorAsState(
        when {
            hasError -> c.danger
            focused -> c.accent
            else -> c.sunken
        },
        tween(HgMotion.BASE),
        label = "field-border",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label,
                style = HgTheme.type.captionStrong,
                color = c.text2,
                modifier = Modifier.padding(start = 2.dp, bottom = 8.dp),
            )
        }

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = (if (mono) HgTheme.type.mono.copy(fontSize = HgTheme.type.body.fontSize) else HgTheme.type.body)
                .copy(color = c.text),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            visualTransformation = visualTransformation,
            interactionSource = source,
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(HgShapes.control)
                        .background(container)
                        .border(if (focused || hasError) 1.5.dp else 1.dp, outline, HgShapes.control)
                        .padding(start = if (leadingIcon != null) 14.dp else 16.dp, end = if (trailing != null) 6.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(leadingIcon, contentDescription = null, tint = c.text3, modifier = Modifier.size(18.dp))
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = HgTheme.type.body, color = c.text4, maxLines = 1)
                        }
                        inner()
                    }
                    trailing?.invoke()
                }
            },
        )

        val note = error ?: helper
        AnimatedVisibility(
            visible = note != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Text(
                text = note.orEmpty(),
                style = HgTheme.type.caption,
                color = if (hasError) c.dangerText else c.text3,
                modifier = Modifier.padding(start = 2.dp, top = 7.dp),
            )
        }
    }
}

/** 密码输入框：右侧一个显示/隐藏的眼睛，可选一个「随机生成」。 */
@Composable
fun HgPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    revealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helper: String? = null,
    error: String? = null,
    onGenerate: (() -> Unit)? = null,
) {
    HgTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        helper = helper,
        error = error,
        mono = revealed && value.isNotEmpty(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation('•'),
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onGenerate != null) {
                    HgIconButton(
                        icon = LucideIcons.Sparkles,
                        contentDescription = "随机生成",
                        onClick = onGenerate,
                        style = HgIconButtonStyle.Ghost,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                }
                HgIconButton(
                    icon = if (revealed) LucideIcons.EyeOff else LucideIcons.Eye,
                    contentDescription = if (revealed) "隐藏密码" else "显示密码",
                    onClick = { onRevealChange(!revealed) },
                    style = HgIconButtonStyle.Ghost,
                    size = 40.dp,
                    iconSize = 18.dp,
                )
            }
        },
    )
}
