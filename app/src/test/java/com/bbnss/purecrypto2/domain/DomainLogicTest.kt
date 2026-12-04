package com.bbnss.purecrypto2.domain

import com.bbnss.purecrypto2.data.provider.Fixtures
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertEvaluator
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.briefing.BriefingSchedule
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AlertEvaluatorTest {
    private val eur = QuoteCurrency.EUR
    private val t0 = 1_800_000_000_000L
    private fun quote(price: Double, change1h: Double? = null, change24h: Double? = null) =
        mapOf(("bitcoin" to eur) to MarketCoin("bitcoin", "BTC", "Bitcoin", null, 1, price, change1h = change1h, change24h = change24h))

    private val above = Alert(id = 1, coinId = "bitcoin", symbol = "BTC", name = "Bitcoin", type = AlertType.PRICE_ABOVE, threshold = 50_000.0, currency = eur, repeating = true)

    @Test
    fun priceAlertFiresOnceThenRearmsAfterHysteresis() {
        val first = AlertEvaluator.evaluate(listOf(above), quote(50_100.0), t0)
        assertEquals(1, first.triggers.size)
        val fired = first.updated.single()
        assertFalse(fired.armed)
        assertTrue(fired.enabled)

        // Still above: no spam.
        assertTrue(AlertEvaluator.evaluate(listOf(fired), quote(50_500.0), t0 + 60_000).triggers.isEmpty())
        // Dips just below the threshold but inside the hysteresis band: stays disarmed.
        assertTrue(AlertEvaluator.evaluate(listOf(fired), quote(49_900.0), t0 + 120_000).updated.isEmpty())
        // Clearly below: re-armed, then fires again on the next cross.
        val rearmed = AlertEvaluator.evaluate(listOf(fired), quote(49_000.0), t0 + 180_000).updated.single()
        assertTrue(rearmed.armed)
        assertEquals(1, AlertEvaluator.evaluate(listOf(rearmed), quote(50_001.0), t0 + 240_000).triggers.size)
    }

    @Test
    fun oneShotAlertDisablesItself() {
        val result = AlertEvaluator.evaluate(listOf(above.copy(repeating = false)), quote(51_000.0), t0)
        assertFalse(result.updated.single().enabled)
    }

    @Test
    fun belowAndChangeAlerts() {
        val below = above.copy(type = AlertType.PRICE_BELOW, threshold = 45_000.0)
        assertEquals(1, AlertEvaluator.evaluate(listOf(below), quote(44_000.0), t0).triggers.size)
        assertTrue(AlertEvaluator.evaluate(listOf(below), quote(46_000.0), t0).triggers.isEmpty())

        val move = above.copy(type = AlertType.CHANGE_1H, threshold = 5.0)
        assertEquals(1, AlertEvaluator.evaluate(listOf(move), quote(1.0, change1h = -5.5), t0).triggers.size)
        assertTrue(AlertEvaluator.evaluate(listOf(move), quote(1.0, change1h = 4.9), t0).triggers.isEmpty())
        // Missing data never fires.
        assertTrue(AlertEvaluator.evaluate(listOf(move), quote(1.0, change1h = null), t0).triggers.isEmpty())
    }

    @Test
    fun changeAlertRespectsCooldownEvenIfRearmed() {
        val move = above.copy(type = AlertType.CHANGE_24H, threshold = 10.0, armed = true, lastTriggeredAt = t0)
        assertTrue(AlertEvaluator.evaluate(listOf(move), quote(1.0, change24h = 12.0), t0 + 60 * 60_000).triggers.isEmpty())
        assertEquals(1, AlertEvaluator.evaluate(listOf(move), quote(1.0, change24h = 12.0), t0 + AlertEvaluator.COOLDOWN_24H_MILLIS).triggers.size)
    }

    @Test
    fun alertsInAnotherCurrencyNeedTheirOwnQuote() {
        val usd = above.copy(currency = QuoteCurrency.USD)
        assertTrue(AlertEvaluator.evaluate(listOf(usd), quote(60_000.0), t0).triggers.isEmpty())
    }
}

class PortfolioCalculatorTest {
    private val eur = QuoteCurrency.EUR
    private fun tx(type: TxType, qty: Double, price: Double?, t: Long, coin: String = "bitcoin", currency: QuoteCurrency = eur) =
        Transaction(coinId = coin, symbol = coin.take(3).uppercase(), name = coin, imageUrl = null, type = type,
            quantity = qty, price = price, currency = currency, timestamp = t)

    private fun prices(btc: Double, eth: Double = 2_000.0, btc24h: Double? = 10.0, eth24h: Double? = -5.0) = mapOf(
        "bitcoin" to MarketCoin("bitcoin", "BTC", "Bitcoin", null, 1, btc, change24h = btc24h),
        "ethereum" to MarketCoin("ethereum", "ETH", "Ethereum", null, 2, eth, change24h = eth24h),
    )

