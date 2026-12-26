package io.github.mriganka13.clearweigh.health

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import io.github.mriganka13.clearweigh.model.MeasurementSource
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.UserPreferences
import java.time.Instant
import java.time.ZoneOffset
import kotlin.reflect.KClass

sealed class HealthConnectAvailability {
    data object Available : HealthConnectAvailability()
    data object UpdateRequired : HealthConnectAvailability()
    data object NotSupported : HealthConnectAvailability()
}

data class HealthConnectWeightPreview(
    val timestampEpochMillis: Long,
    val weightKg: Double,
    val originPackage: String,
)

data class SourceAppAttribution(
    val label: String,
    val icon: Drawable?,
)

fun resolveSourceApp(context: Context, packageName: String): SourceAppAttribution =
    try {
        val pm = context.packageManager
        val appInfo = pm.getApplicationInfo(packageName, 0)
        SourceAppAttribution(
            label = pm.getApplicationLabel(appInfo).toString(),
            icon = pm.getApplicationIcon(appInfo),
        )
    } catch (_: PackageManager.NameNotFoundException) {
        SourceAppAttribution(label = packageName, icon = null)
    }

data class HealthSyncResult(
    val success: Boolean,
    val recordsWritten: Int = 0,
    val errorMessage: String? = null,
)

/**
 * Integrates with Android Health Connect (`androidx.health.connect:connect-client`).
 * Google Health (formerly Fitbit), Google Fit, MyFitnessPal, and other health apps
 * read weight and body composition directly from Health Connect.
 */
class HealthConnectSyncManager(private val context: Context) {
    private val providerPackage = "com.google.android.apps.healthdata"

    val weightPermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    val bodyCompositionWritePermissions: Set<String> = setOf(
        HealthPermission.getWritePermission(BodyFatRecord::class),
        HealthPermission.getWritePermission(BodyWaterMassRecord::class),
        HealthPermission.getWritePermission(BoneMassRecord::class),
        HealthPermission.getWritePermission(LeanBodyMassRecord::class),
        HealthPermission.getWritePermission(BasalMetabolicRateRecord::class),
        HealthPermission.getWritePermission(HeightRecord::class),
    )

    val allRequestedPermissions: Set<String> =
        weightPermissions + bodyCompositionWritePermissions

    fun checkAvailability(): HealthConnectAvailability =
        when (HealthConnectClient.getSdkStatus(context, providerPackage)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.Available
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                HealthConnectAvailability.UpdateRequired
            else -> HealthConnectAvailability.NotSupported
        }

    private fun clientOrNull(): HealthConnectClient? =
        if (checkAvailability() == HealthConnectAvailability.Available) {
            HealthConnectClient.getOrCreate(context)
        } else {
            null
        }

    suspend fun getGrantedPermissions(): Set<String> {
        val client = clientOrNull() ?: return emptySet()
        return runCatching { client.permissionController.getGrantedPermissions() }
            .getOrDefault(emptySet())
    }

    suspend fun canWriteWeight(): Boolean {
        val granted = getGrantedPermissions()
        return HealthPermission.getWritePermission(WeightRecord::class) in granted
    }

