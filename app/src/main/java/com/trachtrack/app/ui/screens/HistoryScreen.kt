package com.trachtrack.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.EventType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: MainViewModel) {
    val events by vm.recentEvents.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<EventType?>(null) }

    val filtered = remember(events, filter) {
        if (filter == null) events else events.filter { it.type == filter }
    }
    val dayFmt = remember { SimpleDateFormat("yyyyMMdd", Locale.US) }
    val grouped = remember(filtered) {
        filtered.groupBy { dayFmt.format(Date(it.timestamp)) }
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "History",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp)
        )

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
                    EventRow(e, onDelete = { vm.deleteEvent(e) })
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
}
