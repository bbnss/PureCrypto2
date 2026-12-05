package com.bbnss.purecrypto2.ui.portfolio

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.ui.common.currentLocale

/** Shown instead of amounts when the user hides them; percentages stay visible. */
const val MASK = "••••"

@Composable
fun money(value: Double?, currency: QuoteCurrency, hide: Boolean): String =
    if (hide && value != null) MASK else Formatters.price(value, currency, currentLocale())

@Composable
fun signedMoney(value: Double?, currency: QuoteCurrency, hide: Boolean): String =
    if (hide && value != null) MASK else Formatters.signedPrice(value, currency, currentLocale())

@Composable
fun coinAmount(quantity: Double, symbol: String, hide: Boolean): String =
    if (hide) "$MASK $symbol" else "${Formatters.quantity(quantity, currentLocale())} $symbol"

/**
 * Colours for the allocation bar: distinct from each other and from the red/green used for
 * gains, readable on light and dark surfaces.
 */
val AllocationColors = listOf(
    Color(0xFF3E7CB1),
    Color(0xFFD4AF37),
    Color(0xFF2A9D8F),
    Color(0xFF9C6ADE),
    Color(0xFFE07A3F),
)
