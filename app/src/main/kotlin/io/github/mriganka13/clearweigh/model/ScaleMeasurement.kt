package io.github.mriganka13.clearweigh.model

enum class SyncStatus(val label: String) {
    PENDING("Pending"),
    SYNCED("Synced"),
    FAILED("Failed"),
    LOCAL_ONLY("Local Only"),
}

enum class MeasurementSource {
    BLE_SCALE,
    MANUAL,
}

data class ScaleMeasurement(
    val id: Long = 0L,
    /** Stable key sent as clientRecordId prefix to Health Connect so re-syncs never duplicate records. */
    val clientKey: String,
    val timestampEpochMillis: Long,
    val zoneOffsetSeconds: Int,
    val weightKg: Double,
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
    val heightFromScale: Boolean = false,
    val scaleUserId: Int? = null,
    val source: MeasurementSource = MeasurementSource.BLE_SCALE,
    val protocolType: ScaleProtocolType? = null,
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val rawHex: String? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val syncError: String? = null,
    val lastSyncedEpochMillis: Long? = null,
)
