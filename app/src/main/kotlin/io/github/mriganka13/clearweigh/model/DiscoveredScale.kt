package io.github.mriganka13.clearweigh.model

data class DiscoveredScale(
    val address: String,
    val name: String?,
    val rssi: Int,
    val serviceUuids: List<String>,
    val manufacturerDataHex: Map<Int, String>,
    val detectedProtocol: ScaleProtocolType,
    val isLikelyScale: Boolean,
    val lastSeenEpochMillis: Long,
) {
    val displayName: String
        get() = name?.takeIf { it.isNotBlank() } ?: "Unknown BLE Device ($address)"
}
