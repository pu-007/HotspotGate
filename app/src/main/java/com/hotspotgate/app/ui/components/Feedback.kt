package com.hotspotgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.delay

enum class Tone { Info, Success, Warning, Danger, Neutral }

private data class ToneColors(val soft: Color, val strong: Color, val text: Color, val icon: ImageVector)

@Composable
private fun toneColors(tone: Tone): ToneColors {
    val c = HgTheme.colors
    return when (tone) {
        Tone.Info -> ToneColors(c.accentSoft, c.accent, c.accentText, LucideIcons.Info)
        Tone.Success -> ToneColors(c.successSoft, c.success, c.successText, LucideIcons.CircleCheck)
        Tone.Warning -> ToneColors(c.warningSoft, c.warning, c.warningText, LucideIcons.TriangleAlert)
        Tone.Danger -> ToneColors(c.dangerSoft, c.danger, c.dangerText, LucideIcons.CircleAlert)
        Tone.Neutral -> ToneColors(c.sunken, c.text3, c.text2, LucideIcons.Info)
    }
}

/**
 * 横幅：一件需要用户知道（多半还要处理）的事。
 *
 * 标题说发生了什么，正文说为什么、会怎样，按钮给出解法。
 */
@Composable
fun Banner(
    message: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    title: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    actionLoading: Boolean = false,
    actionEnabled: Boolean = true,
) {
    val colors = toneColors(tone)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.soft)
            .padding(start = 14.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(colors.icon, contentDescription = null, tint = colors.strong, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) {
                Text(title, style = HgTheme.type.calloutStrong, color = colors.text)
            }
            Text(message, style = HgTheme.type.callout, color = colors.text.copy(alpha = 0.86f))
            if (actionText != null && onAction != null) {
                Box(Modifier.padding(top = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .pressable(enabled = actionEnabled && !actionLoading, onClick = onAction)
                            .clip(HgShapes.pill)
                            .background(colors.strong.copy(alpha = 0.14f))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (actionLoading) Spinner(color = colors.text, size = 14.dp)
                        Text(actionText, style = HgTheme.type.captionStrong, color = colors.text)
                    }
                }
            }
        }
    }
}

/** 小胶囊标签。 */
@Composable
fun Badge(text: String, tone: Tone = Tone.Neutral, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val colors = toneColors(tone)
    Row(
        modifier = modifier
            .height(22.dp)
            .clip(HgShapes.pill)
            .background(colors.soft)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(12.dp))
        Text(text, style = HgTheme.type.micro, color = colors.text)
    }
}

/**
 * 「活着」的状态点：实心点外面一圈慢慢扩散、淡出。
 *
 * 只在真的在运行时才扩散。停着的东西不该有心跳。
 */
@Composable
fun PulseDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp, pulsing: Boolean = true) {
    Box(modifier.size(size * 2.6f), contentAlignment = Alignment.Center) {
        if (pulsing) {
            val transition = rememberInfiniteTransition(label = "pulse")
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Restart),
                label = "pulse-progress",
            )
            Box(
                Modifier
                    .size(size)
                    .graphicsLayer {
                        val s = 1f + progress * 1.6f
                        scaleX = s
                        scaleY = s
                        alpha = (1f - progress) * 0.55f
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}

/** 空状态：一个邀请，而不是一句道歉。 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val c = HgTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(c.sunken),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.text3, modifier = Modifier.size(24.dp))
        }
        Box(Modifier.height(6.dp))
        Text(title, style = HgTheme.type.h3, color = c.text, textAlign = TextAlign.Center)
        Text(message, style = HgTheme.type.callout, color = c.text3, textAlign = TextAlign.Center)
        if (action != null) {
            Box(Modifier.padding(top = 12.dp)) { action() }
        }
    }
}

/** 一次性提示。 */
data class UiMessage(val text: String, val isError: Boolean, val id: Long = System.nanoTime())

/**
 * 底部浮起的提示。深底浅字（深色主题反过来），跟页面拉开对比，一眼就看得到。
 */
@Composable
fun ToastHost(message: UiMessage?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val c = HgTheme.colors
    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(if (message.isError) 3600 else 2400)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 500f)) { it } +
            fadeIn() + scaleIn(initialScale = 0.92f),
        exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(180)),
        modifier = modifier,
    ) {
        val current = message ?: return@AnimatedVisibility
        val bg = if (c.isDark) Color(0xFFE7EEF2) else Color(0xFF0E1726)
        val fg = if (c.isDark) Color(0xFF0E1726) else Color.White
        val iconColor = when {
            current.isError -> if (c.isDark) c.danger.copy(red = 0.85f) else Color(0xFFFF8A80)
            else -> if (c.isDark) c.success else c.live
        }
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .shadow(18.dp, HgShapes.pill, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                .clip(HgShapes.pill)
                .background(bg)
                .padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                if (current.isError) LucideIcons.CircleAlert else LucideIcons.CircleCheck,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(18.dp).scale(1f),
            )
            Text(current.text, style = HgTheme.type.calloutStrong, color = fg)
        }
    }
}
