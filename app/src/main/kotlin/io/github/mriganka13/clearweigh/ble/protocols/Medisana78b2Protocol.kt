package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.GattWriteCommand
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ParsedScaleFrame
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/**
 * Conair / WW / Medisana BS440 & BS444 / Trisa custom GATT protocol:
 * - Service 0x78B2 (or 0x7802)
 * - 0x8A21 (indicate): weight + timestamp + user slot
 * - 0x8A22 (indicate): body composition (kcal, fat%, water%, muscle%, bone kg)
 * - 0x8A81 (write): RTC time sync / unlock command (0x02 + uint32 LE timestamp)
 * - 0x8A82 (indicate): status / feature / challenge frames
 */
class Medisana78b2Protocol : ScaleProtocol {
    override val type: ScaleProtocolType = ScaleProtocolType.MEDISANA_78B2
    override val serviceUuids: Set<UUID> = setOf(
        BleUuids.SERVICE_MEDISANA_78B2,
        BleUuids.SERVICE_MEDISANA_7802,
    )
    override val notifyCharacteristicUuids: Set<UUID> = setOf(
        BleUuids.CHAR_MEDISANA_WEIGHT,
        BleUuids.CHAR_MEDISANA_BODY,
        BleUuids.CHAR_MEDISANA_STATUS,
    )

    override fun buildInitCommands(context: ParseContext): List<GattWriteCommand> {
        val nowSeconds = context.now.epochSecond
        val offsetSeconds = context.zoneId.rules.getOffset(context.now).totalSeconds
        val localEpoch = nowSeconds + offsetSeconds
        // BS444 expects standard Unix epoch; older BS440 uses 2010-01-01 epoch offset.
        val payload = byteArrayOf(0x02) + ByteCodec.putU32Le(localEpoch)
        return listOf(
            GattWriteCommand(
                serviceUuid = BleUuids.SERVICE_MEDISANA_78B2,
                characteristicUuid = BleUuids.CHAR_MEDISANA_CMD,
                payload = payload,
                label = "RTC Time Sync (0x8A81)",
            ),
        )
    }

    override fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? = when (characteristicUuid) {
        BleUuids.CHAR_MEDISANA_WEIGHT -> parseWeight(payload, context)
        BleUuids.CHAR_MEDISANA_BODY -> parseBody(payload, context)
        else -> null
    }

    internal fun parseWeight(
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (payload.size < 14) return null
        val flags = ByteCodec.u8(payload, 0)
        val rawWeight = ByteCodec.u16Le(payload, 1)
        if (rawWeight == 0 || rawWeight == 0xFFFF) return null
        val isImperial = (flags and 0x01) != 0
        val weightKg = if (isImperial) {
            (rawWeight / 100.0) * LB_TO_KG
        } else {
            rawWeight / 100.0
        }
        if (weightKg !in 5.0..350.0) return null

        val rawTimestamp = ByteCodec.u32Le(payload, 5)
        val timestamp = resolveMedisanaTimestamp(rawTimestamp, context)
        val person = ByteCodec.u8(payload, 13).takeIf { it in 1..16 }

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            weightKg = weightKg,
            scaleUserId = person,
            timestamp = timestamp,
            rawHex = ByteCodec.toHex(payload),
            note = "78B2 0x8A21 weight (user=${person ?: "?"})",
        )
    }

    internal fun parseBody(
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame? {
        if (payload.size < 16) return null
        val rawTimestamp = ByteCodec.u32Le(payload, 1)
        val timestamp = resolveMedisanaTimestamp(rawTimestamp, context)
        val person = ByteCodec.u8(payload, 5).takeIf { it in 1..16 }

        val kcalRaw = ByteCodec.u16Le(payload, 6)
        val bmrKcal = kcalRaw.takeIf { it in 500..6000 }?.toDouble()

        val fatRaw = ByteCodec.u16Le(payload, 8) and 0x0FFF
        val waterRaw = ByteCodec.u16Le(payload, 10) and 0x0FFF
        val muscleRaw = ByteCodec.u16Le(payload, 12) and 0x0FFF
        val boneRaw = ByteCodec.u16Le(payload, 14) and 0x0FFF

        val fatPct = (fatRaw / 10.0).takeIf { it in 2.0..75.0 }
        val waterPct = (waterRaw / 10.0).takeIf { it in 20.0..85.0 }
        val musclePct = (muscleRaw / 10.0).takeIf { it in 10.0..85.0 }
        val boneKg = (boneRaw / 10.0).takeIf { it in 0.5..10.0 }

        if (listOfNotNull(bmrKcal, fatPct, waterPct, musclePct, boneKg).isEmpty()) return null

        return ParsedScaleFrame(
            protocolType = type,
            isFinal = true,
            bodyFatPercent = fatPct,
            bodyWaterPercent = waterPct,
            musclePercent = musclePct,
            boneMassKg = boneKg,
            bmrKcalPerDay = bmrKcal,
            scaleUserId = person,
            timestamp = timestamp,
            rawHex = ByteCodec.toHex(payload),
            note = "78B2 0x8A22 body composition",
        )
    }

    private fun resolveMedisanaTimestamp(rawSeconds: Long, context: ParseContext): Instant {
        if (rawSeconds == 0L || rawSeconds == 0xFFFF_FFFFL) return context.now
        val offset = context.zoneId.rules.getOffset(context.now)
        val asUnix = Instant.ofEpochSecond(rawSeconds)
        val as2010 = Instant.ofEpochSecond(rawSeconds + EPOCH_2010_OFFSET_SECONDS)
        val nowYear = context.now.atZone(context.zoneId).year
        val unixYear = asUnix.atZone(ZoneOffset.UTC).year
        val offset2010Year = as2010.atZone(ZoneOffset.UTC).year
        return when {
            unixYear in (nowYear - 10)..(nowYear + 1) ->
                Instant.ofEpochSecond(rawSeconds - offset.totalSeconds)
            offset2010Year in (nowYear - 10)..(nowYear + 1) ->
                Instant.ofEpochSecond(rawSeconds + EPOCH_2010_OFFSET_SECONDS - offset.totalSeconds)
            else -> context.now
        }
    }

    private companion object {
        const val EPOCH_2010_OFFSET_SECONDS = 1_262_304_000L // 2010-01-01T00:00:00Z
        const val LB_TO_KG = 0.45359237
    }
}
