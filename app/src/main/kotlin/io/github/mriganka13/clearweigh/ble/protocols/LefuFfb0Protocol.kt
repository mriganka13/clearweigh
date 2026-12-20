package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.util.UUID

/**
 * Lefu / Fitdays / iComon 0xFFB0 vendor service decoder (0xFFB2 notify, AC 02 frames).
 */
class LefuFfb0Protocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.LEFU_FFB0
    override val serviceUuids: Set<UUID> = setOf(BleUuids.SERVICE_LEFU_FFB0)
    override val notifyCharacteristicUuids: Set<UUID> = setOf(BleUuids.CHAR_LEFU_NOTIFY)

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (characteristicUuid != BleUuids.CHAR_LEFU_NOTIFY || payload.size < 8) return null
        if (ByteCodec.u8(payload, 0) != 0xAC || ByteCodec.u8(payload, 1) != 0x02) return null

        val sum = (2..6).sumOf { ByteCodec.u8(payload, it) } and 0xFF
        if (sum != ByteCodec.u8(payload, 7)) return null

        val rawWeight = ByteCodec.u16Be(payload, 2)
        val unitCode = ByteCodec.u8(payload, 4) and 0x0F
        val status = ByteCodec.u8(payload, 6)
        val isFinal = status == 0xCA

        val base = when {
            rawWeight > 3500 -> rawWeight / 100.0
            rawWeight in 50..3500 -> rawWeight / 10.0
            else -> return null
        }
        val weightKg = if (unitCode == 0x01) base * LB_TO_KG else base
        if (weightKg !in 5.0..350.0) return null

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = isFinal,
            weightKg = weightKg,
            timestamp = context.now,
            rawHex = ByteCodec.toHex(payload),
            note = if (isFinal) "FFB0 AC02 stable" else "FFB0 AC02 live",
        )
    }

    private companion object {
        const val LB_TO_KG = 0.45359237
    }
}
