package io.github.mriganka13.clearweigh.ui

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.WeightRecord
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mriganka13.clearweigh.ble.BleStatus
import io.github.mriganka13.clearweigh.ble.ScaleMeasurementAssembler
import io.github.mriganka13.clearweigh.domain.ClearWeighCoordinator
import io.github.mriganka13.clearweigh.domain.CsvExporter
import io.github.mriganka13.clearweigh.health.HealthConnectAvailability
import io.github.mriganka13.clearweigh.health.HealthConnectWeightPreview
import io.github.mriganka13.clearweigh.model.BleDiagnosticSnapshot
import io.github.mriganka13.clearweigh.model.DiscoveredScale
import io.github.mriganka13.clearweigh.model.MeasurementSource
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.SyncStatus
import io.github.mriganka13.clearweigh.model.UserPreferences
import io.github.mriganka13.clearweigh.model.WeightUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

data class MainUiState(
    val measurements: List<ScaleMeasurement> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val bleStatus: BleStatus = BleStatus(),
    val discoveredDevices: List<DiscoveredScale> = emptyList(),
    val diagnostics: BleDiagnosticSnapshot = BleDiagnosticSnapshot(),
    val healthAvailability: HealthConnectAvailability = HealthConnectAvailability.NotSupported,
    val grantedHealthPermissions: Set<String> = emptySet(),
    val healthConnectWeights: List<HealthConnectWeightPreview> = emptyList(),
    val consecutivePermissionCancels: Int = 0,
    val isSyncing: Boolean = false,
) {
    val hasHealthWriteWeightPermission: Boolean
        get() = HealthPermission.getWritePermission(WeightRecord::class) in grantedHealthPermissions

    val pendingSyncCount: Int
        get() = measurements.count { it.syncStatus == SyncStatus.PENDING || it.syncStatus == SyncStatus.FAILED }
}

private data class HealthUiState(
    val availability: HealthConnectAvailability = HealthConnectAvailability.NotSupported,
    val grantedPermissions: Set<String> = emptySet(),
    val recentWeights: List<HealthConnectWeightPreview> = emptyList(),
    val consecutivePermissionCancels: Int = 0,
    val isSyncing: Boolean = false,
)

