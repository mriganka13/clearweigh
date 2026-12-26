package io.github.mriganka13.clearweigh.model

import kotlinx.serialization.Serializable

@Serializable
enum class ScaleProtocolType(
    val displayName: String,
    val shortLabel: String,
    val description: String,
) {
    SIG_WSS_BCS(
        displayName = "Bluetooth SIG (WSS / BCS)",
        shortLabel = "SIG 181D/181B",
        description = "Standard Bluetooth Weight Scale (0x181D) and Body Composition (0x181B) services.",
    ),
    MEDISANA_78B2(
        displayName = "Conair / Medisana (78B2)",
        shortLabel = "78B2/8A21",
        description = "Custom 0x78B2/0x7802 service used by several Conair/WW/Medisana/Trisa body analysis scales.",
    ),
    CHIPSEA_FFF0(
        displayName = "Chipsea / OKOK (FFF0)",
        shortLabel = "FFF0",
        description = "Custom 0xFFF0 vendor service with 0xFFF4 measurement notifications.",
    ),
    YUNMAI_FFE0(
        displayName = "Yunmai (FFE0)",
        shortLabel = "FFE0",
        description = "Custom 0xFFE0/0xFFE5 serial-style BLE scale protocol with XOR framing.",
    ),
    QN_SCALE_FFE0(
        displayName = "QN-Scale / Renpho (FFE0)",
        shortLabel = "QN FFE0",
        description = "Qingniu/Yolanda 0xFFE0 protocol (0xFFE1 notify, 0xFFE3 config, 0xFFE4 time) used by QN-Scale and Renpho models.",
    ),
    LEFU_FFB0(
        displayName = "Lefu / Fitdays (FFB0)",
        shortLabel = "FFB0",
        description = "Custom 0xFFB0 vendor service used by Lefu/iComon body composition scales.",
    ),
    UNKNOWN_INSPECTABLE(
        displayName = "Unknown (Inspectable GATT)",
        shortLabel = "Inspect",
        description = "Connects and dumps all GATT services, characteristics, and live raw hex frames for diagnostics.",
    ),
}
