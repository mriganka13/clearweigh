package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.GattWriteCommand
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.WeightUnit
import java.util.UUID

/**
 * Qingniu / Yolanda "QN-Scale" protocol (0xFFE0/0xFFE1/0xFFE2/0xFFE3/0xFFE4),
 * used by Renpho and other Yolanda-based body composition scales.
 *
 * Handshake:
 * - Waits for opcode `0x12` scale-info frame on `0xFFE1` (captures `protocolType` byte[2]
 *   and `weightScaleFactor`: byte[10] == 1 -> /100, else /10).
 * - Replies once with `0x13` unit config on `0xFFE3` and `0x02` time sync on `0xFFE4`.
 * - Answers `0x14` ack with `0x20` time sync on `0xFFE3`.
 * - Decodes `0x10` live/final weight + raw resistance (`r1`, `r2`).
 */
class QnScaleFfe0Protocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.QN_SCALE_FFE0
    override val serviceUuids: Set<UUID> = setOf(BleUuids.SERVICE_YUNMAI_FFE0)
    override val notifyCharacteristicUuids: Set<UUID> = setOf(
        BleUuids.CHAR_QN_NOTIFY_FFE1,
        BleUuids.CHAR_QN_INDICATE_FFE2,
    )

    private var seenProtocolType: Int = 0
    private var weightScaleFactor: Double = 100.0
    private var configSent: Boolean = false

    override fun reset() {
        seenProtocolType = 0
        weightScaleFactor = 100.0
        configSent = false
    }

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (characteristicUuid != BleUuids.CHAR_QN_NOTIFY_FFE1) return null
        if (payload.size < 3) return null

        if (seenProtocolType == 0) {
            seenProtocolType = ByteCodec.u8(payload, 2)
        }

        val opcode = ByteCodec.u8(payload, 0)
        if (opcode == 0x12 && payload.size >= 11) {
            weightScaleFactor = if (ByteCodec.u8(payload, 10) == 1) 100.0 else 10.0
            return null
        }

        if (opcode != 0x10) return null

        val isEs30mLayout = payload.size >= 11 &&
            ByteCodec.u8(payload, 4) <= 0x02 &&
            weightScaleFactor == 10.0

        val stable: Boolean
        val rawWeight: Int
        val r1: Int
        val r2: Int
        if (isEs30mLayout) {
            val statusByte = ByteCodec.u8(payload, 4)
            stable = if (seenProtocolType == 0xFF) statusByte == 0x02 else statusByte in 1..2
            rawWeight = ByteCodec.u16Be(payload, 5)
            r1 = ByteCodec.u16Be(payload, 7)
            r2 = ByteCodec.u16Be(payload, 9)
        } else {
            if (payload.size < 10) return null
            stable = ByteCodec.u8(payload, 5) == 1
            rawWeight = ByteCodec.u16Be(payload, 3)
            r1 = ByteCodec.u16Be(payload, 6)
            r2 = ByteCodec.u16Be(payload, 8)
        }

        var weightKg = rawWeight / weightScaleFactor
        if (weightKg >= 250.0) {
            weightKg /= 10.0
        }
        if (weightKg !in 5.0..350.0) return null

        val impedanceOhm = if (stable && r1 > 0) r1.toDouble() else null
        val metrics = if (stable && r1 in 150..1200 && context.heightCm != null) {
            QnBodyComposition.compute(
                weightKg = weightKg,
                heightCm = context.heightCm,
                ageYears = context.ageYears,
                isMale = context.isMale,
                resistanceOhm = r1,
            )
        } else {
            null
        }

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = stable,
            weightKg = weightKg,
            bodyFatPercent = metrics?.bodyFatPercent,
            bodyWaterPercent = metrics?.bodyWaterPercent,
            bodyWaterMassKg = metrics?.bodyWaterMassKg,
            musclePercent = metrics?.skeletalMusclePercent,
            muscleMassKg = metrics?.skeletalMuscleMassKg,
            leanBodyMassKg = metrics?.leanBodyMassKg,
            boneMassKg = metrics?.boneMassKg,
            bmrKcalPerDay = metrics?.bmrKcalPerDay,
            bmi = metrics?.bmi,
            impedanceOhm = impedanceOhm,
            timestamp = context.now,
            rawHex = ByteCodec.toHex(payload),
            note = "QN 0x10 ${if (stable) "final" else "live"} (r1=$r1, r2=$r2, p=0x%02X)".format(seenProtocolType),
        )
    }

    override fun buildReplyCommands(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): List<GattWriteCommand> {
        if (characteristicUuid != BleUuids.CHAR_QN_NOTIFY_FFE1 || payload.size < 3) {
            return emptyList()
        }

        if (seenProtocolType == 0) {
            seenProtocolType = ByteCodec.u8(payload, 2)
        }

        val opcode = ByteCodec.u8(payload, 0)
        val qnEpochSeconds = (context.now.epochSecond - EPOCH_OFFSET_2000).coerceAtLeast(0L)
        val timeLe = ByteCodec.putU32Le(qnEpochSeconds)

        return when (opcode) {
            0x12 -> {
                if (payload.size < 11 || configSent) return emptyList()
                configSent = true
                weightScaleFactor = if (ByteCodec.u8(payload, 10) == 1) 100.0 else 10.0

                val unitByte: Byte = if (context.weightUnit == WeightUnit.KG) 0x01 else 0x02
                val cfg = byteArrayOf(
                    0x13,
                    0x09,
                    seenProtocolType.toByte(),
                    unitByte,
                    0x10,
                    0x00,
                    0x00,
                    0x00,
                    0x00,
                )
                cfg[cfg.lastIndex] = sumChecksum(cfg, 0, cfg.lastIndex).toByte()

                val timeSync = byteArrayOf(
                    0x02,
                    timeLe[0],
                    timeLe[1],
                    timeLe[2],
                    timeLe[3],
                )

                listOf(
                    GattWriteCommand(
                        serviceUuid = serviceUuid,
                        characteristicUuid = BleUuids.CHAR_QN_WRITE_CONFIG_FFE3,
                        payload = cfg,
                        label = "QN unit config (0x13)",
                        preferNoResponse = true,
                    ),
                    GattWriteCommand(
                        serviceUuid = serviceUuid,
                        characteristicUuid = BleUuids.CHAR_QN_WRITE_TIME_FFE4,
                        payload = timeSync,
                        label = "QN time sync (0x02)",
                        preferNoResponse = true,
                    ),
                )
            }
            0x14 -> {
                val msg = byteArrayOf(
                    0x20,
                    0x08,
                    seenProtocolType.toByte(),
                    timeLe[0],
                    timeLe[1],
                    timeLe[2],
                    timeLe[3],
                    0x00,
                )
                msg[msg.lastIndex] = sumChecksum(msg, 0, msg.lastIndex).toByte()
                listOf(
                    GattWriteCommand(
                        serviceUuid = serviceUuid,
                        characteristicUuid = BleUuids.CHAR_QN_WRITE_CONFIG_FFE3,
                        payload = msg,
                        label = "QN time ack (0x20)",
                        preferNoResponse = true,
                    ),
                )
            }
            0x10 -> {
                if (seenProtocolType != 0xFF) return emptyList()
                val isEs30mLayout = payload.size >= 11 &&
                    ByteCodec.u8(payload, 4) <= 0x02 &&
                    weightScaleFactor == 10.0
                val stable = when {
                    isEs30mLayout -> ByteCodec.u8(payload, 4) == 0x02
                    payload.size >= 10 -> ByteCodec.u8(payload, 5) == 1
                    else -> false
                }
                if (!stable) return emptyList()
                val ack = byteArrayOf(0x1F, 0x05, 0xFF.toByte(), 0x10, 0x00)
                ack[ack.lastIndex] = sumChecksum(ack, 0, ack.lastIndex).toByte()
                listOf(
                    GattWriteCommand(
                        serviceUuid = serviceUuid,
                        characteristicUuid = BleUuids.CHAR_QN_WRITE_CONFIG_FFE3,
                        payload = ack,
                        label = "QN final ack (0x1F)",
                        preferNoResponse = true,
                    ),
                )
            }
            else -> emptyList()
        }
    }

    companion object {
        // Seconds between Unix epoch (1970-01-01) and QN epoch (2000-01-01).
        const val EPOCH_OFFSET_2000 = 946_702_800L

        fun sumChecksum(bytes: ByteArray, startIndex: Int = 0, endIndexExclusive: Int = bytes.size): Int {
            var sum = 0
            for (i in startIndex until endIndexExclusive) {
                sum = (sum + (bytes[i].toInt() and 0xFF)) and 0xFF
            }
            return sum
        }
    }
}
