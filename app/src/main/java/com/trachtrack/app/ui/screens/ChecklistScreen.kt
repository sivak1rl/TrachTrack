package com.trachtrack.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.ChecklistItem
import com.trachtrack.app.data.DEFAULT_CHECKLIST
import kotlinx.coroutines.launch

@Composable
fun ChecklistScreen(vm: MainViewModel) {
    val items by vm.checklistItems.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<ChecklistItem?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val done = items.count { it.checked }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add item")
            }
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Go-bag check", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                    Text(
                        "$done of ${items.size} verified",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (done == items.size && items.isNotEmpty())
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    vm.resetChecklist()
                    scope.launch { snackbar.showSnackbar("All items unchecked — ready to verify") }
                }) { Text("Reset") }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Restore default list") },
                            onClick = { menuOpen = false; confirmRestore = true }
                        )
                    }
                }
            }

            if (items.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { done.toFloat() / items.size },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.checked,
                            onCheckedChange = { vm.toggleChecklist(item) }
                        )
                        Text(
                            item.label,
                            modifier = Modifier.weight(1f),
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = { confirmRemove = item }) { Text("Remove") }
                    }
                }
            }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Restore default list?") },
            text = { Text("Replaces the list with the standard ${DEFAULT_CHECKLIST.size} go-bag items in their original order. Items you added yourself will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreChecklistDefaults()
                    confirmRestore = false
                    scope.launch { snackbar.showSnackbar("Default go-bag list restored") }
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("Cancel") }
            }
        )
    }

    confirmRemove?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove item?") },
            text = { Text(item.label) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteChecklistItem(item); confirmRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text("Cancel") }
            }
        )
    }

    if (showAdd) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add go-bag item") },
            text = {
                OutlinedTextField(value = label, onValueChange = { label = it },
                    label = { Text("Item") }, singleLine = true)
            },
            confirmButton = {
                TextButton(
                    enabled = label.isNotBlank(),
                    onClick = { vm.addChecklistItem(label.trim()); showAdd = false }
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
