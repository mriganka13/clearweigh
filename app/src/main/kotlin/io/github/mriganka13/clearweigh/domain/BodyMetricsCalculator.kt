package io.github.mriganka13.clearweigh.domain

import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.WeightUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin unit conversion, formatting, and body composition enrichment.
 * Reviewed and corrected from local coder draft (fixed stone rollover, delta signs,
 * immutable data class copy, and fallback height handling).
 */
object BodyMetricsCalculator {
    const val KG_TO_LB = 2.2046226218487757
    const val LB_TO_KG = 1.0 / KG_TO_LB
    const val CM_PER_INCH = 2.54

    fun kgToLb(kg: Double): Double = kg * KG_TO_LB

    fun lbToKg(lb: Double): Double = lb * LB_TO_KG

    fun cmToFeetInches(cm: Double): Pair<Int, Int> {
        val totalInches = (cm / CM_PER_INCH).roundToInt().coerceAtLeast(0)
        return (totalInches / 12) to (totalInches % 12)
    }

    fun feetInchesToCm(feet: Int, inches: Double): Double =
        (feet * 12.0 + inches) * CM_PER_INCH

    fun formatWeight(kg: Double, unit: WeightUnit, includeUnit: Boolean = true): String =
        when (unit) {
            WeightUnit.KG -> {
                val num = String.format(Locale.US, "%.1f", kg)
                if (includeUnit) "$num kg" else num
            }
            WeightUnit.LB -> {
                val num = String.format(Locale.US, "%.1f", kgToLb(kg))
                if (includeUnit) "$num lb" else num
            }
            WeightUnit.ST_LB -> {
                val totalLb = kgToLb(kg)
                val stone = (totalLb / 14.0).toInt()
                val remLb = totalLb - stone * 14.0
                if (includeUnit) {
                    String.format(Locale.US, "%d st %.1f lb", stone, remLb)
                } else {
                    String.format(Locale.US, "%d:%.1f", stone, remLb)
                }
            }
        }

    fun formatDelta(deltaKg: Double, unit: WeightUnit): String {
        val absKg = abs(deltaKg)
        val sign = when {
            deltaKg > 0.02 -> "+"
            deltaKg < -0.02 -> "-"
            else -> ""
        }
        return when (unit) {
            WeightUnit.KG -> String.format(Locale.US, "%s%.1f kg", sign, absKg)
            WeightUnit.LB, WeightUnit.ST_LB ->
                String.format(Locale.US, "%s%.1f lb", sign, kgToLb(absKg))
        }
    }

    fun computeBmi(weightKg: Double, heightCm: Double?): Double? {
        if (heightCm == null || heightCm <= 0.0 || weightKg <= 0.0) return null
        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)
        return bmi.takeIf { it in 10.0..80.0 }
    }

    fun bmiCategory(bmi: Double): String = when {
        bmi < 18.5 -> "Underweight"
        bmi < 25.0 -> "Healthy"
        bmi < 30.0 -> "Overweight"
        else -> "Obese"
    }

    fun enrichMeasurement(
        m: ScaleMeasurement,
        fallbackHeightCm: Double?,
    ): ScaleMeasurement {
        val effectiveHeight = m.heightCm ?: fallbackHeightCm
        val bmi = m.bmi ?: computeBmi(m.weightKg, effectiveHeight)

        val waterMassKg = m.bodyWaterMassKg
            ?: m.bodyWaterPercent?.let { (m.weightKg * it / 100.0).takeIf { v -> v in 5.0..200.0 } }
        val waterPct = m.bodyWaterPercent
            ?: m.bodyWaterMassKg?.let { (it / m.weightKg * 100.0).takeIf { v -> v in 15.0..85.0 } }

        val muscleMassKg = m.muscleMassKg
            ?: m.musclePercent?.let { (m.weightKg * it / 100.0).takeIf { v -> v in 5.0..200.0 } }
        val musclePct = m.musclePercent
            ?: m.muscleMassKg?.let { (it / m.weightKg * 100.0).takeIf { v -> v in 10.0..85.0 } }

        val leanBodyMassKg = m.leanBodyMassKg
            ?: m.bodyFatPercent?.let { (m.weightKg * (1.0 - it / 100.0)).takeIf { v -> v in 5.0..250.0 } }

        return m.copy(
            heightCm = effectiveHeight,
            bmi = bmi,
            bodyWaterMassKg = waterMassKg,
            bodyWaterPercent = waterPct,
            muscleMassKg = muscleMassKg,
            musclePercent = musclePct,
            leanBodyMassKg = leanBodyMassKg,
        )
    }
}
