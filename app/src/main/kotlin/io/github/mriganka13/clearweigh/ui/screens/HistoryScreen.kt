package io.github.mriganka13.clearweigh.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.model.ScaleMeasurement
import io.github.mriganka13.clearweigh.model.WeightUnit
import io.github.mriganka13.clearweigh.ui.MainUiState
import io.github.mriganka13.clearweigh.ui.components.SectionHeader
import io.github.mriganka13.clearweigh.ui.components.SurfaceCard
import io.github.mriganka13.clearweigh.ui.components.SyncStatusBadge
import io.github.mriganka13.clearweigh.ui.components.WeightTrendChart
import io.github.mriganka13.clearweigh.ui.components.formatTimestamp
import java.util.Locale

private enum class HistoryRange(val label: String, val days: Long?) {
    WEEK("7D", 7),
    MONTH("30D", 30),
    QUARTER("90D", 90),
    ALL("All", null),
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    uiState: MainUiState,
    isExpanded: Boolean,
    isCompactHeight: Boolean = false,
    onSyncSingle: (ScaleMeasurement) -> Unit,
    onDeleteMeasurement: (ScaleMeasurement, Boolean) -> Unit,
    onDeleteMeasurements: (List<ScaleMeasurement>, Boolean) -> Unit,
    onExportCsv: () -> Unit,
    contentPadding: PaddingValues,
) {
    var selectedRange by remember { mutableStateOf(HistoryRange.MONTH) }
    var inspected by remember { mutableStateOf<ScaleMeasurement?>(null) }
    var selectedIds by rememberSaveable { mutableStateOf(LongArray(0)) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    val unit = uiState.preferences.weightUnit
    val filtered = remember(uiState.measurements, selectedRange) {
        val days = selectedRange.days
        if (days == null) {
            uiState.measurements
        } else {
            val cutoff = System.currentTimeMillis() - days * 86_400_000L
            uiState.measurements.filter { it.timestampEpochMillis >= cutoff }
        }
    }

    LaunchedEffect(uiState.measurements) {
        val validIds = uiState.measurements.mapTo(mutableSetOf()) { it.id }
        val pruned = selectedIds.filter { it in validIds }.toLongArray()
        if (pruned.size != selectedIds.size) {
            selectedIds = pruned
        }
    }

    val selectedSet = remember(selectedIds) { selectedIds.toSet() }
    val isSelectionMode = selectedSet.isNotEmpty()
    val filteredIds = remember(filtered) { filtered.map { it.id }.toSet() }
    val allFilteredSelected = filteredIds.isNotEmpty() && filteredIds.all { it in selectedSet }

    fun toggleSelection(id: Long) {
        val next = selectedSet.toMutableSet()
        if (!next.add(id)) next.remove(id)
        selectedIds = next.toLongArray()
    }

    BackHandler(enabled = isSelectionMode) {
        selectedIds = LongArray(0)
    }

    if (uiState.measurements.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = "No measurements recorded yet",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Weigh in using your Bluetooth scale or add a manual entry from the Weigh tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val chartSection: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HistoryRange.entries.forEach { range ->
                    FilterChip(
                        selected = range == selectedRange,
                        onClick = { selectedRange = range },
                        label = { Text(range.label) },
                    )
                }
            }
            SurfaceCard {
                Column {
                    SectionHeader(
                        title = "Weight Trend",
                        subtitle = "${filtered.size} reading${if (filtered.size == 1) "" else "s"}",
                        trailing = {
                            OutlinedButton(onClick = onExportCsv) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export CSV")
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    if (filtered.isNotEmpty()) {
                        WeightTrendChart(
                            measurements = filtered,
                            unit = unit,
                            chartHeight = when {
                                isCompactHeight -> 155.dp
                                isExpanded -> 250.dp
                                else -> 185.dp
                            },
                            showDetails = true,
                        )
                    } else {
                        Text(
                            text = "No readings in the last ${selectedRange.label}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    val selectionBar: @Composable () -> Unit = {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { selectedIds = LongArray(0) }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel selection",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = "${selectedSet.size} selected",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        selectedIds = if (allFilteredSelected) {
                            (selectedSet - filteredIds).toLongArray()
                        } else {
                            (selectedSet + filteredIds).toLongArray()
                        }
                    },
                    enabled = filteredIds.isNotEmpty(),
                ) {
                    Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (allFilteredSelected) "None" else "All")
                }
                IconButton(onClick = { showBulkDeleteDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete selected",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    val listContent: @Composable (Modifier) -> Unit = { mod ->
        LazyColumn(
            modifier = mod,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (!isExpanded) {
                item {
                    chartSection()
                    Spacer(modifier = Modifier.height(10.dp))
                    SectionHeader(
                        title = "All Readings",
                        subtitle = if (isSelectionMode) {
                            "Tap readings to select or deselect"
                        } else {
                            "Long-press a reading to select multiple"
                        },
                    )
                }
            }
            itemsIndexed(filtered, key = { _, m -> m.id }) { index, item ->
                val older = filtered.getOrNull(index + 1)
                MeasurementRow(
                    measurement = item,
                    previous = older,
                    unit = unit,
                    isSelectionMode = isSelectionMode,
                    isSelected = item.id in selectedSet,
                    onClick = {
                        if (isSelectionMode) {
                            toggleSelection(item.id)
                        } else {
                            inspected = item
                        }
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isSelectionMode) {
                            toggleSelection(item.id)
                        } else {
                            selectedIds = longArrayOf(item.id)
                        }
                    },
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isSelectionMode) {
            selectionBar()
        }
        if (isExpanded) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    chartSection()
                }
                Column(modifier = Modifier.weight(1f)) {
                    SectionHeader(
                        title = "Log (${filtered.size})",
                        subtitle = if (isSelectionMode) {
                            "Tap readings to select or deselect"
                        } else {
                            "Long-press a reading to select multiple"
                        },
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    listContent(Modifier.fillMaxSize())
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                listContent(Modifier.fillMaxSize())
            }
        }
    }

    if (showBulkDeleteDialog && selectedSet.isNotEmpty()) {
        val targets = uiState.measurements.filter { it.id in selectedSet }
        BulkDeleteConfirmationDialog(
            count = targets.size,
            onDismiss = { showBulkDeleteDialog = false },
            onConfirm = { deleteHc ->
                onDeleteMeasurements(targets, deleteHc)
                selectedIds = LongArray(0)
                showBulkDeleteDialog = false
            },
        )
    }

    inspected?.let { target ->
        MeasurementDetailDialog(
            measurement = target,
            unit = unit,
            onDismiss = { inspected = null },
            onSync = {
                onSyncSingle(target)
                inspected = null
            },
            onDelete = { deleteHc ->
                onDeleteMeasurement(target, deleteHc)
                inspected = null
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MeasurementRow(
    measurement: ScaleMeasurement,
    previous: ScaleMeasurement?,
    unit: WeightUnit,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surface
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = BodyMetricsCalculator.formatWeight(measurement.weightKg, unit),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            )
                            if (previous != null) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = BodyMetricsCalculator.formatDelta(measurement.weightKg - previous.weightKg, unit),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Text(
                            text = formatTimestamp(measurement.timestampEpochMillis) +
                                (measurement.deviceName?.let { " • $it" } ?: " • Manual"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SyncStatusBadge(status = measurement.syncStatus)
                }

                val pills = buildList {
                    measurement.bodyFatPercent?.let { add(String.format(Locale.US, "Fat %.1f%%", it)) }
                    measurement.bodyWaterPercent?.let { add(String.format(Locale.US, "Water %.1f%%", it)) }
                    measurement.muscleMassKg?.let { add("Muscle ${BodyMetricsCalculator.formatWeight(it, unit)}") }
                    measurement.bmi?.let { add(String.format(Locale.US, "BMI %.1f", it)) }
                }
                if (pills.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = pills.joinToString("  •  "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkDeleteConfirmationDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (deleteFromHealthConnect: Boolean) -> Unit,
) {
    var alsoDeleteFromHc by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $count reading${if (count == 1) "" else "s"}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "This permanently removes the selected reading${if (count == 1) "" else "s"} from Clear Weigh.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { alsoDeleteFromHc = !alsoDeleteFromHc },
                ) {
                    Checkbox(checked = alsoDeleteFromHc, onCheckedChange = { alsoDeleteFromHc = it })
                    Text("Also remove from Health Connect", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alsoDeleteFromHc) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete $count")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun MeasurementDetailDialog(
    measurement: ScaleMeasurement,
    unit: WeightUnit,
    onDismiss: () -> Unit,
    onSync: () -> Unit,
    onDelete: (deleteFromHealthConnect: Boolean) -> Unit,
) {
    var alsoDeleteFromHc by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(BodyMetricsCalculator.formatWeight(measurement.weightKg, unit)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatTimestamp(measurement.timestampEpochMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SyncStatusBadge(status = measurement.syncStatus)
                measurement.syncError?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                DetailLine("Source", measurement.deviceName ?: "Manual entry")
                measurement.protocolType?.let { DetailLine("Protocol", it.shortLabel) }
                measurement.bmi?.let { DetailLine("BMI", String.format(Locale.US, "%.1f", it)) }
                measurement.bodyFatPercent?.let { DetailLine("Body Fat", String.format(Locale.US, "%.1f%%", it)) }
                measurement.bodyWaterPercent?.let { DetailLine("Body Water", String.format(Locale.US, "%.1f%%", it)) }
                measurement.muscleMassKg?.let { DetailLine("Muscle Mass", BodyMetricsCalculator.formatWeight(it, unit)) }
                measurement.leanBodyMassKg?.let { DetailLine("Lean Mass", BodyMetricsCalculator.formatWeight(it, unit)) }
                measurement.boneMassKg?.let { DetailLine("Bone Mass", BodyMetricsCalculator.formatWeight(it, unit)) }
                measurement.bmrKcalPerDay?.let { DetailLine("BMR", String.format(Locale.US, "%.0f kcal/day", it)) }
                measurement.impedanceOhm?.let { DetailLine("Impedance", String.format(Locale.US, "%.1f Ω", it)) }
                measurement.rawHex?.let {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Raw: $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { alsoDeleteFromHc = !alsoDeleteFromHc },
                ) {
                    Checkbox(checked = alsoDeleteFromHc, onCheckedChange = { alsoDeleteFromHc = it })
                    Text("Also remove from Health Connect", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSync, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sync Now")
                    }
                    Button(
                        onClick = { onDelete(alsoDeleteFromHc) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
