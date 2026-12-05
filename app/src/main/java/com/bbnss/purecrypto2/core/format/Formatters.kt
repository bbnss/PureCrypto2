package com.bbnss.purecrypto2.core.format

import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10

/**
 * Locale-aware number formatting for prices, big amounts and percentages.
 * Pure JVM code (no Android APIs) so it is fully unit-testable.
 */
object Formatters {

    const val PLACEHOLDER = "—"

    /**
     * Number of fraction digits that keeps a price readable: 2 for values >= 1 (0 for JPY),
     * otherwise enough to show 3 significant digits (0.000004321 -> 0.00000432), max 12.
     */
    fun fractionDigitsFor(value: Double, minDigitsAboveOne: Int = 2): Int {
        val a = abs(value)
        if (a == 0.0 || a >= 1.0) return minDigitsAboveOne
        val firstSignificant = -floor(log10(a)).toInt() // 0.0123 -> 2
        return (firstSignificant + 2).coerceIn(minDigitsAboveOne, 12)
    }

    /** "€ 46.621,00", "$0.0000432", "₿0.00123", "1.234 sats". */
    fun price(value: Double?, currency: QuoteCurrency, locale: Locale = Locale.getDefault()): String =
        price(value, currency, locale, whole = false)

    /** Like [price] without cents from 1,000 up ("€ 46.621"), for tight spaces such as widgets. */
    fun roundPrice(value: Double?, currency: QuoteCurrency, locale: Locale = Locale.getDefault()): String =
        price(value, currency, locale, whole = true)

    private fun price(value: Double?, currency: QuoteCurrency, locale: Locale, whole: Boolean): String {
        if (value == null || value.isNaN()) return PLACEHOLDER
        return when (currency) {
            // Satoshi precision (8 decimals), trailing zeros removed: ₿0.03125, ₿1.5.
            QuoteCurrency.BTC -> "₿" + quantity(value, locale)
            QuoteCurrency.SATS -> plain(value, if (abs(value) >= 100) 0 else fractionDigitsFor(value), locale) + " sats"
            else -> {
                val fiat = Currency.getInstance(currency.isoCode)
                val digits = if (whole && abs(value) >= 1000) 0
                else fractionDigitsFor(value, minDigitsAboveOne = fiat.defaultFractionDigits.coerceAtLeast(0))
                val format = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
                format.currency = fiat
                format.minimumFractionDigits = digits
                format.maximumFractionDigits = digits
                format.roundingMode = RoundingMode.HALF_EVEN
                format.format(BigDecimal(value).setScale(digits, RoundingMode.HALF_EVEN))
            }
        }
    }

    /** Like [price] with an explicit sign for gains: "+€12.30", "-€4.10". */
    fun signedPrice(value: Double?, currency: QuoteCurrency, locale: Locale = Locale.getDefault()): String {
        val text = price(value, currency, locale)
        return if (value != null && value > 0 && text != PLACEHOLDER) "+$text" else text
    }

    /**
     * A number for an editable field: no grouping, the locale's decimal separator, up to
     * [maxSignificant] significant digits ("43975,12", "0,00004321").
     */
    fun editable(value: Double, locale: Locale = Locale.getDefault(), maxSignificant: Int = 10): String {
        val text = BigDecimal(value).round(java.math.MathContext(maxSignificant, RoundingMode.HALF_EVEN))
            .stripTrailingZeros().toPlainString()
        val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        return if (separator == '.') text else text.replace('.', separator)
    }

    /** Short amount with K/M/B/T suffix: "€1.72T", "$950.3M", "₿12.5K". */
    fun compact(value: Double?, currency: QuoteCurrency?, locale: Locale = Locale.getDefault()): String {
        if (value == null || value.isNaN()) return PLACEHOLDER
        val a = abs(value)
        val (scaled, suffix) = when {
            a >= 1e12 -> value / 1e12 to "T"
            a >= 1e9 -> value / 1e9 to "B"
            a >= 1e6 -> value / 1e6 to "M"
            a >= 1e3 -> value / 1e3 to "K"
            else -> value to ""
        }
        val digits = if (suffix.isEmpty()) fractionDigitsFor(value) else if (abs(scaled) >= 100) 1 else 2
        val number = plain(scaled, digits, locale) + suffix
        return when (currency) {
            null -> number
            QuoteCurrency.BTC -> "₿$number"
            QuoteCurrency.SATS -> "$number sats"
            else -> currencySymbol(currency, locale) + number
        }
    }

    /** "+1,23%" / "-10,06%". */
    fun percent(value: Double?, locale: Locale = Locale.getDefault(), signed: Boolean = true): String {
        if (value == null || value.isNaN()) return PLACEHOLDER
        val body = plain(abs(value), 2, locale) + "%"
        if (!signed) return (if (value < 0) "-" else "") + body
        return when {
            value > 0.0 -> "+$body"
            value < 0.0 -> "-$body"
            else -> body
        }
    }

    /** Quantity of coins: up to 8 decimals, trailing zeros removed. */
    fun quantity(value: Double, locale: Locale = Locale.getDefault()): String {
        val format = DecimalFormat("#,##0.########", DecimalFormatSymbols.getInstance(locale))
        return format.format(BigDecimal(value).setScale(8, RoundingMode.HALF_EVEN))
    }

    /** Plain grouped number with a fixed number of fraction digits. */
    fun plain(value: Double, fractionDigits: Int, locale: Locale = Locale.getDefault()): String {
        val format = NumberFormat.getNumberInstance(locale) as DecimalFormat
        format.minimumFractionDigits = fractionDigits
        format.maximumFractionDigits = fractionDigits
        format.roundingMode = RoundingMode.HALF_EVEN
        return format.format(BigDecimal(value).setScale(fractionDigits, RoundingMode.HALF_EVEN))
    }

    /** "€", "$", "£", "CHF", "¥" as used in [locale]. */
    fun currencySymbol(currency: QuoteCurrency, locale: Locale = Locale.getDefault()): String = when (currency) {
        QuoteCurrency.BTC -> "₿"
        QuoteCurrency.SATS -> "sats"
        QuoteCurrency.USD -> "$"
        QuoteCurrency.JPY -> "¥"
        else -> Currency.getInstance(currency.isoCode).getSymbol(locale)
    }

    /** Parses user input such as "1.234,5" or "1234.5" (locale-tolerant). Null if invalid. */
    fun parseDecimal(input: String, locale: Locale = Locale.getDefault()): Double? {
        val text = input.trim().replace(" ", "").replace(" ", "")
        if (text.isEmpty()) return null
        val symbols = DecimalFormatSymbols.getInstance(locale)
        val decimalSep = symbols.decimalSeparator
        val normalized = if (text.count { it == ',' || it == '.' } <= 1) {
            text.replace(',', '.')
        } else {
            // Several separators: the locale decides which one is the decimal separator.
            val group = if (decimalSep == ',') '.' else ','
            text.replace(group.toString(), "").replace(decimalSep, '.')
        }
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
