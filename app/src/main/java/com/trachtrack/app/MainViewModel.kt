package com.trachtrack.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.trachtrack.app.data.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val events = db.careEventDao()
    private val supplies = db.supplyDao()
    private val checklist = db.checklistDao()

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val recentEvents = events.recent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayEvents = events.since(startOfToday())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suctionsToday = events.countSince(EventType.SUCTION, startOfToday())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val lastSuction = events.lastOfType(EventType.SUCTION)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val lastTrachChange = events.lastOfType(EventType.TRACH_CHANGE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val lastTieChange = events.lastOfType(EventType.TIE_CHANGE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val lastFeeding = events.lastOfType(EventType.FEEDING)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val supplyList = supplies.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowSupplyCount = supplies.lowCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val checklistItems = checklist.all()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // Seed go-bag checklist on first launch.
        viewModelScope.launch {
            if (checklist.count() == 0) {
                DEFAULT_CHECKLIST.forEachIndexed { i, label ->
                    checklist.insert(ChecklistItem(label = label, sortOrder = i))
                }
            }
        }
    }

    fun logEvent(event: CareEvent) = viewModelScope.launch { events.insert(event) }
    fun deleteEvent(event: CareEvent) = viewModelScope.launch { events.delete(event) }

    fun addSupply(item: SupplyItem) = viewModelScope.launch { supplies.insert(item) }
    fun updateSupply(item: SupplyItem) = viewModelScope.launch { supplies.update(item) }
    fun deleteSupply(item: SupplyItem) = viewModelScope.launch { supplies.delete(item) }
    fun adjustSupply(item: SupplyItem, delta: Int) = viewModelScope.launch {
        supplies.update(item.copy(quantity = (item.quantity + delta).coerceAtLeast(0)))
    }

    fun toggleChecklist(item: ChecklistItem) = viewModelScope.launch {
        checklist.update(item.copy(checked = !item.checked))
    }
    fun addChecklistItem(label: String) = viewModelScope.launch {
        checklist.insert(ChecklistItem(label = label, sortOrder = 999))
    }
    fun deleteChecklistItem(item: ChecklistItem) = viewModelScope.launch { checklist.delete(item) }
    fun resetChecklist() = viewModelScope.launch { checklist.resetAll() }
}
