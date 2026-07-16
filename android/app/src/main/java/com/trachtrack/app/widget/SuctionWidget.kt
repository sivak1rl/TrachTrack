package com.trachtrack.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.trachtrack.app.data.AppDatabase
import com.trachtrack.app.data.CareEvent
import com.trachtrack.app.data.EventType
import com.trachtrack.app.ui.screens.elapsed
import com.trachtrack.app.wear.pushStatusToWatch
import java.util.Calendar

/**
 * Home-screen widget: last-suction status plus a one-tap log button,
 * so a suction can be recorded without unlocking into the app.
 */
class SuctionWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = AppDatabase.get(context).careEventDao()
        val last = dao.lastOfTypeOnce(EventType.SUCTION)
        val startOfToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = dao.countSinceOnce(EventType.SUCTION, startOfToday)

        provideContent {
            // Matches the app surfaces: light F4FBFA / dark 0E1514, teal accents.
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(Color(0xFFF4FBFA), Color(0xFF0E1514)))
                    .cornerRadius(16.dp)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Suction ${elapsed(last)} · $today today",
                    style = TextStyle(
                        color = ColorProvider(Color(0xFF002021), Color(0xFF9CF1F4)),
                        fontSize = 13.sp
                    )
                )
                Spacer(GlanceModifier.height(8.dp))
                Button(
                    text = "Log suction",
                    onClick = actionRunCallback<LogSuctionAction>()
                )
            }
        }
    }
}

class LogSuctionAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        AppDatabase.get(context).careEventDao().insert(CareEvent(type = EventType.SUCTION))
        SuctionWidget().updateAll(context)
        pushStatusToWatch(context)
    }
}

class SuctionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SuctionWidget()
}
