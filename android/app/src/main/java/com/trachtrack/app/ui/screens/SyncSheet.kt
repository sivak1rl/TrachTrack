package com.trachtrack.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.sync.DiscoveredDevice
import com.trachtrack.app.sync.SyncHost
import com.trachtrack.app.sync.SyncResult
import com.trachtrack.app.sync.discoverHosts
import com.trachtrack.app.sync.joinAndSync
import kotlinx.coroutines.launch

/**
 * Device-to-device sync over local Wi-Fi. One side hosts (shows a PIN), the
 * other joins from the discovered list — or by typed ip:port on networks where
 * mDNS doesn't cross. All traffic stays on the LAN (see sync/DeviceSync.kt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()

    var host by remember { mutableStateOf<SyncHost?>(null) }
    val hostState = host?.state?.collectAsStateWithLifecycle()?.value

    val devices = remember { mutableStateListOf<DiscoveredDevice>() }
    var pinPromptTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var manualAddress by remember { mutableStateOf("") }
    var joining by remember { mutableStateOf(false) }
    var joinResult by remember { mutableStateOf<SyncResult?>(null) }
    var joinError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        discoverHosts(context).collect { d ->
            // Skip our own advertisement and duplicates.
            if (!d.name.contains(Build.MODEL) &&
                devices.none { it.host == d.host && it.port == d.port }
            ) devices.add(d)
        }
    }
    DisposableEffect(Unit) { onDispose { host?.stop() } }

    ModalBottomSheet(onDismissRequest = { host?.stop(); onDismiss() }) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Sync devices", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Merges the care log with another phone on the same Wi-Fi. " +
                    "Data moves directly between the two devices — never the internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // --- Host side ---
            if (host == null) {
                FilledTonalButton(
                    onClick = {
                        SyncHost(context).also { h ->
                            host = h
                            scope.launch { h.run() }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Make this device visible") }
            } else {
                Card {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        hostState?.pin?.let {
                            Text("PIN", style = MaterialTheme.typography.labelMedium)
                            Text(it, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                        }
                        hostState?.address?.let {
                            Text("or connect manually to $it",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        hostState?.result?.let {
                            Text("Sync complete — received ${it.received}, sent ${it.sent}.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold)
                        } ?: Text(hostState?.status ?: "Starting…",
                            style = MaterialTheme.typography.bodySmall)
                        hostState?.error?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error)
                        }
                        TextButton(onClick = { host?.stop(); host = null }) {
                            Text(if (hostState?.result != null) "Close" else "Stop")
                        }
                    }
                }
            }

            HorizontalDivider()

            // --- Join side ---
            Text("Connect to the other device", style = MaterialTheme.typography.labelLarge)
            if (devices.isEmpty()) {
                Text(
                    "Searching… tap “Make this device visible” on the other phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            devices.forEach { d ->
                OutlinedButton(
                    onClick = { pinPromptTarget = d.host to d.port },
                    enabled = !joining,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(d.name) }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = manualAddress,
                    onValueChange = { manualAddress = it },
                    label = { Text("Address (192.168.1.23:8347)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = !joining && manualAddress.contains(":"),
                    onClick = {
                        val hostName = manualAddress.substringBefore(":").trim()
                        val port = manualAddress.substringAfter(":").trim().toIntOrNull()
                        if (port != null) pinPromptTarget = hostName to port
                    }
                ) { Text("Connect") }
            }

            if (joining) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Syncing…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            joinResult?.let {
                Text("Sync complete — received ${it.received}, sent ${it.sent}.",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            joinError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
        }
    }

    pinPromptTarget?.let { (hostName, port) ->
        PinDialog(
            onDismiss = { pinPromptTarget = null },
            onConnect = { pin ->
                pinPromptTarget = null
                joining = true
                joinResult = null
                joinError = null
                scope.launch {
                    try {
                        joinResult = joinAndSync(context, hostName, port, pin)
                    } catch (e: Exception) {
                        joinError = e.message ?: "Sync failed — check the PIN and try again."
                    } finally {
                        joining = false
                    }
                }
            }
        )
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onConnect: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter the PIN shown on the other device") },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { input -> pin = input.filter(Char::isDigit).take(6) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(enabled = pin.length == 6, onClick = { onConnect(pin) }) { Text("Connect") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
