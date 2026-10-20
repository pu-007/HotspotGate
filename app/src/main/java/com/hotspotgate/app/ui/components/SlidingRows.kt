package com.hotspotgate.app.ui.components

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateBounds
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.zIndex
import com.hotspotgate.app.ui.theme.HgTheme

/**
 * 一列可能换位的行：顺序一变，各行从原位置滑到新位置，而不是瞬间跳过去。
 *
 * 每行垫一层卡片底色：滑动途中两行会交叠，透明的话两行字会叠在一起。
 * 所以只能放在 surface 底的卡片里。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun <T> SlidingRows(
    items: List<T>,
    keyOf: (T) -> Any,
    modifier: Modifier = Modifier,
    row: @Composable (index: Int, item: T) -> Unit,
) {
    val surface = HgTheme.colors.surface
    val placed = remember { HashMap<Any, Int>() }
    // 往上超车的行压在别的行上面滑过去；按默认的绘制顺序，它会从让位的行底下钻过去，像瞬移
    val lifted = remember { HashMap<Any, Boolean>() }
    LookaheadScope {
        Column(modifier) {
            items.forEachIndexed { index, item ->
                val k = keyOf(item)
                placed[k]?.let { before -> if (before != index) lifted[k] = index < before }
                // 按条目记状态：换位时滚动数字跟着设备走，不会从 A 的网速「滚」到 B 的
                key(k) {
                    Box(
                        Modifier
                            .zIndex(if (lifted[k] == true) 1f else 0f)
                            .animateBounds(this@LookaheadScope, boundsTransform = RowMotion)
                            .background(surface),
                    ) {
                        row(index, item)
                    }
                }
            }
        }
    }
    SideEffect {
        placed.clear()
        items.forEachIndexed { index, item -> placed[keyOf(item)] = index }
        lifted.keys.retainAll(placed.keys)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val RowMotion = BoundsTransform { _, _ ->
    spring(dampingRatio = 0.9f, stiffness = 320f, visibilityThreshold = Rect.VisibilityThreshold)
}
