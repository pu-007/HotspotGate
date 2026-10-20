package com.hotspotgate.app.service

import android.content.Context
import com.hotspotgate.app.core.Logx
import com.hotspotgate.app.core.RootShell

/**
 * 用 root 给自己争取更好的后台存活条件（需求 F-03）。
 *
 * 这些命令全部是尽力而为：失败不影响主流程，只是保活效果差一点。
 */
object SelfProtection {

    private var applied = false

    suspend fun apply(context: Context) {
        if (applied) return
        if (!RootShell.lastKnownRootAvailable && !RootShell.isAvailable()) {
            Logx.i("无 root，跳过后台保活加固")
            return
        }

        val pkg = context.packageName
        val result = RootShell.slow.exec(
            buildString {
                // 免除 Doze 限制，避免深度待机时轮询被冻结。
                append("dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1; ")
                // 保持在 active 桶里，不被 App Standby 降级。
                append("cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1; ")
                append("cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; ")
                append("am set-standby-bucket $pkg active >/dev/null 2>&1; ")
                append("echo DONE")
            }
        )
        applied = result.stdout.any { it.trim() == "DONE" }
        Logx.i(if (applied) "后台保活加固已应用" else "后台保活加固未完全生效")
    }
}
