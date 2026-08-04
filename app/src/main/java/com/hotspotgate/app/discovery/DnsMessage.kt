package com.hotspotgate.app.discovery

/** 一条解析出来的资源记录。 */
sealed interface DnsRecord {
    val name: String

    data class Ptr(override val name: String, val target: String) : DnsRecord
    data class Srv(override val name: String, val target: String, val port: Int) : DnsRecord
    data class Txt(override val name: String, val entries: Map<String, String>) : DnsRecord
    data class A(override val name: String, val address: String) : DnsRecord
    data class Other(override val name: String, val type: Int) : DnsRecord
}

/** 一个 mDNS 报文里我们关心的全部内容。 */
data class MdnsMessage(
    val questions: List<String>,
    val records: List<DnsRecord>,
)

/**
 * 极简 DNS/mDNS 报文解析器。
 *
 * 只解出 PTR / SRV / TXT / A 四种记录——设备识别用不到别的。
 * 名字用的是 DNS 的标签编码，还可能出现 0xC0 压缩指针指回报文前面，这两种都要处理。
 *
 * 解析全程不信任输入：任何越界或格式异常都直接放弃这个报文，不抛异常。
 * 报文来自局域网上的任意设备，必须当成不可信数据。
 */
object DnsMessageParser {

    private const val TYPE_A = 1
    private const val TYPE_PTR = 12
    private const val TYPE_TXT = 16
    private const val TYPE_SRV = 33

    /** 压缩指针最多跟这么多次，防止构造出的环让解析器死循环。 */
    private const val MAX_POINTER_HOPS = 32

    fun parse(data: ByteArray, length: Int): MdnsMessage? {
        if (length < 12) return null
        val reader = Reader(data, length)

        return try {
            reader.skip(4) // ID + Flags
            val questionCount = reader.readUShort()
            val answerCount = reader.readUShort()
            val authorityCount = reader.readUShort()
            val additionalCount = reader.readUShort()

            val questions = ArrayList<String>(questionCount)
            repeat(questionCount) {
                val name = reader.readName() ?: return null
                reader.skip(4) // QTYPE + QCLASS
                questions.add(name)
            }

            val total = answerCount + authorityCount + additionalCount
            val records = ArrayList<DnsRecord>(total)
            repeat(total) {
                val record = reader.readRecord() ?: return@repeat
                records.add(record)
            }

            MdnsMessage(questions, records)
        } catch (_: Exception) {
            null
        }
    }

    private class Reader(private val data: ByteArray, private val limit: Int) {
        var offset = 0

        fun skip(count: Int) {
            offset += count
            if (offset > limit) throw IndexOutOfBoundsException()
        }

        fun readUByte(): Int {
            if (offset >= limit) throw IndexOutOfBoundsException()
            return data[offset++].toInt() and 0xFF
        }

        fun readUShort(): Int = (readUByte() shl 8) or readUByte()

        fun readUInt(): Long =
            (readUShort().toLong() shl 16) or readUShort().toLong()

        /** 读一个可能带压缩指针的域名。读完后 offset 停在该名字之后。 */
        fun readName(): String? {
            val builder = StringBuilder()
            var cursor = offset
            var hops = 0
            var jumped = false

            while (true) {
                if (cursor >= limit) return null
                val length = data[cursor].toInt() and 0xFF

                when {
                    length == 0 -> {
                        cursor++
                        if (!jumped) offset = cursor
                        return builder.toString().trimEnd('.')
                    }

                    // 高两位都是 1 表示这是个指针，后 14 位是偏移量
                    length and 0xC0 == 0xC0 -> {
                        if (cursor + 1 >= limit) return null
                        val pointer = ((length and 0x3F) shl 8) or (data[cursor + 1].toInt() and 0xFF)
                        if (!jumped) {
                            offset = cursor + 2
                            jumped = true
                        }
                        if (++hops > MAX_POINTER_HOPS || pointer >= limit) return null
                        cursor = pointer
                    }

                    else -> {
                        cursor++
                        if (cursor + length > limit) return null
                        builder.append(String(data, cursor, length, Charsets.UTF_8))
                        builder.append('.')
                        cursor += length
                        if (!jumped) offset = cursor
                    }
                }
            }
        }

        fun readRecord(): DnsRecord? {
            val name = readName() ?: return null
            val type = readUShort()
            skip(2)      // CLASS（含 cache-flush 位，用不到）
            readUInt()   // TTL
            val dataLength = readUShort()
            val dataStart = offset
            if (dataStart + dataLength > limit) throw IndexOutOfBoundsException()

            val record = when (type) {
                TYPE_PTR -> readName()?.let { DnsRecord.Ptr(name, it) }

                TYPE_SRV -> {
                    skip(4) // priority + weight
                    val port = readUShort()
                    readName()?.let { DnsRecord.Srv(name, it, port) }
                }

                TYPE_TXT -> DnsRecord.Txt(name, readTxtEntries(dataStart, dataLength))

                TYPE_A -> {
                    if (dataLength != 4) null else {
                        val a = readUByte(); val b = readUByte()
                        val c = readUByte(); val d = readUByte()
                        DnsRecord.A(name, "$a.$b.$c.$d")
                    }
                }

                else -> DnsRecord.Other(name, type)
            }

            // 不管上面读没读完，都按 RDLENGTH 对齐到下一条记录
            offset = dataStart + dataLength
            return record
        }

        /** TXT 的 RDATA 是一串「长度前缀 + key=value」。 */
        private fun readTxtEntries(start: Int, length: Int): Map<String, String> {
            val entries = LinkedHashMap<String, String>()
            var cursor = start
            val end = start + length
            while (cursor < end) {
                val itemLength = data[cursor].toInt() and 0xFF
                cursor++
                if (itemLength == 0 || cursor + itemLength > end) break
                val item = String(data, cursor, itemLength, Charsets.UTF_8)
                cursor += itemLength
                val separator = item.indexOf('=')
                if (separator > 0) {
                    entries[item.substring(0, separator)] = item.substring(separator + 1)
                } else {
                    entries[item] = ""
                }
            }
            return entries
        }
    }
}
