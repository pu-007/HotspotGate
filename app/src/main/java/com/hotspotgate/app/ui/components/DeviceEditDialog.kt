package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hotspotgate.app.data.ClientDevice
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/** 设备的重命名、标签与分组编辑。 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HgDeviceEditDialog(
    client: ClientDevice,
    onDismiss: () -> Unit,
    onSave: (nickname: String?, tags: List<String>, group: String?) -> Unit,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    // 探测出来的名字只作占位符，不预填进输入框——否则用户一保存就把它固化成了手动昵称
    var nickname by remember(client.id) { mutableStateOf("") }
    var group by remember(client.id) { mutableStateOf(client.groupName.orEmpty()) }
    var tags by remember(client.id) { mutableStateOf(client.tags) }
    var tagDraft by remember(client.id) { mutableStateOf("") }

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
                Text("编辑设备", style = typography.title, color = colors.foreground)
                Text(
                    text = "${client.name ?: "未知设备"} · ${client.mac ?: client.ip}",
                    style = typography.caption,
                    color = colors.mutedForeground,
                )
            }

            HgInput(
                value = nickname,
                onValueChange = { nickname = it },
                label = "名称",
                placeholder = client.name ?: "给这台设备起个名字",
                helperText = "留空则继续用自动识别出来的名字",
            )

            HgInput(
                value = group,
                onValueChange = { group = it },
                label = "分组",
                placeholder = "例如：家人、办公、访客",
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HgInput(
                    value = tagDraft,
                    onValueChange = { tagDraft = it },
                    label = "标签",
                    placeholder = "输入后点右侧添加",
                    trailing = {
                        val interaction = remember { MutableInteractionSource() }
                        Text(
                            text = "添加",
                            style = typography.caption,
                            color = if (tagDraft.isBlank()) {
                                colors.mutedForeground.copy(alpha = 0.5f)
                            } else {
                                colors.foreground
                            },
                            modifier = Modifier
                                .clip(HgRadius.sm)
                                .hgClickable(
                                    enabled = tagDraft.isNotBlank() && tags.size < MAX_TAGS,
                                    interactionSource = interaction,
                                ) {
                                    val value = tagDraft.trim()
                                    if (value.isNotEmpty() && value !in tags) {
                                        tags = tags + value
                                    }
                                    tagDraft = ""
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    },
                )

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tags.forEach { tag ->
                            RemovableTag(tag) { tags = tags - tag }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                HgButton(text = "取消", onClick = onDismiss, variant = HgButtonVariant.Outline)
                HgButton(
                    text = "保存",
                    onClick = {
                        onSave(
                            nickname.trim().takeIf { it.isNotEmpty() },
                            tags,
                            group.trim().takeIf { it.isNotEmpty() },
                        )
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun RemovableTag(tag: String, onRemove: () -> Unit) {
    val colors = HgTheme.colors
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .clip(HgRadius.pill)
            .background(colors.secondary)
            .padding(start = 10.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = tag, style = HgTheme.typography.caption, color = colors.mutedForeground)
        Box(
            modifier = Modifier
                .clip(HgRadius.pill)
                .hgClickable(interactionSource = interaction, onClick = onRemove)
                .padding(2.dp),
        ) {
            Icon(
                imageVector = LucideIcons.Close,
                contentDescription = "移除 $tag",
                tint = colors.mutedForeground,
                modifier = Modifier.size(11.dp),
            )
        }
    }
}

private const val MAX_TAGS = 8
