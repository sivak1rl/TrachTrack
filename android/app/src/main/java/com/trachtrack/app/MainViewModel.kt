package com.trachtrack.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.glance.appwidget.updateAll
import com.trachtrack.app.data.*
import com.trachtrack.app.wear.WATCH_STATUS_TYPES
import com.trachtrack.app.wear.pushStatusToWatch
import com.trachtrack.app.widget.SuctionWidget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val events = db.careEventDao()
    private val supplies = db.supplyDao()
    private val checklist = db.checklistDao()
    val settings = Settings.get(app)

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    // Re-emits when the calendar day changes so "today" queries roll over at midnight.
    private val startOfTodayFlow = flow {
        while (true) {
            emit(startOfToday())
            delay(60_000)
        }
    }.distinctUntilChanged()

    val recentEvents = events.recent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayEvents = startOfTodayFlow
        .flatMapLatest { events.since(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suctionsToday = startOfTodayFlow
        .flatMapLatest { events.countSince(EventType.SUCTION, it) }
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

    val medPresets = events.medPresets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Last 14 calendar days (today included), for the Trends tab.
    val trendEvents = startOfTodayFlow
        .flatMapLatest { events.since(it - 13 * 86_400_000L) }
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

    // Keep the home-screen widget and watch app in sync with in-app changes.
    private suspend fun refreshCompanions(event: CareEvent) {
        if (event.type == EventType.SUCTION) {
            SuctionWidget().updateAll(getApplication())
        }
        if (event.type in WATCH_STATUS_TYPES) {
            pushStatusToWatch(getApplication())
        }
    }

    fun logEvent(event: CareEvent) = viewModelScope.launch {
        events.insert(event); refreshCompanions(event)
    }
    fun updateEvent(event: CareEvent) = viewModelScope.launch {
        events.update(event.copy(modifiedAt = System.currentTimeMillis()))
        refreshCompanions(event)
    }

    /** Soft delete: tombstones sync to the other device, so never hard-delete. */
    fun deleteEvent(event: CareEvent) = viewModelScope.launch {
        events.update(event.copy(deleted = true, modifiedAt = System.currentTimeMillis()))
        refreshCompanions(event)
    }

    /** Insert new events (id == 0) or update existing ones — used by the shared LogSheet. */
    fun saveEvent(event: CareEvent) = if (event.id == 0L) logEvent(event) else updateEvent(event)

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
    fun resetChecklist() = viewModelScope.launch {
        checklist.resetAll()
        settings.markGoBagReset()
    }

    /** Replaces the whole list with the standard go-bag contents in original order. */
    fun restoreChecklistDefaults() = viewModelScope.launch {
        checklist.deleteAll()
        DEFAULT_CHECKLIST.forEachIndexed { i, label ->
            checklist.insert(ChecklistItem(label = label, sortOrder = i))
        }
        settings.markGoBagReset()
    }
}
