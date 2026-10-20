package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.hotspotgate.app.data.db.DeviceKind
import com.hotspotgate.app.ui.icons.BrandIcons
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 设备头像：类型色的圆角方块里放平台标志。
 *
 * 颜色先于文字被看见——扫一眼列表，青色是 Mac、靛蓝是 iPhone、绿色是安卓，
 * 不用读名字就知道谁是谁。离线的设备整体淡下去。
 */
@Composable
fun DeviceAvatar(
    kind: DeviceKind,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    online: Boolean = true,
) {
    val tint = HgTheme.colors.deviceTint(kind)
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (online) 1f else 0.5f)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(tint.bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            BrandIcons.forKind(kind),
            contentDescription = kind.displayName,
            tint = tint.fg,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

/**
 * 叠在一起的小头像，英雄卡上用来示意「谁在线」。超出 [max] 个就显示 +n。
 *
 * [ring] 是每个头像外面那圈描边的颜色，要跟底色一致，叠起来才有「压在上面」的层次。
 */
@Composable
fun AvatarStack(
    kinds: List<DeviceKind>,
    ring: Color,
    modifier: Modifier = Modifier,
    max: Int = 3,
    size: Dp = 26.dp,
) {
    val c = HgTheme.colors
    val shown = kinds.take(max)
    val extra = kinds.size - shown.size
    // 每个头像往右挪「直径减重叠」：容器宽度就是叠好之后的真实宽度，旁边的文字不用再去补空隙
    val step = size - 8.dp
    val count = shown.size + if (extra > 0) 1 else 0
    Box(modifier.width(size + step * (count - 1).coerceAtLeast(0)).height(size)) {
        shown.forEachIndexed { index, kind ->
            val tint = c.deviceTint(kind)
            Box(
                Modifier
                    .padding(start = step * index)
                    .zIndex((count - index).toFloat())
                    .size(size)
                    .clip(CircleShape)
                    .background(ring)
                    .border(2.dp, ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(size - 4.dp)
                        .clip(CircleShape)
                        .background(tint.bg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BrandIcons.forKind(kind), contentDescription = null, tint = tint.fg, modifier = Modifier.size(size * 0.42f))
                }
            }
        }
        if (extra > 0) {
            Box(
                Modifier
                    .padding(start = step * shown.size)
                    .size(size)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(2.dp, ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("+$extra", fontSize = 10.sp, color = Color.White, style = HgTheme.type.micro)
            }
        }
    }
}
