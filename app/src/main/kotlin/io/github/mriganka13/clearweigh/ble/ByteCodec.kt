package io.github.mriganka13.clearweigh.ble

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * Pure-Kotlin BLE byte decoding/encoding utilities.
 * Validated and fixed from local coder output (proper Long UUID bitmasks,
 * real LocalDateTime conversion, and flexible hex parsing).
 */
object ByteCodec {
    private const val BT_BASE_MSB_MASK = 0x0000_0000_0000_1000L
    private const val BT_BASE_LSB = -0x7FFF_FF7F_A064_CB05L // 0x800000805F9B34FB signed

    fun u8(bytes: ByteArray, offset: Int): Int {
        require(offset in bytes.indices) { "u8 offset $offset out of bounds (size=${bytes.size})" }
        return bytes[offset].toInt() and 0xFF
    }

    fun u16Le(bytes: ByteArray, offset: Int): Int {
        require(offset >= 0 && offset + 1 < bytes.size) {
            "u16Le offset $offset out of bounds (size=${bytes.size})"
        }
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun u16Be(bytes: ByteArray, offset: Int): Int {
        require(offset >= 0 && offset + 1 < bytes.size) {
            "u16Be offset $offset out of bounds (size=${bytes.size})"
        }
        return ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)
    }

    fun u32Le(bytes: ByteArray, offset: Int): Long {
        require(offset >= 0 && offset + 3 < bytes.size) {
            "u32Le offset $offset out of bounds (size=${bytes.size})"
        }
        return (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
    }

    fun u32Be(bytes: ByteArray, offset: Int): Long {
        require(offset >= 0 && offset + 3 < bytes.size) {
            "u32Be offset $offset out of bounds (size=${bytes.size})"
        }
        return ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
    }

    fun putU32Le(value: Long): ByteArray = byteArrayOf(
        (value and 0xFFL).toByte(),
        ((value shr 8) and 0xFFL).toByte(),
        ((value shr 16) and 0xFFL).toByte(),
        ((value shr 24) and 0xFFL).toByte(),
    )

    fun toHex(bytes: ByteArray): String =
        bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    fun fromHex(hex: String): ByteArray {
        val cleaned = hex.replace(Regex("[\\s:\\-,]"), "")
        require(cleaned.isNotEmpty() && cleaned.length % 2 == 0) {
            "Hex string must contain an even number of digits"
        }
        require(cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "Hex string contains non-hex characters"
        }
        return ByteArray(cleaned.length / 2) { idx ->
            cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    fun uuid16(shortHex: Int): UUID {
        val msb = ((shortHex.toLong() and 0xFFFFL) shl 32) or BT_BASE_MSB_MASK
        return UUID(msb, BT_BASE_LSB)
    }

    fun shortUuid(uuid: UUID): Int? {
        if (uuid.leastSignificantBits != BT_BASE_LSB) return null
        val msb = uuid.mostSignificantBits
        if ((msb and 0xFFFF_0000_FFFF_FFFFuL.toLong()) != BT_BASE_MSB_MASK) return null
        return ((msb ushr 32) and 0xFFFFL).toInt()
    }

    fun shortHexLabel(uuid: UUID): String =
        shortUuid(uuid)?.let { "0x%04X".format(it) } ?: uuid.toString().uppercase()

    /**
     * Parses a 7-byte Bluetooth SIG Date Time characteristic field:
     * uint16 LE year, uint8 month (1..12), day (1..31), hour (0..23), minute (0..59), second (0..59).
     */
    fun parseBleDateTime(
        bytes: ByteArray,
        offset: Int,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Instant? {
        if (offset < 0 || offset + 6 >= bytes.size) return null
        val year = u16Le(bytes, offset)
        val month = u8(bytes, offset + 2)
        val day = u8(bytes, offset + 3)
        val hour = u8(bytes, offset + 4)
        val minute = u8(bytes, offset + 5)
        val second = u8(bytes, offset + 6)
        if (year !in 1970..2100) return null
        return try {
            LocalDateTime.of(year, month, day, hour, minute, second)
                .atZone(zoneId)
                .toInstant()
        } catch (_: DateTimeException) {
            null
        }
    }

    fun xorChecksum(
        bytes: ByteArray,
        startIndex: Int = 0,
        endIndexExclusive: Int = bytes.size,
    ): Int {
        require(startIndex >= 0 && endIndexExclusive <= bytes.size && startIndex < endIndexExclusive) {
            "Range [$startIndex, $endIndexExclusive) out of bounds (size=${bytes.size})"
        }
        var result = 0
        for (i in startIndex until endIndexExclusive) {
            result = result xor (bytes[i].toInt() and 0xFF)
        }
        return result
    }
}
