package io.github.mriganka13.clearweigh.ble

import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.WeightUnit
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class ParseContext(
    val now: Instant = Instant.now(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val preferredUserSlot: Int = 1,
    val heightCm: Double? = null,
    val ageYears: Int = 35,
    val isMale: Boolean = true,
    val weightUnit: WeightUnit = WeightUnit.LB,
)

/**
 * Result of decoding a single BLE notification/indication payload.
 * Protocols like SIG WSS+BCS or Medisana 78B2 emit weight and body composition
 * on separate characteristics; [ScaleMeasurementAssembler] merges partial frames.
 */
data class ParsedScaleFrame(
    val protocolType: ScaleProtocolType,
    val isFinal: Boolean,
    val weightKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val bodyWaterPercent: Double? = null,
    val bodyWaterMassKg: Double? = null,
    val musclePercent: Double? = null,
    val muscleMassKg: Double? = null,
    val leanBodyMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val bmrKcalPerDay: Double? = null,
    val bmi: Double? = null,
    val impedanceOhm: Double? = null,
    val heightCm: Double? = null,
    val scaleUserId: Int? = null,
    val timestamp: Instant? = null,
    val rawHex: String,
    val note: String? = null,
)

data class GattWriteCommand(
    val serviceUuid: UUID,
    val characteristicUuid: UUID,
    val payload: ByteArray,
    val label: String,
    val preferNoResponse: Boolean = false,
)

interface ScaleProtocol {
    val type: ScaleProtocolType
    val serviceUuids: Set<UUID>
    val notifyCharacteristicUuids: Set<UUID>

    /** Clears any per-connection protocol state when connecting to a scale. */
    fun reset() {}

    /** Optional commands written after CCCD subscriptions complete (e.g., RTC sync). */
    fun buildInitCommands(context: ParseContext): List<GattWriteCommand> = emptyList()

    /** Optional dynamic response to a received packet (e.g., challenge/ack). */
    fun buildReplyCommand(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): GattWriteCommand? = null

    /** Optional list of dynamic replies to a received packet (e.g., QN-Scale config + time sync). */
    fun buildReplyCommands(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): List<GattWriteCommand> = listOfNotNull(
        buildReplyCommand(serviceUuid, characteristicUuid, payload, context),
    )

    fun parse(
        serviceUuid: UUID,
        characteristicUuid: UUID,
        payload: ByteArray,
        context: ParseContext,
    ): ParsedScaleFrame?
}

object BleUuids {
    val CLIENT_CHARACTERISTIC_CONFIG: UUID = ByteCodec.uuid16(0x2902)

    // Standard Bluetooth SIG Weight Scale & Body Composition
    val SERVICE_WEIGHT_SCALE: UUID = ByteCodec.uuid16(0x181D)
    val CHAR_WEIGHT_MEASUREMENT: UUID = ByteCodec.uuid16(0x2A9D)
    val SERVICE_BODY_COMPOSITION: UUID = ByteCodec.uuid16(0x181B)
    val CHAR_BODY_COMPOSITION_MEASUREMENT: UUID = ByteCodec.uuid16(0x2A9C)

    // Conair / Medisana BS440 / BS444 / Trisa family
    val SERVICE_MEDISANA_78B2: UUID = ByteCodec.uuid16(0x78B2)
    val SERVICE_MEDISANA_7802: UUID = ByteCodec.uuid16(0x7802)
    val CHAR_MEDISANA_WEIGHT: UUID = ByteCodec.uuid16(0x8A21)
    val CHAR_MEDISANA_BODY: UUID = ByteCodec.uuid16(0x8A22)
    val CHAR_MEDISANA_CMD: UUID = ByteCodec.uuid16(0x8A81)
    val CHAR_MEDISANA_STATUS: UUID = ByteCodec.uuid16(0x8A82)

    // Chipsea / OKOK (Chipsea-BLE uses 0xFFF0: 0xFFF1 notify, 0xFFF2 write; some variants use 0xFFF3/0xFFF4)
    val SERVICE_CHIPSEA_FFF0: UUID = ByteCodec.uuid16(0xFFF0)
    val SERVICE_CHIPSEA_FFF3: UUID = ByteCodec.uuid16(0xFFF3)
    val CHAR_CHIPSEA_RX_FFF1: UUID = ByteCodec.uuid16(0xFFF1)
    val CHAR_CHIPSEA_TX_FFF2: UUID = ByteCodec.uuid16(0xFFF2)
    val CHAR_CHIPSEA_NOTIFY: UUID = ByteCodec.uuid16(0xFFF4)
    val CHAR_CHIPSEA_WRITE: UUID = ByteCodec.uuid16(0xFFF5)

    // Yunmai
    val SERVICE_YUNMAI_FFE0: UUID = ByteCodec.uuid16(0xFFE0)
    val SERVICE_YUNMAI_FFE5: UUID = ByteCodec.uuid16(0xFFE5)
    val CHAR_YUNMAI_NOTIFY: UUID = ByteCodec.uuid16(0xFFE4)
    val CHAR_YUNMAI_WRITE: UUID = ByteCodec.uuid16(0xFFE9)

    // QN-Scale / Renpho / Yolanda (0xFFE0 layout; some variants also use 0xFFF0/0xFFF1/0xFFF2)
    val CHAR_QN_NOTIFY_FFE1: UUID = ByteCodec.uuid16(0xFFE1)
    val CHAR_QN_INDICATE_FFE2: UUID = ByteCodec.uuid16(0xFFE2)
    val CHAR_QN_WRITE_CONFIG_FFE3: UUID = ByteCodec.uuid16(0xFFE3)
    val CHAR_QN_WRITE_TIME_FFE4: UUID = ByteCodec.uuid16(0xFFE4)

    // Lefu / Fitdays / iComon
    val SERVICE_LEFU_FFB0: UUID = ByteCodec.uuid16(0xFFB0)
    val CHAR_LEFU_WRITE: UUID = ByteCodec.uuid16(0xFFB1)
    val CHAR_LEFU_NOTIFY: UUID = ByteCodec.uuid16(0xFFB2)
}
