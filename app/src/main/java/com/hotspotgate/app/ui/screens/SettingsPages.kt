package com.hotspotgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hotspotgate.app.data.Band
import com.hotspotgate.app.data.HotspotConfig
import com.hotspotgate.app.data.SecurityType
import com.hotspotgate.app.ui.components.Banner
import com.hotspotgate.app.ui.components.ChoiceRow
import com.hotspotgate.app.ui.components.HgButton
import com.hotspotgate.app.ui.components.HgButtonSize
import com.hotspotgate.app.ui.components.HgButtonStyle
import com.hotspotgate.app.ui.components.HgConfirmDialog
import com.hotspotgate.app.ui.components.HgIconButton
import com.hotspotgate.app.ui.components.HgPasswordField
import com.hotspotgate.app.ui.components.HgSwitch
import com.hotspotgate.app.ui.components.HgTextField
import com.hotspotgate.app.ui.components.SectionLabel
import com.hotspotgate.app.ui.components.Tone
import com.hotspotgate.app.ui.icons.LucideIcons
import com.hotspotgate.app.ui.theme.HgShapes
import com.hotspotgate.app.ui.theme.HgTheme
import java.security.SecureRandom

/** 二级页的顶栏：返回 + 标题。 */
@Composable
private fun SubPageBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HgIconButton(LucideIcons.ArrowLeft, "返回", onClick = onBack, size = 40.dp, iconSize = 20.dp)
        Text(title, style = HgTheme.type.h2, color = HgTheme.colors.text)
    }
}

/** 二级页的外框：可滚动的内容 + 贴底的主按钮。 */
@Composable
private fun SubPage(
    contentPadding: PaddingValues,
    content: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val c = HgTheme.colors
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                    bottom = 24.dp,
                ),
        ) { content() }
        Box(
            Modifier
                .fillMaxWidth()
                .background(c.bg)
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = 10.dp,
                    bottom = 14.dp,
                ),
        ) { bottom() }
    }
}

/** 一组选项装在一张卡里。 */
@Composable
private fun ChoiceCard(content: @Composable () -> Unit) {
    val c = HgTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(HgShapes.card)
            .background(c.surface)
            .border(1.dp, c.border, HgShapes.card)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
}

/**
 * 热点设置：名字、密码、加密、频段。
 *
 * 这四样改了都得重开热点才生效，所以集中在一页、一次保存——
 * 不然改一项重启一次，连着的设备要被踢好几回。
 */
@Composable
fun HotspotSettingsPage(
    config: HotspotConfig,
    hotspotRunning: Boolean,
    saving: Boolean,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onSave: (HotspotConfig, restart: Boolean, onDone: () -> Unit) -> Unit,
) {
    var ssid by remember { mutableStateOf(config.ssid) }
    var password by remember { mutableStateOf(config.password) }
    var security by remember { mutableStateOf(config.security) }
    var band by remember { mutableStateOf(config.band) }
    var revealed by remember { mutableStateOf(false) }
    var askRestart by remember { mutableStateOf(false) }

    val draft = config.copy(ssid = ssid.trim(), password = password, security = security, band = band)
    val changed = draft.hotspotDiffers(config)
    val ssidBytes = ssid.trim().toByteArray(Charsets.UTF_8).size
    val ssidError = when {
        ssid.isBlank() -> "名字不能空着"
        ssidBytes > 32 -> "太长了（最多 32 字节，一个汉字算 3 个）"
        else -> null
    }
    val passwordError = when {
        !security.needsPassword -> null
        password.isEmpty() -> null
        password.length < 8 -> "至少 8 位"
        password.length > 63 -> "最多 63 位"
        else -> null
    }
    val valid = draft.validate() == null

    SubPage(
        contentPadding = contentPadding,
        content = {
            SubPageBar("热点设置", onBack)
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                HgTextField(
                    value = ssid,
                    onValueChange = { ssid = it.take(40) },
                    label = "网络名称",
                    placeholder = "HotspotGate",
                    leadingIcon = LucideIcons.Wifi,
                    error = ssidError,
                    helper = "别人搜 Wi-Fi 时看到的名字",
                )
                if (security.needsPassword) {
                    HgPasswordField(
                        value = password,
                        onValueChange = { password = it.take(63) },
                        revealed = revealed,
                        onRevealChange = { revealed = it },
                        label = "密码",
                        error = passwordError,
                        helper = "8–63 位。点星星随机生成一个好抄的",
                        onGenerate = {
                            password = randomPassword()
                            revealed = true
                        },
                    )
                }
            }

            SectionLabel("加密方式", Modifier.padding(top = 26.dp))
            ChoiceCard {
                SecurityType.entries.forEach { option ->
                    ChoiceRow(
                        title = option.label,
                        description = option.description,
                        selected = security == option,
                        onClick = { security = option },
                    )
                }
            }

            SectionLabel("频段", Modifier.padding(top = 26.dp))
            ChoiceCard {
                Band.entries.forEach { option ->
                    ChoiceRow(
                        title = option.label,
                        description = option.description,
                        selected = band == option,
                        onClick = { band = option },
                    )
                }
            }

            if (security == SecurityType.OPEN) {
                Banner(
                    message = "开放网络谁都能连，也谁都能打开后台。确实要这样的话，记得打开后台的登录保护。",
                    tone = Tone.Warning,
                    modifier = Modifier.padding(top = 18.dp),
                )
            }
        },
        bottom = {
            HgButton(
                text = when {
                    !changed -> "没有改动"
                    hotspotRunning -> "保存并应用"
                    else -> "保存"
                },
                onClick = { if (hotspotRunning) askRestart = true else onSave(draft, false, onBack) },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                enabled = changed && valid,
                loading = saving,
                fill = true,
            )
        },
    )

    if (askRestart) {
        HgConfirmDialog(
            title = "用新设置重开热点？",
            message = "连着的设备会断开，之后要用新的名字和密码重新连。热点重开要十来秒。",
            confirmText = "重开热点",
            dismissText = "先只保存",
            onDismissAction = {
                askRestart = false
                onSave(draft, false, onBack)
            },
            icon = LucideIcons.RotateCw,
            loading = saving,
            onConfirm = {
                askRestart = false
                onSave(draft, true, onBack)
            },
            onDismiss = { askRestart = false },
        )
    }
}

