package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.core.formatBytes
import com.hotspotgate.app.data.QuotaPeriod
import com.hotspotgate.app.sim.SimCard
import com.hotspotgate.app.ui.components.ChoiceRow
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgIconButtonStyle
import com.hotspotgate.app.ui.components.HgSheet
import com.hotspotgate.app.ui.components.HgSwitch
import com.hotspotgate.app.ui.components.HgTextField
import com.hotspotgate.app.ui.components.SectionLabel
import com.hotspotgate.app.ui.components.SheetActions
import com.hotspotgate.app.ui.components.SheetHeader
import com.hotspotgate.app.ui.components.pressable
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme
import java.util.Locale

private const val GB = 1024L * 1024 * 1024

/** 把输入框里的 GB 数（可以带小数）换成字节。 */
private fun parseGb(text: String): Long? =
    text.trim().toDoubleOrNull()?.takeIf { it >= 0 }?.let { (it * GB).toLong() }

private fun gbText(bytes: Long): String {
    val gb = bytes.toDouble() / GB
    return if (gb == Math.floor(gb)) gb.toLong().toString() else String.format(Locale.US, "%.1f", gb)
}

/** 一张卡的流量上限。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimQuotaSheet(
    sim: SimCard,
    onSave: (enabled: Boolean, limitBytes: Long, period: QuotaPeriod, resetDay: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember { mutableStateOf(sim.quotaEnabled || sim.limitBytes == 0L) }
    var limit by remember { mutableStateOf(if (sim.limitBytes > 0) gbText(sim.limitBytes) else "") }
    var period by remember { mutableStateOf(sim.period) }
    var resetDay by remember { mutableIntStateOf(sim.resetDay.coerceIn(1, 28)) }

    val limitBytes = parseGb(limit)
    val limitError = when {
        !enabled -> null
        limit.isBlank() -> null
        limitBytes == null || limitBytes <= 0 -> "填一个大于 0 的数"
        else -> null
    }
    val canSave = !enabled || (limitBytes != null && limitBytes > 0)

    HgSheet(onDismiss = onDismiss) { dismiss ->
        val c = HgTheme.colors
        SheetHeader(title = "流量上限", subtitle = sim.carrierName, onClose = dismiss)

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(HgShapes.inner)
                .background(c.sunken)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("到了就断这张卡的数据", style = HgTheme.type.bodyStrong, color = c.text)
                Text("热点不断，下个周期自动恢复", style = HgTheme.type.caption, color = c.text3)
            }
            HgSwitch(checked = enabled, onCheckedChange = { enabled = it })
        }

        if (enabled) {
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 18.dp)) {
                HgTextField(
                    value = limit,
                    onValueChange = { value -> limit = value.filter { it.isDigit() || it == '.' }.take(7) },
                    label = "每个周期最多用",
                    placeholder = "比如 100",
                    error = limitError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    trailing = { Text("GB", style = HgTheme.type.calloutStrong, color = c.text3, modifier = Modifier.padding(end = 12.dp)) },
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 10.dp),
                ) {
                    listOf(30, 60, 100, 200, 300).forEach { preset ->
                        val active = limit == preset.toString()
                        Box(
                            Modifier
                                .height(32.dp)
                                .pressable { limit = preset.toString() }
                                .clip(HgShapes.pill)
                                .background(if (active) c.accentSoft else c.sunken)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$preset GB",
                                style = HgTheme.type.captionStrong,
                                color = if (active) c.accentText else c.text2,
                            )
                        }
                    }
                }
            }

            SectionLabel("怎么算周期", Modifier.padding(start = 24.dp, top = 22.dp))
            QuotaPeriod.entries.forEach { option ->
                ChoiceRow(
                    title = option.label,
                    description = when (option) {
                        QuotaPeriod.MONTHLY -> "跟运营商账单对齐，推荐"
                        QuotaPeriod.ROLLING_30D -> "从设上限那天起，每 30 天一轮"
                        QuotaPeriod.MANUAL -> "不自动清零，到时候自己去重置"
                    },
                    selected = period == option,
                    onClick = { period = option },
                )
            }

            if (period == QuotaPeriod.MONTHLY) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(top = 12.dp)
                        .clip(HgShapes.inner)
                        .background(c.sunken)
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("账单日", style = HgTheme.type.bodyStrong, color = c.text)
                        Text("运营商哪天出账就填哪天", style = HgTheme.type.caption, color = c.text3)
                    }
                    HgIconButton(LucideIcons.ChevronLeft, "提前一天", onClick = { resetDay = if (resetDay <= 1) 28 else resetDay - 1 }, style = HgIconButtonStyle.Surface, size = 36.dp, iconSize = 16.dp)
                    Text(
                        "$resetDay 号",
                        style = HgTheme.type.bodyStrong.copy(fontFeatureSettings = "tnum"),
                        color = c.text,
                        modifier = Modifier.width(56.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    HgIconButton(LucideIcons.ChevronRight, "推后一天", onClick = { resetDay = if (resetDay >= 28) 1 else resetDay + 1 }, style = HgIconButtonStyle.Surface, size = 36.dp, iconSize = 16.dp)
                }
            }
        }

        SheetActions {
            HgButton(
                text = "保存",
                onClick = {
                    onSave(enabled, limitBytes ?: sim.limitBytes, period, resetDay)
                    dismiss()
                },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                enabled = canSave,
                fill = true,
            )
        }
    }
}

/** 校准用量：照着运营商 App 的数填。 */
@Composable
fun SimUsageSheet(
    sim: SimCard,
    onSave: (bytes: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(gbText(sim.consumedBytes)) }
    val bytes = parseGb(value)

    HgSheet(onDismiss = onDismiss) { dismiss ->
        val c = HgTheme.colors
        SheetHeader(
            title = "校准用量",
            subtitle = "${sim.carrierName} · 现在记的是 ${formatBytes(sim.consumedBytes)}",
            onClose = dismiss,
        )
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HgTextField(
                value = value,
                onValueChange = { input -> value = input.filter { it.isDigit() || it == '.' }.take(8) },
                label = "这个周期实际用了",
                placeholder = "0",
                error = if (value.isNotBlank() && bytes == null) "填一个数字" else null,
                helper = "照着运营商 App 里的数填。App 装上之前用掉的流量它不知道，校准之后上限才算得准。",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                trailing = { Text("GB", style = HgTheme.type.calloutStrong, color = c.text3, modifier = Modifier.padding(end = 12.dp)) },
            )
            HgButton(
                text = "清零",
                onClick = { value = "0" },
                style = HgButtonStyle.Ghost,
                size = HgButtonSize.Small,
                icon = LucideIcons.RotateCw,
            )
        }
        SheetActions {
            HgButton(
                text = "保存",
                onClick = {
                    bytes?.let(onSave)
                    dismiss()
                },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                enabled = bytes != null,
                fill = true,
            )
        }
    }
}
