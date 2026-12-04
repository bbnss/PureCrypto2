package com.bbnss.purecrypto2.domain.model

/** Coin as stored locally: the quote plus where/when it came from. */
data class StoredCoin(
    val coin: MarketCoin,
    val source: ProviderId,
    val fetchedAt: Long,
)

data class Divergence(
    val otherSource: ProviderId,
    /** Largest relative difference found between the two sources, in percent. */
    val maxDiffPct: Double,
    val checkedAt: Long,
)

/** Health of the market list for one currency, shown in the status chip/banners. */
data class MarketStatus(
    val currency: QuoteCurrency,
    val source: ProviderId? = null,
    val fetchedAt: Long? = null,
    /** Provider-reported time of the data (the freshness that matters). */
    val dataTimestamp: Long? = null,
    val lastError: String? = null,
    val lastAttemptAt: Long? = null,
    /** True if the last refresh failed on every source; cached data is still shown. */
    val allSourcesFailed: Boolean = false,
    /** Set when the last cross-check found sources disagreeing; null if they agreed. */
    val divergence: Divergence? = null,
    /** When prices were last cross-checked against an independent source. */
    val crossCheckedAt: Long? = null,
    val sparklineFetchedAt: Long? = null,
    val loadedPages: Int = 0,
    /** Last refresh came from a source that only covers major coins (Kraken). */
    val partial: Boolean = false,
) {
    fun ageMillis(now: Long): Long? = (dataTimestamp ?: fetchedAt)?.let { (now - it).coerceAtLeast(0) }

    fun isStale(now: Long): Boolean = ageMillis(now)?.let { it > STALE_AFTER_MILLIS } ?: false

    companion object {
        /** Older than this, the UI warns that prices are not current. */
        const val STALE_AFTER_MILLIS = 15 * 60_000L
    }
}
