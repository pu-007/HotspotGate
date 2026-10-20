package com.hotspotgate.app.core

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.ByteArrayOutputStream

/** 二维码生成。App 端直接用 Bitmap，Web 端用 PNG 字节流。 */
object QrCode {

    /**
     * 生成方形二维码位图。
     *
     * @param size 期望边长（像素），实际会向下对齐到模块整数倍以保证边缘锐利
     */
    fun bitmap(
        content: String,
        size: Int,
        foreground: Int = Color.parseColor("#0B3D4A"),
        background: Int = Color.WHITE,
    ): Bitmap? {
        if (content.isBlank() || size <= 0) return null
        return runCatching {
            val hints = mapOf(
                // 中等纠错在「够可靠」和「模块别太密」之间比较平衡。
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1,
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
            val width = matrix.width
            val height = matrix.height
            val pixels = IntArray(width * height)
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (matrix[x, y]) foreground else background
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.onFailure { Logx.w("二维码生成失败", it) }.getOrNull()
    }

    /** 生成 PNG 字节流，供 Web 后台以 `<img>` 直接引用。 */
    fun png(content: String, size: Int): ByteArray? {
        val bitmap = bitmap(content, size) ?: return null
        return runCatching {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        }.getOrNull()
    }
}
