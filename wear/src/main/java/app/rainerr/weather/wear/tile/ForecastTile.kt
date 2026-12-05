package app.rainerr.weather.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.rainerr.weather.data.WatchPayload
import app.rainerr.weather.domain.Condition
import app.rainerr.weather.domain.Live
import app.rainerr.weather.wear.MainActivity
import app.rainerr.weather.wear.WatchData
import app.rainerr.weather.wear.WatchText
import app.rainerr.weather.wear.format
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

/** One glance: the place, the temperature now, rain in the next hours and the four hours ahead. */
class ForecastTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        scope.future {
            val p = WatchData.current(this@ForecastTile)
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                // "Now" moves on between forecasts; the system asks again after this long.
                .setFreshnessIntervalMillis(15 * 60 * 1000L)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(clickable(if (p == null) empty() else layout(p))))
                .build()
        }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        scope.future {
            val b = ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION)
            for (res in allIcons()) {
                b.addIdToImageMapping(
                    resources.getResourceEntryName(res),
                    ResourceBuilders.ImageResource.Builder()
                        .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build())
                        .build(),
                )
            }
            b.build()
        }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun layout(p: WatchPayload): LayoutElement {
        val f = p.forecast
        val fmt = format(p.settings)
        val now = WatchData.nowSec()
        val zone = Live.zone(f)
        val cur = Live.current(f, now)
        val rain = WatchText.rain(f, fmt, now)
        val hours = Live.upcomingHours(f, now).drop(1).take(4)
        val feelsLike = p.settings.widgetFeelsLike

        val main = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(image(Condition.icon(cur.code, cur.isDay), 44f))
            .addContent(spacer(width = 6f))
            .addContent(text(fmt.temp(WatchText.nowTemp(cur, feelsLike)), 40f, WHITE, bold = true))
        // With "Feels like on widgets" on, a small mark after the figure, as on the phone's widgets.
        if (feelsLike) main.addContent(spacer(width = 4f)).addContent(text("feels\nlike", 11f, DIM, maxLines = 2))

        val strip = LayoutElementBuilders.Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
        hours.forEachIndexed { i, h ->
            if (i > 0) strip.addContent(spacer(width = 10f))
            strip.addContent(
                LayoutElementBuilders.Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(text(fmt.hour(h.time, zone), 11f, DIM))
                    .addContent(image(Condition.icon(h.code, h.isDay), 22f))
                    .addContent(text(fmt.temp(WatchText.hourTemp(h, feelsLike)), 13f, WHITE))
                    .build(),
            )
        }

        return LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(p.location.name, 12f, DIM))
            .addContent(main.build())
            .addContent(text(listOfNotNull(Condition.label(cur.code), WatchText.highLow(f, fmt, now)).joinToString(" · "), 12f, WHITE))
            .addContent(spacer(height = 2f))
            .addContent(text(WatchText.rainSentence(f, fmt, now), 12f, if (rain.wet) RAIN else DIM, maxLines = 2))
            .addContent(spacer(height = 8f))
            .addContent(strip.build())
            .build()
    }

    private fun empty(): LayoutElement = text("Open Rainerr on your phone to choose a place", 14f, WHITE, maxLines = 3)

    /** Tapping anywhere opens the app. */
    private fun clickable(content: LayoutElement): LayoutElement {
        val open = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name).build(),
            ).build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(ModifiersBuilders.Clickable.Builder().setId("open").setOnClick(open).build())
                    .setPadding(ModifiersBuilders.Padding.Builder().setStart(dp(16f)).setEnd(dp(16f)).build())
                    .build(),
            )
            .addContent(content)
            .build()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 1): LayoutElement =
        LayoutElementBuilders.Text.Builder()
            .setText(s)
            .setMaxLines(maxLines)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .setFontStyle(
                LayoutElementBuilders.FontStyle.Builder()
                    .setSize(sp(size))
                    .setColor(argb(color))
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    private fun image(res: Int, size: Float): LayoutElement =
        LayoutElementBuilders.Image.Builder()
            .setResourceId(resources.getResourceEntryName(res))
            .setWidth(dp(size)).setHeight(dp(size))
            .build()

    private fun spacer(width: Float = 0f, height: Float = 0f): LayoutElement =
        LayoutElementBuilders.Spacer.Builder().setWidth(dp(width)).setHeight(dp(height)).build()

    companion object {
        // Icons are named by their resource names, which stay the same from build to build.
        private const val RESOURCES_VERSION = "icons-1"
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val DIM = 0xFFB4C0CE.toInt()
        private const val RAIN = 0xFF6CB4FF.toInt()

        /** Every weather icon a forecast can show. */
        fun allIcons(): List<Int> = (0..99).flatMap { listOf(Condition.icon(it, true), Condition.icon(it, false)) }.distinct()
    }
}
