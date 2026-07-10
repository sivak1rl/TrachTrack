package com.trachtrack.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trachtrack.app.MainViewModel
import com.trachtrack.app.data.EventType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DAY_MS = 86_400_000L
private const val WINDOW_DAYS = 14

// Canonical secretion order: clinically benign → concerning.
private val SECRETION_ORDER = listOf("Clear", "White", "Yellow", "Green", "Blood-tinged")

@Composable
fun TrendsScreen(vm: MainViewModel) {
    val events by vm.trendEvents.collectAsStateWithLifecycle()

    val dayStarts = remember(events) {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(WINDOW_DAYS - 1))
        }
        List(WINDOW_DAYS) { i ->
            (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, i) }.timeInMillis
        }
    }
    fun countsPerDay(predicate: (com.trachtrack.app.data.CareEvent) -> Int): List<Int> =
        dayStarts.map { d -> events.filter { it.timestamp in d until d + DAY_MS }.sumOf(predicate) }

    val suctionsPerDay = remember(events, dayStarts) {
        countsPerDay { if (it.type == EventType.SUCTION) 1 else 0 }
    }
    val feedMlPerDay = remember(events, dayStarts) {
        countsPerDay { if (it.type == EventType.FEEDING) it.feedAmountMl ?: 0 else 0 }
    }
    val secretionCounts = remember(events) {
        val raw = events.filter { it.type == EventType.SUCTION }
            .mapNotNull { it.secretionColor }
            .groupingBy { it }.eachCount()
        SECRETION_ORDER.mapNotNull { label -> raw[label]?.let { label to it } }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Trends", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Last $WINDOW_DAYS days",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (events.isEmpty()) {
            item {
                Text(
                    "Nothing logged in the last $WINDOW_DAYS days yet — charts will appear as entries accumulate.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            item {
                ChartCard("Suctions per day") {
                    DailyBarChart(
                        values = suctionsPerDay,
                        dayStarts = dayStarts,
                        barColor = MaterialTheme.colorScheme.primary
                    )
                }
            }
            item {
                ChartCard("Feed volume per day (mL)") {
                    DailyBarChart(
                        values = feedMlPerDay,
                        dayStarts = dayStarts,
                        barColor = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            if (secretionCounts.isNotEmpty()) {
                item {
                    ChartCard("Secretion color (suction entries)") {
                        CategoryBars(counts = secretionCounts)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable () -> Unit) {
    Card {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            content()
        }
    }
}

/** Rounds up to 1/2/5 × 10^k so the top gridline lands on a clean number. */
private fun niceCeil(v: Int): Int {
    if (v <= 1) return 1
    var step = 1
    while (true) {
        for (m in listOf(step, 2 * step, 5 * step)) if (v <= m) return m
        step *= 10
    }
}

@Composable
private fun DailyBarChart(
    values: List<Int>,
    dayStarts: List<Long>,
    barColor: Color
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)
    val dayFmt = remember { SimpleDateFormat("d", Locale.getDefault()) }
    val maxValue = niceCeil(values.max())
    val peakIndex = values.indexOf(values.max())

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
    ) {
        val labelBand = 16.dp.toPx()          // x-axis labels below the plot
        val topPad = 14.dp.toPx()             // room for the peak value label
        val plotH = size.height - labelBand - topPad
        val band = size.width / values.size
        val barW = minOf(24.dp.toPx(), band - 2.dp.toPx())
        val corner = 4.dp.toPx()

        // Hairline gridlines at the top (nice max) and midpoint; baseline solid.
        listOf(0f, 0.5f, 1f).forEach { f ->
            val y = topPad + plotH * (1 - f)
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        val topLabel = measurer.measure(maxValue.toString(), labelStyle)
        drawText(topLabel, topLeft = Offset(0f, topPad - topLabel.size.height - 2.dp.toPx()))

        values.forEachIndexed { i, v ->
            val x = band * i + (band - barW) / 2
            if (v > 0) {
                val h = plotH * v / maxValue
                val top = topPad + plotH - h
                // 4px rounded data-end, square at the baseline.
                val path = Path().apply {
                    addRoundRect(
                        RoundRect(
                            Rect(x, top, x + barW, topPad + plotH),
                            topLeft = CornerRadius(corner),
                            topRight = CornerRadius(corner)
                        )
                    )
                }
                drawPath(path, barColor)
                // Selective labeling: only the peak bar carries its value.
                if (i == peakIndex) {
                    val t = measurer.measure(v.toString(), labelStyle)
                    drawText(
                        t,
                        topLeft = Offset(
                            (x + barW / 2 - t.size.width / 2)
                                .coerceIn(0f, size.width - t.size.width),
                            top - t.size.height - 2.dp.toPx()
                        )
                    )
                }
            }
            // Day-of-month label every other day.
            if (i % 2 == 0) {
                val t = measurer.measure(dayFmt.format(Date(dayStarts[i])), labelStyle)
                drawText(
                    t,
                    topLeft = Offset(
                        (x + barW / 2 - t.size.width / 2)
                            .coerceIn(0f, size.width - t.size.width),
                        topPad + plotH + 2.dp.toPx()
                    )
                )
            }
        }
        // Redraw baseline over bar bottoms so bars sit ON it, not over it.
        drawLine(
            gridColor,
            Offset(0f, topPad + plotH),
            Offset(size.width, topPad + plotH),
            strokeWidth = 1f
        )
    }
}

/**
 * Horizontal labeled bars: identity comes from the text label, never from color,
 * so the "secretion color" categories don't rely on rendering literal colors.
 */
@Composable
private fun CategoryBars(counts: List<Pair<String, Int>>) {
    val max = counts.maxOf { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        counts.forEach { (label, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(92.dp)
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(14.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(n / max.toFloat())
                            .fillMaxHeight()
                            .background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
                            )
                    )
                }
                Text(
                    "$n",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}
