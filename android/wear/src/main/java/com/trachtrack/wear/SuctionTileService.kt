package com.trachtrack.wear

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.Button
import androidx.wear.protolayout.material.ButtonColors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Watch-face tile: last-suction status plus a one-tap log button, so a
 * suction can be recorded without even opening the watch app. The button's
 * LoadAction re-invokes onTileRequest with CLICK_LOG; logging queues through
 * PhoneRelay (works while the phone is out of reach) and the tile answers
 * with a "Logged" confirmation frame.
 */
class SuctionTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onTileRequest(
        request: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = CallbackToFutureAdapter.getFuture { completer ->
        scope.launch {
            try {
                val logged = request.currentState.lastClickableId == CLICK_LOG &&
                    PhoneRelay.logEvent(applicationContext, "SUCTION")
                val status = PhoneRelay.currentStatus(applicationContext)
                completer.set(buildTile(request, status, logged))
            } catch (e: Exception) {
                completer.setException(e)
            }
        }
        "SuctionTileRequest"
    }

    override fun onTileResourcesRequest(
        request: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        completer.set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())
        "SuctionTileResources"
    }

    private fun buildTile(
        request: RequestBuilders.TileRequest,
        status: PhoneRelay.Status?,
        logged: Boolean
    ): TileBuilders.Tile {
        val context = applicationContext
        val theme = requireNotNull(request.deviceConfiguration)

        val statusLine = if (logged) "Logged ✓" else
            "Suction ${elapsed(status?.lastSuction)}"
        val countLine = "${status?.suctionsToday ?: 0} today"

        val content = LayoutElementBuilders.Column.Builder()
            .addContent(
                Text.Builder(context, statusLine)
                    .setTypography(Typography.TYPOGRAPHY_TITLE3)
                    .setColor(argb(COLOR_ON_SURFACE))
                    .build()
            )
            .addContent(
                Text.Builder(context, countLine)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(COLOR_MUTED))
                    .build()
            )
            .build()

        val layout = PrimaryLayout.Builder(theme)
            .setResponsiveContentInsetEnabled(true)
            .setContent(content)
            .setPrimaryChipContent(
                Button.Builder(
                    context,
                    Clickable.Builder()
                        .setId(CLICK_LOG)
                        .setOnClick(androidx.wear.protolayout.ActionBuilders.LoadAction.Builder().build())
                        .build()
                )
                    .setTextContent("Log suction")
                    .setSize(androidx.wear.protolayout.DimensionBuilders.dp(52f))
                    .setButtonColors(ButtonColors(COLOR_PRIMARY, COLOR_ON_PRIMARY))
                    .build()
            )
            .build()

        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            // Re-render every minute so the elapsed text stays roughly fresh
            // (and so a "Logged ✓" frame reverts to the normal status).
            .setFreshnessIntervalMillis(60_000)
            .setTileTimeline(
                TimelineBuilders.Timeline.Builder()
                    .addTimelineEntry(
                        TimelineBuilders.TimelineEntry.Builder()
                            .setLayout(
                                LayoutElementBuilders.Layout.Builder()
                                    .setRoot(layout)
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val CLICK_LOG = "log"

        // Dark 3 AM palette, matching WearColors in MainActivity.kt.
        private const val COLOR_PRIMARY = 0xFF80D4D8.toInt()
        private const val COLOR_ON_PRIMARY = 0xFF003739.toInt()
        private const val COLOR_ON_SURFACE = 0xFFDDE4E3.toInt()
        private const val COLOR_MUTED = 0xFFB1CCCC.toInt()
    }
}
