package com.bbnss.purecrypto2.data.provider

import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.GlobalStats
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult

/**
 * A source of market data. Implementations map their own ids to canonical ids (CoinGecko ids)
 * through [com.bbnss.purecrypto2.data.identity.CoinIdentityResolver].
 * Every method may throw [java.io.IOException] (including [ProviderException]).
 */
interface MarketDataProvider {
    val id: ProviderId

    /** True if quotes include a 7-day sparkline. */
    val providesSparkline: Boolean get() = false

    /** True if [topCoins] returns a full market list (not just a handful of majors). */
    val providesFullMarket: Boolean get() = true

    fun supports(currency: QuoteCurrency): Boolean

    /** Coins by market cap, [page] starting at 1. */
    suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin>

    /** Quotes for specific canonical ids; ids the provider doesn't know are silently skipped. */
    suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin>

    suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange): List<PricePoint> =
        throw ProviderException.Unsupported("history")

    suspend fun global(currency: QuoteCurrency): GlobalStats = throw ProviderException.Unsupported("global")

    suspend fun search(query: String): List<SearchResult> = throw ProviderException.Unsupported("search")
}
