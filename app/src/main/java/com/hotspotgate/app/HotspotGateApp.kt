package com.hotspotgate.app

import android.app.Application
import com.hotspotgate.app.hotspot.HotspotManager

class HotspotGateApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 先把数据层准备好，界面即使早于前台服务启动也能读到配置。
        HotspotManager.initialize(this)
    }
}
