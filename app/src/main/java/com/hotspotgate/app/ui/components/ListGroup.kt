package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

/** 设置项图标块的颜色。白色图标压在饱和色块上，深浅两套主题都用同一组。 */
object TileColors {
    val Teal = Color(0xFF0D9488)
    val Brand = Color(0xFF0B3D4A)
    val Indigo = Color(0xFF6366F1)
    val Violet = Color(0xFF8B5CF6)
    val Sky = Color(0xFF0EA5E9)
    val Cyan = Color(0xFF0891B2)
    val Green = Color(0xFF16A34A)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val Slate = Color(0xFF64748B)
    val Gray = Color(0xFF94A3B8)
}

/** 32dp 的彩色图标块。 */
@Composable
fun IconTile(icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(HgShapes.iconTile)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/**
 * 一组设置项：上方小标题、圆角卡片、下方说明。
 *
 * 行与行之间的分隔线由 [ListRow] 自己画（从文字起点开始），这里只管外框。
 */
@Composable
fun ListGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = HgTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) SectionLabel(title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(HgShapes.card)
                .background(c.surface)
                .border(1.dp, c.border, HgShapes.card),
            content = content,
        )
        if (footer != null) {
            Text(
                text = footer,
                style = HgTheme.type.caption,
                color = c.text3,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp),
            )
        }
    }
}

/**
 * 设置项的一行。
 *
 * @param divider 是否在这一行**上方**画分隔线（组里的第一行传 false）
 * @param trailing 右侧插槽：开关、按钮之类；为 null 时如果可点就画一个 chevron
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    iconColor: Color = TileColors.Slate,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    titleColor: Color? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = HgTheme.colors
    val inset = if (icon != null) 62.dp else 18.dp
    Column(modifier.fillMaxWidth()) {
        if (divider) HgDivider(inset = inset)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.pressHighlight(role = Role.Button, onClick = onClick) else Modifier)
                .defaultMinSize(minHeight = 60.dp)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) IconTile(icon, iconColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = HgTheme.type.body,
                    color = titleColor ?: c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(text = subtitle, style = HgTheme.type.caption, color = c.text3)
                }
            }
            if (value != null) {
                // 不给值分权重：分了的话值最多占一半宽，剩下的空白留在它后面，
                // 每行箭头的位置就跟着值的长短变来变去
                Text(
                    text = value,
                    style = HgTheme.type.callout,
                    color = c.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 170.dp),
                )
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(
                    LucideIcons.ChevronRight,
                    contentDescription = null,
                    tint = c.text4,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** 一行「标签 — 值」，用在详情里。值可以是等宽字体（IP、MAC）。 */
@Composable
fun InfoLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = HgTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = HgTheme.type.callout, color = c.text3, modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = if (mono) HgTheme.type.mono else HgTheme.type.calloutStrong,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        trailing?.invoke()
    }
}
