package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * shadcn 的 AlertDialog。
 *
 * 用于「关闭热点」这类破坏性确认（需求 F-14）：默认不可点击遮罩关闭，
 * 必须显式选一个按钮，避免误触。
 */
@Composable
fun HgAlertDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissText: String = "取消",
    destructive: Boolean = false,
    confirmLoading: Boolean = false,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            // 破坏性操作不允许点外面就消失，避免「以为取消了其实没取消」的歧义。
            dismissOnClickOutside = !destructive,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            modifier = modifier
                .padding(horizontal = 28.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .clip(HgRadius.card)
                .background(colors.popover)
                .border(HgSize.borderWidth, colors.border, HgRadius.card)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = title, style = typography.title, color = colors.foreground)
            Text(text = message, style = typography.body, color = colors.mutedForeground)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HgButton(
                    text = dismissText,
                    onClick = onDismiss,
                    variant = HgButtonVariant.Outline,
                    enabled = !confirmLoading,
                )
                HgButton(
                    text = confirmText,
                    onClick = onConfirm,
                    variant = if (destructive) HgButtonVariant.Destructive else HgButtonVariant.Default,
                    loading = confirmLoading,
                )
            }
        }
    }
}
