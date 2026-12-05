package com.bbnss.purecrypto2.ui

import com.bbnss.purecrypto2.domain.alerts.AlertEvaluator
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.ui.alerts.AlertEditViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertFormTest {
    @Test
    fun thresholdMustBeAPositiveNumber() {
        assertEquals(5.0, AlertEditViewModel.parseThreshold("5")!!, 0.0)
        assertEquals(5.0, AlertEditViewModel.parseThreshold(" 5 % ")!!, 0.0)
        assertEquals(2.5, AlertEditViewModel.parseThreshold("2,5")!!, 0.0)
        assertEquals(2.5, AlertEditViewModel.parseThreshold("2.5")!!, 0.0)
        assertNull(AlertEditViewModel.parseThreshold(""))
        assertNull(AlertEditViewModel.parseThreshold("0"))
        assertNull(AlertEditViewModel.parseThreshold("-3"))
        assertNull(AlertEditViewModel.parseThreshold("abc"))
    }

    @Test
    fun alreadyMetUsesTheWatchedValue() {
        val coin = MarketCoin(id = "bitcoin", symbol = "BTC", name = "Bitcoin", imageUrl = null, rank = 1, price = 90_000.0, change1h = -0.4, change24h = -6.0)
        fun met(type: AlertType, threshold: Double) = AlertEvaluator.observed(type, coin)?.let { AlertEvaluator.isMet(type, threshold, it) } == true
        assertTrue(met(AlertType.PRICE_ABOVE, 80_000.0))
        assertFalse(met(AlertType.PRICE_ABOVE, 100_000.0))
        assertTrue(met(AlertType.PRICE_BELOW, 95_000.0))
        // Changes count both ways: -6% meets a 5% alert.
        assertTrue(met(AlertType.CHANGE_24H, 5.0))
        assertFalse(met(AlertType.CHANGE_1H, 1.0))
        assertNull(AlertEvaluator.observed(AlertType.CHANGE_1H, coin.copy(change1h = null)))
    }
}
