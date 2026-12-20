package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.util.UUID

/**
 * Standard Bluetooth SIG Weight Scale Service (0x181D / 0x2A9D)
 * and Body Composition Service (0x181B / 0x2A9C) decoder.
 */
class BluetoothSigProtocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.SIG_WSS_BCS
    override val serviceUuids: Set<UUID> = setOf(
        BleUuids.SERVICE_WEIGHT_SCALE,
        BleUuids.SERVICE_BODY_COMPOSITION,
    )
    override val notifyCharacteristicUuids: Set<UUID> = setOf(
        BleUuids.CHAR_WEIGHT_MEASUREMENT,
        BleUuids.CHAR_BODY_COMPOSITION_MEASUREMENT,
    )

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? = when (characteristicUuid) {
        BleUuids.CHAR_WEIGHT_MEASUREMENT -> parseWeightMeasurement(payload, context)
        BleUuids.CHAR_BODY_COMPOSITION_MEASUREMENT -> parseBodyComposition(payload, context)
        else -> null
    }

    internal fun parseWeightMeasurement(
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (payload.size < 3) return null
        val flags = ByteCodec.u8(payload, 0)
        val isImperial = (flags and 0x01) != 0
        val hasTimestamp = (flags and 0x02) != 0
        val hasUserId = (flags and 0x04) != 0
        val hasBmiAndHeight = (flags and 0x08) != 0

        val rawWeight = ByteCodec.u16Le(payload, 1)
        if (rawWeight == 0 || rawWeight == 0xFFFF) return null
        val weightKg = if (isImperial) rawWeight * 0.01 * LB_TO_KG else rawWeight * 0.005
        if (weightKg !in MIN_WEIGHT_KG..MAX_WEIGHT_KG) return null

        var cursor = 3
        val timestamp = if (hasTimestamp && cursor + 7 <= payload.size) {
            ByteCodec.parseBleDateTime(payload, cursor, context.zoneId).also { cursor += 7 }
        } else {
            null
        }
        val userId = if (hasUserId && cursor < payload.size) {
            val uid = ByteCodec.u8(payload, cursor)
            cursor += 1
            if (uid == 0xFF) null else uid
        } else {
            null
        }
        var bmi: Double? = null
        var heightCm: Double? = null
        if (hasBmiAndHeight && cursor + 4 <= payload.size) {
            val rawBmi = ByteCodec.u16Le(payload, cursor)
            val rawHeight = ByteCodec.u16Le(payload, cursor + 2)
            if (rawBmi in 50..1000) bmi = rawBmi * 0.1
            if (rawHeight > 0 && rawHeight != 0xFFFF) {
                heightCm = if (isImperial) rawHeight * 0.1 * IN_TO_CM else rawHeight * 0.1 // 0.001 m -> 0.1 cm
            }
        }

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            weightKg = weightKg,
            bmi = bmi,
            heightCm = heightCm,
            scaleUserId = userId,
            timestamp = timestamp,
            rawHex = ByteCodec.toHex(payload),
            note = if (isImperial) "SIG 0x2A9D (imperial)" else "SIG 0x2A9D (SI)",
        )
    }

    internal fun parseBodyComposition(
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (payload.size < 4) return null
        val flags = ByteCodec.u16Le(payload, 0)
        val isImperial = (flags and 0x0001) != 0
        val massToKg = if (isImperial) 0.01 * LB_TO_KG else 0.005
        val heightToCm = if (isImperial) 0.1 * IN_TO_CM else 0.1

        val rawFat = ByteCodec.u16Le(payload, 2)
        val bodyFatPercent = if (rawFat in 10..750) rawFat * 0.1 else null

        var cursor = 4
        val timestamp = if ((flags and 0x0002) != 0 && cursor + 7 <= payload.size) {
            ByteCodec.parseBleDateTime(payload, cursor, context.zoneId).also { cursor += 7 }
        } else {
            null
        }
        val userId = if ((flags and 0x0004) != 0 && cursor < payload.size) {
            val uid = ByteCodec.u8(payload, cursor)
            cursor += 1
            if (uid == 0xFF) null else uid
        } else {
            null
        }
        val bmrKcal = if ((flags and 0x0008) != 0 && cursor + 2 <= payload.size) {
            val kj = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            if (kj in 2000..30000) kj / KJ_PER_KCAL else null
        } else {
            null
        }
        val musclePct = if ((flags and 0x0010) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            if (raw in 50..900) raw * 0.1 else null
        } else {
            null
        }
        val muscleMassKg = if ((flags and 0x0020) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            (raw * massToKg).takeIf { it in 5.0..200.0 }
        } else {
            null
        }
        val fatFreeMassKg = if ((flags and 0x0040) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            (raw * massToKg).takeIf { it in 5.0..250.0 }
        } else {
            null
        }
        // Soft lean mass (bit 7): skip if fat-free mass is already set, otherwise use as lean body mass
        val softLeanMassKg = if ((flags and 0x0080) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            (raw * massToKg).takeIf { it in 5.0..250.0 }
        } else {
            null
        }
        val bodyWaterMassKg = if ((flags and 0x0100) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            (raw * massToKg).takeIf { it in 5.0..200.0 }
        } else {
            null
        }
        val impedanceOhm = if ((flags and 0x0200) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            if (raw in 500..20000) raw * 0.1 else null
        } else {
            null
        }
        val weightKg = if ((flags and 0x0400) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            cursor += 2
            (raw * massToKg).takeIf { it in MIN_WEIGHT_KG..MAX_WEIGHT_KG }
        } else {
            null
        }
        val heightCm = if ((flags and 0x0800) != 0 && cursor + 2 <= payload.size) {
            val raw = ByteCodec.u16Le(payload, cursor)
            if (raw in 300..2600) raw * heightToCm else null
        } else {
            null
        }

        val hasAnyMetric = listOfNotNull(
            weightKg,
            bodyFatPercent,
            musclePct,
            muscleMassKg,
            fatFreeMassKg,
            softLeanMassKg,
            bodyWaterMassKg,
            bmrKcal,
            impedanceOhm,
        ).isNotEmpty()
        if (!hasAnyMetric) return null

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            weightKg = weightKg,
            bodyFatPercent = bodyFatPercent,
            bodyWaterMassKg = bodyWaterMassKg,
            musclePercent = musclePct,
            muscleMassKg = muscleMassKg,
            leanBodyMassKg = fatFreeMassKg ?: softLeanMassKg,
            bmrKcalPerDay = bmrKcal,
            impedanceOhm = impedanceOhm,
            heightCm = heightCm,
            scaleUserId = userId,
            timestamp = timestamp,
            rawHex = ByteCodec.toHex(payload),
            note = "SIG 0x2A9C",
        )
    }

    private companion object {
        const val LB_TO_KG = 0.45359237
        const val IN_TO_CM = 2.54
        const val KJ_PER_KCAL = 4.184
        const val MIN_WEIGHT_KG = 5.0
        const val MAX_WEIGHT_KG = 350.0
    }
}
