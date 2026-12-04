package com.bbnss.purecrypto2.data.provider.kraken

import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.data.identity.CoinIdentityResolver
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Kraken public market data: an exchange, independent from the aggregators.
 * Last-resort source: prices (no 1h/24h/7d change, no market cap) and charts for major coins only.
 * Also used to cross-check aggregator prices.
 */
class KrakenProvider(
    private val http: HttpJson,
    private val resolver: CoinIdentityResolver,
    private val baseUrl: HttpUrl = "https://api.kraken.com/0/public/".toHttpUrl(),
    private val clock: Clock = Clock.System,
) : MarketDataProvider {

    override val id = ProviderId.KRAKEN
    override val providesFullMarket = false

    override fun supports(currency: QuoteCurrency) = PAIRS.containsKey(currency)

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin> {
        if (page > 1) return emptyList()
        return tickers(currency, assetsFor(currency))
    }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin> {
        val wanted = assetsFor(currency).filter { it.coinId in ids }
        return if (wanted.isEmpty()) emptyList() else tickers(currency, wanted)
    }

    override suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange): List<PricePoint> {
        val asset = assetsFor(currency).firstOrNull { it.coinId == coinId }
            ?: throw ProviderException.Unsupported("no Kraken pair for $symbol/${currency.name}")
        val interval = when (range) {
            ChartRange.DAY -> 15
            ChartRange.WEEK -> 60
            ChartRange.MONTH -> 240
            ChartRange.YEAR -> 1440
        }
        val since = clock.now() - range.millis
        val url = baseUrl.newBuilder().addPathSegment("OHLC")
            .addQueryParameter("pair", asset.altName(currency))
            .addQueryParameter("interval", interval.toString())
            .addQueryParameter("since", (since / 1000).toString())
            .build()
        val result = checkedResult(http.element(url))
        val rows = result.entries.firstOrNull { it.key != "last" }?.value?.jsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            val cells = row.jsonArray
            val time = cells.getOrNull(0)?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val close = cells.getOrNull(4)?.jsonPrimitive?.content?.toDoubleOrNull() ?: return@mapNotNull null
            PricePoint(time * 1000, close)
        }.filter { it.time >= since }
    }

    private suspend fun tickers(currency: QuoteCurrency, assets: List<Asset>): List<MarketCoin> {
        val url = baseUrl.newBuilder().addPathSegment("Ticker")
            .addQueryParameter("pair", assets.joinToString(",") { it.altName(currency) })
            .build()
        val result = checkedResult(http.element(url))
        val now = clock.now()
        return assets.mapNotNull { asset ->
            val ticker = asset.responseKeys(currency).firstNotNullOfOrNull { result[it] }?.jsonObject ?: return@mapNotNull null
            val price = ticker.first("c") ?: return@mapNotNull null
            val baseVolume = ticker.second("v")
            val entry = resolver.entry(asset.coinId)
            MarketCoin(
                id = asset.coinId,
                symbol = asset.symbol,
                name = entry?.n ?: asset.symbol,
                imageUrl = null,
                rank = null,
                price = price,
                volume24h = baseVolume?.times(price),
                high24h = ticker.second("h"),
                low24h = ticker.second("l"),
                // Kraken does not timestamp tickers; it is a live exchange feed.
                lastUpdated = now,
            )
        }
    }

    private fun checkedResult(root: JsonElement): JsonObject {
        val obj = root.jsonObject
        val errors = (obj["error"] as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()
        if (errors.isNotEmpty()) {
            if (errors.any { "Too many requests" in it || "Rate limit" in it }) throw ProviderException.RateLimited(60)
            throw ProviderException.InvalidData("Kraken: ${errors.joinToString()}")
        }
        return obj["result"]?.jsonObject ?: throw ProviderException.InvalidData("Kraken: no result")
    }

    private fun JsonObject.first(key: String): Double? = arrayValue(key, 0)
    private fun JsonObject.second(key: String): Double? = arrayValue(key, 1)
    private fun JsonObject.arrayValue(key: String, index: Int): Double? =
        ((this[key] as? JsonArray)?.getOrNull(index) as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }

    /** [base] is Kraken's asset code (XBT for bitcoin, XDG for dogecoin). */
    data class Asset(val coinId: String, val symbol: String, val base: String) {
        fun altName(currency: QuoteCurrency) = base + currency.isoCode
        fun responseKeys(currency: QuoteCurrency): List<String> {
            val q = currency.isoCode
            return listOf("$base$q", "X${base}Z$q", "X$base$q", "${base}Z$q")
        }
    }

    companion object {
        private val ALL = listOf(
            Asset("bitcoin", "BTC", "XBT"),
            Asset("ethereum", "ETH", "ETH"),
            Asset("tether", "USDT", "USDT"),
            Asset("ripple", "XRP", "XRP"),
            Asset("usd-coin", "USDC", "USDC"),
            Asset("solana", "SOL", "SOL"),
            Asset("tron", "TRX", "TRX"),
            Asset("dogecoin", "DOGE", "XDG"),
            Asset("cardano", "ADA", "ADA"),
            Asset("bitcoin-cash", "BCH", "BCH"),
            Asset("chainlink", "LINK", "LINK"),
            Asset("stellar", "XLM", "XLM"),
            Asset("litecoin", "LTC", "LTC"),
            Asset("avalanche-2", "AVAX", "AVAX"),
            Asset("polkadot", "DOT", "DOT"),
            Asset("cosmos", "ATOM", "ATOM"),
        )

        /** Pairs verified to exist on Kraken (a single unknown pair fails the whole request). */
        val PAIRS: Map<QuoteCurrency, Set<String>> = mapOf(
            QuoteCurrency.EUR to ALL.map { it.symbol }.toSet(),
            QuoteCurrency.USD to ALL.map { it.symbol }.toSet(),
            QuoteCurrency.GBP to setOf("BTC", "ETH", "SOL", "XRP", "ADA", "DOGE", "USDT", "USDC", "LTC"),
            QuoteCurrency.CHF to setOf("BTC", "ETH", "USDT", "USDC"),
            QuoteCurrency.JPY to setOf("BTC", "ETH", "USDT", "LTC"),
        )

        fun assetsFor(currency: QuoteCurrency): List<Asset> {
            val symbols = PAIRS[currency] ?: return emptyList()
            return ALL.filter { it.symbol in symbols }
        }
    }
}
