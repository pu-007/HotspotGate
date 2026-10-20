package com.hotspotgate.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgMotion
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme

data class NavItem(val label: String, val icon: ImageVector, val badge: String? = null)

/**
 * 底部导航。选中项的图标后面垫一块浅色胶囊，切换时胶囊滑过去。
 */
@Composable
fun HgNavBar(
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = HgTheme.colors
    val haptics = LocalHapticFeedback.current
    val activeColor = c.navActive

    Column(
        modifier
            .fillMaxWidth()
            .background(c.surface)
    ) {
        HgDivider()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp)
        ) {
            val itemWidth = maxWidth / items.size
            val pillWidth = 56.dp
            val pillOffset by animateDpAsState(
                itemWidth * selected + (itemWidth - pillWidth) / 2,
                spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow),
                label = "nav-pill",
            )
            Box(
                Modifier
                    .offset(x = pillOffset, y = 9.dp)
                    .size(pillWidth, 30.dp)
                    .clip(HgShapes.pill)
                    .background(c.accentSoft)
            )
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selected
                    val tint by animateColorAsState(
                        if (isSelected) activeColor else c.text3,
                        tween(HgMotion.BASE),
                        label = "nav-tint",
                    )
                    Column(
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxHeight()
                            .semantics {
                                role = Role.Tab
                                this.selected = isSelected
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (!isSelected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(index)
                            }
                            .padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box {
                            Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                            if (item.badge != null) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 10.dp, y = (-5).dp)
                                        .height(16.dp)
                                        .clip(HgShapes.pill)
                                        .background(c.brand)
                                        .padding(horizontal = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(item.badge, style = HgTheme.type.micro.copy(fontSize = HgTheme.type.micro.fontSize * 0.9f), color = c.onBrand)
                                }
                            }
                        }
                        Text(
                            item.label,
                            style = if (isSelected) HgTheme.type.micro else HgTheme.type.micro.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}
