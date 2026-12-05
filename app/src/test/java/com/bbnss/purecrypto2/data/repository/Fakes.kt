package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.data.local.CachedHistory
import com.bbnss.purecrypto2.data.local.MarketStore
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.MarketStatus
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.StoredCoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException

class MutableClock(var time: Long = 1_800_000_000_000L) : com.bbnss.purecrypto2.core.time.Clock {
    override fun now() = time
}

fun coin(id: String, price: Double, updated: Long?, rank: Int = 1, image: String? = "https://img/$id.png") = MarketCoin(
    id = id, symbol = id.take(3).uppercase(), name = id.replaceFirstChar { it.uppercase() }, imageUrl = image,
    rank = rank, price = price, marketCap = price * 1000, change24h = 1.0, lastUpdated = updated,
)

/** A market of [n] coins; bitcoin and ethereum first. */
fun market(n: Int, updated: Long?, btc: Double = 50_000.0, eth: Double = 2_000.0): List<MarketCoin> =
    listOf(coin("bitcoin", btc, updated, 1), coin("ethereum", eth, updated, 2)) +
        (3..n).map { coin("coin$it", it.toDouble(), updated, it) }

class FakeProvider(
    override val id: ProviderId,
    var result: () -> List<MarketCoin>,
    override val providesFullMarket: Boolean = true,
    override val providesSparkline: Boolean = false,
    private val currencies: Set<QuoteCurrency> = QuoteCurrency.entries.toSet(),
) : MarketDataProvider {
    var topCalls = 0
    var byIdCalls = 0
    var historyResult: () -> List<PricePoint> = { throw IOException("no history") }
    /** If set, serves every page of the market list (by default only page 1 has coins). */
    var pageResult: ((page: Int) -> List<MarketCoin>)? = null
    /** Coins only returned when asked by id (outside the market list). */
    var extraById: List<MarketCoin> = emptyList()

    override fun supports(currency: QuoteCurrency) = currency in currencies

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean): List<MarketCoin> {
        topCalls++
        pageResult?.let { return it(page) }
        return if (page == 1) result() else emptyList()
    }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency): List<MarketCoin> {
        byIdCalls++
        return (result() + extraById).filter { it.id in ids }
    }

    override suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange) = historyResult()
}

class FakeStore : MarketStore {
    val rows = MutableStateFlow<Map<Pair<QuoteCurrency, String>, Triple<StoredCoin, Boolean, Int>>>(emptyMap())
    val statuses = MutableStateFlow<Map<QuoteCurrency, MarketStatus>>(emptyMap())
    private val histories = mutableMapOf<Triple<String, QuoteCurrency, ChartRange>, CachedHistory>()
    private val kv = MutableStateFlow<Map<String, Pair<String, Long>>>(emptyMap())

    fun top(currency: QuoteCurrency): List<StoredCoin> =
        rows.value.filterKeys { it.first == currency }.values.filter { it.second }.sortedBy { it.third }.map { it.first }

    override fun observeTopList(currency: QuoteCurrency) = rows.map { top(currency) }
    override fun observeCoins(currency: QuoteCurrency, ids: List<String>) =
        rows.map { m -> m.filterKeys { it.first == currency && it.second in ids }.values.map { it.first } }
    override fun observeCoin(currency: QuoteCurrency, id: String) = rows.map { it[currency to id]?.first }
    override fun observeStatus(currency: QuoteCurrency) = statuses.map { it[currency] }
    override suspend fun status(currency: QuoteCurrency) = statuses.value[currency]
    override suspend fun saveStatus(status: MarketStatus) {
        statuses.value = statuses.value + (status.currency to status)
    }

    override suspend fun topList(currency: QuoteCurrency) = top(currency).map { it.coin }
    override suspend fun coins(currency: QuoteCurrency, ids: Collection<String>) =
        rows.value.filterKeys { it.first == currency && it.second in ids }.values.map { it.first.coin }
    override suspend fun storedCoins(currency: QuoteCurrency, ids: Collection<String>) =
        rows.value.filterKeys { it.first == currency && it.second in ids }.values.map { it.first }
    override suspend fun anyCurrency(ids: Collection<String>) =
        rows.value.filterKeys { it.second in ids }.values.map { it.first }.sortedByDescending { it.fetchedAt }
            .groupBy { it.coin.id }.mapValues { it.value.first().coin }

    override suspend fun replaceTopList(
        currency: QuoteCurrency, fromPosition: Int, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long, keep: Collection<String>,
    ) {
        val ids = coins.map { it.id }.toSet()
        val kept = rows.value.filter { (key, row) ->
            key.first != currency || (row.second && row.third < fromPosition) || key.second in keep
        }.mapValues { (key, row) ->
            if (key.first == currency && row.third >= fromPosition) row.copy(second = false) else row
        }.filterKeys { it.second !in ids || it.first != currency }
        rows.value = kept + coins.mapIndexed { i, c ->
            (currency to c.id) to Triple(StoredCoin(c, source, fetchedAt), true, fromPosition + i)
        }
    }

    override suspend fun updateTopListHead(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long) {
        val ids = coins.map { it.id }.toSet()
        rows.value = rows.value.mapValues { (key, row) ->
            val pushBack = key.first == currency && row.second && row.third < coins.size && key.second !in ids
            if (pushBack) row.copy(third = coins.size) else row
        } + coins.mapIndexed { i, c -> (currency to c.id) to Triple(StoredCoin(c, source, fetchedAt), true, i) }
    }

    override suspend fun saveCoins(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId, fetchedAt: Long) {
        rows.value = rows.value + coins.associate { c ->
            val old = rows.value[currency to c.id]
            (currency to c.id) to Triple(StoredCoin(c, source, fetchedAt), old?.second ?: false, old?.third ?: Int.MAX_VALUE)
        }
    }

    override suspend fun search(currency: QuoteCurrency, query: String, limit: Int) =
        top(currency).map { it.coin }.filter { it.name.contains(query, ignoreCase = true) }.take(limit)

    override suspend fun history(coinId: String, currency: QuoteCurrency, range: ChartRange) = histories[Triple(coinId, currency, range)]
    override suspend fun saveHistory(coinId: String, currency: QuoteCurrency, range: ChartRange, history: CachedHistory) {
        histories[Triple(coinId, currency, range)] = history
    }

    override suspend fun kv(key: String) = kv.value[key]
    override fun observeKv(key: String) = kv.map { it[key] }
    override suspend fun saveKv(key: String, json: String, fetchedAt: Long) {
        kv.value = kv.value + (key to (json to fetchedAt))
    }
}
