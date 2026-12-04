package com.bbnss.purecrypto2.data.provider.coinpaprika

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.core.time.parseIsoMillis
import com.bbnss.purecrypto2.data.identity.CoinIdentityResolver
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.GlobalStats
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * CoinPaprika free API (keyless). The ticker endpoint returns the whole market in one response,
 * so it is fetched once and paged locally.
 */
class CoinPaprikaProvider(
    private val http: HttpJson,
    private val resolver: CoinIdentityResolver,
    private val baseUrl: HttpUrl = "https://api.coinpaprika.com/v1/".toHttpUrl(),
    private val clock: Clock = Clock.System,
) : MarketDataProvider {

    override val id = ProviderId.COINPAPRIKA

    override fun supports(currency: QuoteCurrency) = true

    private val mutex = Mutex()
    private var cached: Triple<QuoteCurrency, Long, List<MarketCoin>>? = null

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin> {
        val all = allTickers(currency)
        return all.drop((page - 1) * perPage).take(perPage)
    }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin> {
        if (ids.isEmpty()) return emptyList()
        val wanted = ids.toSet()
        freshCache(currency)?.let { list -> return list.filter { it.id in wanted } }
        val paprikaIds = wanted.mapNotNull { resolver.paprikaId(it) }
        if (paprikaIds.size > SINGLE_TICKER_LIMIT) return allTickers(currency).filter { it.id in wanted }
        // A few coins: one small request each instead of the whole market (~0.5 MB).
        val (quote, multiplier) = quoteFor(currency)
        return paprikaIds.mapNotNull { ppId ->
            val url = baseUrl.newBuilder().addPathSegment("tickers").addPathSegment(ppId)
                .addQueryParameter("quotes", quote).build()
            try {
                http.get(url, PpTickerDto.serializer()).toDomain(quote, multiplier)
            } catch (e: com.bbnss.purecrypto2.core.net.ProviderException.Http) {
                if (e.code == 404) null else throw e
            }
        }
    }

    private suspend fun freshCache(currency: QuoteCurrency): List<MarketCoin>? = mutex.withLock {
        cached?.takeIf { (cur, at, _) -> cur == currency && clock.now() - at < CACHE_MILLIS }?.third
    }

    private fun quoteFor(currency: QuoteCurrency): Pair<String, Double> =
        if (currency == QuoteCurrency.SATS) "BTC" to 1e8 else currency.isoCode to 1.0

    override suspend fun global(currency: QuoteCurrency): GlobalStats {
        val dto = http.get(baseUrl.newBuilder().addPathSegment("global").build(), PpGlobalDto.serializer())
        return GlobalStats(
            totalMarketCap = dto.marketCapUsd,
            totalVolume24h = dto.volume24hUsd,
            btcDominance = dto.bitcoinDominance,
            marketCapChange24h = dto.marketCapChange24h,
            currency = QuoteCurrency.USD,
            source = id,
        )
    }

    private suspend fun allTickers(currency: QuoteCurrency): List<MarketCoin> = mutex.withLock {
        cached?.let { (cur, at, list) ->
            if (cur == currency && clock.now() - at < CACHE_MILLIS) return@withLock list
        }
        val (quote, multiplier) = quoteFor(currency)
        val url = baseUrl.newBuilder().addPathSegment("tickers").addQueryParameter("quotes", quote).build()
        val list = http.get(url, ListSerializer(PpTickerDto.serializer()))
            .mapNotNull { it.toDomain(quote, multiplier) }
            .sortedBy { it.rank ?: Int.MAX_VALUE }
        cached = Triple(currency, clock.now(), list)
        list
    }

    private fun PpTickerDto.toDomain(quoteKey: String, multiplier: Double): MarketCoin? {
        val q = quotes[quoteKey] ?: return null
        val price = q.price?.takeIf { it > 0 } ?: return null
        return MarketCoin(
            id = resolver.canonicalFromPaprika(id),
            symbol = symbol.uppercase(),
            name = name,
            imageUrl = "https://static.coinpaprika.com/coin/$id/logo.png",
            rank = rank.takeIf { it > 0 },
            price = price * multiplier,
            marketCap = q.marketCap?.times(multiplier),
            volume24h = q.volume24h?.times(multiplier),
            change1h = q.percentChange1h,
            change24h = q.percentChange24h,
            change7d = q.percentChange7d,
            totalSupply = totalSupply,
            maxSupply = maxSupply?.takeIf { it > 0 },
            ath = q.athPrice?.times(multiplier),
            athChangePct = q.percentFromAth,
            lastUpdated = parseIsoMillis(lastUpdated),
        )
    }

    companion object {
        private const val CACHE_MILLIS = 4 * 60_000L
        private const val SINGLE_TICKER_LIMIT = 5
    }
}

@Serializable
internal class PpTickerDto(
    val id: String,
    val name: String,
    val symbol: String,
    val rank: Int = 0,
    @SerialName("total_supply") val totalSupply: Double? = null,
    @SerialName("max_supply") val maxSupply: Double? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
    val quotes: Map<String, PpQuoteDto> = emptyMap(),
)

@Serializable
internal class PpQuoteDto(
    val price: Double? = null,
    @SerialName("volume_24h") val volume24h: Double? = null,
    @SerialName("market_cap") val marketCap: Double? = null,
    @SerialName("percent_change_1h") val percentChange1h: Double? = null,
    @SerialName("percent_change_24h") val percentChange24h: Double? = null,
    @SerialName("percent_change_7d") val percentChange7d: Double? = null,
    @SerialName("ath_price") val athPrice: Double? = null,
    @SerialName("percent_from_price_ath") val percentFromAth: Double? = null,
)

@Serializable
internal class PpGlobalDto(
    @SerialName("market_cap_usd") val marketCapUsd: Double? = null,
    @SerialName("volume_24h_usd") val volume24hUsd: Double? = null,
    @SerialName("bitcoin_dominance_percentage") val bitcoinDominance: Double? = null,
    @SerialName("market_cap_change_24h") val marketCapChange24h: Double? = null,
)
