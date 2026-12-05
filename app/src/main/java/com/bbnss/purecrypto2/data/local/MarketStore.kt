package com.bbnss.purecrypto2.data.local

import com.bbnss.purecrypto2.data.local.db.AppDatabase
import com.bbnss.purecrypto2.data.local.db.HistoryEntity
import com.bbnss.purecrypto2.data.local.db.KvEntity
import com.bbnss.purecrypto2.data.local.db.MarketCoinEntity
import com.bbnss.purecrypto2.data.local.db.MarketCoinWithSparkline
import com.bbnss.purecrypto2.data.local.db.MarketStatusEntity
import com.bbnss.purecrypto2.data.local.db.SparklineEntity
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.Divergence
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.MarketStatus
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.StoredCoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class CachedHistory(val points: List<PricePoint>, val source: ProviderId, val fetchedAt: Long)

/** Persistence used by the market repository; an interface so the failover logic is testable. */
interface MarketStore {
    fun observeTopList(currency: QuoteCurrency): Flow<List<StoredCoin>>
    fun observeCoins(currency: QuoteCurrency, ids: List<String>): Flow<List<StoredCoin>>
    fun observeCoin(currency: QuoteCurrency, id: String): Flow<StoredCoin?>
    fun observeStatus(currency: QuoteCurrency): Flow<MarketStatus?>

    suspend fun status(currency: QuoteCurrency): MarketStatus?
    suspend fun saveStatus(status: MarketStatus)

    suspend fun topList(currency: QuoteCurrency): List<MarketCoin>
    suspend fun coins(currency: QuoteCurrency, ids: Collection<String>): List<MarketCoin>
    suspend fun storedCoins(currency: QuoteCurrency, ids: Collection<String>): List<StoredCoin>
    /** Latest known version of each coin in any currency (for names, icons, ranks). */
    suspend fun anyCurrency(ids: Collection<String>): Map<String, MarketCoin>

    /** Replaces the list from [fromPosition] on; coins outside the list survive only if in [keep]. */
    suspend fun replaceTopList(
        currency: QuoteCurrency,
        fromPosition: Int,
        coins: List<MarketCoin>,
        source: ProviderId,
        fetchedAt: Long,
        keep: Collection<String>,
    )

    /**
     * Refreshes the first part of the market list and leaves the rest as it is. Coins that drop
     * out of the head stay listed, just after it, until the full list is refreshed.
     */
    suspend fun updateTopListHead(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long)

    /** Upserts coins without changing the market list membership. */
    suspend fun saveCoins(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long)

    suspend fun search(currency: QuoteCurrency, query: String, limit: Int): List<MarketCoin>

    suspend fun history(coinId: String, currency: QuoteCurrency, range: ChartRange): CachedHistory?
    suspend fun saveHistory(coinId: String, currency: QuoteCurrency, range: ChartRange, history: CachedHistory)

    suspend fun kv(key: String): Pair<String, Long>?
    fun observeKv(key: String): Flow<Pair<String, Long>?>
    suspend fun saveKv(key: String, json: String, fetchedAt: Long)
}

class RoomMarketStore(db: AppDatabase) : MarketStore {
    private val market = db.marketDao()
    private val cache = db.cacheDao()

    override fun observeTopList(currency: QuoteCurrency) =
        market.observeTopList(currency.name).map { rows -> rows.map { it.toStored() } }

    override fun observeCoins(currency: QuoteCurrency, ids: List<String>) =
        market.observeCoins(currency.name, ids).map { rows -> rows.map { it.toStored() } }

    override fun observeCoin(currency: QuoteCurrency, id: String) =
        market.observeCoin(currency.name, id).map { it?.toStored() }

    override fun observeStatus(currency: QuoteCurrency) = market.observeStatus(currency.name).map { it?.toDomain() }

    override suspend fun status(currency: QuoteCurrency) = market.status(currency.name)?.toDomain()

    override suspend fun saveStatus(status: MarketStatus) = market.upsertStatus(status.toEntity())

    override suspend fun topList(currency: QuoteCurrency) = market.topList(currency.name).map { it.toDomain(null) }

