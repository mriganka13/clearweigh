package io.github.mriganka13.clearweigh.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.WeightRecord
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.health.HealthConnectAvailability
import io.github.mriganka13.clearweigh.health.resolveSourceApp
import io.github.mriganka13.clearweigh.ui.MainUiState
import io.github.mriganka13.clearweigh.ui.components.SectionHeader
import io.github.mriganka13.clearweigh.ui.components.SurfaceCard
import io.github.mriganka13.clearweigh.ui.components.formatTimestamp
import io.github.mriganka13.clearweigh.ui.theme.StatusSynced

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SyncScreen(
    uiState: MainUiState,
    isExpanded: Boolean,
    onRequestHealthPermissions: () -> Unit,
    onOpenHealthConnectSettings: () -> Unit,
    onInstallOrUpdateHealthConnect: () -> Unit,
    onRefreshHealthStatus: () -> Unit,
    onReloadHealthPreviews: () -> Unit,
    onSyncAllPending: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onToggleSyncBodyComp: (Boolean) -> Unit,
    onToggleSyncHeight: (Boolean) -> Unit,
    contentPadding: PaddingValues,
) {
    val prefs = uiState.preferences
    val granted = uiState.grantedHealthPermissions

    val leftColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SurfaceCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.HealthAndSafety,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Google Health Sync",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            val availabilityText = when (uiState.healthAvailability) {
                                HealthConnectAvailability.Available -> "Health Connect ready on this device"
                                HealthConnectAvailability.UpdateRequired -> "Health Connect update required"
                                HealthConnectAvailability.NotSupported -> "Health Connect unavailable on this device"
                            }
                            Text(
                                text = availabilityText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                    Text(
                        text = "Android apps share body metrics with Google Health (formerly Fitbit), MyFitnessPal, and other health apps through Android Health Connect. Readings written here flow directly into Google Health once linked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (uiState.healthAvailability) {
                            HealthConnectAvailability.Available -> {
                                Button(onClick = onRequestHealthPermissions) {
                                    Text(if (uiState.hasHealthWriteWeightPermission) "Update permissions" else "Choose data to share")
                                }
                                OutlinedButton(onClick = onOpenHealthConnectSettings) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Manage access")
                                }
                            }
                            HealthConnectAvailability.UpdateRequired -> {
                                Button(onClick = onInstallOrUpdateHealthConnect) {
                                    Text("Update Health Connect")
                                }
                            }
                            HealthConnectAvailability.NotSupported -> Unit
                        }
                    }
                }
            }

            if (uiState.consecutivePermissionCancels >= 2 && !uiState.hasHealthWriteWeightPermission) {
                SurfaceCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Re-enable in Health Connect",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "Permissions were cancelled twice in a row. Open Health Connect settings to enable Clear Weigh manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Button(onClick = onOpenHealthConnectSettings) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Manage access")
                        }
                    }
                }
            }

            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Permissions Checklist",
                        trailing = {
                            OutlinedButton(onClick = onRefreshHealthStatus) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Refresh")
                            }
                        },
                    )
                    PermissionRow("Write Weight (required)", HealthPermission.getWritePermission(WeightRecord::class) in granted)
                    PermissionRow("Read Weight (verification)", HealthPermission.getReadPermission(WeightRecord::class) in granted)
                    PermissionRow("Write Body Fat %", HealthPermission.getWritePermission(BodyFatRecord::class) in granted)
                    PermissionRow("Write Body Water Mass", HealthPermission.getWritePermission(BodyWaterMassRecord::class) in granted)
                    PermissionRow("Write Lean Body Mass", HealthPermission.getWritePermission(LeanBodyMassRecord::class) in granted)
                    PermissionRow("Write Bone Mass", HealthPermission.getWritePermission(BoneMassRecord::class) in granted)
                    PermissionRow("Write Basal Metabolic Rate", HealthPermission.getWritePermission(BasalMetabolicRateRecord::class) in granted)
                    PermissionRow("Write Height (optional)", HealthPermission.getWritePermission(HeightRecord::class) in granted)
                }
            }
        }
    }

    val rightColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Sync Controls",
                        subtitle = "${uiState.pendingSyncCount} pending • ${uiState.measurements.count() - uiState.pendingSyncCount} synced or local",
                    )
                    Button(
                        onClick = onSyncAllPending,
                        enabled = !uiState.isSyncing && uiState.hasHealthWriteWeightPermission && uiState.pendingSyncCount > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            when {
                                uiState.isSyncing -> "Syncing to Health Connect…"
                                uiState.pendingSyncCount > 0 -> "Sync ${uiState.pendingSyncCount} Pending Reading${if (uiState.pendingSyncCount == 1) "" else "s"}"
                                else -> "Everything Synced"
                            },
                        )
                    }
                    HorizontalDivider()
                    ToggleRow(
                        title = "Sync with Health Connect",
                        subtitle = "Automatically sync weigh-ins and refresh recent entries. Turn off to pause syncing.",
                        checked = prefs.autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync,
                    )
                    ToggleRow(
                        title = "Sync body composition metrics",
                        subtitle = "Body fat, water mass, lean mass, bone mass, and BMR",
                        checked = prefs.syncBodyComposition,
                        onCheckedChange = onToggleSyncBodyComp,
                    )
                    ToggleRow(
                        title = "Sync height from profile",
                        subtitle = "Only enabled if you want Clear Weigh to write height records",
                        checked = prefs.syncHeight,
                        onCheckedChange = onToggleSyncHeight,
                    )
                }
            }

            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Link Google Health",
                        subtitle = "One-time setup on your Pixel Fold",
                    )
                    Text(
                        text = "1. Grant Health Connect permissions above.\n" +
                            "2. Open Health Connect Settings → App permissions → Google Health (or Fitbit) and allow it to read Body Measurement data.\n" +
                            "3. Future weigh-ins from Clear Weigh appear automatically across Google Health and connected apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Recent in Health Connect",
                        subtitle = "Read back to confirm sync",
                        trailing = {
                            FilledTonalButton(onClick = onReloadHealthPreviews) {
                                Text("Reload")
                            }
                        },
                    )
                    if (uiState.healthConnectWeights.isEmpty()) {
                        Text(
                            text = when {
                                HealthPermission.getReadPermission(WeightRecord::class) !in granted ->
                                    "Grant Read Weight permission to preview entries stored in Health Connect."
                                !prefs.autoSyncEnabled ->
                                    "Sync is paused — turn on Sync with Health Connect above (or tap Reload) to preview recent entries."
                                else ->
                                    "No weight records found in the past 30 days."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        uiState.healthConnectWeights.take(6).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = BodyMetricsCalculator.formatWeight(row.weightKg, prefs.weightUnit),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = formatTimestamp(row.timestampEpochMillis),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OriginAttributionBadge(packageName = row.originPackage)
                            }
                        }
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
                Box(modifier = Modifier.weight(1f)) { leftColumn() }
                Box(modifier = Modifier.weight(1f)) { rightColumn() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                leftColumn()
                rightColumn()
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (granted) "Granted" else "Not granted",
            tint = if (granted) StatusSynced else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OriginAttributionBadge(packageName: String) {
    val context = LocalContext.current
    val attribution = remember(packageName) { resolveSourceApp(context, packageName) }
    val bitmap = remember(attribution.icon) {
        attribution.icon?.let { drawable ->
            runCatching { drawable.toBitmap(width = 48, height = 48).asImageBitmap() }.getOrNull()
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.HealthAndSafety,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = attribution.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
