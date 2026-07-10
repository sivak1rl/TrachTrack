package com.trachtrack.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.EventType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: MainViewModel) {
    val events by vm.recentEvents.collectAsStateWithLifecycle()
    val medPresets by vm.medPresets.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<EventType?>(null) }
    var editing by remember { mutableStateOf<CareEvent?>(null) }

    val filtered = remember(events, filter) {
        if (filter == null) events else events.filter { it.type == filter }
    }
    val dayFmt = remember { SimpleDateFormat("yyyyMMdd", Locale.US) }
    val grouped = remember(filtered) {
        filtered.groupBy { dayFmt.format(Date(it.timestamp)) }
    }

    var showExport by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                "History",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showExport = true }) {
                Icon(Icons.Filled.Share, contentDescription = "Export history")
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            FilterChip(
                selected = filter == null,
                onClick = { filter = null },
                label = { Text("All") }
            )
            EventType.entries.forEach { t ->
                FilterChip(
                    selected = filter == t,
                    onClick = { filter = if (filter == t) null else t },
                    label = { Text(t.label) }
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            grouped.forEach { (_, dayEvents) ->
                item {
                    Text(
                        formatDay(dayEvents.first().timestamp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(dayEvents, key = { it.id }) { e ->
                    EventRow(e, onDelete = { vm.deleteEvent(e) }, onEdit = { editing = e })
                }
            }
            if (filtered.isEmpty()) {
                item {
                    Text(
                        "No entries yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    editing?.let { e ->
        LogSheet(
            type = e.type,
            existing = e,
            medPresets = medPresets,
            onDismiss = { editing = null },
            onSave = { vm.saveEvent(it); editing = null }
        )
    }

    if (showExport) {
        ExportDialog(events = events, onDismiss = { showExport = false })
    }
}

private val EXPORT_RANGES = linkedMapOf(
    "7 days" to 7L, "30 days" to 30L, "90 days" to 90L, "All" to Long.MAX_VALUE
)

@Composable
fun ExportDialog(events: List<CareEvent>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var range by remember { mutableStateOf("30 days") }

    fun selected(): List<CareEvent> {
        val days = EXPORT_RANGES.getValue(range)
        if (days == Long.MAX_VALUE) return events
        val cutoff = System.currentTimeMillis() - days * 86_400_000L
        return events.filter { it.timestamp >= cutoff }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export history") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipPicker("Range", EXPORT_RANGES.keys.toList(), range) {
                    range = it ?: "30 days"
                }
                Text(
                    "CSV holds every entry and detail; the summary is a readable per-day digest.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { shareTextSummary(context, selected()); onDismiss() }) {
                    Text("Summary")
                }
                TextButton(onClick = { shareCsv(context, selected()); onDismiss() }) {
                    Text("CSV")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