/**
 * 后台的登录保护。
 *
 * 密码是**只写**的：存的是哈希，回显不了。已经设过的话，留空就是不改。
 */
@Composable
fun WebAuthPage(
    config: HotspotConfig,
    saving: Boolean,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onSave: (enabled: Boolean, username: String, password: String?, onDone: () -> Unit) -> Unit,
) {
    val c = HgTheme.colors
    val hasPassword = config.webAuthHash.isNotEmpty()
    var enabled by remember { mutableStateOf(config.webAuthEnabled) }
    var username by remember { mutableStateOf(config.webAuthUsername) }
    var password by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }

    val needsFirstPassword = enabled && !hasPassword && password.isEmpty()
    val passwordTooShort = password.isNotEmpty() && password.length < MIN_WEB_PASSWORD
    val nameEmpty = enabled && username.isBlank()
    val changed = enabled != config.webAuthEnabled || username.trim() != config.webAuthUsername || password.isNotEmpty()
    val canSave = changed && !needsFirstPassword && !passwordTooShort && !nameEmpty

    SubPage(
        contentPadding = contentPadding,
        content = {
            SubPageBar("登录保护", onBack)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(HgShapes.card)
                    .background(c.surface)
                    .border(1.dp, c.border, HgShapes.card)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("打开后台要先登录", style = HgTheme.type.bodyStrong, color = c.text)
                    Text("账号密码只能在这台手机上改", style = HgTheme.type.caption, color = c.text3)
                }
                HgSwitch(checked = enabled, onCheckedChange = { enabled = it })
            }

            if (!enabled) {
                Banner(
                    title = "后台现在不设防",
                    message = "谁连上热点都能打开后台，改你的 Wi-Fi 名字和密码。建议打开。",
                    tone = Tone.Warning,
                    modifier = Modifier.padding(top = 14.dp),
                )
            } else {
                Column(Modifier.padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    HgTextField(
                        value = username,
                        onValueChange = { value -> username = value.filter { !it.isWhitespace() }.take(32) },
                        label = "用户名",
                        placeholder = "admin",
                        error = if (nameEmpty) "用户名不能空着" else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    )
                    HgPasswordField(
                        value = password,
                        onValueChange = { password = it.take(64) },
                        revealed = revealed,
                        onRevealChange = { revealed = it },
                        label = if (hasPassword) "新密码" else "密码",
                        placeholder = if (hasPassword) "留空就不改" else "至少 $MIN_WEB_PASSWORD 位",
                        error = when {
                            passwordTooShort -> "至少 $MIN_WEB_PASSWORD 位"
                            needsFirstPassword -> "第一次打开要先设一个密码"
                            else -> null
                        },
                        helper = "只存不可逆的哈希，忘了就只能在这里重设。连错 5 次会锁 5 分钟。",
                    )
                }
            }
            Text(
                "保存后，所有已经登录的浏览器都要重新登录。",
                style = HgTheme.type.caption,
                color = c.text3,
                modifier = Modifier.padding(top = 16.dp, start = 4.dp),
            )
        },
        bottom = {
            HgButton(
                text = if (changed) "保存" else "没有改动",
                onClick = { onSave(enabled, username.trim(), password.takeIf { it.isNotEmpty() }, onBack) },
                style = HgButtonStyle.Primary,
                size = HgButtonSize.Large,
                enabled = canSave,
                loading = saving,
                fill = true,
            )
        },
    )
}

/** 12 位随机密码。去掉了 0/o/1/l/i 这些抄起来会认错的字符。 */
private fun randomPassword(): String {
    val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
    val random = SecureRandom()
    return (1..12).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
}

/** 与 HotspotManager 里的校验保持一致。 */
private const val MIN_WEB_PASSWORD = 8
