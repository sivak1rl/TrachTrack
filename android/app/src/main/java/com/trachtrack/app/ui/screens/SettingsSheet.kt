package com.trachtrack.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.reminders.ReminderWorker

// Common presets; the Custom… chip covers any other schedule (e.g. monthly).
private val TRACH_OPTIONS = linkedMapOf(
    "5 days" to 5, "7 days" to 7, "10 days" to 10, "14 days" to 14, "21 days" to 21, "30 days" to 30
)
private val TIE_OPTIONS = linkedMapOf("12 h" to 12, "24 h" to 24, "48 h" to 48)
private val GOBAG_OPTIONS = linkedMapOf("3 days" to 3, "7 days" to 7, "14 days" to 14, "30 days" to 30)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MainViewModel, onDismiss: () -> Unit, onOpenSync: () -> Unit) {
    val trachDays by vm.settings.trachChangeIntervalDays.collectAsStateWithLifecycle()
    val tieHours by vm.settings.tieChangeIntervalHours.collectAsStateWithLifecycle()
    val goBagDays by vm.settings.goBagCheckIntervalDays.collectAsStateWithLifecycle()
    val remindersEnabled by vm.settings.remindersEnabled.collectAsStateWithLifecycle()

    val context = LocalContext.current
    fun enableReminders() {
        vm.settings.setRemindersEnabled(true)
        ReminderWorker.schedule(context)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) enableReminders() }

    fun onRemindersToggled(enabled: Boolean) {
        if (!enabled) {
            vm.settings.setRemindersEnabled(false)
            ReminderWorker.cancel(context)
            return
        }
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            enableReminders()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            Text(
                "Due intervals — status cards turn red when exceeded. Tap a selected chip to turn an interval off, or Custom… to enter any interval.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            IntervalPicker("Trach change due every", TRACH_OPTIONS, "days", trachDays) {
                vm.settings.setTrachChangeIntervalDays(it)
            }
            IntervalPicker("Tie change due every", TIE_OPTIONS, "h", tieHours) {
                vm.settings.setTieChangeIntervalHours(it)
            }
            IntervalPicker("Go-bag check due every", GOBAG_OPTIONS, "days", goBagDays) {
                vm.settings.setGoBagCheckIntervalDays(it)
            }

            HorizontalDivider()

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reminders", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Notify when an interval above is overdue",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = remindersEnabled, onCheckedChange = { onRemindersToggled(it) })
            }

            HorizontalDivider()

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sync devices", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Merge the care log with another phone over local Wi-Fi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpenSync) { Text("Open") }
            }
        }
    }
}

/**
 * Preset chips plus a Custom… chip for any interval (e.g. monthly trach
 * changes). When the stored value isn't a preset, the custom chip shows it
 * selected ("30 days"); tapping it reopens the dialog to edit or turn off.
 */
@Composable
private fun IntervalPicker(
    label: String,
    presets: Map<String, Int>,
    unit: String,
    value: Int?,
    onChange: (Int?) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    val isCustom = value != null && value !in presets.values
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        // Horizontal scroll so chip rows never clip on small screens.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            presets.forEach { (optLabel, optValue) ->
                FilterChip(
                    selected = value == optValue,
                    onClick = { onChange(if (value == optValue) null else optValue) },
                    label = { Text(optLabel) }
                )
            }
            FilterChip(
                selected = isCustom,
                onClick = { showDialog = true },
                label = { Text(if (isCustom) "$value $unit" else "Custom…") }
            )
        }
    }
    if (showDialog) {
        CustomIntervalDialog(
            label = label,
            unit = unit,
            initial = value,
            onDismiss = { showDialog = false },
            onSet = { onChange(it); showDialog = false }
        )
    }
}

@Composable
private fun CustomIntervalDialog(
    label: String,
    unit: String,
    initial: Int?,
    onDismiss: () -> Unit,
    onSet: (Int?) -> Unit
) {
    var text by remember { mutableStateOf(initial?.toString() ?: "") }
    val parsed = text.toIntOrNull()?.takeIf { it in 1..999 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter(Char::isDigit).take(3) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                suffix = { Text(unit) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { onSet(parsed) }) { Text("Set") }
        },
        dismissButton = {
            Row {
                if (initial != null) {
                    TextButton(onClick = { onSet(null) }) { Text("Turn off") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
