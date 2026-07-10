package com.trachtrack.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.EventType
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Builds shareable exports of the care log for clinic visits.
// Everything stays local: the CSV goes to cacheDir and out via the share sheet.

private val ISO = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

private fun csvCell(v: Any?): String {
    val s = v?.toString() ?: ""
    return "\"" + s.replace("\"", "\"\"") + "\""
}

fun buildCsv(events: List<CareEvent>): String = buildString {
    appendLine(
        listOf(
            "time", "type", "secretion_color", "secretion_consistency", "secretion_amount",
            "feed_ml", "feed_method", "spo2", "heart_rate", "med_name", "med_dose", "note"
        ).joinToString(",")
    )
    events.sortedBy { it.timestamp }.forEach { e ->
        appendLine(
            listOf(
                ISO.format(Date(e.timestamp)), e.type.label, e.secretionColor,
                e.secretionConsistency, e.secretionAmount, e.feedAmountMl, e.feedMethod,
                e.o2Sat, e.heartRate, e.medName, e.medDose, e.note
            ).joinToString(",") { csvCell(it) }
        )
    }
}

/** Per-day human-readable summary, oldest day first — for pasting or sharing as text. */
fun buildTextSummary(events: List<CareEvent>): String {
    if (events.isEmpty()) return "No entries in the selected range."
    val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US)
    val byDay = events.sortedBy { it.timestamp }.groupBy { dayKey.format(Date(it.timestamp)) }
    return buildString {
        appendLine("TrachTrack summary")
        byDay.forEach { (_, day) ->
            appendLine()
            appendLine(formatDay(day.first().timestamp))
            val suctions = day.filter { it.type == EventType.SUCTION }
            if (suctions.isNotEmpty()) {
                val colors = suctions.mapNotNull { it.secretionColor }.distinct()
                appendLine("  Suctions: ${suctions.size}" +
                    if (colors.isNotEmpty()) " (${colors.joinToString(", ")})" else "")
            }
            val feeds = day.filter { it.type == EventType.FEEDING }
            if (feeds.isNotEmpty()) {
                val total = feeds.sumOf { it.feedAmountMl ?: 0 }
                appendLine("  Feeds: ${feeds.size}, total $total mL")
            }
            day.filter { it.type == EventType.MEDICATION }.forEach {
                appendLine("  Med: ${listOfNotNull(it.medName, it.medDose).joinToString(" ")}" +
                    " at ${formatTime(it.timestamp)}")
            }
            val vitals = day.filter { it.type == EventType.O2_SAT }
            val sats = vitals.mapNotNull { it.o2Sat }
            if (sats.isNotEmpty()) appendLine("  SpO2: ${sats.min()}–${sats.max()}%")
            day.filter { it.type in listOf(EventType.TRACH_CHANGE, EventType.TIE_CHANGE, EventType.HME_CHANGE) }
                .forEach { appendLine("  ${it.type.label} at ${formatTime(it.timestamp)}") }
            day.mapNotNull { e -> e.note?.let { "  Note (${formatTime(e.timestamp)}): $it" } }
                .forEach { appendLine(it) }
        }
    }
}

fun shareCsv(context: Context, events: List<CareEvent>) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, "trachtrack-history.csv")
    file.writeText(buildCsv(events))
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/csv"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Export history"))
}

fun shareTextSummary(context: Context, events: List<CareEvent>) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, buildTextSummary(events))
    }
    context.startActivity(Intent.createChooser(send, "Share summary"))
}
