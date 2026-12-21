package io.github.mriganka13.clearweigh.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mriganka13.clearweigh.ble.BleConnectionState
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.model.DiscoveredScale
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.WeightUnit
import io.github.mriganka13.clearweigh.ui.MainUiState
import io.github.mriganka13.clearweigh.ui.components.SectionHeader
import io.github.mriganka13.clearweigh.ui.components.SurfaceCard
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScaleScreen(
    uiState: MainUiState,
    isExpanded: Boolean,
    onStartScan: () -> Unit,
    onStopBle: () -> Unit,
    onPairAndConnect: (DiscoveredScale) -> Unit,
    onInspectDevice: (DiscoveredScale) -> Unit,
    onInspectPaired: () -> Unit,
    onForgetPaired: () -> Unit,
    onClearDiagnostics: () -> Unit,
    onSetUnit: (WeightUnit) -> Unit,
    onSaveProfile: (heightCm: Double, ageYears: Int, isMale: Boolean, slot: Int) -> Unit,
    onNotify: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val prefs = uiState.preferences
    val ble = uiState.bleStatus
    val isScanning = ble.state == BleConnectionState.SCANNING
    var showAllBle by remember { mutableStateOf(false) }

    val devices = remember(uiState.discoveredDevices, showAllBle) {
        if (showAllBle) uiState.discoveredDevices else uiState.discoveredDevices.filter { it.isLikelyScale }
    }

    val leftColumn: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Paired scale card
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Paired Scale",
                        subtitle = if (prefs.pairedScaleAddress != null) {
                            "Saved for one-tap reconnect"
                        } else {
                            "No scale paired yet"
                        },
                    )
                    if (prefs.pairedScaleAddress != null) {
                        Text(
                            text = prefs.pairedScaleName ?: "Bluetooth Scale",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        )
                        Text(
                            text = "${prefs.pairedScaleAddress} • ${prefs.pairedProtocol?.shortLabel ?: "Auto"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(onClick = onInspectPaired) {
                                Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Inspect GATT")
                            }
                            OutlinedButton(onClick = onForgetPaired) {
                                Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Forget")
                            }
                        }
                    } else {
                        Text(
                            text = "Step on your Bluetooth scale so its screen lights up, then tap Scan below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Scanner card
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Find Your Scale",
                        subtitle = ble.statusMessage,
                        trailing = {
                            if (isScanning) {
                                OutlinedButton(onClick = onStopBle) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop")
                                }
                            } else {
                                Button(onClick = onStartScan) {
                                    Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Scan")
                                }
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Show all nearby BLE devices",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(checked = showAllBle, onCheckedChange = { showAllBle = it })
                    }

                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        Text(
                            text = "Android 9–11 requires Location Services to be enabled during Bluetooth LE scanning. Clear Weigh never reads or stores your GPS location.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (devices.isEmpty()) {
                        Text(
                            text = when {
                                isScanning && !showAllBle -> "Listening for scales… toggle \"Show all nearby\" if your WW model uses an unnamed BLE beacon."
                                uiState.discoveredDevices.isNotEmpty() && !showAllBle -> "${uiState.discoveredDevices.size} other BLE device(s) hidden. Toggle above to view all."
                                else -> "Tap Scan while standing on or tapping your scale awake."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        devices.forEach { dev ->
                            DiscoveredDeviceRow(
                                device = dev,
                                onPair = { onPairAndConnect(dev) },
                                onInspect = { onInspectDevice(dev) },
                            )
                        }
                    }
                }
            }

            // Units & Profile
            ProfileCard(
                prefs = prefs,
                onSetUnit = onSetUnit,
                onSaveProfile = onSaveProfile,
                onNotify = onNotify,
            )
        }
    }

    val rightColumn: @Composable () -> Unit = {
        val diag = uiState.diagnostics
        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = "BLE GATT Inspector",
                    subtitle = if (diag.deviceAddress != null) {
                        "${diag.deviceName ?: "(unnamed)"} • ${diag.detectedProtocol?.shortLabel ?: "Pending"}"
                    } else {
                        "Captures exact UUIDs & raw hex for any WW scale model"
                    },
                    trailing = {
                        Row {
                            IconButton(
                                onClick = {
                                    val report = diag.formatReport()
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Clear Weigh BLE Report", report))
                                    onNotify("Diagnostic report copied")
                                },
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy report")
                            }
                            IconButton(
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Clear Weigh BLE Diagnostic Report")
                                        putExtra(Intent.EXTRA_TEXT, diag.formatReport())
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share BLE Diagnostic Report"))
                                },
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share report")
                            }
                            IconButton(onClick = onClearDiagnostics) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear log")
                            }
                        }
                    },
                )

                Text(
                    text = "If your scale uses an unsupported format, tap Inspect next to it under Find Your Scale (or Inspect GATT on your paired scale), step onto your scale, and share this report so an exact decoder can be added.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (diag.services.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Discovered GATT Services (${diag.services.size})", style = MaterialTheme.typography.labelLarge)
                    diag.services.forEach { svc ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = svc.uuid,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            svc.characteristics.forEach { ch ->
                                Text(
                                    text = "  • ${ch.uuid}  [${ch.properties.joinToString(", ")}]",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Live Packet Log (${diag.events.size})", style = MaterialTheme.typography.labelLarge)
                if (diag.events.isEmpty()) {
                    Text(
                        text = "No packets captured yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        diag.events.takeLast(35).reversed().forEach { ev ->
                            val prefix = listOfNotNull(ev.direction, ev.characteristicUuid).joinToString(" ")
                            val note = ev.note?.let { " ($it)" }.orEmpty()
                            Text(
                                text = "[$prefix] ${ev.hexPayload}$note",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = if (ev.direction == "ERROR") {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoveredDeviceRow(
    device: DiscoveredScale,
    onPair: () -> Unit,
    onInspect: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPair),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = "${device.address} • ${device.rssi} dBm • ${device.detectedProtocol.shortLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (device.detectedProtocol != ScaleProtocolType.UNKNOWN_INSPECTABLE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            if (device.serviceUuids.isNotEmpty()) {
                Text(
                    text = "Services: ${device.serviceUuids.joinToString()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onPair) {
                    Text("Pair & Connect")
                }
                OutlinedButton(onClick = onInspect) {
                    Text("Inspect")
                }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    prefs: io.github.mriganka13.clearweigh.model.UserPreferences,
    onSetUnit: (WeightUnit) -> Unit,
    onSaveProfile: (heightCm: Double, ageYears: Int, isMale: Boolean, slot: Int) -> Unit,
    onNotify: (String) -> Unit,
) {
    val initialFtIn = remember(prefs.heightCm) { BodyMetricsCalculator.cmToFeetInches(prefs.heightCm) }
    var feetText by remember(prefs.heightCm) { mutableStateOf(initialFtIn.first.toString()) }
    var inchesText by remember(prefs.heightCm) { mutableStateOf(initialFtIn.second.toString()) }
    var cmText by remember(prefs.heightCm) { mutableStateOf(String.format(Locale.US, "%.0f", prefs.heightCm)) }
    var ageText by remember(prefs.ageYears) { mutableStateOf(prefs.ageYears.toString()) }
    var slotText by remember(prefs.scaleUserSlot) { mutableStateOf(prefs.scaleUserSlot.toString()) }
    var isMale by remember(prefs.isMale) { mutableStateOf(prefs.isMale) }

    SurfaceCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(title = "Units & Profile", subtitle = "Used for BMI and multi-user scales")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeightUnit.entries.forEach { u ->
                    FilterChip(
                        selected = prefs.weightUnit == u,
                        onClick = { onSetUnit(u) },
                        label = { Text(u.shortLabel) },
                    )
                }
            }
            if (prefs.weightUnit == WeightUnit.KG) {
                OutlinedTextField(
                    value = cmText,
                    onValueChange = { cmText = it },
                    label = { Text("Height (cm)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = feetText,
                        onValueChange = { feetText = it },
                        label = { Text("Feet") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = inchesText,
                        onValueChange = { inchesText = it },
                        label = { Text("Inches") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = ageText,
                    onValueChange = { ageText = it },
                    label = { Text("Age") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = slotText,
                    onValueChange = { slotText = it },
                    label = { Text("Scale user # (1–8)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = isMale, onClick = { isMale = true }, label = { Text("Male") })
                FilterChip(selected = !isMale, onClick = { isMale = false }, label = { Text("Female") })
            }
            FilledTonalButton(
                onClick = {
                    val heightCm = if (prefs.weightUnit == WeightUnit.KG) {
                        cmText.toDoubleOrNull() ?: prefs.heightCm
                    } else {
                        val ft = feetText.toIntOrNull() ?: initialFtIn.first
                        val inch = inchesText.toDoubleOrNull() ?: initialFtIn.second.toDouble()
                        BodyMetricsCalculator.feetInchesToCm(ft, inch)
                    }
                    val age = ageText.toIntOrNull() ?: prefs.ageYears
                    val slot = (slotText.toIntOrNull() ?: prefs.scaleUserSlot).coerceIn(1, 8)
                    onSaveProfile(heightCm, age, isMale, slot)
                    onNotify("Profile saved")
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save Profile")
            }
        }
    }
}
