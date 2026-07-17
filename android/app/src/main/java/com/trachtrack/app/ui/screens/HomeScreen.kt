package com.trachtrack.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.EventType
import com.trachtrack.app.data.MedPreset
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    val suctionsToday by vm.suctionsToday.collectAsStateWithLifecycle()
    val lastSuction by vm.lastSuction.collectAsStateWithLifecycle()
    val lastTrach by vm.lastTrachChange.collectAsStateWithLifecycle()
    val lastTie by vm.lastTieChange.collectAsStateWithLifecycle()
    val lastFeed by vm.lastFeeding.collectAsStateWithLifecycle()
    val todayEvents by vm.todayEvents.collectAsStateWithLifecycle()
    val medPresets by vm.medPresets.collectAsStateWithLifecycle()

    val trachDays by vm.settings.trachChangeIntervalDays.collectAsStateWithLifecycle()
    val tieHours by vm.settings.tieChangeIntervalHours.collectAsStateWithLifecycle()

    var logType by remember { mutableStateOf<EventType?>(null) }
    var editing by remember { mutableStateOf<CareEvent?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showSync by remember { mutableStateOf(false) }

    // Tick every 30s so "Xh Ym ago" stays fresh while the screen sits open.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatDay(now),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
        }

        // Status row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusCard("Last suction", elapsed(lastSuction, now), Modifier.weight(1f))
                StatusCard("Suctions today", "$suctionsToday", Modifier.weight(1f))
            }
        }
        item {
            val trachOverdue = isOverdue(lastTrach, now, trachDays?.times(24))
            val tieOverdue = isOverdue(lastTie, now, tieHours)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusCard("Trach change", elapsed(lastTrach, now), Modifier.weight(1f),
                    overdue = trachOverdue)
                StatusCard("Tie change", elapsed(lastTie, now), Modifier.weight(1f),
                    overdue = tieOverdue)
                StatusCard("Last feed", elapsed(lastFeed, now), Modifier.weight(1f))
            }
        }

        // Quick log
        item {
            Text("Log", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        item {
            val types = EventType.entries
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                types.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t ->
                            FilledTonalButton(
                                onClick = { logType = t },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(56.dp)
                            ) { Text(t.label) }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Today's log
        item {
            Text(
                "Today's events",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (todayEvents.isEmpty()) {
            item {
                Text(
                    "Nothing logged yet today. Tap a button above to add the first entry.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(todayEvents, key = { it.id }) { e ->
            EventRow(e, onDelete = { vm.deleteEvent(e) }, onEdit = { editing = e })
        }
    }

    if (showSettings) {
        SettingsSheet(
            vm = vm,
            onDismiss = { showSettings = false },
            onOpenSync = { showSettings = false; showSync = true }
        )
    }
    if (showSync) {
        SyncSheet(onDismiss = { showSync = false })
    }

    val sheetType = editing?.type ?: logType
    if (sheetType != null) {
        LogSheet(
            type = sheetType,
            existing = editing,
            medPresets = medPresets,
            onDismiss = { logType = null; editing = null },
            onSave = { vm.saveEvent(it); logType = null; editing = null }
        )
    }
}

/** True when a due interval is set, a record exists, and the interval has elapsed. */
fun isOverdue(last: Long?, now: Long, intervalHours: Int?): Boolean =
    last != null && intervalHours != null && now - last > intervalHours * 3_600_000L

@Composable
fun StatusCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    overdue: Boolean = false
) {
    Card(
        modifier = modifier,
        colors = if (overdue) CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ) else CardDefaults.cardColors()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium,
                color = if (overdue) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                if (overdue) "$value · due" else value,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventRow(
    e: CareEvent,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    showDate: Boolean = false
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Card(onClick = onEdit) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.type.label, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (showDate) formatDateTime(e.timestamp) else formatTime(e.timestamp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val detail = eventDetail(e)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete entry?") },
            text = { Text("${e.type.label} at ${formatDateTime(e.timestamp)}") },
            confirmButton = {
                TextButton(onClick = { onDelete(); confirmDelete = false }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

fun eventDetail(e: CareEvent): String {
    val parts = mutableListOf<String>()
    e.secretionColor?.let { parts += it }
    e.secretionConsistency?.let { parts += it }
    e.secretionAmount?.let { parts += "$it amount" }
    e.feedAmountMl?.let { parts += "$it mL" }
    e.feedMethod?.let { parts += it }
    e.o2Sat?.let { parts += "SpO2 $it%" }
    e.heartRate?.let { parts += "HR $it" }
    e.medName?.let { parts += it + (e.medDose?.let { d -> " $d" } ?: "") }
    e.note?.let { parts += it }
    return parts.joinToString(" · ")
}

// ---------- Log entry sheet ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogSheet(
    type: EventType,
    onDismiss: () -> Unit,
    onSave: (CareEvent) -> Unit,
    existing: CareEvent? = null,
    medPresets: List<MedPreset> = emptyList()
) {
    var color by remember { mutableStateOf(existing?.secretionColor) }
    var consistency by remember { mutableStateOf(existing?.secretionConsistency) }
    var amount by remember { mutableStateOf(existing?.secretionAmount) }
    var feedMl by remember { mutableStateOf(existing?.feedAmountMl?.toString() ?: "") }
    var feedMethod by remember { mutableStateOf(existing?.feedMethod) }
    var o2 by remember { mutableStateOf(existing?.o2Sat?.toString() ?: "") }
    var hr by remember { mutableStateOf(existing?.heartRate?.toString() ?: "") }
    var medName by remember { mutableStateOf(existing?.medName ?: "") }
    var medDose by remember { mutableStateOf(existing?.medDose ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var timestamp by remember { mutableStateOf(existing?.timestamp ?: System.currentTimeMillis()) }
    var showTimePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (existing == null) type.label else "Edit ${type.label.lowercase()}",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )

            // Time row: default is now; chips backdate, "Set…" opens a time picker.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                Text(formatDateTime(timestamp), style = MaterialTheme.typography.labelLarge)
                AssistChip(onClick = { timestamp -= 15 * 60_000L }, label = { Text("−15m") })
                AssistChip(onClick = { timestamp -= 60 * 60_000L }, label = { Text("−1h") })
                AssistChip(onClick = { showTimePicker = true }, label = { Text("Set…") })
            }

            when (type) {
                EventType.SUCTION -> {
                    ChipPicker("Color", listOf("Clear", "White", "Yellow", "Green", "Blood-tinged"),
                        color) { color = it }
                    ChipPicker("Consistency", listOf("Thin", "Thick"), consistency) { consistency = it }
                    ChipPicker("Amount", listOf("Small", "Moderate", "Large"), amount) { amount = it }
                }
                EventType.FEEDING -> {
                    OutlinedTextField(
                        value = feedMl, onValueChange = { feedMl = it.filter(Char::isDigit) },
                        label = { Text("Amount (mL)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ChipPicker("Method", listOf("Bottle", "NG tube", "G-tube", "Oral trial"),
                        feedMethod) { feedMethod = it }
                }
                EventType.O2_SAT -> {
                    val o2Invalid = (o2.toIntOrNull() ?: 0) > 100
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = o2, onValueChange = { o2 = it.filter(Char::isDigit).take(3) },
                            label = { Text("SpO2 %") }, singleLine = true,
                            isError = o2Invalid,
                            supportingText = if (o2Invalid) {
                                { Text("Max 100") }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = hr, onValueChange = { hr = it.filter(Char::isDigit).take(3) },
                            label = { Text("Heart rate") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                EventType.MEDICATION -> {
                    if (medPresets.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            medPresets.forEach { p ->
                                AssistChip(
                                    onClick = { medName = p.medName; medDose = p.medDose ?: "" },
                                    label = { Text(listOfNotNull(p.medName, p.medDose).joinToString(" ")) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = medName, onValueChange = { medName = it },
                        label = { Text("Medication") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = medDose, onValueChange = { medDose = it },
                        label = { Text("Dose") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> { /* trach/tie/HME change and note need only the note field below */ }
            }

            OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                enabled = (o2.toIntOrNull() ?: 0) <= 100,
                onClick = {
                    onSave(
                        CareEvent(
                            id = existing?.id ?: 0,
                            // Edits must keep the sync identity of the original row.
                            syncId = existing?.syncId ?: java.util.UUID.randomUUID().toString(),
                            type = type,
                            timestamp = timestamp,
                            secretionColor = color,
                            secretionConsistency = consistency,
                            secretionAmount = amount,
                            feedAmountMl = feedMl.toIntOrNull(),
                            feedMethod = feedMethod,
                            o2Sat = o2.toIntOrNull(),
                            heartRate = hr.toIntOrNull(),
                            medName = medName.ifBlank { null },
                            medDose = medDose.ifBlank { null },
                            note = note.ifBlank { null }
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("Save") }
        }
    }

    if (showTimePicker) {
        val cal = remember(timestamp) {
            java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        }
        val state = rememberTimePickerState(
            initialHour = cal.get(java.util.Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(java.util.Calendar.MINUTE)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Entry time") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    timestamp = cal.apply {
                        set(java.util.Calendar.HOUR_OF_DAY, state.hour)
                        set(java.util.Calendar.MINUTE, state.minute)
                        set(java.util.Calendar.SECOND, 0)
                    }.timeInMillis
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChipPicker(label: String, options: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        // Horizontal scroll so chip rows never clip on small screens.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            options.forEach { opt ->
                FilterChip(
                    selected = selected == opt,
                    onClick = { onSelect(if (selected == opt) null else opt) },
                    label = { Text(opt) }
                )
            }
        }
    }
}
