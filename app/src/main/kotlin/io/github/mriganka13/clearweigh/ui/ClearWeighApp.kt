package io.github.mriganka13.clearweigh.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mriganka13.clearweigh.ble.BlePermissions
import io.github.mriganka13.clearweigh.ui.screens.HistoryScreen
import io.github.mriganka13.clearweigh.ui.screens.ScaleScreen
import io.github.mriganka13.clearweigh.ui.screens.SyncScreen
import io.github.mriganka13.clearweigh.ui.screens.WeighScreen

enum class AppDestination(val label: String, val icon: ImageVector, val title: String) {
    WEIGH("Weigh", Icons.Rounded.MonitorWeight, "Clear Weigh"),
    HISTORY("History", Icons.Rounded.History, "History"),
    SYNC("Sync", Icons.Rounded.HealthAndSafety, "Google Health Sync"),
    SCALE("Scale", Icons.Rounded.Bluetooth, "Scale & Diagnostics"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearWeighApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentDest by rememberSaveable { mutableStateOf(AppDestination.WEIGH) }
    var pendingBleAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var previousGrantedHealth by remember { mutableStateOf<Set<String>>(emptySet()) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.values.all { it }) {
            pendingBleAction?.invoke()
            pendingBleAction = null
        } else {
            pendingBleAction = null
            viewModel.notify("Bluetooth permission is needed to connect to your scale")
        }
    }

    val healthPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) { granted ->
        viewModel.recordHealthPermissionResult(granted, previousGrantedHealth)
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            viewModel.exportMeasurementsCsv {
                context.contentResolver.openOutputStream(uri)
            }
        }
    }

    fun runWithBlePermission(action: () -> Unit) {
        if (BlePermissions.hasAll(context)) {
            action()
        } else {
            pendingBleAction = action
            blePermissionLauncher.launch(BlePermissions.requiredPermissions())
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Unfolded foldables, tablets, and landscape phones (>= 700dp wide) get a
        // NavigationRail + two-pane layout; portrait phones get a bottom NavigationBar.
        val isExpanded = maxWidth >= 700.dp
        val isCompactHeight = maxHeight < 520.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isExpanded) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    windowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Vertical + WindowInsetsSides.Start,
                    ),
                ) {
                    AppDestination.entries.forEach { dest ->
                        NavigationRailItem(
                            selected = dest == currentDest,
                            onClick = { currentDest = dest },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                contentWindowInsets = if (isExpanded) {
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Vertical + WindowInsetsSides.End,
                    )
                } else {
                    WindowInsets.safeDrawing
                },
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    CenterAlignedTopAppBar(
                        title = { Text(currentDest.title) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                    )
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            AppDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = dest == currentDest,
                                    onClick = { currentDest = dest },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                )
                            }
                        }
                    }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding: PaddingValues ->
                Box(modifier = Modifier.fillMaxSize()) {
                    when (currentDest) {
                        AppDestination.WEIGH -> WeighScreen(
                            uiState = uiState,
                            isExpanded = isExpanded,
                            onConnectAndWeigh = {
                                runWithBlePermission { viewModel.connectAndWeigh() }
                            },
                            onStopBle = { viewModel.stopBle() },
                            onOpenScaleTab = { currentDest = AppDestination.SCALE },
                            onOpenSyncTab = { currentDest = AppDestination.SYNC },
                            onSyncAllPending = { viewModel.syncAllPending() },
                            onAddManualEntry = { kg, fat -> viewModel.addManualEntry(kg, fat) },
                            contentPadding = innerPadding,
                        )
                        AppDestination.HISTORY -> HistoryScreen(
                            uiState = uiState,
                            isExpanded = isExpanded,
                            isCompactHeight = isCompactHeight,
                            onSyncSingle = { viewModel.syncSingle(it) },
                            onDeleteMeasurement = { m, deleteHc -> viewModel.deleteMeasurement(m, deleteHc) },
                            onDeleteMeasurements = { list, deleteHc -> viewModel.deleteMeasurements(list, deleteHc) },
                            onExportCsv = {
                                exportCsvLauncher.launch(viewModel.suggestedCsvFileName())
                            },
                            contentPadding = innerPadding,
                        )
                        AppDestination.SYNC -> SyncScreen(
                            uiState = uiState,
                            isExpanded = isExpanded,
                            onRequestHealthPermissions = {
                                previousGrantedHealth = uiState.grantedHealthPermissions
                                runCatching {
                                    healthPermissionLauncher.launch(viewModel.allHealthPermissions)
                                }.onFailure {
                                    viewModel.notify("Could not open Health Connect permissions screen")
                                }
                            },
                            onOpenHealthConnectSettings = {
                                viewModel.resetPermissionCancelCount()
                                runCatching {
                                    context.startActivity(viewModel.healthConnectSettingsIntent())
                                }.onFailure {
                                    viewModel.notify("Open Settings > Health Connect")
                                }
                            },
                            onInstallOrUpdateHealthConnect = {
                                runCatching {
                                    context.startActivity(viewModel.healthConnectPlayStoreIntent())
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"),
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }.onFailure {
                                        viewModel.notify("Install or update Health Connect from the Play Store")
                                    }
                                }
                            },
                            onRefreshHealthStatus = { viewModel.refreshHealthConnect() },
                            onReloadHealthPreviews = { viewModel.refreshHealthConnect(forceReadPreviews = true) },
                            onSyncAllPending = { viewModel.syncAllPending() },
                            onToggleAutoSync = { viewModel.setAutoSync(it) },
                            onToggleSyncBodyComp = { viewModel.setSyncBodyComposition(it) },
                            onToggleSyncHeight = { viewModel.setSyncHeight(it) },
                            contentPadding = innerPadding,
                        )
                        AppDestination.SCALE -> ScaleScreen(
                            uiState = uiState,
                            isExpanded = isExpanded,
                            onStartScan = {
                                runWithBlePermission { viewModel.startDiscoveryScan() }
                            },
                            onStopBle = { viewModel.stopBle() },
                            onPairAndConnect = { dev ->
                                runWithBlePermission { viewModel.pairAndConnect(dev) }
                            },
                            onInspectDevice = { dev ->
                                runWithBlePermission { viewModel.inspectDevice(dev) }
                            },
                            onInspectPaired = {
                                runWithBlePermission { viewModel.inspectPairedScale() }
                            },
                            onForgetPaired = { viewModel.forgetPairedScale() },
                            onClearDiagnostics = { viewModel.clearDiagnostics() },
                            onSetUnit = { viewModel.setWeightUnit(it) },
                            onSaveProfile = { h, a, m, s -> viewModel.saveProfile(h, a, m, s) },
                            onNotify = { viewModel.notify(it) },
                            contentPadding = innerPadding,
                        )
                    }
                }
            }
        }
    }
}
