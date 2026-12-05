package com.bbnss.purecrypto2.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bbnss.purecrypto2.SpeculaApp
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.alerts.AlertEvaluator
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.notify.BriefingData
import com.bbnss.purecrypto2.notify.Notifier
import com.bbnss.purecrypto2.widget.Widgets
import kotlinx.coroutines.flow.first

private val Context.container: AppContainer get() = (applicationContext as SpeculaApp).container

/**
 * Periodic background work, scheduled only while an alert is on or a widget is placed: refreshes
 * the quotes widgets and alerts need, notifies the alerts that fire, redraws the widgets.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val force = inputData.getBoolean(KEY_FORCE, false)
        val widgets = Widgets.count(applicationContext) > 0
        if (widgets) {
            attempt {
                val ids = Widgets.coinsToRefresh(applicationContext)
                c.market.ensureCoins(c.settings.current().currency, ids, maxAgeMillis = if (force) 0 else REFETCH_AFTER_MILLIS)
            }
        }
        checkAlerts(c)
        if (widgets) attempt { Widgets.updateAll(applicationContext) }
        return Result.success()
    }

    private suspend fun checkAlerts(c: AppContainer) {
        // An alert that fires while notifications are off would switch itself off unseen: keep it waiting.
        if (!Notifier.canNotify(applicationContext, Notifier.CHANNEL_ALERTS)) return
        val alerts = c.alerts.enabled()
        if (alerts.isEmpty()) return
        val now = System.currentTimeMillis()
        val quotes = mutableMapOf<Pair<String, QuoteCurrency>, MarketCoin>()
        for ((currency, group) in alerts.groupBy { it.currency }) {
            val ids = group.map { it.coinId }.distinct()
            attempt { c.market.ensureCoins(currency, ids, maxAgeMillis = REFETCH_AFTER_MILLIS) }
            // Never alert on an old quote: if every source failed, wait for the next run.
            c.marketStore.storedCoins(currency, ids)
                .filter { now - it.fetchedAt <= MAX_QUOTE_AGE_MILLIS }
                .forEach { quotes[it.coin.id to currency] = it.coin }
        }
        val result = AlertEvaluator.evaluate(alerts, quotes, now)
        val triggers = result.triggers.associateBy { it.alert.id }
        for (alert in result.updated) {
            // Edited or deleted while we were fetching: drop the stale result, notify nothing.
            if (c.alerts.recordCheck(alert)) triggers[alert.id]?.let { Notifier.notifyAlert(applicationContext, it) }
        }
    }

    companion object {
        const val KEY_FORCE = "force"
        const val REFETCH_AFTER_MILLIS = 3 * 60_000L
        const val MAX_QUOTE_AGE_MILLIS = 20 * 60_000L
    }
}

/** The daily briefing: favourites, portfolio and market mood in one notification, then tomorrow's run. */
class BriefingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        val settings = c.settings.current()
        val test = inputData.getBoolean(KEY_TEST, false)
        if (!test && !settings.briefingEnabled) return Result.success()
        val now = System.currentTimeMillis()
        val scheduledAt = inputData.getLong(KEY_AT, 0L)
        // Phone off or offline all morning: a "morning" briefing in the evening is just noise.
        val tooLate = scheduledAt > 0 && now - scheduledAt > MAX_DELAY_MILLIS
        val canNotify = Notifier.canNotify(applicationContext, Notifier.CHANNEL_BRIEFING)
        if (canNotify && (test || !tooLate)) attempt { send(c, settings.currency) }
        if (!test) BackgroundWork.scheduleNextBriefing(applicationContext, settings.briefingMinutes)
        return Result.success()
    }

    private suspend fun send(c: AppContainer, currency: QuoteCurrency) {
        val favorites = c.watchlist.all()
        val transactions = c.portfolio.all()
        val ids = (favorites.map { it.id } + transactions.map { it.coinId } + DEFAULT_COINS).distinct()
        attempt { c.market.ensureCoins(currency, ids) }
        attempt { c.mood.refresh(currency) }
        val coins = c.marketStore.storedCoins(currency, ids).associate { it.coin.id to it.coin }
        val portfolio = transactions.takeIf { it.isNotEmpty() }?.let { PortfolioCalculator.compute(it, coins, currency) }
        val shown = favorites.mapNotNull { coins[it.id] }.ifEmpty { DEFAULT_COINS.mapNotNull { coins[it] } }.take(MAX_COINS)
        Notifier.notifyBriefing(applicationContext, BriefingData(currency, portfolio, shown, c.mood.observe(currency).first()))
    }

    companion object {
        const val KEY_AT = "at"
        const val KEY_TEST = "test"
        const val MAX_DELAY_MILLIS = 3 * 60 * 60_000L
        private const val MAX_COINS = 5
        private val DEFAULT_COINS = listOf("bitcoin", "ethereum")
    }
}
