package com.hotspotgate.app.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgMotion
import kotlinx.coroutines.delay

/** 一个页面的入场时刻。页面每次进来（切 tab 回来）都是新的。 */
@Stable
class EntranceClock internal constructor(val startedAt: Long)

@Composable
fun rememberEntranceClock(): EntranceClock = remember { EntranceClock(SystemClock.uptimeMillis()) }

/**
 * 首屏卡片依次浮入：淡入 + 上移，每张错开 40ms。
 *
 * 只在页面刚进来的那一下播：列表滚动时新露出来的项直接显示，
 * 不然上下翻一翻，卡片就跟着一闪一闪。
 */
fun Modifier.entrance(clock: EntranceClock, index: Int): Modifier = composed {
    val late = SystemClock.uptimeMillis() - clock.startedAt > ENTRANCE_WINDOW_MS
    val progress = remember { Animatable(if (late) 1f else 0f) }
    val distance = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index.coerceAtMost(6) * 40L)
            progress.animateTo(1f, tween(460, easing = HgMotion.Emphasized))
        }
    }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * distance
    }
}

private const val ENTRANCE_WINDOW_MS = 700L
