package com.trachtrack.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.wear.compose.material.dialog.Confirmation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Names must match EventType in the phone app's Database.kt.
private data class LogAction(val typeName: String, val label: String, val confirmation: String)

private val QUICK_ACTIONS = listOf(
    LogAction("SUCTION", "Suction", "Suction logged"),
    LogAction("FEEDING", "Feeding", "Feeding logged"),
    LogAction("TIE_CHANGE", "Tie change", "Tie change logged"),
    LogAction("HME_CHANGE", "HME change", "HME change logged"),
    LogAction("TRACH_CHANGE", "Trach change", "Trach change logged")
)

// The phone app's dark palette (Theme.kt), tuned for 3 AM use — dim teals, no harsh whites.
private val WearColors = Colors(
    primary = Color(0xFF80D4D8),
    onPrimary = Color(0xFF003739),
    secondary = Color(0xFFB1CCCC),
    onSecondary = Color(0xFF1B3435),
    background = Color.Black,
    onBackground = Color(0xFFDDE4E3),
    surface = Color(0xFF0E1514),
    onSurface = Color(0xFFDDE4E3),
    onSurfaceVariant = Color(0xFFB1CCCC)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WearApp()
        }
    }
}

@Composable
fun WearApp() {
    val context = LocalContext.current.applicationContext
    val status by remember { PhoneRelay.statusFlow(context) }
        .collectAsState(initial = null)
    // Ticks so "Xm ago" stays current while the screen is on.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberScalingLazyListState()

    LaunchedEffect(Unit) { PhoneRelay.requestRefresh(context) }

    MaterialTheme(colors = WearColors) {
        Scaffold(
            timeText = { TimeText() },
            vignette = { Vignette(VignettePosition.TopAndBottom) },
            positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
        ) {
            ScalingLazyColumn(state = listState) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Suction ${elapsed(status?.lastSuction, now)}",
                            style = MaterialTheme.typography.title3,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "${status?.suctionsToday ?: 0} today",
                            style = MaterialTheme.typography.caption1,
                            color = MaterialTheme.colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
                items(QUICK_ACTIONS.size) { i ->
                    val action = QUICK_ACTIONS[i]
                    Chip(
                        label = { Text(action.label) },
                        onClick = {
                            scope.launch {
                                val queued = PhoneRelay.logEvent(context, action.typeName)
                                confirmation = if (queued) action.confirmation else "Couldn't log"
                            }
                        },
                        colors = if (i == 0) ChipDefaults.primaryChipColors()
                        else ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Text(
                            "Trach ${elapsed(status?.lastTrach, now)}",
                            style = MaterialTheme.typography.caption1,
                            color = MaterialTheme.colors.onSurfaceVariant
                        )
                        Text(
                            "Ties ${elapsed(status?.lastTie, now)}",
                            style = MaterialTheme.typography.caption1,
                            color = MaterialTheme.colors.onSurfaceVariant
                        )
                        Text(
                            "Feed ${elapsed(status?.lastFeed, now)}",
                            style = MaterialTheme.typography.caption1,
                            color = MaterialTheme.colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
        confirmation?.let { message ->
            Confirmation(
                onTimeout = { confirmation = null },
                durationMillis = 1500,
                icon = { Icon(Icons.Rounded.Check, contentDescription = null) }
            ) {
                Text(message, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Same wording as the phone app's Util.elapsed(). Shared with the tile. */
internal fun elapsed(ts: Long?, now: Long = System.currentTimeMillis()): String {
    if (ts == null) return "no record"
    val mins = (now - ts) / 60000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        mins < 1440 -> "${mins / 60}h ${mins % 60}m ago"
        else -> "${mins / 1440}d ago"
    }
}
