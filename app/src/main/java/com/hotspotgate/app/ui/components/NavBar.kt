package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgTheme

/** 底部导航的一项。 */
data class HgNavItem(
    val label: String,
    val icon: ImageVector,
)

/**
 * 底部导航。
 *
 * 走的是 shadcn 那种克制路线：没有选中态色块和涟漪，仅靠图标/文字的深浅区分，
 * 顶部一条 1px 分割线跟内容区分层。
 */
@Composable
fun HgNavBar(
    items: List<HgNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HgTheme.colors

    Column(modifier = modifier.fillMaxWidth().background(colors.background)) {
        HgSeparator()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                NavBarItem(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavBarItem(
    item: HgNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    val tint by animateColorAsState(
        targetValue = if (selected) colors.foreground else colors.mutedForeground,
        label = "navTint",
    )

    Box(
        modifier = modifier
            .clip(HgRadius.lg)
            .hgClickable(interactionSource = interactionSource, onClick = onClick)
            .height(52.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = item.label,
                style = if (selected) {
                    HgTheme.typography.caption.copy(
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                    )
                } else {
                    HgTheme.typography.caption
                },
                color = tint,
            )
        }
    }
}