class MainViewModel(
    private val coordinator: ClearWeighCoordinator,
) : ViewModel() {
    private val healthState = MutableStateFlow(HealthUiState())
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val allHealthPermissions: Set<String>
        get() = coordinator.healthConnectManager.allRequestedPermissions

    val uiState: StateFlow<MainUiState> = combine(
        coordinator.measurementRepository.measurements,
        coordinator.preferences,
        coordinator.bleManager.status,
        coordinator.bleManager.discoveredDevices,
        coordinator.bleManager.diagnostics,
    ) { measurements, prefs, ble, devices, diag ->
        MainUiState(
            measurements = measurements,
            preferences = prefs,
            bleStatus = ble,
            discoveredDevices = devices,
            diagnostics = diag,
        )
    }.combine(healthState) { base, hc ->
        base.copy(
            healthAvailability = hc.availability,
            grantedHealthPermissions = hc.grantedPermissions,
            healthConnectWeights = hc.recentWeights,
            consecutivePermissionCancels = hc.consecutivePermissionCancels,
            isSyncing = hc.isSyncing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(),
    )

    init {
        refreshHealthConnect()
        viewModelScope.launch {
            coordinator.messages.collect { msg ->
                _events.tryEmit(msg)
                refreshHealthConnect()
            }
        }
    }

    fun refreshHealthConnect(forceReadPreviews: Boolean = false) {
        viewModelScope.launch {
            val availability = coordinator.healthConnectManager.checkAvailability()
            val granted = if (availability == HealthConnectAvailability.Available) {
                coordinator.healthConnectManager.getGrantedPermissions()
            } else {
                emptySet()
            }
            val shouldRead = availability == HealthConnectAvailability.Available &&
                (coordinator.preferences.value.autoSyncEnabled || forceReadPreviews)
            val previews = if (shouldRead) {
                coordinator.healthConnectManager.readRecentWeights()
            } else if (!coordinator.preferences.value.autoSyncEnabled) {
                emptyList()
            } else {
                healthState.value.recentWeights
            }
            healthState.update { current ->
                val resetCancels = granted.containsAll(allHealthPermissions) ||
                    granted.size > current.grantedPermissions.size
                current.copy(
                    availability = availability,
                    grantedPermissions = granted,
                    recentWeights = previews,
                    consecutivePermissionCancels = if (resetCancels) 0 else current.consecutivePermissionCancels,
                )
            }
        }
    }

    fun recordHealthPermissionResult(granted: Set<String>, previousGranted: Set<String>) {
        var cancelsAfter = 0
        healthState.update { current ->
            val updatedCancels = when {
                granted.containsAll(allHealthPermissions) || granted.size > previousGranted.size -> 0
                granted == previousGranted -> current.consecutivePermissionCancels + 1
                else -> current.consecutivePermissionCancels
            }
            cancelsAfter = updatedCancels
            current.copy(
                grantedPermissions = granted,
                consecutivePermissionCancels = updatedCancels,
            )
        }
        refreshHealthConnect()
        when {
            granted.containsAll(allHealthPermissions) || granted.size > previousGranted.size ->
                notify("Health Connect permissions updated")
            cancelsAfter >= 2 ->
                notify("Permissions cancelled twice — tap Manage access to enable in Health Connect settings")
            granted == previousGranted && !granted.containsAll(allHealthPermissions) ->
                notify("Health Connect permission request cancelled")
        }
    }

    fun resetPermissionCancelCount() {
        healthState.update { it.copy(consecutivePermissionCancels = 0) }
    }

    fun notify(message: String) {
        _events.tryEmit(message)
    }

    fun startDiscoveryScan() {
        coordinator.bleManager.startDiscoveryScan()
    }

    fun connectAndWeigh() {
        coordinator.bleManager.connectAndWeigh()
    }

    fun stopBle() {
        coordinator.bleManager.stop()
    }

    fun pairAndConnect(device: DiscoveredScale) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setPairedScale(
                address = device.address,
                name = device.name,
                protocol = device.detectedProtocol,
            )
        }
        coordinator.bleManager.connectToDevice(device.address, device.name, inspectMode = false)
    }

    fun inspectDevice(device: DiscoveredScale) {
        coordinator.bleManager.connectToDevice(device.address, device.name, inspectMode = true)
    }

    fun inspectPairedScale() {
        val prefs = coordinator.preferences.value
        val addr = prefs.pairedScaleAddress ?: return
        coordinator.bleManager.connectToDevice(addr, prefs.pairedScaleName, inspectMode = true)
    }

    fun forgetPairedScale() {
        viewModelScope.launch {
            coordinator.bleManager.stop()
            coordinator.preferencesRepository.clearPairedScale()
            _events.tryEmit("Paired scale removed")
        }
    }

    fun clearDiagnostics() {
        coordinator.bleManager.clearDiagnostics()
    }

    fun addManualEntry(weightKg: Double, bodyFatPercent: Double?) {
        viewModelScope.launch {
            val now = Instant.now()
            val offset = ZoneId.systemDefault().rules.getOffset(now).totalSeconds
            val measurement = ScaleMeasurement(
                clientKey = ScaleMeasurementAssembler.buildClientKey("manual", now.toEpochMilli(), weightKg),
                timestampEpochMillis = now.toEpochMilli(),
                zoneOffsetSeconds = offset,
                weightKg = weightKg,
                bodyFatPercent = bodyFatPercent,
                source = MeasurementSource.MANUAL,
                deviceName = "Manual Entry",
            )
            coordinator.handleIncomingMeasurement(measurement)
        }
    }

    fun syncSingle(measurement: ScaleMeasurement) {
        viewModelScope.launch {
            healthState.update { it.copy(isSyncing = true) }
            val result = coordinator.syncSingle(measurement)
            healthState.update { it.copy(isSyncing = false) }
            if (result.success) {
                _events.tryEmit("Synced ${result.recordsWritten} metric(s) to Health Connect")
                refreshHealthConnect()
            } else {
                _events.tryEmit(result.errorMessage ?: "Sync failed")
            }
        }
    }

    fun syncAllPending() {
        viewModelScope.launch {
            healthState.update { it.copy(isSyncing = true) }
            val (synced, failed) = coordinator.syncAllPending()
            healthState.update { it.copy(isSyncing = false) }
            _events.tryEmit(
                when {
                    synced == 0 && failed == 0 -> "No pending measurements to sync"
                    failed == 0 -> "Synced $synced reading(s) to Health Connect"
                    else -> "Synced $synced, failed $failed — check Health Connect permissions"
                },
            )
            refreshHealthConnect()
        }
    }

    fun deleteMeasurement(measurement: ScaleMeasurement, deleteFromHealthConnect: Boolean) {
        deleteMeasurements(listOf(measurement), deleteFromHealthConnect)
    }

    fun deleteMeasurements(measurements: List<ScaleMeasurement>, deleteFromHealthConnect: Boolean) {
        if (measurements.isEmpty()) return
        viewModelScope.launch {
            val warning = coordinator.deleteMeasurements(measurements, deleteFromHealthConnect)
            val baseMsg = if (measurements.size == 1) {
                "Measurement deleted"
            } else {
                "Deleted ${measurements.size} measurements"
            }
            _events.tryEmit(if (warning != null) "$baseMsg — $warning" else baseMsg)
            refreshHealthConnect()
        }
    }

    fun suggestedCsvFileName(): String = CsvExporter.suggestedFileName()

    fun exportMeasurementsCsv(openStream: () -> OutputStream?) {
        val snapshot = coordinator.measurementRepository.measurements.value
        if (snapshot.isEmpty()) {
            _events.tryEmit("No measurements to export")
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = CsvExporter.export(snapshot)
                    val stream = openStream() ?: error("Could not open destination file")
                    stream.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                }
            }
            if (result.isSuccess) {
                _events.tryEmit("Exported ${snapshot.size} reading(s) to CSV")
            } else {
                _events.tryEmit(result.exceptionOrNull()?.message ?: "CSV export failed")
            }
        }
    }

    fun setWeightUnit(unit: WeightUnit) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setWeightUnit(unit)
        }
    }

    fun saveProfile(heightCm: Double, ageYears: Int, isMale: Boolean, slot: Int) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setProfile(heightCm, ageYears, isMale, slot)
        }
    }

    fun setAutoSync(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setAutoSync(enabled)
        }
    }

    fun setSyncBodyComposition(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setSyncBodyComposition(enabled)
        }
    }

    fun setSyncHeight(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.preferencesRepository.setSyncHeight(enabled)
        }
    }

    fun healthConnectSettingsIntent() = coordinator.healthConnectManager.buildSettingsIntent()
    fun healthConnectPlayStoreIntent() = coordinator.healthConnectManager.buildPlayStoreIntent()

    class Factory(private val coordinator: ClearWeighCoordinator) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MainViewModel(coordinator) as T
    }
}
