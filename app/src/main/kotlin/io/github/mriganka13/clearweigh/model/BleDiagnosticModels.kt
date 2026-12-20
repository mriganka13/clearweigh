package io.github.mriganka13.clearweigh.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class GattCharacteristicDump(
    val uuid: String,
    val properties: List<String>,
    val descriptors: List<String>,
)

data class GattServiceDump(
    val uuid: String,
    val isPrimary: Boolean,
    val characteristics: List<GattCharacteristicDump>,
)

data class DiagnosticPacketEvent(
    val timestampEpochMillis: Long,
    val direction: String, // "RX", "TX", "INFO", "ERROR"
    val serviceUuid: String?,
    val characteristicUuid: String?,
    val hexPayload: String,
    val note: String? = null,
)

data class BleDiagnosticSnapshot(
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val advertisedServiceUuids: List<String> = emptyList(),
    val manufacturerDataHex: Map<Int, String> = emptyMap(),
    val detectedProtocol: ScaleProtocolType? = null,
    val services: List<GattServiceDump> = emptyList(),
    val events: List<DiagnosticPacketEvent> = emptyList(),
) {
    fun formatReport(): String = buildString {
        val fmt = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneId.systemDefault())
        appendLine("Clear Weigh BLE Diagnostic Report")
        appendLine("Generated: ${fmt.format(Instant.now())}")
        appendLine("Device: ${deviceName ?: "(unnamed)"} [${deviceAddress ?: "n/a"}]")
        appendLine("Matched Protocol: ${detectedProtocol?.displayName ?: "none"}")
        if (advertisedServiceUuids.isNotEmpty()) {
            appendLine("Advertised Services: ${advertisedServiceUuids.joinToString()}")
        }
        if (manufacturerDataHex.isNotEmpty()) {
            appendLine("Manufacturer Data:")
            manufacturerDataHex.forEach { (id, hex) ->
                appendLine("  0x${id.toString(16).uppercase().padStart(4, '0')}: $hex")
            }
        }
        appendLine()
        appendLine("GATT Services (${services.size}):")
        if (services.isEmpty()) {
            appendLine("  (none discovered yet)")
        } else {
            services.forEach { svc ->
                val kind = if (svc.isPrimary) "Primary" else "Secondary"
                appendLine("  - ${svc.uuid} ($kind)")
                svc.characteristics.forEach { ch ->
                    appendLine("      • ${ch.uuid} [${ch.properties.joinToString(", ")}]")
                    if (ch.descriptors.isNotEmpty()) {
                        appendLine("        descriptors: ${ch.descriptors.joinToString(", ")}")
                    }
                }
            }
        }
        appendLine()
        appendLine("Recent Events (${events.size}):")
        events.takeLast(80).forEach { ev ->
            val ts = fmt.format(Instant.ofEpochMilli(ev.timestampEpochMillis))
            val target = listOfNotNull(ev.characteristicUuid ?: ev.serviceUuid).joinToString("/")
            val suffix = ev.note?.let { " | $it" }.orEmpty()
            appendLine("  [$ts] ${ev.direction} $target: ${ev.hexPayload}$suffix")
        }
    }
}
