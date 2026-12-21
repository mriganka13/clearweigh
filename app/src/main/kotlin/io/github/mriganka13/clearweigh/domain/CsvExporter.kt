package io.github.mriganka13.clearweigh.domain

import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure-Kotlin RFC 4180 CSV exporter with spreadsheet formula-injection protection.
 * Reviewed and corrected from local coder draft (object call, real field names,
 * empty-string nulls, and proper character-level escaping/quoting).
 */
object CsvExporter {
    const val HEADER =
        "timestamp_iso,weight_kg,weight_lb,body_fat_percent,body_water_percent,body_water_mass_kg," +
            "muscle_percent,muscle_mass_kg,lean_body_mass_kg,bone_mass_kg,bmr_kcal_per_day,bmi," +
            "impedance_ohm,height_cm,scale_user_id,source,protocol,device_name,sync_status"

    private val fileDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val dangerousFormulaPrefixes = charArrayOf('=', '+', '-', '@', '\t', '\r')

    fun suggestedFileName(
        now: Instant = Instant.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = "clearweigh-export-${fileDateFormatter.format(now.atZone(zoneId))}.csv"

    fun export(measurements: List<ScaleMeasurement>): String = buildString {
        append(HEADER)
        append('\n')
        measurements.sortedBy { it.timestampEpochMillis }.forEach { m ->
            val offset = ZoneOffset.ofTotalSeconds(m.zoneOffsetSeconds)
            val isoTime = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
                Instant.ofEpochMilli(m.timestampEpochMillis).atOffset(offset),
            )
            val fields = listOf(
                escapeCsv(isoTime),
                formatDouble(m.weightKg, "%.2f"),
                formatDouble(BodyMetricsCalculator.kgToLb(m.weightKg), "%.2f"),
                m.bodyFatPercent?.let { formatDouble(it, "%.1f") }.orEmpty(),
                m.bodyWaterPercent?.let { formatDouble(it, "%.1f") }.orEmpty(),
                m.bodyWaterMassKg?.let { formatDouble(it, "%.2f") }.orEmpty(),
                m.musclePercent?.let { formatDouble(it, "%.1f") }.orEmpty(),
                m.muscleMassKg?.let { formatDouble(it, "%.2f") }.orEmpty(),
                m.leanBodyMassKg?.let { formatDouble(it, "%.2f") }.orEmpty(),
                m.boneMassKg?.let { formatDouble(it, "%.2f") }.orEmpty(),
                m.bmrKcalPerDay?.let { formatDouble(it, "%.0f") }.orEmpty(),
                m.bmi?.let { formatDouble(it, "%.1f") }.orEmpty(),
                m.impedanceOhm?.let { formatDouble(it, "%.1f") }.orEmpty(),
                m.heightCm?.let { formatDouble(it, "%.2f") }.orEmpty(),
                m.scaleUserId?.toString().orEmpty(),
                escapeCsv(m.source.name),
                escapeCsv(m.protocolType?.name.orEmpty()),
                escapeCsv(m.deviceName.orEmpty()),
                escapeCsv(m.syncStatus.name),
            )
            append(fields.joinToString(","))
            append('\n')
        }
    }

    internal fun escapeCsv(value: String): String {
        if (value.isEmpty()) return ""
        val sanitized = if (value.first() in dangerousFormulaPrefixes) "'$value" else value
        val needsQuoting = sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${sanitized.replace("\"", "\"\"")}\""
        } else {
            sanitized
        }
    }

    private fun formatDouble(value: Double, pattern: String): String =
        if (value.isFinite()) String.format(Locale.US, pattern, value) else ""
}
