package com.bbnss.purecrypto2.domain.portfolio

import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.PricePoint
import kotlin.math.abs

/** Finds a coin's price at a past moment from chart history, to pre-fill a transaction. */
object PriceLookup {
    private const val HOUR = 60 * 60_000L
    private const val DAY = 24 * HOUR

    /**
     * The shortest chart range that reaches back to [age], and how far the nearest point may be
     * from the wanted time (hourly, 4-hourly or daily points). Null beyond a year: free sources
     * don't go further.
     */
    fun rangeFor(age: Long): Pair<ChartRange, Long>? = when {
        age < 0 -> null
        age <= 7 * DAY -> ChartRange.WEEK to 2 * HOUR
        age <= 30 * DAY -> ChartRange.MONTH to 6 * HOUR
        age <= 365 * DAY -> ChartRange.YEAR to 36 * HOUR
        else -> null
    }

    /** The point nearest to [time], if one is within [tolerance]. */
    fun closest(points: List<PricePoint>, time: Long, tolerance: Long): PricePoint? =
        points.minByOrNull { abs(it.time - time) }?.takeIf { abs(it.time - time) <= tolerance }
}
