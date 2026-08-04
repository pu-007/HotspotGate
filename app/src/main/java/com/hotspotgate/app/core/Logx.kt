package com.hotspotgate.app.core

import android.util.Log

/** 统一 TAG 的日志封装，方便用 `adb logcat -s HotspotGate` 过滤。 */
object Logx {
    private const val TAG = "HotspotGate"

    fun d(message: String) = Log.d(TAG, message)
    fun i(message: String) = Log.i(TAG, message)
    fun w(message: String, e: Throwable? = null) = Log.w(TAG, message, e)
    fun e(message: String, e: Throwable? = null) = Log.e(TAG, message, e)
}
