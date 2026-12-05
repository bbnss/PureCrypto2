package com.bbnss.purecrypto2.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bbnss.purecrypto2.MainActivity
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.data.repository.MarketMood
import com.bbnss.purecrypto2.domain.alerts.AlertTrigger
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.PortfolioSummary

/** What the morning briefing reports. */
data class BriefingData(
    val currency: QuoteCurrency,
    val portfolio: PortfolioSummary?,
    val coins: List<MarketCoin>,
    val mood: MarketMood,
)

object Notifier {
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_BRIEFING = "briefing"
    private const val BRIEFING_ID = 1
    private const val ALERT_ID_BASE = 1000
    private const val BRAND_COLOR = 0xFF006C4E.toInt()

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.notif_channel_alerts), NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = context.getString(R.string.notif_channel_alerts_desc) },
                NotificationChannel(CHANNEL_BRIEFING, context.getString(R.string.notif_channel_briefing), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = context.getString(R.string.notif_channel_briefing_desc) },
            ),
        )
    }

    /** Android 13+ asks for a runtime permission before any notification. */
    fun needsPermission(context: Context): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** False if notifications are off for the app or for [channel], or (Android 13+) not granted. */
    fun canNotify(context: Context, channel: String? = null): Boolean {
        if (needsPermission(context)) return false
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        if (channel == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun notifyAlert(context: Context, trigger: AlertTrigger) {
        val res = context.resources
        val alert = trigger.alert
        val title = AlertTexts.notificationTitle(res, trigger)
        val text = AlertTexts.notificationText(res, trigger)
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_specula)
            .setColor(BRAND_COLOR)
            .setContentTitle(title)
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, alert.id.toInt(), alert.coinId, alert.symbol, alert.name))
            .build()
        post(context, CHANNEL_ALERTS, ALERT_ID_BASE + alert.id.toInt(), notification)
    }

    /** Returns false if there was nothing worth sending. */
    fun notifyBriefing(context: Context, data: BriefingData): Boolean {
        val res = context.resources
        val locale = AlertTexts.locale(res)
        val lines = buildList {
            data.portfolio?.takeIf { it.holdings.any { h -> h.value != null } }?.let { p ->
                add(res.getString(R.string.briefing_portfolio, Formatters.price(p.totalValue, data.currency, locale), Formatters.percent(p.change24hPct, locale)))
            }
            data.coins.forEach { coin ->
                add("${coin.symbol} ${Formatters.price(coin.price, data.currency, locale)} (${Formatters.percent(coin.change24h, locale)})")
            }
            data.mood.global?.totalMarketCap?.let { cap ->
                add(res.getString(R.string.briefing_market, Formatters.compact(cap, data.mood.global.currency, locale), Formatters.percent(data.mood.global.marketCapChange24h, locale)))
            }
            data.mood.fearGreed?.let { add(res.getString(R.string.briefing_fng, it.value, res.getString(it.level.labelRes()))) }
        }
        if (lines.isEmpty()) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_BRIEFING)
            .setSmallIcon(R.drawable.ic_stat_specula)
            .setColor(BRAND_COLOR)
            .setContentTitle(res.getString(R.string.briefing_title))
            .setContentText(lines.take(2).joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, 0, null, null, null))
            .build()
        post(context, CHANNEL_BRIEFING, BRIEFING_ID, notification)
        return true
    }

    private fun post(context: Context, channel: String, id: Int, notification: Notification) {
        if (!canNotify(context, channel)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    /** Opens the app, on the coin's page when [coinId] is given. */
    private fun openIntent(context: Context, requestCode: Int, coinId: String?, symbol: String?, name: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (coinId != null) {
                putExtra(MainActivity.EXTRA_COIN_ID, coinId)
                putExtra(MainActivity.EXTRA_COIN_SYMBOL, symbol)
                putExtra(MainActivity.EXTRA_COIN_NAME, name)
            }
        }
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
