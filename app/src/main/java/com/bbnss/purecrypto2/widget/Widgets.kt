package com.bbnss.purecrypto2.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.bbnss.purecrypto2.SpeculaApp
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.work.BackgroundWork
import kotlinx.coroutines.launch

internal val Context.appContainer: AppContainer get() = (applicationContext as SpeculaApp).container

enum class WidgetKind { COIN, WATCHLIST, PORTFOLIO }

/** Bookkeeping shared by the three widgets. */
object Widgets {
    /** Whether the launcher lets the app place a widget itself (Android 8+, most launchers). */
    fun canPin(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AppWidgetManager.getInstance(context)?.isRequestPinAppWidgetSupported == true

    /** Asks the launcher to place a widget; it shows its own confirmation. */
    fun requestPin(context: Context, kind: WidgetKind) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val receiver = when (kind) {
            WidgetKind.COIN -> CoinWidgetReceiver::class.java
            WidgetKind.WATCHLIST -> WatchlistWidgetReceiver::class.java
            WidgetKind.PORTFOLIO -> PortfolioWidgetReceiver::class.java
        }
        // Pinned widgets skip the configuration screen: open it once the coin widget is placed.
        val callback = if (kind == WidgetKind.COIN) {
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, CoinWidgetConfigActivity::class.java),
                mutable or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        } else {
            null
        }
        AppWidgetManager.getInstance(context)?.requestPinAppWidget(ComponentName(context, receiver), null, callback)
    }

    private val receivers = listOf(CoinWidgetReceiver::class.java, WatchlistWidgetReceiver::class.java, PortfolioWidgetReceiver::class.java)

    fun count(context: Context, removed: IntArray = IntArray(0)): Int {
        val manager = AppWidgetManager.getInstance(context) ?: return 0
        return receivers.sumOf { receiver ->
            manager.getAppWidgetIds(ComponentName(context, receiver)).count { it !in removed }
        }
    }

    /** Re-reads which widgets exist and which coins they show (for scheduling and for keeping quotes). */
    suspend fun refreshState(context: Context, removed: IntArray = IntArray(0)) {
        val c = context.appContainer
        c.widgetCount.value = count(context, removed)
        c.widgetCoinIds.value = attempt { singleCoinIds(context) }.orEmpty()
    }

    fun refreshStateAsync(context: Context, removed: IntArray = IntArray(0)) {
        val c = context.appContainer
        c.appScope.launch { refreshState(context, removed) }
    }

    suspend fun updateAll(context: Context) {
        CoinWidget().updateAll(context)
        WatchlistWidget().updateAll(context)
        PortfolioWidget().updateAll(context)
    }

    /** Coins the installed widgets show. */
    suspend fun coinsToRefresh(context: Context): Set<String> {
        val manager = GlanceAppWidgetManager(context)
        return context.appContainer.widgets.coinsToRefresh(
            singleCoins = singleCoinIds(context),
            watchlist = manager.getGlanceIds(WatchlistWidget::class.java).isNotEmpty(),
            portfolio = manager.getGlanceIds(PortfolioWidget::class.java).isNotEmpty(),
        )
    }

    private suspend fun singleCoinIds(context: Context): Set<String> =
        GlanceAppWidgetManager(context).getGlanceIds(CoinWidget::class.java)
            .map { CoinWidget.refOf(getAppWidgetState(context, PreferencesGlanceStateDefinition, it)).id }
            .toSet()
}

/** Tap on a widget's refresh button: fetch now (when online) and redraw. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        BackgroundWork.refreshNow(context)
    }
}

/** Keeps the widget count up to date as widgets are added and removed. */
abstract class SpeculaWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Widgets.refreshStateAsync(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        Widgets.refreshStateAsync(context, removed = appWidgetIds)
    }
}

class CoinWidgetReceiver : SpeculaWidgetReceiver() {
    override val glanceAppWidget = CoinWidget()
}

class WatchlistWidgetReceiver : SpeculaWidgetReceiver() {
    override val glanceAppWidget = WatchlistWidget()
}

class PortfolioWidgetReceiver : SpeculaWidgetReceiver() {
    override val glanceAppWidget = PortfolioWidget()
}
