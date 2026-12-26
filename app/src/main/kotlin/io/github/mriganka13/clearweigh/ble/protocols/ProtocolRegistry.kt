package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.util.UUID

object ProtocolRegistry {
    private val protocols: List<ScaleProtocol> = listOf(
        BluetoothSigProtocol(),
        Medisana78b2Protocol(),
        ChipseaFff0Protocol(),
        QnScaleFfe0Protocol(),
        YunmaiFfe0Protocol(),
        LefuFfb0Protocol(),
    )

    private val qnNameKeywords = listOf(
        "qn-scale",
        "renpho-scale",
        "renpho",
        "seb-scale",
        "fit plus",
    )

    private val byType: Map<ScaleProtocolType, ScaleProtocol> =
        protocols.associateBy { it.type }

    private val scaleNameKeywords = listOf(
        "ww",
        "weight",
        "conair",
        "scale",
        "body",
        "smart",
        "balance",
        "health",
        "tracker",
        "medisana",
        "bs4",
        "yunmai",
        "okok",
        "fitdays",
        "senssun",
        "trisa",
        "bmi",
        "fat",
        "qn-",
        "eufy",
        "etek",
        "renpho",
        "withings",
        "mi body",
        "mi scale",
    )

    fun allProtocols(): List<ScaleProtocol> = protocols

    fun protocolFor(type: ScaleProtocolType?): ScaleProtocol? =
        type?.let { byType[it] }

    /**
     * Best-effort protocol detection using advertised or discovered GATT service UUIDs,
     * optional device name, and optional discovered characteristic UUIDs.
     * Distinguishes QN-Scale/Renpho (0xFFE0 with 0xFFE1/0xFFE3) from Yunmai (0xFFE0/0xFFE4 notify).
     */
    fun detectProtocol(
        serviceUuids: Collection<UUID>,
        deviceName: String? = null,
        characteristicUuids: Set<UUID> = emptySet(),
    ): ScaleProtocolType {
        if (serviceUuids.isEmpty()) return ScaleProtocolType.UNKNOWN_INSPECTABLE
        val nameLower = deviceName?.lowercase().orEmpty()
        val hasFfe0 = BleUuids.SERVICE_YUNMAI_FFE0 in serviceUuids
        val hasQnChars = BleUuids.CHAR_QN_NOTIFY_FFE1 in characteristicUuids &&
            BleUuids.CHAR_QN_WRITE_CONFIG_FFE3 in characteristicUuids
        val isQnName = qnNameKeywords.any { nameLower.contains(it) }
        if (hasFfe0 && (hasQnChars || isQnName)) {
            return ScaleProtocolType.QN_SCALE_FFE0
        }
        val match = protocols.firstOrNull { protocol ->
            if (protocol.type == ScaleProtocolType.QN_SCALE_FFE0) return@firstOrNull false
            protocol.serviceUuids.any { it in serviceUuids }
        }
        return match?.type ?: ScaleProtocolType.UNKNOWN_INSPECTABLE
    }

    fun isLikelyScale(name: String?, serviceUuids: Collection<UUID>): Boolean {
        if (detectProtocol(serviceUuids) != ScaleProtocolType.UNKNOWN_INSPECTABLE) {
            return true
        }
        val lower = name?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        return scaleNameKeywords.any { lower.contains(it) }
    }
}
