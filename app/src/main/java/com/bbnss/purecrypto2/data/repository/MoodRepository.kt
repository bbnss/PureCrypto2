package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.AppJson
import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.data.local.MarketStore
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.data.provider.cmc.CmcKeylessProvider
import com.bbnss.purecrypto2.data.provider.extra.AlternativeMeFearGreed
import com.bbnss.purecrypto2.data.provider.extra.MempoolFees
import com.bbnss.purecrypto2.domain.model.BtcFees
import com.bbnss.purecrypto2.domain.model.FearGreed
import com.bbnss.purecrypto2.domain.model.GlobalStats
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

data class MarketMood(
    val global: GlobalStats? = null,
    val fearGreed: FearGreed? = null,
    /** "alternative.me", "CoinGecko" or "CoinMarketCap". */
    val fearGreedSource: String? = null,
    val fees: BtcFees? = null,
)

/** Global market data, fear & greed and Bitcoin fees, each with its own cache lifetime. */
class MoodRepository(
    private val globalProviders: List<MarketDataProvider>,
    private val fearGreed: AlternativeMeFearGreed,
    private val cmc: CmcKeylessProvider?,
    private val mempool: MempoolFees,
    private val store: MarketStore,
    private val health: ProviderHealth,
    private val clock: Clock = Clock.System,
) {
    fun observe(currency: QuoteCurrency): Flow<MarketMood> = combine(
        store.observeKv(globalKey(currency)),
        store.observeKv(KEY_FNG),
        store.observeKv(KEY_FEES),
    ) { global, fng, fees ->
        val g = global?.let { decode(it.first, GlobalDto.serializer()) }?.toDomain()
        val f = fng?.let { decode(it.first, FngDto.serializer()) }
        MarketMood(
            global = g,
            fearGreed = f?.let { FearGreed(it.value, it.timestamp, it.history) } ?: g?.fearGreed,
            fearGreedSource = f?.source ?: g?.fearGreed?.let { g.source.displayName },
            fees = fees?.let { decode(it.first, FeesDto.serializer()) }?.let { BtcFees(it.fastest, it.halfHour, it.hour, it.economy) },
        )
    }

    suspend fun refresh(currency: QuoteCurrency, force: Boolean = false) = coroutineScope {
        launch { refreshGlobal(currency, force) }
        launch { refreshFearGreed(force) }
        launch { refreshFees(force) }
    }

    private suspend fun expired(key: String, ttl: Long, force: Boolean): Boolean {
        if (force) return true
        val fetchedAt = store.kv(key)?.second ?: return true
        return clock.now() - fetchedAt > ttl
    }

    private suspend fun refreshGlobal(currency: QuoteCurrency, force: Boolean) {
        val key = globalKey(currency)
        if (!expired(key, GLOBAL_TTL, force)) return
        for (provider in globalProviders.filter { health.isAvailable(it.id) }) {
            val stats = attempt { provider.global(currency) } ?: continue
            store.saveKv(key, AppJson.encodeToString(GlobalDto.serializer(), GlobalDto.from(stats)), clock.now())
            return
        }
    }

    private suspend fun refreshFearGreed(force: Boolean) {
        if (!expired(KEY_FNG, FNG_TTL, force)) return
        val fromAlternative = attempt { fearGreed.latest() }
        val result = fromAlternative?.let { it to "alternative.me" }
            ?: cmc?.let { c -> attempt { c.fearGreed() }?.let { it to ProviderId.COINMARKETCAP.displayName } }
            ?: return
        val (value, source) = result
        store.saveKv(KEY_FNG, AppJson.encodeToString(FngDto.serializer(), FngDto(value.value, value.timestamp, value.history, source)), clock.now())
    }

    private suspend fun refreshFees(force: Boolean) {
        if (!expired(KEY_FEES, FEES_TTL, force)) return
        val fees = attempt { mempool.recommended() } ?: return
        store.saveKv(KEY_FEES, AppJson.encodeToString(FeesDto.serializer(), FeesDto(fees.fastest, fees.halfHour, fees.hour, fees.economy)), clock.now())
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun <T> decode(json: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        runCatching { AppJson.decodeFromString(serializer, json) }.getOrNull()

    @Serializable
    internal data class GlobalDto(
        val totalMarketCap: Double? = null,
        val totalVolume24h: Double? = null,
        val btcDominance: Double? = null,
        val marketCapChange24h: Double? = null,
        val currency: String,
        val source: String,
        val fearGreed: Int? = null,
        val fearGreedTime: Long? = null,
    ) {
        fun toDomain() = GlobalStats(
            totalMarketCap, totalVolume24h, btcDominance, marketCapChange24h,
            QuoteCurrency.fromName(currency) ?: QuoteCurrency.USD,
            ProviderId.fromName(source) ?: ProviderId.COINGECKO,
            fearGreed?.let { FearGreed(it, fearGreedTime ?: 0L) },
        )

        companion object {
            fun from(s: GlobalStats) = GlobalDto(
                s.totalMarketCap, s.totalVolume24h, s.btcDominance, s.marketCapChange24h,
                s.currency.name, s.source.name, s.fearGreed?.value, s.fearGreed?.timestamp,
            )
        }
    }

    @Serializable
    internal data class FngDto(val value: Int, val timestamp: Long, val history: List<Int> = emptyList(), val source: String)

    @Serializable
    internal data class FeesDto(val fastest: Int, val halfHour: Int, val hour: Int, val economy: Int)

    companion object {
        private const val KEY_FNG = "fear_greed"
        private const val KEY_FEES = "btc_fees"
        private fun globalKey(currency: QuoteCurrency) = "global_${currency.name}"
        const val GLOBAL_TTL = 10 * 60_000L
        const val FNG_TTL = 60 * 60_000L
        const val FEES_TTL = 5 * 60_000L
    }
}
