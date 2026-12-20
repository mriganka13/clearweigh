package io.github.mriganka13.clearweigh.model

enum class WeightUnit(val label: String, val shortLabel: String) {
    LB("Pounds (lb)", "lb"),
    KG("Kilograms (kg)", "kg"),
    ST_LB("Stone (st:lb)", "st"),
}

data class UserPreferences(
    val weightUnit: WeightUnit = WeightUnit.LB,
    val heightCm: Double = 175.0,
    val heightConfigured: Boolean = false,
    val ageYears: Int = 35,
    val isMale: Boolean = true,
    val scaleUserSlot: Int = 1,
    val autoSyncEnabled: Boolean = true,
    val syncBodyComposition: Boolean = true,
    val syncHeight: Boolean = false,
    val pairedScaleAddress: String? = null,
    val pairedScaleName: String? = null,
    val pairedProtocol: ScaleProtocolType? = null,
)
