package io.github.mriganka13.clearweigh.ble

import io.github.mriganka13.clearweigh.model.MeasurementSource
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Combines split weight + body-composition frames (such as SIG 0x2A9D + 0x2A9C or
 * Medisana 0x8A21 + 0x8A22) into a single coherent [ScaleMeasurement] without duplicates.
 */
class ScaleMeasurementAssembler(
    private val mergeWindowMillis: Long = 30_000L,
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private var pendingMeasurement: ScaleMeasurement? = null
    private var pendingBodyFrame: ParsedScaleFrame? = null
    private var pendingBodyReceivedAt: Long = 0L

    fun reset() {
        pendingMeasurement = null
        pendingBodyFrame = null
        pendingBodyReceivedAt = 0L
    }

    /**
     * Ingests a finalized [ParsedScaleFrame]. Returns a new/updated [ScaleMeasurement]
     * whenever enough data exists (at minimum a valid weight). If a body-composition-only
     * frame arrives BEFORE the weight frame, it is buffered briefly and merged when weight arrives.
     */
    fun ingest(
        frame: ParsedScaleFrame,
        deviceName: String?,
        deviceAddress: String?,
        receivedAtMillis: Long = System.currentTimeMillis(),
    ): ScaleMeasurement? {
        if (!frame.isFinal) return null

        val ts = (frame.timestamp ?: Instant.ofEpochMilli(receivedAtMillis))
        val zoneOffsetSeconds = zoneIdProvider().rules.getOffset(ts).totalSeconds

        val current = pendingMeasurement
        if (current != null && abs(receivedAtMillis - current.timestampEpochMillis) > mergeWindowMillis &&
            abs(receivedAtMillis - pendingBodyReceivedAt) > mergeWindowMillis
        ) {
            pendingMeasurement = null
        }

        // Case 1: Frame contains weight
        if (frame.weightKg != null) {
            val active = pendingMeasurement
            val isSameWeighIn = active != null &&
                abs(active.weightKg - frame.weightKg) <= 0.15 &&
                abs(ts.toEpochMilli() - active.timestampEpochMillis) <= mergeWindowMillis &&
                (frame.scaleUserId == null || active.scaleUserId == null || frame.scaleUserId == active.scaleUserId)

            val base = if (isSameWeighIn) {
                val mergedExisting = active.mergeFrom(frame)
                if (!hasNewMetricData(active, mergedExisting)) {
                    // Duplicate broadcast repeat of the exact same locked weigh-in; skip re-saving.
                    pendingBodyReceivedAt = receivedAtMillis
                    return null
                }
                mergedExisting
            } else {
                val clientKey = buildClientKey(deviceAddress, ts.toEpochMilli(), frame.weightKg)
                ScaleMeasurement(
                    clientKey = clientKey,
                    timestampEpochMillis = ts.toEpochMilli(),
                    zoneOffsetSeconds = zoneOffsetSeconds,
                    weightKg = frame.weightKg,
                    bodyFatPercent = frame.bodyFatPercent,
                    bodyWaterPercent = frame.bodyWaterPercent,
                    bodyWaterMassKg = frame.bodyWaterMassKg,
                    musclePercent = frame.musclePercent,
                    muscleMassKg = frame.muscleMassKg,
                    leanBodyMassKg = frame.leanBodyMassKg,
                    boneMassKg = frame.boneMassKg,
                    bmrKcalPerDay = frame.bmrKcalPerDay,
                    bmi = frame.bmi,
                    impedanceOhm = frame.impedanceOhm,
                    heightCm = frame.heightCm,
                    heightFromScale = frame.heightCm != null,
                    scaleUserId = frame.scaleUserId,
                    source = MeasurementSource.BLE_SCALE,
                    protocolType = frame.protocolType,
                    deviceName = deviceName,
                    deviceAddress = deviceAddress,
                    rawHex = frame.rawHex,
                )
            }

            // Merge any buffered body-composition-only frame that arrived right before weight.
            val bufferedBody = pendingBodyFrame
            val merged = if (
                bufferedBody != null &&
                abs(receivedAtMillis - pendingBodyReceivedAt) <= mergeWindowMillis
            ) {
                pendingBodyFrame = null
                base.mergeFrom(bufferedBody)
            } else {
                base
            }

            pendingMeasurement = merged
            pendingBodyReceivedAt = receivedAtMillis
            return merged
        }

        // Case 2: Body-composition-only frame (no weight in this packet)
        val active = pendingMeasurement
        if (active != null &&
            abs(receivedAtMillis - pendingBodyReceivedAt) <= mergeWindowMillis &&
            (frame.scaleUserId == null || active.scaleUserId == null || frame.scaleUserId == active.scaleUserId)
        ) {
            val merged = active.mergeFrom(frame)
            pendingBodyReceivedAt = receivedAtMillis
            if (!hasNewMetricData(active, merged)) {
                return null
            }
            pendingMeasurement = merged
            return merged
        }

        // Buffer briefly in case the weight packet arrives right after.
        pendingBodyFrame = frame
        pendingBodyReceivedAt = receivedAtMillis
        return null
    }

    private fun hasNewMetricData(before: ScaleMeasurement, after: ScaleMeasurement): Boolean =
        (before.bodyFatPercent == null && after.bodyFatPercent != null) ||
            (before.bodyWaterPercent == null && after.bodyWaterPercent != null) ||
            (before.bodyWaterMassKg == null && after.bodyWaterMassKg != null) ||
            (before.musclePercent == null && after.musclePercent != null) ||
            (before.muscleMassKg == null && after.muscleMassKg != null) ||
            (before.leanBodyMassKg == null && after.leanBodyMassKg != null) ||
            (before.boneMassKg == null && after.boneMassKg != null) ||
            (before.bmrKcalPerDay == null && after.bmrKcalPerDay != null) ||
            (before.bmi == null && after.bmi != null) ||
            (before.impedanceOhm == null && after.impedanceOhm != null) ||
            (before.heightCm == null && after.heightCm != null)

    private fun ScaleMeasurement.mergeFrom(frame: ParsedScaleFrame): ScaleMeasurement {
        val combinedHex = listOfNotNull(rawHex, frame.rawHex)
            .distinct()
            .joinToString(" | ")
        return copy(
            bodyFatPercent = frame.bodyFatPercent ?: bodyFatPercent,
            bodyWaterPercent = frame.bodyWaterPercent ?: bodyWaterPercent,
            bodyWaterMassKg = frame.bodyWaterMassKg ?: bodyWaterMassKg,
            musclePercent = frame.musclePercent ?: musclePercent,
            muscleMassKg = frame.muscleMassKg ?: muscleMassKg,
            leanBodyMassKg = frame.leanBodyMassKg ?: leanBodyMassKg,
            boneMassKg = frame.boneMassKg ?: boneMassKg,
            bmrKcalPerDay = frame.bmrKcalPerDay ?: bmrKcalPerDay,
            bmi = frame.bmi ?: bmi,
            impedanceOhm = frame.impedanceOhm ?: impedanceOhm,
            heightCm = frame.heightCm ?: heightCm,
            heightFromScale = if (frame.heightCm != null) true else heightFromScale,
            scaleUserId = frame.scaleUserId ?: scaleUserId,
            rawHex = combinedHex.ifBlank { null },
        )
    }

    companion object {
        fun buildClientKey(deviceAddress: String?, epochMillis: Long, weightKg: Double): String {
            val addr = (deviceAddress ?: "manual").replace(":", "").lowercase()
            val roundedBucket = epochMillis / 1_000L
            val weightDeci = (weightKg * 100.0).toInt()
            return "clearweigh:$addr:$roundedBucket:$weightDeci"
        }
    }
}
