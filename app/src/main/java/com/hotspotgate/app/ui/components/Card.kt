package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgSpace
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 卡片：白底、1px 极浅描边、22dp 圆角。
 *
 * 不加投影——浅灰页面上白卡本身已经浮起来了，再加阴影在安卓上容易发脏发灰。
 * 可点的卡片按下时整体轻轻缩一下。
 */
@Composable
fun HgCard(
    modifier: Modifier = Modifier,
    shape: Shape = HgShapes.card,
    padding: PaddingValues = PaddingValues(HgSpace.cardPadding),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HgTheme.colors
    val base = if (onClick != null) modifier.pressable(pressedScale = 0.985f, onClick = onClick) else modifier
    Column(
        modifier = base
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(padding),
        content = content,
    )
}

/** 卡片头：标题 + 可选说明 + 右侧插槽。 */
@Composable
fun CardHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = HgTheme.type.h3,
                color = HgTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(text = subtitle, style = HgTheme.type.caption, color = HgTheme.colors.text3)
            }
        }
        trailing?.invoke(this)
    }
}

/** 分组小标题，放在卡片外面、上方。 */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 6.dp, bottom = 8.dp),
        style = HgTheme.type.captionStrong,
        color = HgTheme.colors.text3,
    )
}
