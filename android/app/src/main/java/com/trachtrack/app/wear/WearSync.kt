package com.trachtrack.app.wear

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.trachtrack.app.data.AppDatabase
import com.trachtrack.app.data.EventType
import kotlinx.coroutines.tasks.await
import java.util.Calendar

/**
 * Phone side of the phone<->watch Data Layer contract. Mirrors
 * `wear/.../PhoneRelay.kt` — keep paths, keys, and type names in sync.
 * The Data Layer syncs over Bluetooth to the paired watch; no internet.
 * Event payloads carry a watch-generated syncId (the event's cross-device
 * identity, see Database.kt) so the watch could retract one by id later.
 */
object WearContract {
    const val PATH_EVENTS_PREFIX = "/events/"
    const val PATH_STATUS = "/status"
    const val PATH_REFRESH = "/refresh"
    // Message whose payload is the raw syncId string to tombstone (watch undo).
    const val PATH_DELETE = "/delete"
    const val KEY_TYPE = "type"
    const val KEY_TIMESTAMP = "timestamp"
    const val KEY_SYNC_ID = "syncId"
}

/** Event types shown on the watch status screen — a change to one warrants a push. */
val WATCH_STATUS_TYPES = setOf(
    EventType.SUCTION, EventType.TRACH_CHANGE, EventType.TIE_CHANGE, EventType.FEEDING
)

/**
 * Push current care status to the paired watch. Best effort: silently a no-op
 * when no watch is paired or Play services is unavailable.
 */
suspend fun pushStatusToWatch(context: Context) {
    val dao = AppDatabase.get(context).careEventDao()
    val startOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val request = PutDataMapRequest.create(WearContract.PATH_STATUS).apply {
        dataMap.putLong("lastSuction", dao.lastOfTypeOnce(EventType.SUCTION) ?: 0L)
        dataMap.putInt("suctionsToday", dao.countSinceOnce(EventType.SUCTION, startOfToday))
        dataMap.putLong("lastTrach", dao.lastOfTypeOnce(EventType.TRACH_CHANGE) ?: 0L)
        dataMap.putLong("lastTie", dao.lastOfTypeOnce(EventType.TIE_CHANGE) ?: 0L)
        dataMap.putLong("lastFeed", dao.lastOfTypeOnce(EventType.FEEDING) ?: 0L)
    }.asPutDataRequest().setUrgent()
    try {
        Wearable.getDataClient(context).putDataItem(request).await()
    } catch (e: Exception) {
        // No watch / no Play services — companion sync is best effort.
    }
}
