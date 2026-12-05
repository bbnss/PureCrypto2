package com.bbnss.purecrypto2.domain

import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.core.time.LocalDates
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.PriceLookup
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class PortfolioHelpersTest {
    private val day = 24 * 60 * 60_000L

    private fun tx(id: Long, type: TxType, qty: Double, time: Long, price: Double? = 100.0, currency: QuoteCurrency = QuoteCurrency.EUR) =
        Transaction(id, "bitcoin", "BTC", "Bitcoin", null, type, qty, price, currency, time)

    @Test
    fun heldQuantityAtADate_ignoresTheEditedTransaction() {
        val txs = listOf(
            tx(1, TxType.BUY, 1.0, 10 * day),
            tx(2, TxType.SELL, 0.4, 20 * day),
            tx(3, TxType.BUY, 2.0, 30 * day),
        )
        assertEquals(0.0, PortfolioCalculator.heldQuantity(txs, "bitcoin", 5 * day), 1e-12)
        assertEquals(1.0, PortfolioCalculator.heldQuantity(txs, "bitcoin", 15 * day), 1e-12)
        assertEquals(0.6, PortfolioCalculator.heldQuantity(txs, "bitcoin", 25 * day), 1e-12)
        assertEquals(2.6, PortfolioCalculator.heldQuantity(txs, "bitcoin", 40 * day), 1e-12)
        // Editing the sale: it doesn't count against itself.
        assertEquals(1.0, PortfolioCalculator.heldQuantity(txs, "bitcoin", 25 * day, excludeId = 2), 1e-12)
        assertEquals(0.0, PortfolioCalculator.heldQuantity(txs, "ethereum", 40 * day), 1e-12)
    }

    @Test
    fun otherCostCurrenciesExplainAMissingGain() {
        val txs = listOf(
            tx(1, TxType.BUY, 1.0, day, currency = QuoteCurrency.USD),
            tx(2, TxType.BUY, 1.0, day, price = null, currency = QuoteCurrency.GBP),
            tx(3, TxType.SELL, 1.0, day, currency = QuoteCurrency.CHF),
            tx(4, TxType.BUY, 1.0, day),
        )
        assertEquals(setOf(QuoteCurrency.USD), PortfolioCalculator.otherCostCurrencies(txs, QuoteCurrency.EUR))
        assertTrue(PortfolioCalculator.otherCostCurrencies(txs.drop(1), QuoteCurrency.EUR).isEmpty())
    }

    @Test
    fun pickerDaysRoundTripInAnyZone() {
        for (zoneId in listOf("Europe/Rome", "America/Los_Angeles", "Pacific/Auckland", "UTC")) {
            val zone = TimeZone.getTimeZone(zoneId)
            // 23:30 local on 5 Dec 2026: still the 5th, whatever UTC says.
            val late = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, 5, 23, 30) }.timeInMillis
            val pickerDay = LocalDates.toPickerDay(late, zone)
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = pickerDay }
            assertEquals(zoneId, 5, utc.get(Calendar.DAY_OF_MONTH))
            assertEquals(zoneId, 0, utc.get(Calendar.HOUR_OF_DAY))

            // Today keeps the current time; another day becomes local noon of that day.
            assertEquals(late, LocalDates.fromPickerDay(pickerDay, now = late, zone = zone))
            val earlier = LocalDates.fromPickerDay(pickerDay - 3 * day, now = late, zone = zone)
            val local = Calendar.getInstance(zone).apply { timeInMillis = earlier }
            assertEquals(2, local.get(Calendar.DAY_OF_MONTH))
            assertEquals(12, local.get(Calendar.HOUR_OF_DAY))
        }
    }

    @Test
    fun editableNumbersAndSignedPrices() {
        assertEquals("43975.12", Formatters.editable(43975.12, Locale.US))
        assertEquals("43975,12", Formatters.editable(43975.12, Locale.ITALY))
        assertEquals("0,00004321", Formatters.editable(0.00004321, Locale.ITALY))
        assertEquals("2", Formatters.editable(2.0, Locale.ITALY))
        assertEquals(43975.12, Formatters.parseDecimal(Formatters.editable(43975.12, Locale.ITALY), Locale.ITALY)!!, 1e-9)
        assertEquals("+$12.30", Formatters.signedPrice(12.3, QuoteCurrency.USD, Locale.US))
        assertEquals("-$4.10", Formatters.signedPrice(-4.1, QuoteCurrency.USD, Locale.US))
        assertEquals(Formatters.PLACEHOLDER, Formatters.signedPrice(null, QuoteCurrency.USD, Locale.US))
    }
}

class PriceLookupTest {
    private val hour = 60 * 60_000L
    private val day = 24 * hour

    @Test
    fun rangeGrowsWithTheAgeAndStopsAtAYear() {
        assertEquals(ChartRange.WEEK, PriceLookup.rangeFor(3 * day)!!.first)
        assertEquals(ChartRange.MONTH, PriceLookup.rangeFor(20 * day)!!.first)
        assertEquals(ChartRange.YEAR, PriceLookup.rangeFor(200 * day)!!.first)
        assertEquals(null, PriceLookup.rangeFor(400 * day))
        assertEquals(null, PriceLookup.rangeFor(-day))
    }

    @Test
    fun closestPointWithinTolerance() {
        val points = (0..10).map { PricePoint(it * day, 100.0 + it) }
        val lookup = PriceLookup
        assertEquals(103.0, lookup.closest(points, 3 * day + 5 * hour, 36 * hour)!!.price, 0.0)
        assertEquals(104.0, lookup.closest(points, 3 * day + 13 * hour, 36 * hour)!!.price, 0.0)
        // Far outside the data: nothing rather than a misleading price.
        assertEquals(null, lookup.closest(points, 20 * day, 36 * hour))
        assertEquals(null, lookup.closest(emptyList(), 0, 36 * hour))
    }
}

class RoundPriceTest {
    @Test
    fun dropsCentsOnlyFromAThousandUp() {
        assertEquals("44.572 USD", Formatters.roundPrice(44572.49, QuoteCurrency.USD, Locale.ITALY).replace(' ', ' '))
        assertEquals("$44,572", Formatters.roundPrice(44572.49, QuoteCurrency.USD, Locale.US))
        assertEquals("$999.50", Formatters.roundPrice(999.5, QuoteCurrency.USD, Locale.US))
        assertEquals("$0.0000432", Formatters.roundPrice(0.0000432, QuoteCurrency.USD, Locale.US))
        assertEquals(Formatters.PLACEHOLDER, Formatters.roundPrice(null, QuoteCurrency.USD, Locale.US))
    }
}
