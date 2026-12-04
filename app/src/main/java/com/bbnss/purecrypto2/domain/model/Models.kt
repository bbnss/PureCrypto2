package com.bbnss.purecrypto2.domain.model

/** Currency used to quote prices. [apiCode] is the lowercase code understood by CoinGecko. */
enum class QuoteCurrency(val apiCode: String, val isFiat: Boolean) {
    USD("usd", true),
    EUR("eur", true),
    GBP("gbp", true),
    CHF("chf", true),
    JPY("jpy", true),
    BTC("btc", false),
    SATS("sats", false);

    /** ISO code of fiat currencies, upper case (e.g. "EUR"). */
    val isoCode: String get() = name

    companion object {
        fun fromName(value: String?): QuoteCurrency? = entries.firstOrNull { it.name == value }
    }
}

/** A data source. Order of the enum is the default failover order. */
enum class ProviderId(val displayName: String, val website: String) {
    COINGECKO("CoinGecko", "https://www.coingecko.com"),
    COINPAPRIKA("CoinPaprika", "https://coinpaprika.com"),
    COINMARKETCAP("CoinMarketCap", "https://coinmarketcap.com"),
    KRAKEN("Kraken", "https://www.kraken.com");

    companion object {
        fun fromName(value: String?): ProviderId? = entries.firstOrNull { it.name == value }
    }
}

/**
 * One coin quoted in one currency, as returned by a provider.
 * [id] is the canonical id: the CoinGecko id when known, otherwise a provider-prefixed id
 * such as "pp:abc-abc" or "cmc:123".
 */
data class MarketCoin(
    val id: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val rank: Int?,
    val price: Double,
    val marketCap: Double? = null,
    val volume24h: Double? = null,
    val change1h: Double? = null,
    val change24h: Double? = null,
    val change7d: Double? = null,
    val high24h: Double? = null,
    val low24h: Double? = null,
    val circulatingSupply: Double? = null,
    val totalSupply: Double? = null,
    val maxSupply: Double? = null,
    val ath: Double? = null,
    val athChangePct: Double? = null,
    /** When the provider last updated this quote (epoch millis), if it says so. */
    val lastUpdated: Long? = null,
    val sparkline7d: List<Double>? = null,
)

data class GlobalStats(
    val totalMarketCap: Double?,
    val totalVolume24h: Double?,
    val btcDominance: Double?,
    val marketCapChange24h: Double?,
    /** Currency of [totalMarketCap]/[totalVolume24h]; some providers only report USD. */
    val currency: QuoteCurrency,
    val source: ProviderId,
    /** Some providers (CoinGecko) include the fear & greed index in their global data. */
    val fearGreed: FearGreed? = null,
)

enum class FearGreedLevel {
    EXTREME_FEAR, FEAR, NEUTRAL, GREED, EXTREME_GREED;

    companion object {
        /** Standard bands used by alternative.me and CoinMarketCap. */
        fun fromValue(value: Int): FearGreedLevel = when {
            value < 25 -> EXTREME_FEAR
            value < 45 -> FEAR
            value <= 55 -> NEUTRAL
            value <= 75 -> GREED
            else -> EXTREME_GREED
        }
    }
}

data class FearGreed(
    val value: Int,
    val timestamp: Long,
    /** Previous daily values, newest first, when available. */
    val history: List<Int> = emptyList(),
) {
    val level: FearGreedLevel get() = FearGreedLevel.fromValue(value)
}

/** Recommended Bitcoin network fees in sat/vB. */
data class BtcFees(val fastest: Int, val halfHour: Int, val hour: Int, val economy: Int)

data class PricePoint(val time: Long, val price: Double)

enum class ChartRange(val days: Int) {
    DAY(1), WEEK(7), MONTH(30), YEAR(365);

    val millis: Long get() = days * 24L * 60 * 60 * 1000
}

data class SearchResult(
    val id: String,
    val symbol: String,
    val name: String,
    val thumbUrl: String?,
    val rank: Int?,
)
