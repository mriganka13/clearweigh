package io.github.mriganka13.clearweigh.ble.protocols

/**
 * Body composition estimates for QN-Scale / Yolanda-based scales from weight + impedance + profile.
 *
 * Coefficients follow the MIT-licensed `renpho-escs20m/body_metrics.py` module:
 * https://github.com/ronnnnnnnnnnnnn/renpho-escs20m (Copyright (c) 2026 Ron).
 * These are approximations of the vendor algorithm, not its proprietary implementation.
 */
data class QnBodyMetrics(
    val bmi: Double,
    val bodyFatPercent: Double,
    val bodyWaterPercent: Double,
    val bodyWaterMassKg: Double,
    val skeletalMusclePercent: Double,
    val skeletalMuscleMassKg: Double,
    val boneMassKg: Double,
    val leanBodyMassKg: Double,
    val bmrKcalPerDay: Double,
)

object QnBodyComposition {
    fun compute(
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        isMale: Boolean,
        resistanceOhm: Int,
    ): QnBodyMetrics? {
        if (weightKg !in 5.0..350.0 ||
            heightCm !in 80.0..250.0 ||
            ageYears !in 10..110 ||
            resistanceOhm !in 150..1200
        ) {
            return null
        }

        val heightM = heightCm / 100.0
        val bmi = weightKg / (heightM * heightM)

        val bodyFat = (if (isMale) {
            1.524 * bmi + 0.103 * ageYears - 21.992 - 500.0 / resistanceOhm
        } else {
            1.545 * bmi + 0.097 * ageYears - 12.689 - 500.0 / resistanceOhm
        }).coerceIn(1.0, 60.0)

        val waterPct = (if (isMale) {
            72.202 - 0.72223 * bodyFat
        } else {
            68.651 - 0.68725 * bodyFat
        }).coerceIn(20.0, 80.0)

        val skelMusclePct = (if (isMale) {
            64.713 - 0.65508 * bodyFat
        } else {
            58.390 - 0.58654 * bodyFat
        }).coerceIn(17.5, 70.0)

        val softLeanPct = (if (isMale) {
            94.992 - 0.94969 * bodyFat
        } else {
            93.988 - 0.93960 * bodyFat
        }).coerceIn(0.0, 100.0)

        val softLeanKg = (weightKg * softLeanPct / 100.0).coerceIn(3.75, 110.0)
        val fatKg = weightKg * bodyFat / 100.0
        val boneKg = (weightKg - softLeanKg - fatKg).coerceIn(1.0, 7.0)

        val bmr = (if (isMale) {
            372.7023 + 430.9015 * boneKg
        } else {
            370.5818 + 359.6167 * boneKg
        }).coerceIn(900.0, 2500.0)

        val leanKg = (weightKg - fatKg).coerceIn(5.0, 250.0)

        return QnBodyMetrics(
            bmi = bmi,
            bodyFatPercent = bodyFat,
            bodyWaterPercent = waterPct,
            bodyWaterMassKg = weightKg * waterPct / 100.0,
            skeletalMusclePercent = skelMusclePct,
            skeletalMuscleMassKg = weightKg * skelMusclePct / 100.0,
            boneMassKg = boneKg,
            leanBodyMassKg = leanKg,
            bmrKcalPerDay = bmr,
        )
    }
}
