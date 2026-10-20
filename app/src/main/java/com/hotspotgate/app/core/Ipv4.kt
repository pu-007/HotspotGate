package com.hotspotgate.app.core

/** 一个 IPv4 网段。只做「这个地址在不在段里」这一件事。 */
data class Ipv4Network(val base: Int, val prefixLength: Int) {

    private val mask: Int = if (prefixLength <= 0) 0 else (-1 shl (32 - prefixLength.coerceAtMost(32)))

    fun contains(address: String): Boolean {
        val value = Ipv4.parse(address) ?: return false
        return (value and mask) == (base and mask)
    }

    fun contains(address: ByteArray): Boolean {
        if (address.size != 4) return false
        return (Ipv4.fromBytes(address) and mask) == (base and mask)
    }

    companion object {
        fun of(address: String, prefixLength: Int): Ipv4Network? =
            Ipv4.parse(address)?.let { Ipv4Network(it, prefixLength) }
    }
}

object Ipv4 {

    /** 点分十进制转成整数；格式不对返回 null。 */
    fun parse(address: String): Int? {
        val parts = address.trim().split('.')
        if (parts.size != 4) return null
        var value = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            value = (value shl 8) or octet
        }
        return value
    }

    fun toBytes(address: String): ByteArray? {
        val value = parse(address) ?: return null
        return byteArrayOf(
            (value ushr 24).toByte(),
            (value ushr 16).toByte(),
            (value ushr 8).toByte(),
            value.toByte(),
        )
    }

    fun fromBytes(bytes: ByteArray): Int =
        ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)

    fun isValid(address: String): Boolean = parse(address) != null
}
