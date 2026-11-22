package dev.depish.money_time.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import androidx.wear.tiles.tile
import androidx.wear.tiles.timeline
import androidx.wear.tiles.timelineEntry
import dev.depish.money_time.MoneyTimeApplication
import dev.depish.money_time.data.TransactionType
import dev.depish.money_time.format.ConvertedTotal
import dev.depish.money_time.format.formatTotal
import dev.depish.money_time.presentation.MainActivity
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.first

/**
 * Today's spending at a glance, with a button that goes straight to the category dial: the
 * quickest way to book an expense without opening the app first.
 */
class ExpensesTileService : Material3TileService() {

    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val repository = (application as MoneyTimeApplication).repository
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startOfToday = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val startOfMonth = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val todayTotal = repository.convertedTotal(EXPENSE, startOfToday).first()
        val monthTotal = repository.convertedTotal(EXPENSE, startOfMonth).first()

        val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return tile(
            timeline = timeline(timelineEntry(layout(todayTotal, monthTotal, YearMonth.from(today)))),
            // "Today" turns into yesterday at midnight; the tile must not keep showing it.
            freshness = (nextMidnight - System.currentTimeMillis()).coerceAtLeast(60_000).milliseconds,
        )
    }

    private fun MaterialScope.layout(
        todayTotal: ConvertedTotal,
        monthTotal: ConvertedTotal,
        month: YearMonth,
    ): LayoutElement = primaryLayout(
        titleSlot = { text("Сегодня".layoutString) },
        mainSlot = {
            column(
                text(
                    // Bare number, as on the app's home screen: "руб." does not fit a round tile.
                    text = formatTotal(todayTotal, withCurrency = false).layoutString,
                    typography = Typography.NUMERAL_MEDIUM,
                ),
                text(
                    text = "За ${monthName(month)}: ${formatTotal(monthTotal)}".layoutString,
                    typography = Typography.BODY_SMALL,
                    color = colorScheme.onSurfaceVariant,
                ),
            )
        },
        bottomSlot = {
            // Text, not a "+" icon: images in a tile need a newer system renderer than some watches have.
            textEdgeButton(
                onClick = openApp(context, MainActivity.OPEN_ADD_EXPENSE),
                modifier = LayoutModifier.contentDescription("Добавить расход"),
            ) {
                text("Добавить".layoutString)
            }
        },
        onClick = openApp(context, destination = null),
    )

    companion object {
        private val EXPENSE = TransactionType.EXPENSE.storageValue

        /** Redraws the tile; called whenever the expenses or rates behind it change. */
        fun requestUpdate(context: Context) {
            TileService.getUpdater(context).requestUpdate(ExpensesTileService::class.java)
        }
    }
}

/** "ноябрь": the standalone form, which is what "за ноябрь" takes. */
private fun monthName(month: YearMonth): String =
    month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("ru"))

private fun openApp(context: Context, destination: String?): Clickable {
    val activity = ActionBuilders.AndroidActivity.Builder()
        .setPackageName(context.packageName)
        .setClassName(MainActivity::class.java.name)
        .apply {
            if (destination != null) {
                addKeyToExtraMapping(
                    MainActivity.EXTRA_OPEN,
                    ActionBuilders.AndroidStringExtra.Builder().setValue(destination).build(),
                )
            }
        }
        .build()
    return Clickable.Builder()
        .setId(destination ?: "open_app")
        .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity).build())
        .build()
}
