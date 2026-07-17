package com.trachtrack.app.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

// ---------- Entities ----------

enum class EventType(val label: String) {
    SUCTION("Suction"),
    TRACH_CHANGE("Trach change"),
    TIE_CHANGE("Tie change"),
    HME_CHANGE("HME change"),
    FEEDING("Feeding"),
    MEDICATION("Medication"),
    O2_SAT("O2 / vitals"),
    NOTE("Note")
}

@Entity(tableName = "care_events")
data class CareEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: EventType,
    val timestamp: Long = System.currentTimeMillis(),
    // Device-sync identity (see sync/DeviceSync.kt): stable cross-device id,
    // last-write-wins stamp, and tombstone. Deletes must be soft — set
    // deleted = true via the DAO update, never DAO delete — so they sync.
    val syncId: String = java.util.UUID.randomUUID().toString(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val deleted: Boolean = false,
    // Suction-specific
    val secretionColor: String? = null,      // clear / white / yellow / green / blood-tinged
    val secretionConsistency: String? = null, // thin / thick
    val secretionAmount: String? = null,      // small / moderate / large
    // Feeding-specific
    val feedAmountMl: Int? = null,
    val feedMethod: String? = null,           // bottle / NG / G-tube / oral trial
    // Vitals
    val o2Sat: Int? = null,
    val heartRate: Int? = null,
    // Medication
    val medName: String? = null,
    val medDose: String? = null,
    // Free text on anything
    val note: String? = null
)

@Entity(tableName = "supplies")
data class SupplyItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val quantity: Int,
    val lowThreshold: Int,
    val notes: String? = null
)

@Entity(tableName = "checklist_items")
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val checked: Boolean = false,
    val sortOrder: Int = 0
)

// ---------- DAOs ----------

// Distinct med name + dose combos, for one-tap re-logging of recurring meds.
data class MedPreset(val medName: String, val medDose: String?)

@Dao
interface CareEventDao {
    @Insert suspend fun insert(event: CareEvent): Long
    @Update suspend fun update(event: CareEvent)

    @Query(
        "SELECT DISTINCT medName, medDose FROM care_events " +
        "WHERE type = 'MEDICATION' AND medName IS NOT NULL AND deleted = 0 ORDER BY medName"
    )
    fun medPresets(): Flow<List<MedPreset>>

    @Query("SELECT * FROM care_events WHERE deleted = 0 ORDER BY timestamp DESC")
    fun recent(): Flow<List<CareEvent>>

    @Query("SELECT * FROM care_events WHERE timestamp >= :since AND deleted = 0 ORDER BY timestamp DESC")
    fun since(since: Long): Flow<List<CareEvent>>

    @Query("SELECT COUNT(*) FROM care_events WHERE type = :type AND timestamp >= :since AND deleted = 0")
    fun countSince(type: EventType, since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM care_events WHERE type = :type AND timestamp >= :since AND deleted = 0")
    suspend fun countSinceOnce(type: EventType, since: Long): Int

    @Query("SELECT MAX(timestamp) FROM care_events WHERE type = :type AND deleted = 0")
    fun lastOfType(type: EventType): Flow<Long?>

    @Query("SELECT MAX(timestamp) FROM care_events WHERE type = :type AND deleted = 0")
    suspend fun lastOfTypeOnce(type: EventType): Long?

    // Sync-facing: tombstones included so deletes propagate.
    @Query("SELECT * FROM care_events")
    suspend fun allIncludingDeleted(): List<CareEvent>

    @Query("SELECT * FROM care_events WHERE syncId = :syncId LIMIT 1")
    suspend fun bySyncId(syncId: String): CareEvent?
}

@Dao
interface SupplyDao {
    @Insert suspend fun insert(item: SupplyItem)
    @Update suspend fun update(item: SupplyItem)
    @Delete suspend fun delete(item: SupplyItem)

    @Query("SELECT * FROM supplies ORDER BY name")
    fun all(): Flow<List<SupplyItem>>

    @Query("SELECT COUNT(*) FROM supplies WHERE quantity <= lowThreshold")
    fun lowCount(): Flow<Int>
}

@Dao
interface ChecklistDao {
    @Insert suspend fun insert(item: ChecklistItem)
    @Update suspend fun update(item: ChecklistItem)
    @Delete suspend fun delete(item: ChecklistItem)

    @Query("SELECT * FROM checklist_items ORDER BY sortOrder, id")
    fun all(): Flow<List<ChecklistItem>>

    @Query("UPDATE checklist_items SET checked = 0")
    suspend fun resetAll()

    @Query("DELETE FROM checklist_items")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM checklist_items")
    suspend fun count(): Int
}

// ---------- Database ----------

class Converters {
    @TypeConverter fun fromEventType(t: EventType): String = t.name
    @TypeConverter fun toEventType(s: String): EventType = EventType.valueOf(s)
}

@Database(
    entities = [CareEvent::class, SupplyItem::class, ChecklistItem::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun careEventDao(): CareEventDao
    abstract fun supplyDao(): SupplyDao
    abstract fun checklistDao(): ChecklistDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        // v2: device-sync fields. Existing rows get random syncIds (hex, not
        // canonical UUID — only uniqueness matters) and modifiedAt = timestamp.
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE care_events ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE care_events ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE care_events ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE care_events SET syncId = lower(hex(randomblob(16))), modifiedAt = timestamp")
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "trachtrack.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}

// Default emergency go-bag contents, seeded on first launch.
val DEFAULT_CHECKLIST = listOf(
    "Spare trach tube (same size)",
    "Spare trach tube (one size smaller)",
    "Obturator",
    "Suction catheters",
    "Portable suction machine (charged)",
    "Ambu bag with trach adapter",
    "Saline bullets",
    "Water-based lubricant",
    "Spare trach ties",
    "Blunt-tip scissors",
    "HMEs",
    "Gauze / split sponges",
    "Pulse oximeter (charged)",
    "Emergency contact card"
)
