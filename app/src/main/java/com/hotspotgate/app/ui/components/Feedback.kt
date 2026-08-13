package com.hotspotgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.ui.theme.HgRadius
import com.hotspotgate.app.ui.theme.HgSize
import com.hotspotgate.app.ui.theme.HgTheme

/** 状态语义，决定点和徽章的配色。 */
enum class HgTone { Neutral, Success, Warning, Danger }

@Composable
private fun toneColor(tone: HgTone): Color = when (tone) {
    HgTone.Neutral -> HgTheme.colors.mutedForeground
    HgTone.Success -> HgTheme.colors.success
    HgTone.Warning -> HgTheme.colors.warning
    HgTone.Danger -> HgTheme.colors.danger
}

/** 小圆点状态指示，需求 4.2 要求「不刺眼」，所以只有 7dp。 */
@Composable
fun HgStatusDot(tone: HgTone, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(toneColor(tone))
    )
}

/**
 * 状态胶囊：圆点 + 文案，外面一圈浅描边。
 * 用在页面顶部表示热点开/关。
 */
@Composable
fun HgStatusPill(
    text: String,
    tone: HgTone,
    modifier: Modifier = Modifier,
) {
    val colors = HgTheme.colors
    Row(
        modifier = modifier
            .clip(HgRadius.pill)
            .background(colors.card)
            .border(HgSize.borderWidth, colors.border, HgRadius.pill)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HgStatusDot(tone)
        Text(text = text, style = HgTheme.typography.caption, color = colors.foreground)
    }
}

/** shadcn 的 Badge，用来标注「估算」「离线」这类次要信息。 */
@Composable
fun HgBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: HgTone = HgTone.Neutral,
) {
    val colors = HgTheme.colors
    val background = when (tone) {
        HgTone.Neutral -> colors.secondary
        HgTone.Success -> colors.successSoft
        HgTone.Warning -> colors.warningSoft
        HgTone.Danger -> colors.dangerSoft
    }
    val foreground = when (tone) {
        HgTone.Neutral -> colors.mutedForeground
        else -> toneColor(tone)
    }

    Box(
        modifier = modifier
            .clip(HgRadius.pill)
            .background(background)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, style = HgTheme.typography.caption, color = foreground)
    }
}

/** 1px 分割线。 */
@Composable
fun HgSeparator(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(HgTheme.colors.border)
    )
}

/**
 * 错误/提示条：一行可读原因 + 可选重试按钮（需求 4.4）。
 */
@Composable
fun HgAlert(
    message: String,
    modifier: Modifier = Modifier,
    tone: HgTone = HgTone.Danger,
    title: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    /** 动作正在执行——转圈并锁住，免得连点。 */
    actionLoading: Boolean = false,
    actionEnabled: Boolean = true,
) {
    val colors = HgTheme.colors
    val accent = toneColor(tone)
    val background = when (tone) {
        HgTone.Neutral -> colors.muted
        HgTone.Success -> colors.successSoft
        HgTone.Warning -> colors.warningSoft
        HgTone.Danger -> colors.dangerSoft
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HgRadius.xl)
            .background(background)
            .border(HgSize.borderWidth, accent.copy(alpha = 0.22f), HgRadius.xl)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.padding(top = 5.dp)) { HgStatusDot(tone) }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (title != null) {
                Text(text = title, style = HgTheme.typography.bodyMedium, color = colors.foreground)
            }
            Text(text = message, style = HgTheme.typography.small, color = colors.mutedForeground)
        }

        if (actionText != null && onAction != null) {
            HgButton(
                text = actionText,
                onClick = onAction,
                variant = HgButtonVariant.Outline,
                size = HgButtonSize.Small,
                enabled = actionEnabled,
                loading = actionLoading,
            )
        }
    }
}

/**
 * 空状态占位。需求 4.4 要求「友好占位，不空白恐吓」。
 */
@Composable
fun HgEmptyState(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
) {
    val colors = HgTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(HgRadius.xl)
                    .background(colors.muted),
                contentAlignment = Alignment.Center,
            ) {
                ProvideHgContentColor(colors.mutedForeground) { icon() }
            }
        }
        Text(text = title, style = HgTheme.typography.bodyMedium, color = colors.foreground)
        Text(
            text = description,
            style = HgTheme.typography.small,
            color = colors.mutedForeground,
            textAlign = TextAlign.Center,
        )
    }
}
