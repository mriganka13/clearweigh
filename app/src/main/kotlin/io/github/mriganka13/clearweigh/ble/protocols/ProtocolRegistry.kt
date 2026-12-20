package io.github.mriganka13.clearweigh.ble.protocols

import io.github.mriganka13.clearweigh.ble.ScaleProtocol
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import java.util.UUID

object ProtocolRegistry {
    private val protocols: List<ScaleProtocol> = listOf(
        BluetoothSigProtocol(),
        Medisana78b2Protocol(),
        ChipseaFff0Protocol(),
        YunmaiFfe0Protocol(),
        LefuFfb0Protocol(),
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
     * Best-effort protocol detection using advertised or discovered GATT service UUIDs.
     * Prefers standard Bluetooth SIG (0x181D/0x181B), then known vendor services.
     */
    fun detectProtocol(serviceUuids: Collection<UUID>): ScaleProtocolType {
        if (serviceUuids.isEmpty()) return ScaleProtocolType.UNKNOWN_INSPECTABLE
        val match = protocols.firstOrNull { protocol ->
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
