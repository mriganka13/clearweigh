package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.GattWriteCommand
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Chipsea-BLE / OKOK GATT smart-scale protocol:
 * - Service 0xFFF0: notifications on 0xFFF1 (scale -> phone), writes on 0xFFF2 (phone -> scale).
 * - Also listens on 0xFFF4 (service 0xFFF3 or 0xFFF0) for alternate Chipsea firmware variants.
 *
 * Frame classes (all begin with 0xCA):
 * - 0x10: v1.0 user/time sync (phone -> scale) and single-frame measurement (scale -> phone).
 * - 0x11: v1.1 frames:
 *     subtype 0 / 1   simple weight (unlocked / locked)
 *     subtype 18 / 19 multi-packet live / history body-composition frames
 *
 * Property byte layout:
 * - bit 0      locked flag (1 = final reading, composition valid)
 * - bits 1..2  decimal digits (01 -> 0, 10 -> 2, else 1)
 * - bits 3..4  unit (01 -> jin, 10 -> lb, 11 -> stone+tenths lb, else kg)
 */
class ChipseaFff0Protocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.CHIPSEA_FFF0
    override val serviceUuids: Set<UUID> = setOf(
        BleUuids.SERVICE_CHIPSEA_FFF0,
        BleUuids.SERVICE_CHIPSEA_FFF3,
    )
    override val notifyCharacteristicUuids: Set<UUID> = setOf(
        BleUuids.CHAR_CHIPSEA_RX_FFF1,
        BleUuids.CHAR_CHIPSEA_NOTIFY,
    )

    private val liveChunks = linkedMapOf<Int, ByteArray>()
    private val historyChunks = linkedMapOf<Int, ByteArray>()

    override fun buildInitCommands(context: ParseContext): List<GattWriteCommand> {
        val syncFrame = buildUserSyncV10(context)
        return listOf(
            GattWriteCommand(
                serviceUuid = BleUuids.SERVICE_CHIPSEA_FFF0,
                characteristicUuid = BleUuids.CHAR_CHIPSEA_TX_FFF2,
                payload = syncFrame,
                label = "Chipsea v1.0 user/time sync (0xFFF2)",
                preferNoResponse = true,
            ),
        )
    }

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (characteristicUuid == BleUuids.CHAR_CHIPSEA_RX_FFF1) {
            return parseChipseaGattFrame(payload, context)
        }
        if (characteristicUuid == BleUuids.CHAR_CHIPSEA_NOTIFY) {
            return parseChipseaGattFrame(payload, context)
                ?: parseLegacyFff4Frame(payload, context)
        }
        return null
    }

    internal fun buildUserSyncV10(context: ParseContext): ByteArray {
        val local = context.now.atZone(context.zoneId)
        val userId = context.preferredUserSlot.coerceIn(1, 8)
        val heightCm = (context.heightCm ?: 170.0).roundToInt().coerceIn(80, 250)
        val age = context.ageYears.coerceIn(5, 120)

        val frame = ByteArray(20)
        frame[0] = HEADER_CA.toByte()
        frame[1] = CLASS_SINGLE.toByte()
        frame[2] = 14
        frame[3] = 1
        frame[4] = (local.year % 100).toByte()
        frame[5] = local.monthValue.toByte()
        frame[6] = local.dayOfMonth.toByte()
        frame[7] = local.hour.toByte()
        frame[8] = local.minute.toByte()
        frame[9] = local.second.toByte()
        frame[10] = ((userId ushr 24) and 0xFF).toByte()
        frame[11] = ((userId ushr 16) and 0xFF).toByte()
        frame[12] = ((userId ushr 8) and 0xFF).toByte()
        frame[13] = (userId and 0xFF).toByte()
        frame[14] = if (context.isMale) 1 else 0
        frame[15] = age.toByte()
        frame[16] = heightCm.toByte()
        frame[17] = ByteCodec.xorChecksum(frame, 1, 17).toByte()
        return frame
    }

    private fun parseChipseaGattFrame(payload: ByteArray, context: ParseContext): ParsedScaleFrame? {
        if (payload.size < 4 || ByteCodec.u8(payload, 0) != HEADER_CA) return null
        return when (ByteCodec.u8(payload, 1)) {
            CLASS_SINGLE -> parseSingleV10(payload, context)
            CLASS_V11 -> parseV11(payload, context)
            CLASS_CONAIR_A0 -> parseConairA0Frame(payload, context)
            else -> null
        }
    }

    /**
     * WW / Conair Chipsea-BLE 20-byte 0xA0 wire format (verified live on hardware):
     * - Byte 0:     0xCA header
     * - Byte 1:     0xA0 protocol class
     * - Byte 2:     0xF3 = live weight stream, 0xF4 = final locked body-analysis result
     * - Byte 3:     0x01
     * - Byte 4:     0x04 (live 0xF3), 0x05 (0xF4 part 1/2), 0x85 (0xF4 part 2/2)
     * - Byte 19:    XOR checksum of bytes 0..18
     *
     * Live 0xF3 (byte 4 = 0x04):
     * - [5..6] uint16 BE weight in 0.01 kg (0x0000 = empty scale / idle)
     *
     * Final 0xF4 part 1 (byte 4 = 0x05):
     * - [5..6]   uint16 BE weight in 0.01 kg
     * - [7..8]   uint16 BE body fat in 0.1 %
     * - [9..10]  uint16 BE body water in 0.1 %
     * - [11..12] uint16 BE muscle mass in 0.1 %
     * - [18]     uint8 bone mass in 0.1 lb (converted to kg)
     *
     * Final 0xF4 part 2 (byte 4 = 0x85):
     * - [5..6]   uint16 BE BMI in 0.1
     */
    private fun parseConairA0Frame(payload: ByteArray, context: ParseContext): ParsedScaleFrame? {
        if (payload.size < 20) return null
        val expectedXor = ByteCodec.xorChecksum(payload, 0, 19)
        if (expectedXor != ByteCodec.u8(payload, 19)) return null

        val cmd = ByteCodec.u8(payload, 2)
        val seq = ByteCodec.u8(payload, 4)
        val hex = ByteCodec.toHex(payload)

        return when {
            cmd == CMD_A0_LIVE -> {
                val rawWeight = ByteCodec.u16Be(payload, 5)
                if (rawWeight == 0 || rawWeight == 0xFFFF) return null
                val weightKg = (rawWeight / 100.0).takeIf { it in MIN_WEIGHT_KG..MAX_WEIGHT_KG } ?: return null
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = false,
                    weightKg = weightKg,
                    timestamp = context.now,
                    rawHex = hex,
                    note = "Chipsea A0 F3 live weight",
                )
            }
            cmd == CMD_A0_FINAL && seq == SEQ_A0_PART1 -> {
                val rawWeight = ByteCodec.u16Be(payload, 5)
                if (rawWeight == 0 || rawWeight == 0xFFFF) return null
                val weightKg = (rawWeight / 100.0).takeIf { it in MIN_WEIGHT_KG..MAX_WEIGHT_KG } ?: return null
                val fatPct = (ByteCodec.u16Be(payload, 7) / 10.0).takeIf { it in 2.0..75.0 }
                val waterPct = (ByteCodec.u16Be(payload, 9) / 10.0).takeIf { it in 15.0..85.0 }
                val musclePct = (ByteCodec.u16Be(payload, 11) / 10.0).takeIf { it in 10.0..85.0 }
                val boneLb = (ByteCodec.u8(payload, 18) / 10.0).takeIf { it in 1.0..20.0 }
                val boneKg = boneLb?.times(LB_TO_KG)
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = true,
                    weightKg = weightKg,
                    bodyFatPercent = fatPct,
                    bodyWaterPercent = waterPct,
                    musclePercent = musclePct,
                    boneMassKg = boneKg,
                    timestamp = context.now,
                    rawHex = hex,
                    note = "Chipsea A0 F4 final part 1/2",
                )
            }
            cmd == CMD_A0_FINAL && seq == SEQ_A0_PART2 -> {
                val bmi = (ByteCodec.u16Be(payload, 5) / 10.0).takeIf { it in 10.0..80.0 } ?: return null
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = true,
                    bmi = bmi,
                    timestamp = context.now,
                    rawHex = hex,
                    note = "Chipsea A0 F4 final part 2/2 (BMI)",
                )
            }
            else -> null
        }
    }

    private fun parseSingleV10(payload: ByteArray, context: ParseContext): ParsedScaleFrame? {
        if (payload.size < 7) return null
        val prop = ByteCodec.u8(payload, 4)
        val locked = (prop and 0x01) != 0
        val weightKg = decodePropertyWeightKg(
            hi = ByteCodec.u8(payload, 5),
            lo = ByteCodec.u8(payload, 6),
            property = prop,
        ) ?: return null

        val hex = ByteCodec.toHex(payload)
        if (!locked || payload.size < 18) {
            return ParsedScaleFrame(
                protocolType = type,
                isFinal = locked,
                weightKg = weightKg,
                timestamp = context.now,
                rawHex = hex,
                note = if (locked) "Chipsea 0x10 locked weight" else "Chipsea 0x10 live preview",
            )
        }

        val fat = (ByteCodec.u16Be(payload, 7) / 10.0).takeIf { it in 2.0..75.0 }
        val water = (ByteCodec.u16Be(payload, 9) / 10.0).takeIf { it in 15.0..85.0 }
        val muscle = (ByteCodec.u16Be(payload, 11) / 10.0).takeIf { it in 10.0..85.0 }
        val bmr = ByteCodec.u16Be(payload, 13).toDouble().takeIf { it in 400.0..8000.0 }
        val bone = (ByteCodec.u8(payload, 17) / 10.0).takeIf { it in 0.5..12.0 }

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            weightKg = weightKg,
            bodyFatPercent = fat,
            bodyWaterPercent = water,
            musclePercent = muscle,
            bmrKcalPerDay = bmr,
            boneMassKg = bone,
            timestamp = context.now,
            rawHex = hex,
            note = "Chipsea 0x10 locked body comp",
        )
    }

    private fun parseV11(payload: ByteArray, context: ParseContext): ParsedScaleFrame? {
        val subtype = ByteCodec.u8(payload, 3)
        val hex = ByteCodec.toHex(payload)
        return when (subtype) {
            SUBTYPE_WEIGHT_LIVE, SUBTYPE_WEIGHT_LOCKED -> {
                if (payload.size < 12) return null
                val prop = ByteCodec.u8(payload, 11)
                val weightKg = decodePropertyWeightKg(
                    hi = ByteCodec.u8(payload, 5),
                    lo = ByteCodec.u8(payload, 6),
                    property = prop,
                ) ?: return null
                val locked = subtype == SUBTYPE_WEIGHT_LOCKED
                ParsedScaleFrame(
                    protocolType = type,
                    isFinal = locked,
                    weightKg = weightKg,
                    timestamp = context.now,
                    rawHex = hex,
                    note = if (locked) "Chipsea 0x11 locked weight" else "Chipsea 0x11 live preview",
                )
            }
            SUBTYPE_MULTI_LIVE, SUBTYPE_MULTI_HISTORY -> {
                val isHistory = subtype == SUBTYPE_MULTI_HISTORY
                val assembled = reassemble(payload, if (isHistory) historyChunks else liveChunks)
                    ?: return null
                parseAssembled(assembled, isHistory, hex, context)
            }
            else -> null
        }
    }

    private fun reassemble(frame: ByteArray, bucket: LinkedHashMap<Int, ByteArray>): ByteArray? {
        val chunkLen = ByteCodec.u8(frame, 2) - 2
        if (chunkLen < 0 || frame.size < 5 + chunkLen) return null
        val meta = ByteCodec.u8(frame, 4)
        val index = meta ushr 4
        val total = meta and 0x0F
        if (total == 0 || index == 0 || index > total) return null

        if (index == 1) bucket.clear()
        bucket[index] = frame.copyOfRange(5, 5 + chunkLen)
        if (index != total) return null

        if (bucket.size != total || (1..total).any { it !in bucket }) {
            bucket.clear()
            return null
        }
        val totalSize = (1..total).sumOf { bucket.getValue(it).size }
        val combined = ByteArray(totalSize)
        var pos = 0
        for (i in 1..total) {
            val part = bucket.getValue(i)
            part.copyInto(combined, pos)
            pos += part.size
        }
        bucket.clear()
        return combined
    }

    private fun parseAssembled(
        assembled: ByteArray,
        isHistory: Boolean,
        lastHex: String,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (assembled.size < 23) return null
        val prop = ByteCodec.u8(assembled, 4)
        val locked = (prop and 0x01) != 0
        val weightKg = decodePropertyWeightKg(
            hi = ByteCodec.u8(assembled, 10),
            lo = ByteCodec.u8(assembled, 11),
            property = prop,
        ) ?: return null

        val ts = if (isHistory) {
            val sec = ByteCodec.u32Be(assembled, 0)
            if (sec > 1_500_000_000L) Instant.ofEpochSecond(sec) else context.now
        } else {
            context.now
        }

        if (!locked) {
            return ParsedScaleFrame(
                protocolType = type,
                isFinal = false,
                weightKg = weightKg,
                timestamp = ts,
                rawHex = lastHex,
                note = "Chipsea 0x11 multi live preview",
            )
        }

        val userId = ByteCodec.u32Be(assembled, 6).toInt().takeIf { it in 1..255 }
        val fat = (ByteCodec.u16Be(assembled, 12) / 10.0).takeIf { it in 2.0..75.0 }
        val water = (ByteCodec.u16Be(assembled, 14) / 10.0).takeIf { it in 15.0..85.0 }
        val muscle = (ByteCodec.u16Be(assembled, 16) / 10.0).takeIf { it in 10.0..85.0 }
        val bmr = ByteCodec.u16Be(assembled, 18).toDouble().takeIf { it in 400.0..8000.0 }
        val bone = (ByteCodec.u8(assembled, 22) / 10.0).takeIf { it in 0.5..12.0 }

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            weightKg = weightKg,
            bodyFatPercent = fat,
            bodyWaterPercent = water,
            musclePercent = muscle,
            bmrKcalPerDay = bmr,
            boneMassKg = bone,
            scaleUserId = userId,
            timestamp = ts,
            rawHex = lastHex,
            note = if (isHistory) "Chipsea 0x11 history record" else "Chipsea 0x11 locked body comp",
        )
    }

    /** Fallback decoder for older little-endian 0xCA / 0xCF 7-byte frames on 0xFFF4. */
    private fun parseLegacyFff4Frame(payload: ByteArray, context: ParseContext): ParsedScaleFrame? {
        if (payload.size < 7) return null
        val header = ByteCodec.u8(payload, 0)
        if (header != HEADER_CA && header != HEADER_CF) return null
        // Avoid mis-parsing 20-byte 0xA0 handshake/status beacons on older fallback path.
        if (header == HEADER_CA && payload.size >= 18) return null

        val flags = ByteCodec.u8(payload, 1)
        val unitByte = ByteCodec.u8(payload, 2)
        val rawWeight = ByteCodec.u16Le(payload, 3)
        if (rawWeight == 0 || rawWeight == 0xFFFF) return null

        val baseWeight = when {
            rawWeight > 3500 -> rawWeight / 100.0
            rawWeight in 50..3500 -> rawWeight / 10.0
            else -> return null
        }
        val weightKg = if ((unitByte and 0x03) == 1) baseWeight * LB_TO_KG else baseWeight
        if (weightKg !in MIN_WEIGHT_KG..MAX_WEIGHT_KG) return null

        val rawImpedance = ByteCodec.u16Le(payload, 5)
        val impedanceOhm = if (rawImpedance in 500..20000) rawImpedance / 10.0 else null

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = (flags and 0x01) == 0 || impedanceOhm != null,
            weightKg = weightKg,
            impedanceOhm = impedanceOhm,
            timestamp = context.now,
            rawHex = ByteCodec.toHex(payload),
            note = "FFF4 legacy 0x%02X".format(header),
        )
    }

    internal fun decodePropertyWeightKg(hi: Int, lo: Int, property: Int): Double? {
        val unitCode = (property ushr 3) and 0x03
        val weightKg = if (unitCode == 0x03) {
            // Stone mode: high byte = whole stone, low byte = tenths of pounds
            ((hi * 14.0) + (lo / 10.0)) * LB_TO_KG
        } else {
            val raw = (hi shl 8) or lo
            val divisor = when ((property ushr 1) and 0x03) {
                0x01 -> 1.0
                0x02 -> 100.0
                else -> 10.0
            }
            val value = raw / divisor
            when (unitCode) {
                0x01 -> value * JIN_TO_KG
                0x02 -> value * LB_TO_KG
                else -> value
            }
        }
        return weightKg.takeIf { it in MIN_WEIGHT_KG..MAX_WEIGHT_KG }
    }

    private companion object {
        const val HEADER_CA = 0xCA
        const val HEADER_CF = 0xCF
        const val CLASS_SINGLE = 0x10
        const val CLASS_V11 = 0x11
        const val CLASS_CONAIR_A0 = 0xA0
        const val CMD_A0_LIVE = 0xF3
        const val CMD_A0_FINAL = 0xF4
        const val SEQ_A0_PART1 = 0x05
        const val SEQ_A0_PART2 = 0x85
        const val SUBTYPE_WEIGHT_LIVE = 0
        const val SUBTYPE_WEIGHT_LOCKED = 1
        const val SUBTYPE_MULTI_LIVE = 18
        const val SUBTYPE_MULTI_HISTORY = 19
        const val LB_TO_KG = 0.45359237
        const val JIN_TO_KG = 0.5
        const val MIN_WEIGHT_KG = 5.0
        const val MAX_WEIGHT_KG = 350.0
    }
}
