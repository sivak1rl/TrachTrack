package com.trachtrack.wear

import android.content.Context
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Watch side of the phone<->watch Data Layer contract. Mirrors
 * `app/.../wear/WearSync.kt` — keep paths, keys, and type names in sync.
 *
 * Events are queued as data items under /events/<uuid> carrying type,
 * timestamp, and a watch-generated syncId (the event's cross-device identity;
 * see the phone's Database.kt); the phone inserts them into Room and deletes
 * the item. The Data Layer stores items locally and syncs over Bluetooth when
 * the phone is reachable, so logging works even while temporarily disconnected.
 */
object PhoneRelay {
    private const val PATH_EVENTS_PREFIX = "/events/"
    private const val PATH_STATUS = "/status"
    private const val PATH_REFRESH = "/refresh"
    private const val KEY_TYPE = "type"
    private const val KEY_TIMESTAMP = "timestamp"
    private const val KEY_SYNC_ID = "syncId"

    data class Status(
        val lastSuction: Long?,
        val suctionsToday: Int,
        val lastTrach: Long?,
        val lastTie: Long?,
        val lastFeed: Long?
    )

    /** Queue a care event for the phone. Returns false only on local failure. */
    suspend fun logEvent(context: Context, typeName: String): Boolean {
        val request = PutDataMapRequest.create("$PATH_EVENTS_PREFIX${UUID.randomUUID()}").apply {
            dataMap.putString(KEY_TYPE, typeName)
            dataMap.putLong(KEY_TIMESTAMP, System.currentTimeMillis())
            dataMap.putString(KEY_SYNC_ID, UUID.randomUUID().toString())
        }.asPutDataRequest().setUrgent()
        return try {
            Wearable.getDataClient(context).putDataItem(request).await()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** One-shot read of the last status the phone pushed (used by the tile). */
    suspend fun currentStatus(context: Context): Status? = try {
        val items = Wearable.getDataClient(context).dataItems.await()
        val status = items.firstOrNull { it.uri.path == PATH_STATUS }
            ?.let { parse(DataMapItem.fromDataItem(it).dataMap) }
        items.release()
        status
    } catch (e: Exception) {
        null
    }

    /** Current care status pushed by the phone, then live updates. */
    fun statusFlow(context: Context): Flow<Status> = callbackFlow {
        val client = Wearable.getDataClient(context)
        val listener = DataClient.OnDataChangedListener { events ->
            for (event in events) {
                if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == PATH_STATUS) {
                    trySend(parse(DataMapItem.fromDataItem(event.dataItem).dataMap))
                }
            }
        }
        client.addListener(listener)
        try {
            val items = client.dataItems.await()
            items.firstOrNull { it.uri.path == PATH_STATUS }
                ?.let { trySend(parse(DataMapItem.fromDataItem(it).dataMap)) }
            items.release()
        } catch (e: Exception) {
            // No status yet (never paired / phone app not opened) — stay empty.
        }
        awaitClose { client.removeListener(listener) }
    }

    /** Ask the phone to re-push /status (best effort, needs a live connection). */
    suspend fun requestRefresh(context: Context) {
        try {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            val messages = Wearable.getMessageClient(context)
            nodes.forEach { messages.sendMessage(it.id, PATH_REFRESH, ByteArray(0)).await() }
        } catch (e: Exception) {
            // Disconnected — the last synced status is still shown.
        }
    }

    private fun parse(map: DataMap) = Status(
        lastSuction = map.getLong("lastSuction", 0L).takeIf { it > 0 },
        suctionsToday = map.getInt("suctionsToday", 0),
        lastTrach = map.getLong("lastTrach", 0L).takeIf { it > 0 },
        lastTie = map.getLong("lastTie", 0L).takeIf { it > 0 },
        lastFeed = map.getLong("lastFeed", 0L).takeIf { it > 0 }
    )
}
