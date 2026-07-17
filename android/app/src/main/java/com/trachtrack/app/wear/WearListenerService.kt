package com.trachtrack.app.wear

import androidx.glance.appwidget.updateAll
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.trachtrack.app.data.AppDatabase
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.EventType
import com.trachtrack.app.widget.SuctionWidget
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await

/**
 * Receives care events queued by the watch app (data items under /events/),
 * inserts them into Room, deletes the queue item, and pushes fresh status back.
 */
class WearListenerService : WearableListenerService() {

    override fun onDataChanged(events: DataEventBuffer) {
        // Copy out of the buffer before it's released.
        val pending = events
            .filter {
                it.type == DataEvent.TYPE_CHANGED &&
                    it.dataItem.uri.path?.startsWith(WearContract.PATH_EVENTS_PREFIX) == true
            }
            .map { DataMapItem.fromDataItem(it.dataItem).dataMap to it.dataItem.uri }
        if (pending.isEmpty()) return

        val dao = AppDatabase.get(this).careEventDao()
        val dataClient = Wearable.getDataClient(this)
        // Runs on the service's binder thread; brief blocking DB work is fine here.
        runBlocking {
            var suctionLogged = false
            for ((map, uri) in pending) {
                val type = runCatching {
                    EventType.valueOf(map.getString(WearContract.KEY_TYPE) ?: "")
                }.getOrNull() ?: continue
                val timestamp = map.getLong(WearContract.KEY_TIMESTAMP, System.currentTimeMillis())
                // Watch-generated identity (older watch builds don't send one),
                // and dedupe in case the Data Layer redelivers before deletion.
                val syncId = map.getString(WearContract.KEY_SYNC_ID)
                    ?: java.util.UUID.randomUUID().toString()
                if (dao.bySyncId(syncId) == null) {
                    dao.insert(CareEvent(type = type, timestamp = timestamp, syncId = syncId))
                    if (type == EventType.SUCTION) suctionLogged = true
                }
                runCatching { dataClient.deleteDataItems(uri).await() }
            }
            if (suctionLogged) SuctionWidget().updateAll(this@WearListenerService)
            pushStatusToWatch(this@WearListenerService)
        }
    }

    override fun onMessageReceived(message: MessageEvent) {
        when (message.path) {
            WearContract.PATH_REFRESH -> runBlocking { pushStatusToWatch(this@WearListenerService) }
            // Watch retracting an event it queued (undo): tombstone by syncId.
            WearContract.PATH_DELETE -> runBlocking {
                val syncId = String(message.data)
                val dao = AppDatabase.get(this@WearListenerService).careEventDao()
                dao.bySyncId(syncId)?.takeIf { !it.deleted }?.let {
                    dao.update(it.copy(deleted = true, modifiedAt = System.currentTimeMillis()))
                    if (it.type == EventType.SUCTION) {
                        SuctionWidget().updateAll(this@WearListenerService)
                    }
                    pushStatusToWatch(this@WearListenerService)
                }
            }
        }
    }
}
