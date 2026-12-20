package io.github.mriganka13.clearweigh

import android.app.Application
import io.github.mriganka13.clearweigh.ble.ScaleBleManager
import io.github.mriganka13.clearweigh.data.MeasurementRepository
import io.github.mriganka13.clearweigh.data.PreferencesRepository
import io.github.mriganka13.clearweigh.domain.ClearWeighCoordinator
import io.github.mriganka13.clearweigh.health.HealthConnectSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ClearWeighApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var coordinator: ClearWeighCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        val preferencesRepository = PreferencesRepository(this)
        val measurementRepository = MeasurementRepository(this)
        val healthConnectManager = HealthConnectSyncManager(this)

        lateinit var bleManager: ScaleBleManager
        // Coordinator exposes StateFlow<UserPreferences>; lazily capture via holder to avoid cycle.
        var latestPrefs = io.github.mriganka13.clearweigh.model.UserPreferences()
        bleManager = ScaleBleManager(
            context = this,
            preferencesProvider = { latestPrefs },
        )
        coordinator = ClearWeighCoordinator(
            scope = appScope,
            bleManager = bleManager,
            measurementRepository = measurementRepository,
            preferencesRepository = preferencesRepository,
            healthConnectManager = healthConnectManager,
        )
        // Keep synchronous provider updated with latest DataStore snapshot.
        appScope.launch {
            coordinator.preferences.collect { latestPrefs = it }
        }
    }
}