    @Test
    fun averageCostAndPnl() {
        val txs = listOf(
            tx(TxType.BUY, 1.0, 40_000.0, 1),
            tx(TxType.BUY, 1.0, 60_000.0, 2),
            tx(TxType.SELL, 0.5, 70_000.0, 3),
        )
        val summary = PortfolioCalculator.compute(txs, prices(btc = 55_000.0), eur)
        val btc = summary.holdings.single()
        assertEquals(1.5, btc.quantity, 1e-12)
        assertEquals(75_000.0, btc.costBasis!!, 1e-6) // avg 50k × 1.5
        assertEquals(82_500.0, btc.value!!, 1e-6)
        assertEquals(7_500.0, btc.pnl!!, 1e-6)
        assertEquals(10.0, btc.pnlPct!!, 1e-9)
        assertEquals(100.0, btc.allocationPct!!, 1e-9)
    }

    @Test
    fun totalsAnd24hChange() {
        val txs = listOf(tx(TxType.BUY, 1.0, 50_000.0, 1), tx(TxType.BUY, 10.0, 1_000.0, 1, coin = "ethereum"))
        val summary = PortfolioCalculator.compute(txs, prices(btc = 55_000.0, eth = 1_900.0), eur)
        assertEquals(74_000.0, summary.totalValue, 1e-6)
        assertEquals(60_000.0, summary.totalCost!!, 1e-6)
        assertEquals(14_000.0, summary.totalPnl!!, 1e-6)
        // BTC +10% (5,000) and ETH -5% (-1,000): +4,000 on yesterday's 70,000.
        assertEquals(55_000.0 - 50_000.0 + (19_000.0 - 20_000.0), summary.change24hValue!!, 1e-6)
        assertEquals(4_000.0 / 70_000.0 * 100, summary.change24hPct!!, 1e-9)
        assertEquals("bitcoin", summary.holdings.first().coinId)
    }

    @Test
    fun unknownOrForeignCostBasisIsNotGuessed() {
        val txs = listOf(tx(TxType.BUY, 1.0, null, 1), tx(TxType.BUY, 1.0, 40_000.0, 2, currency = QuoteCurrency.USD))
        val summary = PortfolioCalculator.compute(txs, prices(btc = 50_000.0), eur)
        assertNull(summary.holdings.single().costBasis)
        assertNull(summary.totalPnl)
        assertEquals(100_000.0, summary.totalValue, 1e-6)
    }

    @Test
    fun closedPositionsDisappearAndReopenWithFreshCost() {
        val txs = listOf(
            tx(TxType.BUY, 1.0, 10_000.0, 1), tx(TxType.SELL, 1.0, 20_000.0, 2), // closed
            tx(TxType.BUY, 2.0, 30_000.0, 3, coin = "ethereum"),
            tx(TxType.SELL, 2.0, 30_000.0, 4, coin = "ethereum"), tx(TxType.BUY, 1.0, 1_500.0, 5, coin = "ethereum"),
        )
        val summary = PortfolioCalculator.compute(txs, prices(btc = 50_000.0), eur)
        assertEquals(listOf("ethereum"), summary.holdings.map { it.coinId })
        assertEquals(1_500.0, summary.holdings.single().costBasis!!, 1e-9)
    }

    @Test
    fun missingPriceIsCountedNotSummed() {
        val txs = listOf(tx(TxType.BUY, 1.0, 1.0, 1, coin = "obscure"), tx(TxType.BUY, 1.0, 50_000.0, 1))
        val summary = PortfolioCalculator.compute(txs, prices(btc = 50_000.0), eur)
        assertEquals(1, summary.unpricedCount)
        assertEquals(50_000.0, summary.totalValue, 1e-6)
    }
}

class BriefingScheduleTest {
    private val rome = TimeZone.getTimeZone("Europe/Rome")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = Calendar.getInstance(rome).apply {
        clear(); set(y, m - 1, d, h, min)
    }.timeInMillis

    @Test
    fun todayIfStillAhead_elseTomorrow() {
        assertEquals(at(2026, 12, 4, 8, 0), BriefingSchedule.nextRun(at(2026, 12, 4, 6, 30), 8 * 60, rome))
        assertEquals(at(2026, 12, 5, 8, 0), BriefingSchedule.nextRun(at(2026, 12, 4, 8, 0), 8 * 60, rome))
        assertEquals(at(2026, 12, 5, 8, 0), BriefingSchedule.nextRun(at(2026, 12, 4, 21, 0), 8 * 60, rome))
    }

    @Test
    fun keepsWallClockAcrossDst() {
        // In the night of 27-28 March 2027 the clocks move forward in Rome.
        assertEquals(at(2027, 3, 28, 8, 0), BriefingSchedule.nextRun(at(2027, 3, 27, 9, 0), 8 * 60, rome))
    }
}

class IdentityResolverTest {
    private val resolver = Fixtures.resolver()

    @Test
    fun mapsBetweenProviders() {
        assertEquals("bitcoin", resolver.canonicalFromPaprika("btc-bitcoin"))
        assertEquals("bitcoin", resolver.canonicalFromCmc(1))
        assertEquals("xmr-monero", resolver.paprikaId("monero"))
        assertEquals(328, resolver.cmcId("monero"))
    }

    @Test
    fun unknownCoinsGetPrefixedIds() {
        assertEquals("pp:zzz-unknown", resolver.canonicalFromPaprika("zzz-unknown"))
        assertEquals("zzz-unknown", resolver.paprikaId("pp:zzz-unknown"))
        assertNull(resolver.cmcId("pp:zzz-unknown"))
        assertNull(resolver.coinGeckoId("cmc:999999"))
        assertEquals("bitcoin", resolver.coinGeckoId("bitcoin"))
    }
}
