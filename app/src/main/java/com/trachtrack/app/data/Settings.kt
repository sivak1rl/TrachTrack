package com.trachtrack.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Care intervals and reminder preferences, SharedPreferences-backed.
 * A null interval means that overdue highlighting / reminder is off.
 */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("trachtrack_settings", Context.MODE_PRIVATE)

    private fun intOrNull(key: String): Int? =
        if (prefs.contains(key)) prefs.getInt(key, 0) else null

    private val _trachChangeIntervalDays = MutableStateFlow(intOrNull(KEY_TRACH_DAYS))
    val trachChangeIntervalDays: StateFlow<Int?> = _trachChangeIntervalDays

    private val _tieChangeIntervalHours = MutableStateFlow(intOrNull(KEY_TIE_HOURS))
    val tieChangeIntervalHours: StateFlow<Int?> = _tieChangeIntervalHours

    private val _goBagCheckIntervalDays = MutableStateFlow(intOrNull(KEY_GOBAG_DAYS))
    val goBagCheckIntervalDays: StateFlow<Int?> = _goBagCheckIntervalDays

    private val _remindersEnabled = MutableStateFlow(prefs.getBoolean(KEY_REMINDERS, false))
    val remindersEnabled: StateFlow<Boolean> = _remindersEnabled

    private val _lastGoBagResetAt = MutableStateFlow(
        prefs.getLong(KEY_GOBAG_RESET, 0L).takeIf { it > 0 }
    )
    val lastGoBagResetAt: StateFlow<Long?> = _lastGoBagResetAt

    fun setTrachChangeIntervalDays(days: Int?) {
        prefs.edit().apply { if (days == null) remove(KEY_TRACH_DAYS) else putInt(KEY_TRACH_DAYS, days) }.apply()
        _trachChangeIntervalDays.value = days
    }

    fun setTieChangeIntervalHours(hours: Int?) {
        prefs.edit().apply { if (hours == null) remove(KEY_TIE_HOURS) else putInt(KEY_TIE_HOURS, hours) }.apply()
        _tieChangeIntervalHours.value = hours
    }

    fun setGoBagCheckIntervalDays(days: Int?) {
        prefs.edit().apply { if (days == null) remove(KEY_GOBAG_DAYS) else putInt(KEY_GOBAG_DAYS, days) }.apply()
        _goBagCheckIntervalDays.value = days
    }

    fun setRemindersEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_REMINDERS, enabled).apply()
        _remindersEnabled.value = enabled
    }

    fun markGoBagReset(at: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_GOBAG_RESET, at).apply()
        _lastGoBagResetAt.value = at
    }

    companion object {
        private const val KEY_TRACH_DAYS = "trach_change_interval_days"
        private const val KEY_TIE_HOURS = "tie_change_interval_hours"
        private const val KEY_GOBAG_DAYS = "gobag_check_interval_days"
        private const val KEY_REMINDERS = "reminders_enabled"
        private const val KEY_GOBAG_RESET = "last_gobag_reset_at"

        @Volatile private var INSTANCE: Settings? = null

        fun get(context: Context): Settings =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Settings(context.applicationContext).also { INSTANCE = it }
            }
    }
}
