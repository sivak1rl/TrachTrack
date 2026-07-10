package com.trachtrack.app.ui.screens

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatTime(ts: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))

fun formatDateTime(ts: Long): String =
    SimpleDateFormat("EEE MMM d, h:mm a", Locale.getDefault()).format(Date(ts))

fun formatDay(ts: Long): String =
    SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date(ts))

/** "2h 15m ago", "3d ago", or "just now" */
fun elapsed(ts: Long?, now: Long = System.currentTimeMillis()): String {
    if (ts == null) return "no record"
    val mins = (now - ts) / 60000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        mins < 1440 -> "${mins / 60}h ${mins % 60}m ago"
        else -> "${mins / 1440}d ago"
    }
}