    override suspend fun coins(currency: QuoteCurrency, ids: Collection<String>) =
        if (ids.isEmpty()) emptyList() else market.coins(currency.name, ids.toList()).map { it.toDomain(null) }

    override suspend fun storedCoins(currency: QuoteCurrency, ids: Collection<String>) =
        if (ids.isEmpty()) emptyList() else market.coins(currency.name, ids.toList()).map {
            StoredCoin(it.toDomain(null), ProviderId.fromName(it.source) ?: ProviderId.COINGECKO, it.fetchedAt)
        }

    override suspend fun anyCurrency(ids: Collection<String>): Map<String, MarketCoin> {
        if (ids.isEmpty()) return emptyMap()
        return market.anyCurrency(ids.toList()).groupBy { it.id }.mapValues { (_, rows) -> rows.first().toDomain(null) }
    }

    override suspend fun replaceTopList(
        currency: QuoteCurrency,
        fromPosition: Int,
        coins: List<MarketCoin>,
        source: ProviderId,
        fetchedAt: Long,
        keep: Collection<String>,
    ) {
        val entities = coins.mapIndexed { index, coin ->
            coin.toEntity(currency, source, fetchedAt, inTopList = true, position = fromPosition + index)
        }
        // Coins that are now in the list don't need to be "kept" separately.
        market.replaceTopList(currency.name, fromPosition, entities, keep.toList() + coins.map { it.id })
        saveSparklines(currency, coins, fetchedAt)
    }

    override suspend fun updateTopListHead(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long) {
        if (coins.isEmpty()) return
        val entities = coins.mapIndexed { index, coin ->
            coin.toEntity(currency, source, fetchedAt, inTopList = true, position = index)
        }
        market.updateTopListHead(currency.name, entities)
        saveSparklines(currency, coins, fetchedAt)
    }

    override suspend fun saveCoins(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long) {
        if (coins.isEmpty()) return
        val existing = market.coins(currency.name, coins.map { it.id }).associateBy { it.id }
        market.upsert(coins.map { coin ->
            val old = existing[coin.id]
            coin.toEntity(currency, source, fetchedAt, inTopList = old?.inTopList ?: false, position = old?.listPosition ?: Int.MAX_VALUE)
        })
        saveSparklines(currency, coins, fetchedAt)
    }

    private suspend fun saveSparklines(currency: QuoteCurrency, coins: List<MarketCoin>, fetchedAt: Long) {
        val sparklines = coins.mapNotNull { coin ->
            coin.sparkline7d?.let { SparklineEntity(currency.name, coin.id, encodeSparkline(it), fetchedAt) }
        }
        if (sparklines.isNotEmpty()) market.upsertSparklines(sparklines)
    }

    override suspend fun search(currency: QuoteCurrency, query: String, limit: Int) =
        market.search(currency.name, query, limit).map { it.toDomain(null) }

    override suspend fun history(coinId: String, currency: QuoteCurrency, range: ChartRange): CachedHistory? {
        val row = cache.history(coinId, currency.name, range.name) ?: return null
        val source = ProviderId.fromName(row.source) ?: return null
        return CachedHistory(decodeHistory(row.points), source, row.fetchedAt)
    }

    override suspend fun saveHistory(coinId: String, currency: QuoteCurrency, range: ChartRange, history: CachedHistory) {
        cache.upsertHistory(
            HistoryEntity(coinId, currency.name, range.name, encodeHistory(history.points), history.source.name, history.fetchedAt)
        )
        cache.deleteHistoryOlderThan(history.fetchedAt - 14L * 24 * 60 * 60 * 1000)
    }

    override suspend fun kv(key: String) = cache.kv(key)?.let { it.json to it.fetchedAt }

    override fun observeKv(key: String) = cache.observeKv(key).map { row -> row?.let { it.json to it.fetchedAt } }

    override suspend fun saveKv(key: String, json: String, fetchedAt: Long) = cache.upsertKv(KvEntity(key, json, fetchedAt))

