package io.github.mriganka13.clearweigh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.mriganka13.clearweigh.ui.components.SurfaceCard
import io.github.mriganka13.clearweigh.ui.theme.ClearWeighTheme

/**
 * Required by Android Health Connect when users tap the privacy policy link inside
 * Health Connect settings. Keep this text aligned with `docs/privacy-policy.html`
 * (published via GitHub Pages) to satisfy Google Play's privacy-policy parity rule.
 */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClearWeighTheme {
                PrivacyRationaleScreen(onClose = { finish() })
            }
        }
    }
}

@Composable
private fun PrivacyRationaleScreen(onClose: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val repoUrl = "https://github.com/mriganka13/clearweigh"
    val policyUrl = "https://mriganka13.github.io/clearweigh/privacy-policy.html"

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Clear Weigh Privacy Policy",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Effective date: December 19, 2026  •  Package: io.github.mriganka13.clearweigh",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("100% On-Device Storage", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Clear Weigh connects directly to compatible Bluetooth Low Energy scales and stores your weigh-ins and optional profile details (unit preference, height, age, biological sex, user slot) locally on your device. Clear Weigh does not create accounts, run remote servers, show ads, or transmit personal or health data off your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Health Connect Permissions", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "• Write Weight, Body Fat, Body Water Mass, Lean Body Mass, Bone Mass, Basal Metabolic Rate, and optional Height: used solely to save measurements you record in Clear Weigh into Android Health Connect so apps you authorize (such as Google Health / Fitbit) can access them.\n\n• Read Weight: used solely to display recent weight entries inside the Sync tab so you can confirm that syncing succeeded.\n\nClear Weigh never sells, rents, or shares Health Connect data for advertising, marketing, or data-brokerage purposes. Clear Weigh adheres to the Google Play Health Connect Limited Use requirements.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bluetooth & Location Permissions", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "On Android 12 and newer, Clear Weigh requests Nearby Devices (BLUETOOTH_SCAN with neverForLocation and BLUETOOTH_CONNECT) solely to discover and read from your scale. On Android 9–11, Android requires Location permission to scan for Bluetooth LE devices; Clear Weigh never reads, stores, or transmits your GPS location.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Diagnostics & Logging", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Debug Bluetooth packet logging to Android system logs is disabled in release builds. The in-app BLE GATT Inspector only records packets locally when connected and never transmits them anywhere unless you explicitly tap Copy or Share.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Data Retention & Deletion", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "You can delete any reading in the History tab (with an option to also remove it from Health Connect), revoke Health Connect permissions anytime in Android Settings > Health Connect, or uninstall Clear Weigh to remove all locally stored data.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SurfaceCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Contact & Source Code", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Source code & issue tracker: $repoUrl",
                        style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.Underline),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(repoUrl) } },
                    )
                    Text(
                        text = "Questions about this policy can be submitted via GitHub Issues on the repository above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Hosted policy: $policyUrl",
                        style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.Underline),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { runCatching { uriHandler.openUri(policyUrl) } },
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Done")
            }
        }
    }
}
