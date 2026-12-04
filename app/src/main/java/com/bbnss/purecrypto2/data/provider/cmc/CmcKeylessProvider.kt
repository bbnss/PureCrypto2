package com.bbnss.purecrypto2.data.provider.cmc

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.core.time.parseIsoMillis
import com.bbnss.purecrypto2.data.identity.CoinIdentityResolver
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.FearGreed
import com.bbnss.purecrypto2.domain.model.GlobalStats
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * CoinMarketCap "keyless public API". Anonymous access shares a small per-IP quota, so this is
 * only a fallback. Errors may arrive as HTTP 200 with a non-zero status.error_code.
 */
class CmcKeylessProvider(
    private val http: HttpJson,
    private val resolver: CoinIdentityResolver,
    private val baseUrl: HttpUrl = "https://pro-api.coinmarketcap.com/public-api/".toHttpUrl(),
) : MarketDataProvider {

    override val id = ProviderId.COINMARKETCAP

    override fun supports(currency: QuoteCurrency) = true

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin> {
        val (convert, multiplier) = convertFor(currency)
        val url = baseUrl.newBuilder().addPathSegments("v3/cryptocurrency/listings/latest")
            .addQueryParameter("start", ((page - 1) * perPage + 1).toString())
            .addQueryParameter("limit", perPage.coerceIn(1, 500).toString())
            .addQueryParameter("convert", convert)
            .build()
        val response = http.get(url, CmcEnvelope.serializer(ListSerializer(CmcCoinDto.serializer())))
        return response.checked().mapNotNull { it.toDomain(convert, multiplier) }
    }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin> {
        val cmcIds = ids.mapNotNull { resolver.cmcId(it) }.distinct()
        if (cmcIds.isEmpty()) return emptyList()
        val (convert, multiplier) = convertFor(currency)
        return cmcIds.chunked(100).flatMap { chunk ->
            val url = baseUrl.newBuilder().addPathSegments("v3/cryptocurrency/quotes/latest")
                .addQueryParameter("id", chunk.joinToString(","))
                .addQueryParameter("convert", convert)
                .build()
            http.get(url, CmcEnvelope.serializer(ListSerializer(CmcCoinDto.serializer())))
                .checked().mapNotNull { it.toDomain(convert, multiplier) }
        }
    }

    override suspend fun global(currency: QuoteCurrency): GlobalStats {
        val (convert, multiplier) = convertFor(currency)
        val url = baseUrl.newBuilder().addPathSegments("v1/global-metrics/quotes/latest")
            .addQueryParameter("convert", convert).build()
        val data = http.get(url, CmcEnvelope.serializer(CmcGlobalDto.serializer())).checked()
        val quote = data.quote[convert]
        return GlobalStats(
            totalMarketCap = quote?.totalMarketCap?.times(multiplier),
            totalVolume24h = quote?.totalVolume24h?.times(multiplier),
            btcDominance = data.btcDominance,
            marketCapChange24h = quote?.marketCapChangePct,
            currency = currency,
            source = id,
        )
    }

    suspend fun fearGreed(): FearGreed {
        val url = baseUrl.newBuilder().addPathSegments("v3/fear-and-greed/latest").build()
        val data = http.get(url, CmcEnvelope.serializer(CmcFearGreedDto.serializer())).checked()
        return FearGreed(value = data.value, timestamp = parseIsoMillis(data.updateTime) ?: 0L)
    }

    private fun convertFor(currency: QuoteCurrency): Pair<String, Double> =
        if (currency == QuoteCurrency.SATS) "BTC" to 1e8 else currency.isoCode to 1.0

    private fun <T> CmcEnvelope<T>.checked(): T {
        val code = status?.errorCode?.content?.toIntOrNull() ?: 0
        if (code != 0) {
            // 1008/1011/1022: minute, IP or anonymous-access limits.
            if (code in RATE_LIMIT_CODES) throw ProviderException.RateLimited(retryAfterSeconds = 120)
            throw ProviderException.InvalidData("CoinMarketCap error $code")
        }
        return data ?: throw ProviderException.InvalidData("CoinMarketCap: empty data")
    }

    private fun CmcCoinDto.toDomain(convert: String, multiplier: Double): MarketCoin? {
        val q = quote.firstOrNull { it.symbol.equals(convert, ignoreCase = true) } ?: return null
        val price = q.price?.takeIf { it > 0 } ?: return null
        return MarketCoin(
            id = resolver.canonicalFromCmc(id),
            symbol = symbol.uppercase(),
            name = name,
            imageUrl = "https://s2.coinmarketcap.com/static/img/coins/64x64/$id.png",
            rank = rank,
            price = price * multiplier,
            marketCap = q.marketCap?.times(multiplier),
            volume24h = q.volume24h?.times(multiplier),
            change1h = q.percentChange1h,
            change24h = q.percentChange24h,
            change7d = q.percentChange7d,
            circulatingSupply = circulatingSupply,
            totalSupply = totalSupply,
            maxSupply = maxSupply,
            lastUpdated = parseIsoMillis(q.lastUpdated ?: lastUpdated),
        )
    }

    companion object {
        private val RATE_LIMIT_CODES = setOf(1008, 1009, 1010, 1011, 1022)
    }
}

@Serializable
internal class CmcEnvelope<T>(val data: T? = null, val status: CmcStatus? = null)

@Serializable
internal class CmcStatus(
    @SerialName("error_code") val errorCode: JsonPrimitive? = null,
    @SerialName("error_message") val errorMessage: String? = null,
)

@Serializable
internal class CmcCoinDto(
    val id: Int,
    val name: String,
    val symbol: String,
    @SerialName("cmc_rank") val rank: Int? = null,
    @SerialName("circulating_supply") val circulatingSupply: Double? = null,
    @SerialName("total_supply") val totalSupply: Double? = null,
    @SerialName("max_supply") val maxSupply: Double? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
    val quote: List<CmcQuoteDto> = emptyList(),
)

@Serializable
internal class CmcQuoteDto(
    val symbol: String,
    val price: Double? = null,
    @SerialName("volume_24h") val volume24h: Double? = null,
    @SerialName("market_cap") val marketCap: Double? = null,
    @SerialName("percent_change_1h") val percentChange1h: Double? = null,
    @SerialName("percent_change_24h") val percentChange24h: Double? = null,
    @SerialName("percent_change_7d") val percentChange7d: Double? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
)

@Serializable
internal class CmcGlobalDto(
    @SerialName("btc_dominance") val btcDominance: Double? = null,
    val quote: Map<String, CmcGlobalQuoteDto> = emptyMap(),
)

@Serializable
internal class CmcGlobalQuoteDto(
    @SerialName("total_market_cap") val totalMarketCap: Double? = null,
    @SerialName("total_volume_24h") val totalVolume24h: Double? = null,
    @SerialName("total_market_cap_yesterday_percentage_change") val marketCapChangePct: Double? = null,
)

@Serializable
internal class CmcFearGreedDto(
    val value: Int,
    @SerialName("update_time") val updateTime: String? = null,
)
