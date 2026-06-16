package com.trachtrack.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    val suctionsToday by vm.suctionsToday.collectAsStateWithLifecycle()
    val lastSuction by vm.lastSuction.collectAsStateWithLifecycle()
    val lastTrach by vm.lastTrachChange.collectAsStateWithLifecycle()
    val lastTie by vm.lastTieChange.collectAsStateWithLifecycle()
    val lastFeed by vm.lastFeeding.collectAsStateWithLifecycle()
    val todayEvents by vm.todayEvents.collectAsStateWithLifecycle()

    var logType by remember { mutableStateOf<EventType?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                formatDay(System.currentTimeMillis()),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        // Status row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusCard("Last suction", elapsed(lastSuction), Modifier.weight(1f))
                StatusCard("Suctions today", "$suctionsToday", Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusCard("Trach change", elapsed(lastTrach), Modifier.weight(1f))
                StatusCard("Tie change", elapsed(lastTie), Modifier.weight(1f))
                StatusCard("Last feed", elapsed(lastFeed), Modifier.weight(1f))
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
            EventRow(e, onDelete = { vm.deleteEvent(e) })
        }
    }

    logType?.let { type ->
        LogSheet(
            type = type,
            onDismiss = { logType = null },
            onSave = { vm.logEvent(it); logType = null }
        )
    }
}

@Composable
fun StatusCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun EventRow(e: CareEvent, onDelete: () -> Unit, showDate: Boolean = false) {
    var confirmDelete by remember { mutableStateOf(false) }
    Card {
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
fun LogSheet(type: EventType, onDismiss: () -> Unit, onSave: (CareEvent) -> Unit) {
    var color by remember { mutableStateOf<String?>(null) }
    var consistency by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf<String?>(null) }
    var feedMl by remember { mutableStateOf("") }
    var feedMethod by remember { mutableStateOf<String?>(null) }
    var o2 by remember { mutableStateOf("") }
    var hr by remember { mutableStateOf("") }
    var medName by remember { mutableStateOf("") }
    var medDose by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(type.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = o2, onValueChange = { o2 = it.filter(Char::isDigit) },
                            label = { Text("SpO2 %") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = hr, onValueChange = { hr = it.filter(Char::isDigit) },
                            label = { Text("Heart rate") }, singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                EventType.MEDICATION -> {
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
                onClick = {
                    onSave(
                        CareEvent(
                            type = type,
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
