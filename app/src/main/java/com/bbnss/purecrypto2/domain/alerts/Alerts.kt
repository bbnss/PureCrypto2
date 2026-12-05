package com.bbnss.purecrypto2.domain.alerts

import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlin.math.abs

enum class AlertType {
    /** Price at or above the threshold. */
    PRICE_ABOVE,
    /** Price at or below the threshold. */
    PRICE_BELOW,
    /** |1h change| at or above threshold percent. */
    CHANGE_1H,
    /** |24h change| at or above threshold percent. */
    CHANGE_24H;

    val isPrice get() = this == PRICE_ABOVE || this == PRICE_BELOW
}

data class Alert(
    val id: Long = 0,
    val coinId: String,
    val symbol: String,
    val name: String,
    val type: AlertType,
    val threshold: Double,
    val currency: QuoteCurrency,
    val enabled: Boolean = true,
    val repeating: Boolean = false,
    val armed: Boolean = true,
    val lastTriggeredAt: Long? = null,
    val createdAt: Long = 0,
)

data class AlertTrigger(val alert: Alert, val coin: MarketCoin, val observed: Double)

data class AlertEvaluation(val triggers: List<AlertTrigger>, val updated: List<Alert>)

/**
 * Decides which alerts fire. An alert fires once when its condition becomes true, then waits until
 * the condition clearly resets (hysteresis) before it can fire again, so a price hovering around a
 * threshold doesn't spam notifications. Non-repeating alerts switch off after firing.
 */
object AlertEvaluator {
    /** Price must move back this fraction past the threshold to re-arm. */
    const val PRICE_HYSTERESIS = 0.005
    /** Change must fall below this fraction of the threshold to re-arm. */
    const val CHANGE_REARM_RATIO = 0.8
    const val COOLDOWN_1H_MILLIS = 60 * 60_000L
    const val COOLDOWN_24H_MILLIS = 6 * 60 * 60_000L

    /** The value an alert of [type] watches: price or 1h/24h change. */
    fun observed(type: AlertType, coin: MarketCoin): Double? = when (type) {
        AlertType.PRICE_ABOVE, AlertType.PRICE_BELOW -> coin.price
        AlertType.CHANGE_1H -> coin.change1h
        AlertType.CHANGE_24H -> coin.change24h
    }

    fun isMet(type: AlertType, threshold: Double, observed: Double): Boolean = when (type) {
        AlertType.PRICE_ABOVE -> observed >= threshold
        AlertType.PRICE_BELOW -> observed <= threshold
        AlertType.CHANGE_1H, AlertType.CHANGE_24H -> abs(observed) >= threshold
    }

    /** [quotes] maps (coinId, currency) to the latest quote. */
    fun evaluate(alerts: List<Alert>, quotes: Map<Pair<String, QuoteCurrency>, MarketCoin>, now: Long): AlertEvaluation {
        val triggers = mutableListOf<AlertTrigger>()
        val updated = mutableListOf<Alert>()
        for (alert in alerts) {
            if (!alert.enabled) continue
            val coin = quotes[alert.coinId to alert.currency] ?: continue
            val observed = observed(alert.type, coin) ?: continue
            val conditionMet = isMet(alert.type, alert.threshold, observed)
            val reset = when (alert.type) {
                AlertType.PRICE_ABOVE -> observed < alert.threshold * (1 - PRICE_HYSTERESIS)
                AlertType.PRICE_BELOW -> observed > alert.threshold * (1 + PRICE_HYSTERESIS)
                AlertType.CHANGE_1H, AlertType.CHANGE_24H -> abs(observed) < alert.threshold * CHANGE_REARM_RATIO
            }
            val cooldown = when (alert.type) {
                AlertType.CHANGE_1H -> COOLDOWN_1H_MILLIS
                AlertType.CHANGE_24H -> COOLDOWN_24H_MILLIS
                else -> 0L
            }
            val cooledDown = alert.lastTriggeredAt?.let { now - it >= cooldown } ?: true
            when {
                alert.armed && conditionMet && cooledDown -> {
                    triggers += AlertTrigger(alert, coin, observed)
                    updated += alert.copy(armed = false, lastTriggeredAt = now, enabled = alert.repeating)
                }
                !alert.armed && reset -> updated += alert.copy(armed = true)
            }
        }
        return AlertEvaluation(triggers, updated)
    }
}