    companion object {
        /** Sparklines are drawn ~60dp wide: keep at most this many points. */
        private const val SPARKLINE_POINTS = 56

        fun encodeSparkline(points: List<Double>): String {
            val step = (points.size.toDouble() / SPARKLINE_POINTS).coerceAtLeast(1.0)
            val sampled = if (step <= 1.0) points else {
                (0 until SPARKLINE_POINTS).map { points[(it * step).toInt().coerceAtMost(points.lastIndex)] } + points.last()
            }
            return sampled.joinToString(",") { "%.8g".format(java.util.Locale.ROOT, it) }
        }

        fun decodeSparkline(text: String): List<Double> = text.split(',').mapNotNull { it.toDoubleOrNull() }

        fun encodeHistory(points: List<PricePoint>) =
            points.joinToString(";") { "${it.time}:${"%.10g".format(java.util.Locale.ROOT, it.price)}" }

        fun decodeHistory(text: String): List<PricePoint> = text.split(';').mapNotNull { part ->
            val (t, p) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            PricePoint(t.toLongOrNull() ?: return@mapNotNull null, p.toDoubleOrNull() ?: return@mapNotNull null)
        }
    }
}

private fun MarketCoinWithSparkline.toStored() = StoredCoin(
    coin = coin.toDomain(sparkline()?.points?.let { RoomMarketStore.decodeSparkline(it) }),
    source = ProviderId.fromName(coin.source) ?: ProviderId.COINGECKO,
    fetchedAt = coin.fetchedAt,
)

private fun MarketCoinEntity.toDomain(sparkline: List<Double>?) = MarketCoin(
    id = id, symbol = symbol, name = name, imageUrl = imageUrl, rank = rank, price = price,
    marketCap = marketCap, volume24h = volume24h, change1h = change1h, change24h = change24h, change7d = change7d,
    high24h = high24h, low24h = low24h, circulatingSupply = circulatingSupply, totalSupply = totalSupply,
    maxSupply = maxSupply, ath = ath, athChangePct = athChangePct, lastUpdated = lastUpdated, sparkline7d = sparkline,
)

private fun MarketCoin.toEntity(currency: QuoteCurrency, source: ProviderId, fetchedAt: Long, inTopList: Boolean, position: Int) =
    MarketCoinEntity(
        currency = currency.name, id = id, symbol = symbol, name = name, imageUrl = imageUrl, rank = rank, price = price,
        marketCap = marketCap, volume24h = volume24h, change1h = change1h, change24h = change24h, change7d = change7d,
        high24h = high24h, low24h = low24h, circulatingSupply = circulatingSupply, totalSupply = totalSupply,
        maxSupply = maxSupply, ath = ath, athChangePct = athChangePct, lastUpdated = lastUpdated,
        source = source.name, fetchedAt = fetchedAt, inTopList = inTopList, listPosition = position,
    )

private fun MarketStatusEntity.toDomain() = MarketStatus(
    currency = QuoteCurrency.fromName(currency) ?: QuoteCurrency.USD,
    source = ProviderId.fromName(source),
    fetchedAt = fetchedAt,
    dataTimestamp = dataTimestamp,
    lastError = lastError,
    lastAttemptAt = lastAttemptAt,
    allSourcesFailed = allSourcesFailed,
    divergence = ProviderId.fromName(divergenceSource)?.let { other ->
        Divergence(other, divergencePct ?: 0.0, divergenceCheckedAt ?: 0L)
    },
    crossCheckedAt = divergenceCheckedAt,
    sparklineFetchedAt = sparklineFetchedAt,
    loadedPages = loadedPages,
    partial = partial,
)

private fun MarketStatus.toEntity() = MarketStatusEntity(
    currency = currency.name,
    source = source?.name,
    fetchedAt = fetchedAt,
    dataTimestamp = dataTimestamp,
    lastError = lastError,
    lastAttemptAt = lastAttemptAt,
    allSourcesFailed = allSourcesFailed,
    divergenceSource = divergence?.otherSource?.name,
    divergencePct = divergence?.maxDiffPct,
    divergenceCheckedAt = crossCheckedAt ?: divergence?.checkedAt,
    sparklineFetchedAt = sparklineFetchedAt,
    loadedPages = loadedPages,
    partial = partial,
)
