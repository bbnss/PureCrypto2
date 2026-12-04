package com.bbnss.purecrypto2.core

import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.core.time.parseIsoMillis
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class FormattersTest {
    private val us = Locale.US
    private val it = Locale.ITALY

    @Test
    fun fractionDigits_keepThreeSignificantDigitsBelowOne() {
        assertEquals(2, Formatters.fractionDigitsFor(46621.0))
        assertEquals(2, Formatters.fractionDigitsFor(1.0))
        assertEquals(3, Formatters.fractionDigitsFor(0.5))
        assertEquals(4, Formatters.fractionDigitsFor(0.0123))
        assertEquals(8, Formatters.fractionDigitsFor(0.000004321))
        assertEquals(12, Formatters.fractionDigitsFor(1e-15))
    }

    /** JDK/CLDR versions use NBSP or NNBSP between number and symbol. */
    private fun String.spaces() = replace(' ', ' ').replace(' ', ' ')

    @Test
    fun price_fiatUsesLocaleConventions() {
        assertEquals("$46,621.00", Formatters.price(46621.0, QuoteCurrency.USD, us))
        assertEquals("46.621,00 €", Formatters.price(46621.0, QuoteCurrency.EUR, it).spaces())
        assertEquals("$0.00000432", Formatters.price(0.000004321, QuoteCurrency.USD, us))
        assertEquals("¥7,123,456", Formatters.price(7123456.4, QuoteCurrency.JPY, us))
    }

    @Test
    fun price_cryptoQuotes() {
        assertEquals("₿0.03125", Formatters.price(0.03125, QuoteCurrency.BTC, us))
        assertEquals("₿1", Formatters.price(1.0, QuoteCurrency.BTC, us))
        assertEquals("₿0.00000432", Formatters.price(0.000004321, QuoteCurrency.BTC, us))
        assertEquals("3,125,000 sats", Formatters.price(3_125_000.0, QuoteCurrency.SATS, us))
        assertEquals(Formatters.PLACEHOLDER, Formatters.price(null, QuoteCurrency.USD, us))
    }

    @Test
    fun compact_usesSuffixes() {
        assertEquals("$1.72T", Formatters.compact(1_716_701_056_962.0, QuoteCurrency.USD, us))
        assertEquals("$950.3M", Formatters.compact(950_312_000.0, QuoteCurrency.USD, us))
        assertEquals("€12,50B", Formatters.compact(12_500_000_000.0, QuoteCurrency.EUR, it))
        assertEquals("12.35K", Formatters.compact(12_345.0, null, us))
    }

    @Test
    fun percent_isSignedAndLocalized() {
        assertEquals("+1.23%", Formatters.percent(1.2345, us))
        assertEquals("-10,06%", Formatters.percent(-10.06047, it))
        assertEquals("0.00%", Formatters.percent(0.0, us))
        assertEquals(Formatters.PLACEHOLDER, Formatters.percent(null, us))
    }

    @Test
    fun quantity_trimsTrailingZeros() {
        assertEquals("0.5", Formatters.quantity(0.5, us))
        assertEquals("1,234.12345679", Formatters.quantity(1234.123456789, us))
        assertEquals("1,5", Formatters.quantity(1.5, it))
    }

    @Test
    fun parseDecimal_acceptsBothSeparators() {
        assertEquals(1234.5, Formatters.parseDecimal("1234.5", us)!!, 1e-9)
        assertEquals(1234.5, Formatters.parseDecimal("1234,5", it)!!, 1e-9)
        assertEquals(1234.5, Formatters.parseDecimal("1.234,5", it)!!, 1e-9)
        assertEquals(1234.5, Formatters.parseDecimal("1,234.5", us)!!, 1e-9)
        assertNull(Formatters.parseDecimal("abc", us))
        assertNull(Formatters.parseDecimal("", us))
    }

    @Test
    fun parseIso_handlesZuluOffsetsAndFractions() {
        assertEquals(1796370890000L, parseIsoMillis("2026-12-04T07:54:50.000Z"))
        assertEquals(1796370890123L, parseIsoMillis("2026-12-04T07:54:50.123456Z"))
        assertEquals(1796370890000L, parseIsoMillis("2026-12-04T08:54:50+01:00"))
        assertEquals(1796370840000L, parseIsoMillis("2026-12-04T07:54Z"))
        assertNull(parseIsoMillis("yesterday"))
        assertNull(parseIsoMillis(null))
    }
}