    suspend fun writeMeasurement(
        measurement: ScaleMeasurement,
        prefs: UserPreferences,
    ): HealthSyncResult {
        val client = clientOrNull()
            ?: return HealthSyncResult(false, errorMessage = "Health Connect is not available on this device.")

        val granted = runCatching { client.permissionController.getGrantedPermissions() }
            .getOrElse { e ->
                return HealthSyncResult(false, errorMessage = e.message ?: "Unable to check permissions.")
            }

        val writeWeightPerm = HealthPermission.getWritePermission(WeightRecord::class)
        if (writeWeightPerm !in granted) {
            return HealthSyncResult(
                success = false,
                errorMessage = "Grant Health Connect Weight permission in the Sync tab.",
            )
        }

        val time = Instant.ofEpochMilli(measurement.timestampEpochMillis)
        val zoneOffset = ZoneOffset.ofTotalSeconds(measurement.zoneOffsetSeconds)
        val version = System.currentTimeMillis()
        val records = mutableListOf<Record>()

        fun metadataFor(suffix: String): Metadata {
            val cid = "${measurement.clientKey}:$suffix"
            return if (measurement.source == MeasurementSource.BLE_SCALE) {
                val manufacturer = when {
                    measurement.deviceName?.contains("Chipsea", ignoreCase = true) == true -> "Chipsea"
                    measurement.deviceName?.contains("QN-Scale", ignoreCase = true) == true -> "Yolanda"
                    measurement.deviceName?.contains("Renpho", ignoreCase = true) == true -> "Renpho"
                    measurement.deviceName?.contains("Yunmai", ignoreCase = true) == true -> "Yunmai"
                    else -> "Bluetooth Scale"
                }
                Metadata.autoRecorded(
                    device = Device(
                        manufacturer = manufacturer,
                        model = measurement.deviceName ?: "Smart Scale",
                        type = Device.TYPE_SCALE,
                    ),
                    clientRecordId = cid,
                    clientRecordVersion = version,
                )
            } else {
                Metadata.manualEntry(
                    clientRecordId = cid,
                    clientRecordVersion = version,
                )
            }
        }

        records.add(
            WeightRecord(
                time = time,
                zoneOffset = zoneOffset,
                weight = Mass.kilograms(measurement.weightKg),
                metadata = metadataFor("weight"),
            ),
        )

        if (prefs.syncBodyComposition) {
            measurement.bodyFatPercent?.takeIf { it in 0.1..99.9 }?.let { fat ->
                if (HealthPermission.getWritePermission(BodyFatRecord::class) in granted) {
                    records.add(
                        BodyFatRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            percentage = Percentage(fat),
                            metadata = metadataFor("body_fat"),
                        ),
                    )
                }
            }
            measurement.bodyWaterMassKg?.takeIf { it in 1.0..200.0 }?.let { waterKg ->
                if (HealthPermission.getWritePermission(BodyWaterMassRecord::class) in granted) {
                    records.add(
                        BodyWaterMassRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            mass = Mass.kilograms(waterKg),
                            metadata = metadataFor("water_mass"),
                        ),
                    )
                }
            }
            measurement.boneMassKg?.takeIf { it in 0.1..20.0 }?.let { boneKg ->
                if (HealthPermission.getWritePermission(BoneMassRecord::class) in granted) {
                    records.add(
                        BoneMassRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            mass = Mass.kilograms(boneKg),
                            metadata = metadataFor("bone_mass"),
                        ),
                    )
                }
            }
            measurement.leanBodyMassKg?.takeIf { it in 1.0..250.0 }?.let { leanKg ->
                if (HealthPermission.getWritePermission(LeanBodyMassRecord::class) in granted) {
                    records.add(
                        LeanBodyMassRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            mass = Mass.kilograms(leanKg),
                            metadata = metadataFor("lean_mass"),
                        ),
                    )
                }
            }
            measurement.bmrKcalPerDay?.takeIf { it in 400.0..10000.0 }?.let { bmr ->
                if (HealthPermission.getWritePermission(BasalMetabolicRateRecord::class) in granted) {
                    records.add(
                        BasalMetabolicRateRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            basalMetabolicRate = Power.kilocaloriesPerDay(bmr),
                            metadata = metadataFor("bmr"),
                        ),
                    )
                }
            }
        }

        if (prefs.syncHeight) {
            measurement.heightCm?.takeIf { it in 50.0..260.0 }?.let { cm ->
                if (HealthPermission.getWritePermission(HeightRecord::class) in granted) {
                    val heightMetadata = if (
                        measurement.heightFromScale &&
                        measurement.source == MeasurementSource.BLE_SCALE
                    ) {
                        metadataFor("height")
                    } else {
                        Metadata.manualEntry(
                            clientRecordId = "${measurement.clientKey}:height",
                            clientRecordVersion = version,
                        )
                    }
                    records.add(
                        HeightRecord(
                            time = time,
                            zoneOffset = zoneOffset,
                            height = Length.meters(cm / 100.0),
                            metadata = heightMetadata,
                        ),
                    )
                }
            }
        }

        return try {
            client.insertRecords(records)
            HealthSyncResult(success = true, recordsWritten = records.size)
        } catch (e: Exception) {
            HealthSyncResult(
                success = false,
                errorMessage = e.message ?: "Failed to write to Health Connect.",
            )
        }
    }

    suspend fun deleteMeasurement(measurement: ScaleMeasurement): String? =
        deleteMeasurements(listOf(measurement))

    /**
     * Deletes all Health Connect records written by Clear Weigh for [measurements] using
     * batched `clientRecordIdsList` calls (one IPC per record type).
     * Returns null on success, or a short warning message if Health Connect deletion was incomplete.
     */
    suspend fun deleteMeasurements(measurements: List<ScaleMeasurement>): String? {
        if (measurements.isEmpty()) return null
        val client = clientOrNull()
            ?: return "Health Connect is unavailable — removed locally only."
        val granted = getGrantedPermissions()
        val writeWeightPerm = HealthPermission.getWritePermission(WeightRecord::class)
        val recordTypes: List<Pair<KClass<out Record>, String>> = listOf(
            WeightRecord::class to "weight",
            BodyFatRecord::class to "body_fat",
            BodyWaterMassRecord::class to "water_mass",
            BoneMassRecord::class to "bone_mass",
            LeanBodyMassRecord::class to "lean_mass",
            BasalMetabolicRateRecord::class to "bmr",
            HeightRecord::class to "height",
        )
        var failedCount = 0
        var deletedAnyType = false
        for ((recordClass, suffix) in recordTypes) {
            if (HealthPermission.getWritePermission(recordClass) !in granted) continue
            val clientIds = measurements.map { "${it.clientKey}:$suffix" }
            val result = runCatching {
                client.deleteRecords(recordClass, emptyList(), clientIds)
            }
            if (result.isSuccess) {
                deletedAnyType = true
            } else {
                failedCount += 1
            }
        }
        return when {
            writeWeightPerm !in granted && !deletedAnyType ->
                "Removed locally only — grant Health Connect Write permission to remove synced copies."
            failedCount > 0 ->
                "Removed locally; $failedCount Health Connect record type(s) could not be deleted."
            else -> null
        }
    }

    suspend fun readRecentWeights(daysBack: Long = 30L): List<HealthConnectWeightPreview> {
        val client = clientOrNull() ?: return emptyList()
        val granted = getGrantedPermissions()
        if (HealthPermission.getReadPermission(WeightRecord::class) !in granted) return emptyList()
        return runCatching {
            val start = Instant.now().minusSeconds(daysBack * 86_400L)
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.after(start),
                ),
            )
            response.records
                .sortedByDescending { it.time }
                .take(15)
                .map { record ->
                    HealthConnectWeightPreview(
                        timestampEpochMillis = record.time.toEpochMilli(),
                        weightKg = record.weight.inKilograms,
                        originPackage = record.metadata.dataOrigin.packageName,
                    )
                }
        }.getOrDefault(emptyList())
    }

    fun buildSettingsIntent(): Intent =
        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildPlayStoreIntent(): Intent =
        Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("market://details?id=$providerPackage&url=healthconnect%3A%2F%2Fonboarding")
            setPackage("com.android.vending")
            putExtra("overlay", true)
            putExtra("callerId", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
