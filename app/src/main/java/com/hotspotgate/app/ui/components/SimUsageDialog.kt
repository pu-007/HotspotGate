package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.sim.SimCard
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme
import java.util.Locale

private const val BYTES_PER_GB = 1024.0 * 1024 * 1024

/**
 * 校准已用量。
 *
 * 两个用途：一是应用往往装得比卡开通晚，之前用掉的流量它无从得知，
 * 得能照着运营商 App 的数字填进来；二是清零——填 0 保存即可。
 *
 * 清零没有做成卡片上一点就生效的按钮：那是不可逆操作，
 * 「填数字 → 点保存」本身就构成了确认，比再套一层确认框自然。
 */
@Composable
fun HgSimUsageDialog(
    sim: SimCard,
    onDismiss: () -> Unit,
    onSave: (bytes: Long) -> Unit,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    var input by remember(sim.subId) {
        mutableStateOf(String.format(Locale.US, "%.3f", sim.consumedBytes / BYTES_PER_GB))
    }

    val parsed = input.toDoubleOrNull()
    val invalid = parsed == null || parsed < 0
    val targetBytes = ((parsed ?: 0.0) * BYTES_PER_GB).toLong()
    val changed = !invalid && targetBytes != sim.consumedBytes

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(HgRadius.card)
                .background(colors.popover)
                .border(HgSize.borderWidth, colors.border, HgRadius.card)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("调整已用量", style = typography.title, color = colors.foreground)
                Text(
                    text = "${sim.carrierName} · 当前记录 ${formatBytes(sim.consumedBytes)}",
                    style = typography.caption,
                    color = colors.mutedForeground,
                )
            }

            HgAlert(
                message = "应用只能统计到它自己运行之后的流量。照着运营商 App 里的实际用量填进来，配额才算得准。",
                tone = HgTone.Neutral,
            )

            HgInput(
                value = input,
                onValueChange = { value ->
                    input = value.filter { it.isDigit() || it == '.' }.take(10)
                },
                label = "已用量（GB）",
                placeholder = "0",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                helperText = if (!invalid) "将记为 ${formatBytes(targetBytes)}" else null,
                errorText = "请填写一个不小于 0 的数字".takeIf { invalid },
                trailing = {
                    HgButton(
                        text = "清零",
                        onClick = { input = "0" },
                        variant = HgButtonVariant.Ghost,
                        size = HgButtonSize.Small,
                    )
                },
            )

            if (sim.breached && !invalid && targetBytes < sim.limitBytes) {
                HgAlert(
                    message = "改到额度以下后，这张卡的移动数据会自动恢复。",
                    tone = HgTone.Success,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                HgButton(text = "取消", onClick = onDismiss, variant = HgButtonVariant.Outline)
                HgButton(
                    text = "保存",
                    enabled = changed,
                    onClick = {
                        onSave(targetBytes)
                        onDismiss()
                    },
                )
            }
        }
    }
}
