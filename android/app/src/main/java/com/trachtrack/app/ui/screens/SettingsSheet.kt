package com.trachtrack.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.reminders.ReminderWorker

private val TRACH_OPTIONS = linkedMapOf("5 days" to 5, "7 days" to 7, "10 days" to 10, "14 days" to 14)
private val TIE_OPTIONS = linkedMapOf("12 h" to 12, "24 h" to 24, "48 h" to 48)
private val GOBAG_OPTIONS = linkedMapOf("3 days" to 3, "7 days" to 7, "14 days" to 14)

private fun <V> Map<String, V>.labelFor(value: V?): String? =
    entries.firstOrNull { it.value == value }?.key

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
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
                "Due intervals — status cards turn red when exceeded. Tap a selected chip to turn an interval off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ChipPicker("Trach change due every", TRACH_OPTIONS.keys.toList(),
                TRACH_OPTIONS.labelFor(trachDays)) {
                vm.settings.setTrachChangeIntervalDays(it?.let(TRACH_OPTIONS::getValue))
            }
            ChipPicker("Tie change due every", TIE_OPTIONS.keys.toList(),
                TIE_OPTIONS.labelFor(tieHours)) {
                vm.settings.setTieChangeIntervalHours(it?.let(TIE_OPTIONS::getValue))
            }
            ChipPicker("Go-bag check due every", GOBAG_OPTIONS.keys.toList(),
                GOBAG_OPTIONS.labelFor(goBagDays)) {
                vm.settings.setGoBagCheckIntervalDays(it?.let(GOBAG_OPTIONS::getValue))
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
        }
    }
}
