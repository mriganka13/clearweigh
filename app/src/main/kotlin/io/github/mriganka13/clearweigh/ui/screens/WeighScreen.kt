package io.github.mriganka13.clearweigh.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MonitorWeight
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mriganka13.clearweigh.ble.BleConnectionState
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.WeightUnit
import io.github.mriganka13.clearweigh.ui.MainUiState
import io.github.mriganka13.clearweigh.ui.components.MetricTile
import io.github.mriganka13.clearweigh.ui.components.SectionHeader
import io.github.mriganka13.clearweigh.ui.components.SurfaceCard
import io.github.mriganka13.clearweigh.ui.components.SyncStatusBadge
import io.github.mriganka13.clearweigh.ui.components.WeightTrendChart
import io.github.mriganka13.clearweigh.ui.components.formatTimestamp
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeighScreen(
    uiState: MainUiState,
    isExpanded: Boolean,
    onConnectAndWeigh: () -> Unit,
    onStopBle: () -> Unit,
    onOpenScaleTab: () -> Unit,
    onOpenSyncTab: () -> Unit,
    onSyncAllPending: () -> Unit,
    onAddManualEntry: (weightKg: Double, bodyFatPct: Double?) -> Unit,
    contentPadding: PaddingValues,
) {
    var showManualDialog by remember { mutableStateOf(false) }

    val latest = uiState.measurements.firstOrNull()
    val previous = uiState.measurements.getOrNull(1)
    val unit = uiState.preferences.weightUnit
    val pendingCount = uiState.pendingSyncCount

    val leftColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            WeighHeroCard(
                uiState = uiState,
                latest = latest,
                previous = previous,
                onConnectAndWeigh = onConnectAndWeigh,
                onStopBle = onStopBle,
                onOpenScaleTab = onOpenScaleTab,
                onManualEntryClick = { showManualDialog = true },
            )

            // Quick Health Connect sync bar
            SurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Health (Health Connect)",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        val desc = when {
                            !uiState.hasHealthWriteWeightPermission -> "Grant permission to sync weigh-ins"
                            pendingCount > 0 -> "$pendingCount reading${if (pendingCount == 1) "" else "s"} waiting to sync"
                            else -> "All readings synced to Health Connect"
                        }
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    if (uiState.hasHealthWriteWeightPermission && pendingCount > 0) {
                        FilledTonalButton(onClick = onSyncAllPending, enabled = !uiState.isSyncing) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (uiState.isSyncing) "Syncing…" else "Sync")
                        }
                    } else {
                        OutlinedButton(onClick = onOpenSyncTab) {
                            Text(if (uiState.hasHealthWriteWeightPermission) "Status" else "Set up")
                        }
                    }
                }
            }
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SectionHeader(
                title = "Body Composition",
                subtitle = latest?.let { "From ${it.deviceName ?: "Manual entry"} • ${formatTimestamp(it.timestampEpochMillis)}" }
                    ?: "Step on your scale to populate metrics",
            )

            val bmi = latest?.bmi
            val fat = latest?.bodyFatPercent
            val waterPct = latest?.bodyWaterPercent
            val waterKg = latest?.bodyWaterMassKg
            val muscleKg = latest?.muscleMassKg
            val musclePct = latest?.musclePercent
            val boneKg = latest?.boneMassKg
            val leanKg = latest?.leanBodyMassKg
            val bmr = latest?.bmrKcalPerDay

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricTile(
                    label = "BMI",
                    value = bmi?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                    sublabel = bmi?.let { BodyMetricsCalculator.bmiCategory(it) }
                        ?: if (!uiState.preferences.heightConfigured) "Set height in Scale tab" else null,
                    icon = Icons.Rounded.Speed,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Body Fat",
                    value = fat?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—",
                    sublabel = leanKg?.let { "Lean: ${BodyMetricsCalculator.formatWeight(it, unit)}" },
                    icon = Icons.Rounded.Opacity,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricTile(
                    label = "Body Water",
                    value = when {
                        waterPct != null -> String.format(Locale.US, "%.1f%%", waterPct)
                        waterKg != null -> BodyMetricsCalculator.formatWeight(waterKg, unit)
                        else -> "—"
                    },
                    sublabel = if (waterPct != null && waterKg != null) {
                        BodyMetricsCalculator.formatWeight(waterKg, unit)
                    } else null,
                    icon = Icons.Rounded.WaterDrop,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "Muscle",
                    value = when {
                        muscleKg != null -> BodyMetricsCalculator.formatWeight(muscleKg, unit)
                        musclePct != null -> String.format(Locale.US, "%.1f%%", musclePct)
                        else -> "—"
                    },
                    sublabel = if (muscleKg != null && musclePct != null) {
                        String.format(Locale.US, "%.1f%%", musclePct)
                    } else null,
                    icon = Icons.Rounded.FitnessCenter,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricTile(
                    label = "Bone Mass",
                    value = boneKg?.let { BodyMetricsCalculator.formatWeight(it, unit) } ?: "—",
                    sublabel = latest?.impedanceOhm?.let { String.format(Locale.US, "%.0f Ω", it) },
                    icon = Icons.Rounded.Bolt,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    label = "BMR",
                    value = bmr?.let { String.format(Locale.US, "%.0f kcal", it) } ?: "—",
                    sublabel = "Resting / day",
                    icon = Icons.Rounded.LocalFireDepartment,
                    modifier = Modifier.weight(1f),
                )
            }

            if (uiState.measurements.size >= 2) {
                SurfaceCard {
                    Column {
                        SectionHeader(
                            title = "Recent Trend",
                            subtitle = "Last ${uiState.measurements.take(14).size} weigh-ins",
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        WeightTrendChart(
                            measurements = uiState.measurements.take(14),
                            unit = unit,
                            chartHeight = 130.dp,
                            showDetails = false,
                        )
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (isExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(modifier = Modifier.weight(0.95f)) { leftColumn() }
                Box(modifier = Modifier.weight(1.05f)) { rightColumn() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                leftColumn()
                rightColumn()
            }
        }
    }

    if (showManualDialog) {
        ManualWeightDialog(
            unit = unit,
            onDismiss = { showManualDialog = false },
            onSave = { kg, fat ->
                onAddManualEntry(kg, fat)
                showManualDialog = false
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeighHeroCard(
    uiState: MainUiState,
    latest: ScaleMeasurement?,
    previous: ScaleMeasurement?,
    onConnectAndWeigh: () -> Unit,
    onStopBle: () -> Unit,
    onOpenScaleTab: () -> Unit,
    onManualEntryClick: () -> Unit,
) {
    val ble = uiState.bleStatus
    val isActive = ble.state in setOf(
        BleConnectionState.SCANNING,
        BleConnectionState.CONNECTING,
        BleConnectionState.DISCOVERING,
        BleConnectionState.SUBSCRIBING,
        BleConnectionState.WAITING_FOR_MEASUREMENT,
    )
    val unit = uiState.preferences.weightUnit
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    val heroGradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.tertiary,
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(heroGradient)
            .padding(22.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val statusIcon = when {
                            ble.state == BleConnectionState.WAITING_FOR_MEASUREMENT -> Icons.Rounded.BluetoothConnected
                            isActive -> Icons.AutoMirrored.Rounded.BluetoothSearching
                            else -> Icons.Rounded.Bluetooth
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .size(15.dp)
                                .alpha(if (isActive) pulseAlpha else 1f),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = ble.state.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                if (latest != null) {
                    SyncStatusBadge(status = latest.syncStatus)
                }
            }

            // Big readout
            Column {
                val displayKg = ble.livePreviewWeightKg ?: latest?.weightKg
                if (displayKg != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = BodyMetricsCalculator.formatWeight(displayKg, unit, includeUnit = false),
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        if (unit != WeightUnit.ST_LB) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = unit.shortLabel,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f),
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                    if (ble.livePreviewWeightKg != null) {
                        Text(
                            text = "Live reading — hold still…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                        )
                    } else if (previous != null && latest != null) {
                        val delta = BodyMetricsCalculator.formatDelta(latest.weightKg - previous.weightKg, unit)
                        Text(
                            text = "$delta since ${formatTimestamp(previous.timestampEpochMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MonitorWeight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "No weigh-in yet",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = ble.statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isActive) {
                    Button(
                        onClick = onStopBle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onPrimary,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop")
                    }
                } else {
                    Button(
                        onClick = if (uiState.preferences.pairedScaleAddress != null) onConnectAndWeigh else onOpenScaleTab,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.onPrimary,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (uiState.preferences.pairedScaleAddress != null) {
                                "Connect & Weigh"
                            } else {
                                "Pair Scale"
                            },
                        )
                    }
                }

                OutlinedButton(
                    onClick = onManualEntryClick,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f),
                    ),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Manual")
                }
            }

            if (uiState.preferences.pairedScaleName != null || uiState.preferences.pairedScaleAddress != null) {
                Text(
                    text = "Paired: ${uiState.preferences.pairedScaleName ?: uiState.preferences.pairedScaleAddress}" +
                        (uiState.preferences.pairedProtocol?.let { " • ${it.shortLabel}" }.orEmpty()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                )
            }
        }
    }
}

@Composable
private fun ManualWeightDialog(
    unit: WeightUnit,
    onDismiss: () -> Unit,
    onSave: (weightKg: Double, bodyFatPct: Double?) -> Unit,
) {
    val label = if (unit == WeightUnit.KG) "Weight (kg)" else "Weight (lb)"
    var weightText by remember { mutableStateOf("") }
    var fatText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Manual Weigh-In") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = {
                        weightText = it
                        error = null
                    },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fatText,
                    onValueChange = { fatText = it },
                    label = { Text("Body fat % (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = weightText.trim().toDoubleOrNull()
                    if (value == null || value <= 0.0) {
                        error = "Enter a valid weight."
                        return@Button
                    }
                    val kg = if (unit == WeightUnit.KG) value else BodyMetricsCalculator.lbToKg(value)
                    if (kg !in 5.0..350.0) {
                        error = "Weight must be between 5 kg and 350 kg."
                        return@Button
                    }
                    val fat = fatText.trim().toDoubleOrNull()?.takeIf { it in 1.0..80.0 }
                    onSave(kg, fat)
                },
            ) {
                Text("Save & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
