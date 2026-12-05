package com.bbnss.purecrypto2.notify

import android.content.res.Resources
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertTrigger
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.FearGreedLevel
import java.util.Locale

/** Texts for alerts, shared by the alerts screen and the notifications (no Compose needed). */
object AlertTexts {
    fun locale(res: Resources): Locale = res.configuration.locales[0] ?: Locale.ROOT

    /** "Above $50,000", "±5% in 24h". */
    fun condition(res: Resources, alert: Alert): String {
        val locale = locale(res)
        return when (alert.type) {
            AlertType.PRICE_ABOVE -> res.getString(R.string.cond_above, Formatters.price(alert.threshold, alert.currency, locale))
            AlertType.PRICE_BELOW -> res.getString(R.string.cond_below, Formatters.price(alert.threshold, alert.currency, locale))
            AlertType.CHANGE_1H -> res.getString(R.string.cond_1h, thresholdPercent(alert.threshold, locale))
            AlertType.CHANGE_24H -> res.getString(R.string.cond_24h, thresholdPercent(alert.threshold, locale))
        }
    }

    /** "5%", "2,5%": as the user typed it, without forced decimals. */
    fun thresholdPercent(value: Double, locale: Locale): String = Formatters.editable(value, locale, maxSignificant = 4) + "%"

    fun notificationTitle(res: Resources, trigger: AlertTrigger): String {
        val locale = locale(res)
        val alert = trigger.alert
        return when (alert.type) {
            AlertType.PRICE_ABOVE -> res.getString(R.string.notif_above, alert.name, Formatters.price(alert.threshold, alert.currency, locale))
            AlertType.PRICE_BELOW -> res.getString(R.string.notif_below, alert.name, Formatters.price(alert.threshold, alert.currency, locale))
            AlertType.CHANGE_1H -> res.getString(R.string.notif_move_1h, alert.name, Formatters.percent(trigger.observed, locale))
            AlertType.CHANGE_24H -> res.getString(R.string.notif_move_24h, alert.name, Formatters.percent(trigger.observed, locale))
        }
    }

    fun notificationText(res: Resources, trigger: AlertTrigger): String {
        val locale = locale(res)
        val now = res.getString(
            R.string.notif_now,
            Formatters.price(trigger.coin.price, trigger.alert.currency, locale),
            Formatters.percent(trigger.coin.change24h, locale),
        )
        return if (trigger.alert.repeating) now else now + "\n" + res.getString(R.string.notif_alert_off)
    }
}

/** String resource for a Fear & Greed level. */
fun FearGreedLevel.labelRes(): Int = when (this) {
    FearGreedLevel.EXTREME_FEAR -> R.string.fng_extreme_fear
    FearGreedLevel.FEAR -> R.string.fng_fear
    FearGreedLevel.NEUTRAL -> R.string.fng_neutral
    FearGreedLevel.GREED -> R.string.fng_greed
    FearGreedLevel.EXTREME_GREED -> R.string.fng_extreme_greed
}
