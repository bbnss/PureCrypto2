package com.bbnss.purecrypto2.data.provider

import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/**
 * Debug-only switches to simulate broken sources from the developer menu.
 * In release builds providers are never wrapped, so these have no effect.
 */
class DebugFlags {
    /** Providers that fail as if offline. */
    val failing = MutableStateFlow<Set<ProviderId>>(emptySet())
    /** Providers that answer with frozen data (timestamps 3 hours old), like Coinlore did. */
    val frozen = MutableStateFlow<Set<ProviderId>>(emptySet())

    fun toggleFailing(id: ProviderId) = failing.update { if (id in it) it - id else it + id }
    fun toggleFrozen(id: ProviderId) = frozen.update { if (id in it) it - id else it + id }
}

class FaultInjectingProvider(
    private val delegate: MarketDataProvider,
    private val flags: DebugFlags,
    private val clock: Clock = Clock.System,
) : MarketDataProvider by delegate {

    private fun check() {
        if (delegate.id in flags.failing.value) throw IOException("simulated failure (debug)")
    }

    private fun List<com.bbnss.purecrypto2.domain.model.MarketCoin>.maybeFrozen() =
        if (delegate.id in flags.frozen.value) map { it.copy(lastUpdated = clock.now() - 3 * 60 * 60_000L) } else this

    override suspend fun topCoins(currency: QuoteCurrency, page: Int, perPage: Int, sparkline: Boolean) =
        check().let { delegate.topCoins(currency, page, perPage, sparkline).maybeFrozen() }

    override suspend fun coinsByIds(ids: Collection<String>, currency: QuoteCurrency) =
        check().let { delegate.coinsByIds(ids, currency).maybeFrozen() }

    override suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange) =
        check().let { delegate.history(coinId, symbol, currency, range) }

    override suspend fun global(currency: QuoteCurrency) = check().let { delegate.global(currency) }

    override suspend fun search(query: String) = check().let { delegate.search(query) }
}
