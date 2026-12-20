package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.time.Instant
import java.util.UUID

/**
 * Yunmai 0xFFE0/0xFFE5 serial-over-BLE decoder (0xFFE4 notify, 0x0D framing + XOR checksum).
 */
class YunmaiFfe0Protocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.YUNMAI_FFE0
    override val serviceUuids: Set<UUID> = setOf(
        BleUuids.SERVICE_YUNMAI_FFE0,
        BleUuids.SERVICE_YUNMAI_FFE5,
    )
    override val notifyCharacteristicUuids: Set<UUID> = setOf(BleUuids.CHAR_YUNMAI_NOTIFY)

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (characteristicUuid != BleUuids.CHAR_YUNMAI_NOTIFY || payload.size < 10) return null
        if (ByteCodec.u8(payload, 0) != 0x0D) return null

        val expectedLen = ByteCodec.u8(payload, 2)
        if (expectedLen != payload.size || expectedLen < 6) return null
        val checksum = ByteCodec.xorChecksum(payload, 1, payload.size - 1)
        if (checksum != ByteCodec.u8(payload, payload.size - 1)) return null

        val opcode = ByteCodec.u8(payload, 3)
        return when (opcode) {
            0x01 -> {
                if (payload.size < 11) return null
                val weightKg = ByteCodec.u16Be(payload, 8) / 100.0
                if (weightKg !in 5.0..350.0) return null
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = false,
                    weightKg = weightKg,
                    timestamp = context.now,
                    rawHex = ByteCodec.toHex(payload),
                    note = "FFE0 live preview",
                )
            }
            0x02 -> {
                if (payload.size < 20) return null
                val epochSec = ByteCodec.u32Be(payload, 5)
                val userId = ByteCodec.u32Be(payload, 9).toInt().takeIf { it in 1..255 }
                val weightKg = ByteCodec.u16Be(payload, 13) / 100.0
                if (weightKg !in 5.0..350.0) return null
                val impedance = ByteCodec.u16Be(payload, 15).toDouble().takeIf { it in 50.0..2000.0 }
                val bodyFat = (ByteCodec.u16Be(payload, 17) / 100.0).takeIf { it in 2.0..75.0 }
                val timestamp = if (epochSec > 1_500_000_000L) {
                    Instant.ofEpochSecond(epochSec)
                } else {
                    context.now
                }
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = true,
                    weightKg = weightKg,
                    bodyFatPercent = bodyFat,
                    impedanceOhm = impedance,
                    scaleUserId = userId,
                    timestamp = timestamp,
                    rawHex = ByteCodec.toHex(payload),
                    note = "FFE0 final measurement",
                )
            }
            else -> null
        }
    }
}
