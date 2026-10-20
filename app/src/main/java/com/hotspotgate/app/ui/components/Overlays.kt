package com.hotspotgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme
import kotlinx.coroutines.launch

/**
 * 确认框。只用在「做了就收不回来」的地方：关热点、断数据、切数据卡。
 *
 * 文案先说后果，按钮直接写动作（「关闭热点」而不是「确定」）——
 * 用户扫一眼按钮就知道自己在确认什么。
 */
@Composable
fun HgConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "取消",
    onDismissAction: (() -> Unit)? = null,
    destructive: Boolean = false,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val c = HgTheme.colors
    Dialog(
        onDismissRequest = { if (!loading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val appear = remember { MutableTransitionState(false).apply { targetState = true } }
        AnimatedVisibility(
            visibleState = appear,
            enter = fadeIn() + scaleIn(spring(dampingRatio = 0.78f, stiffness = 520f), initialScale = 0.92f),
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .clip(HgShapes.dialog)
                    .background(c.surface)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (icon != null) {
                    Box(
                        Modifier
                            .padding(bottom = 6.dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (destructive) c.dangerSoft else c.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (destructive) c.danger else c.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(title, style = HgTheme.type.h2, color = c.text)
                Text(message, style = HgTheme.type.callout, color = c.text2)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HgButton(
                        text = dismissText,
                        onClick = onDismissAction ?: onDismiss,
                        style = HgButtonStyle.Secondary,
                        enabled = !loading,
                        modifier = Modifier.weight(1f),
                        fill = true,
                    )
                    HgButton(
                        text = confirmText,
                        onClick = onConfirm,
                        style = if (destructive) HgButtonStyle.Danger else HgButtonStyle.Primary,
                        loading = loading,
                        modifier = Modifier.weight(1f),
                        fill = true,
                    )
                }
            }
        }
    }
}

/**
 * 底部弹窗。设备详情、编辑、选项列表都在这里，不跳新页面——
 * 往下一划就回到原处，上下文不丢。
 *
 * [content] 拿到一个 `dismiss`：带收起动画地关掉自己，而不是啪一下消失。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HgSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val c = HgTheme.colors
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        scope.launch { state.hide() }.invokeOnCompletion { if (!state.isVisible) onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = HgShapes.sheet,
        containerColor = c.surface,
        contentColor = c.text,
        scrimColor = c.scrim,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(38.dp)
                    .height(5.dp)
                    .clip(HgShapes.pill)
                    .background(c.borderStrong)
            )
        },
        contentWindowInsets = { WindowInsets(0) },
    ) {
        // 最高只到状态栏下面一截：内容再多也不盖住状态栏，顶上露出一条背后的页面，
        // 一眼看得出这是浮在上面的一层、往下一划就回去
        val maxHeight = LocalConfiguration.current.screenHeightDp.dp -
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - 28.dp
        // 键盘和导航栏取较大的那个垫在底下：弹窗里有输入框，键盘一起来内容要跟着上推
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(bottom = 16.dp)
        ) {
            content(dismiss)
        }
    }
}

/** 弹窗头部：标题、说明、右上角关闭。 */
@Composable
fun SheetHeader(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null) {
    val c = HgTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 14.dp, top = 6.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = HgTheme.type.h2, color = c.text)
            if (subtitle != null) Text(subtitle, style = HgTheme.type.callout, color = c.text3)
        }
        HgIconButton(
            icon = LucideIcons.Close,
            contentDescription = "关闭",
            onClick = onClose,
            style = HgIconButtonStyle.Sunken,
            size = 34.dp,
            iconSize = 16.dp,
        )
    }
}

/** 选项列表的一项：左边文字和说明，右边选中打勾。 */
@Composable
fun ChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    val c = HgTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(HgShapes.control)
            .pressHighlight(shape = HgShapes.control, onClick = onClick)
            .background(if (selected) c.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = HgTheme.type.bodyStrong, color = if (selected) c.accentText else c.text)
            if (description != null) {
                Text(description, style = HgTheme.type.caption, color = if (selected) c.accentText.copy(alpha = 0.8f) else c.text3)
            }
        }
        if (selected) {
            Icon(LucideIcons.Check, contentDescription = "已选中", tint = c.accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** 弹窗底部的主按钮条。 */
@Composable
fun SheetActions(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp)) { content() }
}

/** 一段居中的说明文字。 */
@Composable
fun CenterNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = HgTheme.type.caption,
        color = HgTheme.colors.text3,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
    )
}
