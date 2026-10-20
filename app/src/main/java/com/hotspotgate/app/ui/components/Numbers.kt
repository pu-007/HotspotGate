package com.hotspotgate.app.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle

/**
 * 逐位滚动的数字，像里程表。
 *
 * 只有变了的那一位会动：1.56 → 1.58，只有最后一位滚过去，前面的纹丝不动——
 * 眼睛能一下子看到「变的是哪儿」，而不是整串数字闪一下。
 * 数值变大往上滚、变小往下滚，方向本身就带着涨跌的信息。
 *
 * 实现上刻意没用 AnimatedContent：首页同时有五六十位数字，每两秒一起刷新，
 * AnimatedContent 那套过渡机制一起启动，在手机上能把主线程卡住一百多毫秒——
 * 滚动本身反倒被卡得一顿一顿。这里每一位只是两层叠着的文字，滚动全在绘制层（位移 + 透明度），
 * 不触发重组；小数点、单位这些不会变的字符干脆就是普通文字。
 *
 * @param value 用来判断涨跌的原始数值。文字可能带单位换算（980 KB/s → 1.02 MB/s），
 *              只看文字会把「涨」误判成「跌」
 */
@Composable
fun RollingNumber(
    text: String,
    value: Double,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    // 上一次的数值只用来定方向，不需要触发重组，所以放普通数组里而不是 State
    val previous = remember { DoubleArray(1) { value } }
    val rising = value >= previous[0]
    SideEffect { previous[0] = value }

    Row(modifier, verticalAlignment = Alignment.Bottom) {
        text.forEachIndexed { index, char ->
            key(index) {
                if (char.isDigit()) {
                    RollingDigit(char, rising, style, color)
                } else {
                    Text(char.toString(), style = style, color = color, softWrap = false)
                }
            }
        }
    }
}

/** 一位数字的滚动状态。只在组合里改、只在绘制时读，不需要是 State。 */
private class DigitHolder(initial: Char) {
    var current: Char = initial
    var previous: Char? = null
    var direction: Int = 1
    var changes: Int = 0
}

@Composable
private fun RollingDigit(char: Char, rising: Boolean, style: TextStyle, color: Color) {
    val holder = remember { DigitHolder(char) }
    val progress = remember { mutableFloatStateOf(1f) }

    if (char != holder.current) {
        holder.previous = holder.current
        holder.current = char
        holder.direction = if (rising) 1 else -1
        holder.changes++
        // 就在这一次组合里把进度拨回起点：这一帧画出来的正好是动画第一帧。
        // 要是等协程下一帧再拨，中间会先闪出一帧完整的新字，然后才开始滚
        progress.floatValue = 0f
    }

    LaunchedEffect(holder.changes) {
        if (holder.changes == 0) return@LaunchedEffect
        animate(
            initialValue = progress.floatValue,
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
        ) { value, _ -> progress.floatValue = value }
    }

    Box(Modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        holder.previous?.let { old ->
            Text(
                old.toString(),
                style = style,
                color = color,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    val p = progress.floatValue
                    translationY = -p * size.height * TRAVEL * holder.direction
                    // 旧字走得比新字来得快一点，两者交叉时不会糊成一团
                    alpha = (1f - p * 1.7f).coerceIn(0f, 1f)
                },
            )
        }
        Text(
            holder.current.toString(),
            style = style,
            color = color,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                val p = progress.floatValue
                translationY = (1f - p) * size.height * TRAVEL * holder.direction
                alpha = (p * 1.3f).coerceIn(0f, 1f)
            },
        )
    }
}

/** 滚动的行程：六成字高。整字高滑的话中间几帧只剩半个字，像被刀切了。 */
private const val TRAVEL = 0.6f
