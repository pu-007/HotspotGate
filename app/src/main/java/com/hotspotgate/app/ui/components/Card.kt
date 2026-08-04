package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * shadcn 的 Card：白底 + 1px 浅灰描边 + 大圆角。
 *
 * 刻意不加阴影——需求 4.2 明确要求靠边框和留白分层，而不是投影。
 */
@Composable
fun HgCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = HgRadius.card,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HgTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(HgSize.borderWidth, colors.border, shape)
            .padding(contentPadding),
        content = content,
    )
}

/** 卡片头部：标题 + 可选副标题 + 右侧插槽。 */
@Composable
fun HgCardHeader(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = HgTheme.colors
    val typography = HgTheme.typography

    androidx.compose.foundation.layout.Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = androidx.compose.ui.Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(text = title, style = typography.cardTitle, color = colors.cardForeground)
            if (description != null) {
                Text(text = description, style = typography.caption, color = colors.mutedForeground)
            }
        }
        if (trailing != null) {
            androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 6.dp))
            trailing()
        }
    }
}

/** 区块小标题，用于设置页里给一组表单打标签。 */
@Composable
fun HgSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
        style = HgTheme.typography.caption,
        color = HgTheme.colors.mutedForeground,
    )
}
