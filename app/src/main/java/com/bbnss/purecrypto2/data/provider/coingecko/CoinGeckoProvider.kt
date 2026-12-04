package com.bbnss.purecrypto2.data.provider.coingecko

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.core.time.parseIsoMillis
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.FearGreed
import com.bbnss.purecrypto2.domain.model.GlobalStats
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * CoinGecko public API (keyless), optionally with a user-supplied free "Demo" key.
 * Attribution required: "Data provided by CoinGecko".
 */
class CoinGeckoProvider(
    private val http: HttpJson,
    private val baseUrl: HttpUrl = "https://api.coingecko.com/api/v3/".toHttpUrl(),
    private val apiKey: suspend () -> String? = { null },
) : MarketDataProvider {

    override val id = ProviderId.COINGECKO
    override val providesSparkline = true

    override fun supports(currency: QuoteCurrency) = true

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin> {
        val url = baseUrl.newBuilder().addPathSegments("coins/markets")
            .addQueryParameter("vs_currency", currency.apiCode)
            .addQueryParameter("order", "market_cap_desc")
            .addQueryParameter("per_page", perPage.coerceIn(1, 250).toString())
            .addQueryParameter("page", page.toString())
            .addQueryParameter("sparkline", sparkline.toString())
            .addQueryParameter("price_change_percentage", "1h,24h,7d")
            .build()
        return http.get(url, ListSerializer(CgMarketDto.serializer()), headers()).mapNotNull { it.toDomain() }
    }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin> {
        val cgIds = ids.filterNot { it.contains(':') }.distinct()
        if (cgIds.isEmpty()) return emptyList()
        return cgIds.chunked(100).flatMap { chunk ->
            val url = baseUrl.newBuilder().addPathSegments("coins/markets")
                .addQueryParameter("vs_currency", currency.apiCode)
                .addQueryParameter("ids", chunk.joinToString(","))
                .addQueryParameter("per_page", "250")
                .addQueryParameter("sparkline", "false")
                .addQueryParameter("price_change_percentage", "1h,24h,7d")
                .build()
            http.get(url, ListSerializer(CgMarketDto.serializer()), headers()).mapNotNull { it.toDomain() }
        }
    }

    override suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange): List<PricePoint> {
        if (coinId.contains(':')) throw ProviderException.Unsupported("coin not on CoinGecko")
        val url = baseUrl.newBuilder().addPathSegments("coins").addPathSegment(coinId).addPathSegment("market_chart")
            .addQueryParameter("vs_currency", currency.apiCode)
            .addQueryParameter("days", range.days.toString())
            .build()
        val chart = http.get(url, CgChartDto.serializer(), headers())
        return chart.prices.mapNotNull { pair ->
            if (pair.size < 2) null else PricePoint(pair[0].toLong(), pair[1])
        }.filter { it.price > 0 }
    }

    override suspend fun global(currency: QuoteCurrency): GlobalStats {
        val url = baseUrl.newBuilder().addPathSegment("global").build()
        val data = http.get(url, CgGlobalEnvelope.serializer(), headers()).data
        val code = currency.apiCode
        val hasCurrency = data.totalMarketCap.containsKey(code)
        val used = if (hasCurrency) currency else QuoteCurrency.USD
        return GlobalStats(
            totalMarketCap = data.totalMarketCap[used.apiCode],
            totalVolume24h = data.totalVolume[used.apiCode],
            btcDominance = data.marketCapPercentage["btc"],
            marketCapChange24h = data.marketCapChange24hUsd,
            currency = used,
            source = id,
            fearGreed = data.fearAndGreed?.value?.let { FearGreed(it, (data.updatedAt ?: 0L) * 1000) },
        )
    }

    override suspend fun search(query: String): List<SearchResult> {
        val url = baseUrl.newBuilder().addPathSegment("search").addQueryParameter("query", query).build()
        return http.get(url, CgSearchDto.serializer(), headers()).coins.map {
            SearchResult(id = it.id, symbol = it.symbol.uppercase(), name = it.name, thumbUrl = it.large ?: it.thumb, rank = it.rank)
        }
    }

    private suspend fun headers(): Map<String, String> =
        apiKey()?.takeIf { it.isNotBlank() }?.let { mapOf("x-cg-demo-api-key" to it.trim()) } ?: emptyMap()

    private fun CgMarketDto.toDomain(): MarketCoin? {
        val price = currentPrice ?: return null
        return MarketCoin(
            id = id,
            symbol = symbol.uppercase(),
            name = name,
            imageUrl = image,
            rank = rank,
            price = price,
            marketCap = marketCap,
            volume24h = totalVolume,
            change1h = change1h,
            change24h = change24h ?: priceChangePercentage24h,
            change7d = change7d,
            high24h = high24h,
            low24h = low24h,
            circulatingSupply = circulatingSupply,
            totalSupply = totalSupply,
            maxSupply = maxSupply,
            ath = ath,
            athChangePct = athChangePercentage,
            lastUpdated = parseIsoMillis(lastUpdated),
            sparkline7d = sparkline?.price?.takeIf { it.size >= 2 },
        )
    }
}

@Serializable
internal class CgMarketDto(
    val id: String,
    val symbol: String,
    val name: String,
    val image: String? = null,
    @SerialName("current_price") val currentPrice: Double? = null,
    @SerialName("market_cap") val marketCap: Double? = null,
    @SerialName("market_cap_rank") val rank: Int? = null,
    @SerialName("total_volume") val totalVolume: Double? = null,
    @SerialName("high_24h") val high24h: Double? = null,
    @SerialName("low_24h") val low24h: Double? = null,
    @SerialName("price_change_percentage_24h") val priceChangePercentage24h: Double? = null,
    @SerialName("circulating_supply") val circulatingSupply: Double? = null,
    @SerialName("total_supply") val totalSupply: Double? = null,
    @SerialName("max_supply") val maxSupply: Double? = null,
    val ath: Double? = null,
    @SerialName("ath_change_percentage") val athChangePercentage: Double? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
    @SerialName("sparkline_in_7d") val sparkline: CgSparkline? = null,
    @SerialName("price_change_percentage_1h_in_currency") val change1h: Double? = null,
    @SerialName("price_change_percentage_24h_in_currency") val change24h: Double? = null,
    @SerialName("price_change_percentage_7d_in_currency") val change7d: Double? = null,
)

@Serializable
internal class CgSparkline(val price: List<Double> = emptyList())

@Serializable
internal class CgChartDto(val prices: List<List<Double>> = emptyList())

@Serializable
internal class CgGlobalEnvelope(val data: CgGlobalDto)

@Serializable
internal class CgGlobalDto(
    @SerialName("total_market_cap") val totalMarketCap: Map<String, Double> = emptyMap(),
    @SerialName("total_volume") val totalVolume: Map<String, Double> = emptyMap(),
    @SerialName("market_cap_percentage") val marketCapPercentage: Map<String, Double> = emptyMap(),
    @SerialName("market_cap_change_percentage_24h_usd") val marketCapChange24hUsd: Double? = null,
    @SerialName("updated_at") val updatedAt: Long? = null,
    @SerialName("fear_and_greed_index") val fearAndGreed: CgFearGreed? = null,
)

@Serializable
internal class CgFearGreed(val value: Int? = null, val sentiment: String? = null)

@Serializable
internal class CgSearchDto(val coins: List<CgSearchCoin> = emptyList())

@Serializable
internal class CgSearchCoin(
    val id: String,
    val name: String,
    val symbol: String,
    @SerialName("market_cap_rank") val rank: Int? = null,
    val thumb: String? = null,
    val large: String? = null,
)
