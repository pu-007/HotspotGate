package com.hotspotgate.app.core

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 一个读数拆成「数」和「单位」，界面上两者字号不同。 */
data class Measure(val value: String, val unit: String) {
    override fun toString(): String = if (unit.isEmpty()) value else "$value $unit"
}

/** 把字节数拆成可读的数值和单位，如 `1.2` + `GB`。 */
fun bytesMeasure(bytes: Long): Measure {
    if (bytes < 0) return Measure("—", "")
    if (bytes < 1024) return Measure(bytes.toString(), "B")
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    // 跟 Web 后台同一套：一百以上取整，以下留一位小数（9.8 / 98.7 / 987）。
    // 两位小数的话网速每次刷新尾巴都在变，看着比实际更躁
    val text = when {
        value >= 100 -> String.format(Locale.US, "%.0f", value)
        else -> String.format(Locale.US, "%.1f", value)
    }
    return Measure(text, units[unitIndex])
}

/** 把字节数格式化成人类可读形式，如 `1.2 GB`。 */
fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    val pattern = if (value >= 100) "%.0f %s" else "%.1f %s"
    return String.format(Locale.US, pattern, value, units[unitIndex])
}

/** 上限、套餐这类「整数」容量：`80 GB` 而不是 `80.0 GB`。读数别用它，位数一变宽度会跳。 */
fun formatLimit(bytes: Long): String = formatBytes(bytes).replace(".0 ", " ")

/** 速率拆成数值和单位，如 `2.4` + `MB/s`。 */
fun rateMeasure(bytesPerSecond: Long): Measure {
    if (bytesPerSecond <= 0) return Measure("0", "KB/s")
    val measure = bytesMeasure(bytesPerSecond)
    return Measure(measure.value, "${measure.unit}/s")
}

/** 把字节/秒格式化成 `1.2 MB/s`。0 显示成 `0 B/s` 而不是 `—`，速率为零本身就是有效信息。 */
fun formatRate(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0) "0 B/s" else "${formatBytes(bytesPerSecond)}/s"

/** 把毫秒时长格式化成 `3 小时 12 分` 这样的短文本。 */
fun formatDuration(millis: Long): String {
    if (millis <= 0) return "—"
    val totalSeconds = millis / 1000
    val days = totalSeconds / 86400
    val hours = (totalSeconds % 86400) / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        days > 0 -> "$days 天 $hours 小时"
        hours > 0 -> "$hours 小时 $minutes 分"
        minutes > 0 -> "$minutes 分 $seconds 秒"
        else -> "$seconds 秒"
    }
}

/** 更短的时长，用在标签里：`2天4时`、`3时12分`、`5分`。 */
fun formatDurationCompact(millis: Long): String {
    if (millis <= 0) return "—"
    val totalMinutes = millis / 60_000
    val days = totalMinutes / 1440
    val hours = (totalMinutes % 1440) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> "${days}天${hours}时"
        hours > 0 -> "${hours}时${minutes}分"
        minutes > 0 -> "${minutes}分"
        else -> "不到 1 分钟"
    }
}

/** 相对时间：刚刚 / 3 分钟前 / 2 小时前 / 昨天 / 3 天前 / 10月2日。 */
fun formatRelative(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    if (timestamp <= 0) return "—"
    val diff = (now - timestamp).coerceAtLeast(0)
    val minutes = diff / 60_000
    val hours = diff / 3_600_000
    val days = daysBetween(timestamp, now)
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        days == 0 -> "$hours 小时前"
        days == 1 -> "昨天"
        days < 7 -> "$days 天前"
        else -> formatDate(timestamp)
    }
}

/** `10:24` */
fun formatClock(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

/** `10月14日` */
fun formatDate(timestamp: Long): String =
    SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(timestamp))

/** `10月14日 10:24` */
fun formatDateTime(timestamp: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(Date(timestamp))

/** 两个时刻之间隔了几个日历日（按本地时区）。 */
private fun daysBetween(from: Long, to: Long): Int {
    fun dayIndex(ts: Long): Long {
        val calendar = Calendar.getInstance().apply { timeInMillis = ts }
        return calendar.get(Calendar.YEAR) * 400L + calendar.get(Calendar.DAY_OF_YEAR)
    }
    return (dayIndex(to) - dayIndex(from)).toInt()
}

/** 按当前时刻给一句问候。 */
fun greeting(now: Long = System.currentTimeMillis()): String {
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..10 -> "早上好"
        in 11..12 -> "中午好"
        in 13..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }
}
