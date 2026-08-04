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
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.sim.SimCard
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

private const val BYTES_PER_GB = 1024L * 1024 * 1024

/** 单张 SIM 卡的流量上限设置。 */
@Composable
fun HgSimQuotaDialog(
    sim: SimCard,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, limitBytes: Long, period: QuotaPeriod, resetDay: Int) -> Unit,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    var enabled by remember(sim.subId) { mutableStateOf(sim.quotaEnabled) }
    var limitGb by remember(sim.subId) {
        mutableStateOf(if (sim.limitBytes > 0) (sim.limitBytes / BYTES_PER_GB).toString() else "80")
    }
    var period by remember(sim.subId) { mutableStateOf(QuotaPeriod.MONTHLY) }
    var resetDay by remember(sim.subId) { mutableStateOf(1) }

    val limitValue = limitGb.toLongOrNull() ?: 0L
    val invalid = enabled && limitValue <= 0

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
                Text("流量上限", style = typography.title, color = colors.foreground)
                Text(
                    text = "${sim.carrierName} · 统计这张卡的全部移动数据，含手机自己用掉的部分",
                    style = typography.caption,
                    color = colors.mutedForeground,
                )
            }

            HgSwitchRow(
                title = "启用流量上限",
                description = "超出后自动断开这张卡的数据，热点不断",
                checked = enabled,
                onCheckedChange = { enabled = it },
            )

            if (enabled) {
                HgSeparator()

                HgInput(
                    value = limitGb,
                    onValueChange = { limitGb = it.filter { char -> char.isDigit() }.take(5) },
                    label = "上限（GB）",
                    placeholder = "80",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    errorText = "请填写大于 0 的上限".takeIf { invalid },
                )

                HgSelect(
                    value = period,
                    options = QuotaPeriod.entries,
                    onValueChange = { period = it },
                    labelOf = { it.label },
                    label = "统计周期",
                )

                if (period == QuotaPeriod.MONTHLY) {
                    HgSelect(
                        value = resetDay,
                        options = (1..28).toList(),
                        onValueChange = { resetDay = it },
                        labelOf = { "每月 $it 号" },
                        label = "账单日",
                        helperText = "填运营商的账单日，用量口径才对得上",
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                HgButton(text = "取消", onClick = onDismiss, variant = HgButtonVariant.Outline)
                HgButton(
                    text = "保存",
                    enabled = !invalid,
                    onClick = {
                        onSave(enabled, limitValue * BYTES_PER_GB, period, resetDay)
                        onDismiss()
                    },
                )
            }
        }
    }
}
