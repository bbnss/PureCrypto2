package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class MarketRepositoryTest {
    private val clock = MutableClock()
    private val store = FakeStore()
    private val health = ProviderHealth(clock)
    private val eur = QuoteCurrency.EUR

    private val gecko = FakeProvider(ProviderId.COINGECKO, { market(50, clock.time - 60_000) })
    private val paprika = FakeProvider(ProviderId.COINPAPRIKA, { market(50, clock.time - 120_000) })
    private val cmc = FakeProvider(ProviderId.COINMARKETCAP, { market(50, clock.time - 60_000) })
    private val kraken = FakeProvider(
        ProviderId.KRAKEN, { market(2, clock.time) }, providesFullMarket = false,
        currencies = setOf(QuoteCurrency.EUR, QuoteCurrency.USD),
    )
    private var tracked = emptySet<String>()
    private var policy = ProviderPolicy()

    private val repo = MarketRepository(
        providers = listOf(gecko, paprika, cmc, kraken),
        store = store,
        policy = { policy },
        health = health,
        trackedIds = { tracked },
        clock = clock,
    )

    @Test
    fun primarySourceIsUsedWhenHealthy() = runTest {
        val outcome = repo.refresh(eur, force = true)
        assertEquals(RefreshOutcome.Updated(ProviderId.COINGECKO, 50, partial = false), outcome)
        assertEquals(50, store.top(eur).size)
        val status = store.status(eur)!!
        assertEquals(ProviderId.COINGECKO, status.source)
        assertFalse(status.allSourcesFailed)
        assertNull(status.divergence)
        assertEquals(0, paprika.topCalls)
    }

    @Test
    fun failsOverWhenPrimaryErrors() = runTest {
        gecko.result = { throw IOException("offline") }
        val outcome = repo.refresh(eur, force = true) as RefreshOutcome.Updated
        assertEquals(ProviderId.COINPAPRIKA, outcome.source)
        assertEquals(ProviderId.COINPAPRIKA, store.status(eur)!!.source)
        assertFalse(health.isAvailable(ProviderId.COINGECKO))
    }

    @Test
    fun frozenFeedIsRejected_theCoinloreCase() = runTest {
        // HTTP 200, plausible prices, but the data stopped updating days ago.
        gecko.result = { market(50, clock.time - 4 * 24 * 60 * 60_000L, btc = 59_447.0) }
        val outcome = repo.refresh(eur, force = true) as RefreshOutcome.Updated
        assertEquals(ProviderId.COINPAPRIKA, outcome.source)
        assertEquals(50_000.0, store.top(eur).first().coin.price, 0.0)
        assertEquals(ProviderError.Stale, health.state(ProviderId.COINGECKO).lastError)
    }

    @Test
    fun grossDivergenceFromIndependentExchangeSkipsTheSource() = runTest {
        // CoinGecko claims BTC 59,447 but Kraken trades it at 50,000: 19% apart.
        gecko.result = { market(50, clock.time - 60_000, btc = 59_447.0) }
        val outcome = repo.refresh(eur, force = true) as RefreshOutcome.Updated
        assertEquals(ProviderId.COINPAPRIKA, outcome.source)
        assertFalse(health.isAvailable(ProviderId.COINGECKO))
    }

    @Test
    fun smallDivergenceIsReportedButDataKept() = runTest {
        gecko.result = { market(50, clock.time - 60_000, btc = 52_000.0) } // 4% above Kraken
        repo.refresh(eur, force = true)
        val status = store.status(eur)!!
        assertEquals(ProviderId.COINGECKO, status.source)
        val divergence = status.divergence
        assertNotNull(divergence)
        divergence!!
        assertEquals(ProviderId.KRAKEN, divergence.otherSource)
        assertEquals(4.0, divergence.maxDiffPct, 0.01)
    }

    @Test
    fun crossCheckRunsAtMostEveryTenMinutes() = runTest {
        repo.refresh(eur, force = true)
        assertEquals(1, kraken.byIdCalls)
        clock.time += 60_000
        repo.refresh(eur, force = true)
        assertEquals(1, kraken.byIdCalls)
        clock.time += MarketRepository.CROSS_CHECK_INTERVAL_MILLIS
        repo.refresh(eur, force = true)
        assertEquals(2, kraken.byIdCalls)
    }

    @Test
    fun whenAggregatorsFail_krakenUpdatesMajorsOnly_andKeepsTheList() = runTest {
        repo.refresh(eur, force = true)
        gecko.result = { throw IOException("offline") }
        paprika.result = { throw ProviderException.RateLimited(60) }
        cmc.result = { throw ProviderException.Http(503) }
        kraken.result = { listOf(coin("bitcoin", 51_000.0, clock.time, rank = 0, image = null)) }
        clock.time += 60_000

        val outcome = repo.refresh(eur, force = true) as RefreshOutcome.Updated
        assertEquals(ProviderId.KRAKEN, outcome.source)
        assertTrue(outcome.partial)
        val list = store.top(eur)
        assertEquals(50, list.size)
        val btc = list.first { it.coin.id == "bitcoin" }
        assertEquals(51_000.0, btc.coin.price, 0.0)
        assertEquals("https://img/bitcoin.png", btc.coin.imageUrl) // icon kept from the cache
        assertTrue(store.status(eur)!!.partial)
    }

    @Test
    fun allSourcesFailing_keepsCachedDataAndFlagsStatus() = runTest {
        repo.refresh(eur, force = true)
        listOf(gecko, paprika, cmc, kraken).forEach { p -> p.result = { throw IOException("offline") } }
        clock.time += 60_000
        val outcome = repo.refresh(eur, force = true)
        assertTrue(outcome is RefreshOutcome.Failed)
        assertEquals(50, store.top(eur).size)
        val status = store.status(eur)!!
        assertTrue(status.allSourcesFailed)
        assertEquals(ProviderId.COINGECKO, status.source)
    }

    @Test
    fun providerInCooldownIsSkipped_thenRetriedLater() = runTest {
        gecko.result = { throw ProviderException.RateLimited(120) }
        repo.refresh(eur, force = true)
        val callsAfterFailure = gecko.topCalls
        gecko.result = { market(50, clock.time - 60_000) }

        clock.time += 30_000
        assertEquals(ProviderId.COINPAPRIKA, (repo.refresh(eur, force = true) as RefreshOutcome.Updated).source)
        assertEquals(callsAfterFailure, gecko.topCalls)

        clock.time += 120_000
        assertEquals(ProviderId.COINGECKO, (repo.refresh(eur, force = true) as RefreshOutcome.Updated).source)
    }

    @Test
    fun disabledProvidersAndCustomOrderAreRespected() = runTest {
        policy = ProviderPolicy(order = listOf(ProviderId.COINMARKETCAP, ProviderId.COINGECKO), disabled = setOf(ProviderId.COINGECKO))
        assertEquals(ProviderId.COINMARKETCAP, (repo.refresh(eur, force = true) as RefreshOutcome.Updated).source)
        assertEquals(0, gecko.topCalls)
    }

    @Test
    fun refreshIsThrottledUnlessForced() = runTest {
        repo.refresh(eur, force = true)
        clock.time += 5_000
        assertEquals(RefreshOutcome.Skipped, repo.refresh(eur))
        assertTrue(repo.refresh(eur, force = true) is RefreshOutcome.Updated)
    }

    @Test
    fun scrolledListKeepsItsSize_andExtraPagesRefreshLessOften() = runTest {
        // A 1000-coin market served in pages of 250.
        val full = market(1000, clock.time - 60_000)
        var failLaterPages = false
        gecko.pageResult = { page ->
            if (page > 1 && failLaterPages) throw IOException("429")
            full.drop((page - 1) * MarketRepository.PER_PAGE).take(MarketRepository.PER_PAGE)
        }
        repo.refresh(eur, force = true)
        assertEquals(250, store.top(eur).size)
        repeat(3) { repo.loadNextPage(eur) }
        assertEquals(1000, store.top(eur).size)

        // Soon after: only the first page is asked for, and the list stays at 1000.
        clock.time += 60_000
        gecko.topCalls = 0
        repo.refresh(eur, force = true)
        assertEquals(1, gecko.topCalls)
        assertEquals(1000, store.top(eur).size)
        assertEquals(4, store.status(eur)!!.loadedPages)

        // Later the other pages are due, but they fail (rate limit): still 1000, not 250.
        clock.time += MarketRepository.EXTRA_PAGES_TTL_MILLIS
        failLaterPages = true
        gecko.topCalls = 0
        repo.refresh(eur, force = true)
        assertEquals(2, gecko.topCalls)
        assertEquals(1000, store.top(eur).size)
        assertEquals(4, store.status(eur)!!.loadedPages)

        // When they work again, all four pages are refreshed.
        clock.time += MarketRepository.EXTRA_PAGES_TTL_MILLIS
        failLaterPages = false
        gecko.topCalls = 0
        repo.refresh(eur, force = true)
        assertEquals(4, gecko.topCalls)
        assertEquals(1000, store.top(eur).size)
        assertEquals(full.map { it.id }, store.top(eur).map { it.coin.id })
    }

    @Test
    fun coinThatLeavesTheFirstPageStaysListedBehindIt() = runTest {
        val full = market(500, clock.time - 60_000)
        var firstPage = full.take(250)
        gecko.pageResult = { page -> if (page == 1) firstPage else full.drop(250).take(250) }
        repo.refresh(eur, force = true)
        repo.loadNextPage(eur)
        assertEquals(500, store.top(eur).size)

        // coin250 drops out of page 1 and coin251 takes its place.
        clock.time += 60_000
        firstPage = full.take(249) + full[250]
        repo.refresh(eur, force = true)
        val ids = store.top(eur).map { it.coin.id }
        assertEquals(500, ids.size)
        assertEquals("coin251", ids[249])
        assertTrue("coin250" in ids.drop(250))
    }

    @Test
    fun trackedCoinsOutsideTheListAreFetchedAndKept() = runTest {
        tracked = setOf("monero")
        gecko.extraById = listOf(coin("monero", 300.0, clock.time, 99))
        repo.refresh(eur, force = true)
        assertEquals(300.0, store.coins(eur, listOf("monero")).single().price, 0.0)
        assertTrue(store.top(eur).none { it.coin.id == "monero" })
    }

    @Test
    fun historyUsesCacheThenFallsBack() = runTest {
        val points = listOf(PricePoint(1, 1.0), PricePoint(2, 2.0))
        gecko.historyResult = { points }
        val first = repo.history("bitcoin", "BTC", eur, ChartRange.DAY)
        assertEquals(ProviderId.COINGECKO, first.source)

        gecko.historyResult = { throw IOException("offline") }
        val cached = repo.history("bitcoin", "BTC", eur, ChartRange.DAY)
        assertEquals(points, cached.points)
        assertFalse(cached.outdated)

        clock.time += MarketRepository.historyTtl(ChartRange.DAY) + 1
        kraken.historyResult = { listOf(PricePoint(3, 3.0), PricePoint(4, 4.0)) }
        val fallback = repo.history("bitcoin", "BTC", eur, ChartRange.DAY)
        assertEquals(ProviderId.KRAKEN, fallback.source)
    }

    @Test
    fun historyReturnsOutdatedCacheWhenEverythingFails() = runTest {
        gecko.historyResult = { listOf(PricePoint(1, 1.0), PricePoint(2, 2.0)) }
        repo.history("bitcoin", "BTC", eur, ChartRange.WEEK)
        gecko.historyResult = { throw IOException("offline") }
        clock.time += MarketRepository.historyTtl(ChartRange.WEEK) + 1
        val result = repo.history("bitcoin", "BTC", eur, ChartRange.WEEK)
        assertTrue(result.outdated)
        assertEquals(2, result.points.size)
    }
}
