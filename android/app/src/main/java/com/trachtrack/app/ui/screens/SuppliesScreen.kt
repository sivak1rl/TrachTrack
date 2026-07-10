package com.trachtrack.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.SupplyItem

@Composable
fun SuppliesScreen(vm: MainViewModel) {
    val supplies by vm.supplyList.collectAsStateWithLifecycle()
    val lowCount by vm.lowSupplyCount.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SupplyItem?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add supply")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text("Supplies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (lowCount > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Text(
                            "$lowCount item${if (lowCount > 1) "s" else ""} at or below reorder level",
                            modifier = Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (supplies.isEmpty()) {
                item {
                    Text(
                        "No supplies tracked yet. Tap + to add suction catheters, HMEs, trach ties, saline, and anything else you reorder.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(supplies, key = { it.id }) { item ->
                SupplyRow(
                    item = item,
                    onAdjust = { delta -> vm.adjustSupply(item, delta) },
                    onEdit = { editing = item }
                )
            }
        }
    }

    if (showAdd) {
        SupplyDialog(
            title = "Add supply",
            initial = null,
            onDismiss = { showAdd = false },
            onSave = { vm.addSupply(it); showAdd = false },
            onDelete = null
        )
    }
    editing?.let { item ->
        SupplyDialog(
            title = "Edit supply",
            initial = item,
            onDismiss = { editing = null },
            onSave = { vm.updateSupply(it.copy(id = item.id)); editing = null },
            onDelete = { vm.deleteSupply(item); editing = null }
        )
    }
}

@Composable
fun SupplyRow(item: SupplyItem, onAdjust: (Int) -> Unit, onEdit: () -> Unit) {
    val low = item.quantity <= item.lowThreshold
    Card {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(item.name, fontWeight = FontWeight.SemiBold)
                Text(
                    if (low) "Low — reorder at ${item.lowThreshold}" else "Reorder at ${item.lowThreshold}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (low) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                item.notes?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(onClick = { onAdjust(-1) }) { Text("−") }
            Text(
                "${item.quantity}",
                modifier = Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            OutlinedButton(onClick = { onAdjust(1) }) { Text("+") }
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onEdit) { Text("Edit") }
        }
    }
}

@Composable
fun SupplyDialog(
    title: String,
    initial: SupplyItem?,
    onDismiss: () -> Unit,
    onSave: (SupplyItem) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var qty by remember { mutableStateOf(initial?.quantity?.toString() ?: "") }
    var threshold by remember { mutableStateOf(initial?.lowThreshold?.toString() ?: "5") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it },
                    label = { Text("Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it.filter(Char::isDigit) },
                        label = { Text("Quantity") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = threshold, onValueChange = { threshold = it.filter(Char::isDigit) },
                        label = { Text("Reorder at") }, singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it },
                    label = { Text("Notes (size, supplier, etc.)") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        SupplyItem(
                            name = name.trim(),
                            quantity = qty.toIntOrNull() ?: 0,
                            lowThreshold = threshold.toIntOrNull() ?: 0,
                            notes = notes.ifBlank { null }
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("Delete") } }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
