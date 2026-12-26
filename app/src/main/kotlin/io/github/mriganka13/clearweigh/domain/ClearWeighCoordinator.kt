package io.github.mriganka13.clearweigh.domain

import io.github.mriganka13.clearweigh.ble.ScaleBleManager
import io.github.mriganka13.clearweigh.data.MeasurementRepository
import io.github.mriganka13.clearweigh.data.PreferencesRepository
import io.github.mriganka13.clearweigh.health.HealthConnectSyncManager
import io.github.mriganka13.clearweigh.health.HealthSyncResult
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.SyncStatus
import io.github.mriganka13.clearweigh.model.UserPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates the full pipeline:
 * BLE Scale -> Enrich metrics -> Save locally in SQLite -> Auto-sync to Health Connect.
 */
class ClearWeighCoordinator(
    private val scope: CoroutineScope,
    val bleManager: ScaleBleManager,
    val measurementRepository: MeasurementRepository,
    val preferencesRepository: PreferencesRepository,
    val healthConnectManager: HealthConnectSyncManager,
) {
    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferences(),
        )

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        scope.launch {
            measurementRepository.loadAll()
        }
        scope.launch {
            bleManager.measurements.collect { raw ->
                handleIncomingMeasurement(raw)
            }
        }
    }

    suspend fun handleIncomingMeasurement(raw: ScaleMeasurement): ScaleMeasurement {
        val prefs = preferences.value
        val enriched = BodyMetricsCalculator.enrichMeasurement(
            m = raw,
            fallbackHeightCm = if (prefs.heightConfigured) prefs.heightCm else null,
        )
        val saved = measurementRepository.upsert(enriched)

        if (prefs.autoSyncEnabled) {
            val result = syncSingleInternal(saved, prefs)
            if (result.success) {
                _messages.tryEmit(
                    "Saved ${BodyMetricsCalculator.formatWeight(saved.weightKg, prefs.weightUnit)} & synced to Health Connect",
                )
            } else {
                _messages.tryEmit(
                    "Saved locally — Health Connect sync pending (${result.errorMessage ?: "check permissions"})",
                )
            }
        } else {
            measurementRepository.updateSyncStatus(saved.id, SyncStatus.LOCAL_ONLY)
            _messages.tryEmit(
                "Saved ${BodyMetricsCalculator.formatWeight(saved.weightKg, prefs.weightUnit)} locally",
            )
        }
        return saved
    }

    suspend fun syncSingle(measurement: ScaleMeasurement): HealthSyncResult =
        syncSingleInternal(measurement, preferences.value)

    suspend fun syncAllPending(): Pair<Int, Int> {
        val prefs = preferences.value
        val pending = measurementRepository.getPendingMeasurements()
        var syncedCount = 0
        var failedCount = 0
        for (m in pending) {
            val res = syncSingleInternal(m, prefs)
            if (res.success) syncedCount += 1 else failedCount += 1
        }
        return syncedCount to failedCount
    }

    suspend fun deleteMeasurement(measurement: ScaleMeasurement, deleteFromHealthConnect: Boolean): String? =
        deleteMeasurements(listOf(measurement), deleteFromHealthConnect)

    suspend fun deleteMeasurements(
        measurements: List<ScaleMeasurement>,
        deleteFromHealthConnect: Boolean,
    ): String? {
        if (measurements.isEmpty()) return null
        val warning = if (deleteFromHealthConnect) {
            healthConnectManager.deleteMeasurements(measurements)
        } else {
            null
        }
        measurementRepository.deleteByIds(measurements.map { it.id })
        return warning
    }

    private suspend fun syncSingleInternal(
        measurement: ScaleMeasurement,
        prefs: UserPreferences,
    ): HealthSyncResult {
        val result = healthConnectManager.writeMeasurement(measurement, prefs)
        if (result.success) {
            measurementRepository.updateSyncStatus(
                id = measurement.id,
                status = SyncStatus.SYNCED,
                error = null,
                syncedAtMillis = System.currentTimeMillis(),
            )
        } else {
            measurementRepository.updateSyncStatus(
                id = measurement.id,
                status = SyncStatus.FAILED,
                error = result.errorMessage,
            )
        }
        return result
    }
}
