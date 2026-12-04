package com.bbnss.purecrypto2.data.provider

import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.data.provider.cmc.CmcKeylessProvider
import com.bbnss.purecrypto2.data.provider.coingecko.CoinGeckoProvider
import com.bbnss.purecrypto2.data.provider.coinpaprika.CoinPaprikaProvider
import com.bbnss.purecrypto2.data.provider.extra.AlternativeMeFearGreed
import com.bbnss.purecrypto2.data.provider.extra.MempoolFees
import com.bbnss.purecrypto2.data.provider.kraken.KrakenProvider
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProvidersTest {

    @Test
    fun coinGecko_parsesMarketsWithSparklineAndChanges() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cg_markets_eur.json"))
            val provider = CoinGeckoProvider(Fixtures.http(), server.url("/api/v3/"))
            val coins = provider.topCoins(QuoteCurrency.EUR, page = 1, perPage = 5, sparkline = true)

            assertEquals(5, coins.size)
            val btc = coins.first()
            assertEquals("bitcoin", btc.id)
            assertEquals("BTC", btc.symbol)
            assertEquals(1, btc.rank)
            assertEquals(46621.0, btc.price, 0.0)
            assertEquals(-0.0225, btc.change1h!!, 1e-9)
            assertEquals(-16.7147, btc.change7d!!, 1e-9)
            assertTrue(btc.sparkline7d!!.size > 100)
            assertNotNull(btc.lastUpdated)

            val request = server.takeRequest()
            assertEquals("eur", request.url.queryParameter("vs_currency"))
            assertEquals("true", request.url.queryParameter("sparkline"))
            assertEquals("1h,24h,7d", request.url.queryParameter("price_change_percentage"))
            assertNull(request.headers["x-cg-demo-api-key"])
        }
    }

    @Test
    fun coinGecko_sendsUserApiKeyHeader() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cg_markets_ids_usd.json"))
            val provider = CoinGeckoProvider(Fixtures.http(), server.url("/api/v3/"), apiKey = { " CG-demo-key " })
            val coins = provider.coinsByIds(listOf("bitcoin", "monero", "pp:xyz-xyz"), QuoteCurrency.USD)
            assertEquals(listOf("bitcoin", "monero"), coins.map { it.id })
            val request = server.takeRequest()
            assertEquals("CG-demo-key", request.headers["x-cg-demo-api-key"])
            assertEquals("bitcoin,monero", request.url.queryParameter("ids"))
        }
    }

    @Test
    fun coinGecko_rateLimitHonoursRetryAfter() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cmc_rate_limited.json", code = 429, headers = mapOf("Retry-After" to "42")))
            val provider = CoinGeckoProvider(Fixtures.http(), server.url("/api/v3/"))
            try {
                provider.topCoins(QuoteCurrency.USD, 1, 250, false)
                fail("expected RateLimited")
            } catch (e: ProviderException.RateLimited) {
                assertEquals(42L, e.retryAfterSeconds)
            }
        }
    }

    @Test
    fun coinGecko_chartGlobalAndSearch() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cg_market_chart_1d.json"))
            server.enqueue(Fixtures.json("cg_global.json"))
            server.enqueue(Fixtures.json("cg_search.json"))
            val provider = CoinGeckoProvider(Fixtures.http(), server.url("/api/v3/"))

            val points = provider.history("bitcoin", "BTC", QuoteCurrency.EUR, ChartRange.DAY)
            assertTrue(points.size > 200)
            assertTrue(points.zipWithNext().all { (a, b) -> a.time <= b.time })

            val global = provider.global(QuoteCurrency.EUR)
            assertEquals(QuoteCurrency.EUR, global.currency)
            assertEquals(1_716_701_056_962.895, global.totalMarketCap!!, 1.0)
            assertEquals(55.0, global.btcDominance!!, 0.1)
            assertEquals(19, global.fearGreed!!.value)

            val results = provider.search("monero")
            assertEquals("monero", results.first().id)
            assertEquals("XMR", results.first().symbol)
        }
    }

    @Test
    fun paprika_mapsIdsToCanonicalIds() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("pp_tickers_eur.json"))
            val provider = CoinPaprikaProvider(Fixtures.http(), Fixtures.resolver(), server.url("/v1/"))
            val coins = provider.topCoins(QuoteCurrency.EUR, 1, 250, false)
            val btc = coins.first()
            assertEquals("bitcoin", btc.id)
            assertEquals(46526.70507165245, btc.price, 1e-6)
            assertEquals(-17.41, btc.change7d!!, 1e-9)
            assertEquals("ethereum", coins[1].id)
            assertEquals("EUR", server.takeRequest().url.queryParameter("quotes"))
        }
        withServer { server ->
            // A handful of coins: one small single-ticker request instead of the whole market.
            server.enqueue(Fixtures.json("pp_ticker_btc.json"))
            val provider = CoinPaprikaProvider(Fixtures.http(), Fixtures.resolver(), server.url("/v1/"))
            val coins = provider.coinsByIds(listOf("bitcoin"), QuoteCurrency.EUR)
            assertEquals(1, coins.size)
            assertEquals("/v1/tickers/btc-bitcoin", server.takeRequest().url.encodedPath)
        }
    }

    @Test
    fun cmc_parsesListingsAndDetectsRateLimitInBody() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cmc_listings_eur.json"))
            server.enqueue(Fixtures.json("cmc_rate_limited.json"))
            val provider = CmcKeylessProvider(Fixtures.http(), Fixtures.resolver(), server.url("/public-api/"))
            val coins = provider.topCoins(QuoteCurrency.EUR, 1, 3, false)
            assertEquals(3, coins.size)
            assertEquals("bitcoin", coins.first().id)
            assertTrue(coins.first().price > 0)
            assertNotNull(coins.first().change24h)
            try {
                provider.topCoins(QuoteCurrency.EUR, 1, 3, false)
                fail("expected RateLimited")
            } catch (_: ProviderException.RateLimited) {
            }
        }
    }

    @Test
    fun cmc_quotesByCanonicalIds() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("cmc_quotes_eur.json"))
            val provider = CmcKeylessProvider(Fixtures.http(), Fixtures.resolver(), server.url("/public-api/"))
            val coins = provider.coinsByIds(listOf("bitcoin", "monero"), QuoteCurrency.EUR)
            assertEquals(setOf("bitcoin", "monero"), coins.map { it.id }.toSet())
            assertEquals("1,328", server.takeRequest().url.queryParameter("id"))
        }
    }

    @Test
    fun kraken_parsesLegacyPairNamesAndOhlc() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("kraken_ticker.json"))
            server.enqueue(Fixtures.json("kraken_ohlc.json"))
            val provider = KrakenProvider(Fixtures.http(), Fixtures.resolver(), server.url("/0/public/"), clock = { 1796370900000L })
            val coins = provider.coinsByIds(listOf("bitcoin", "ethereum"), QuoteCurrency.EUR)
            assertEquals(46632.6, coins.first { it.id == "bitcoin" }.price, 1e-9)
            assertEquals(1424.62, coins.first { it.id == "ethereum" }.price, 1e-9)
            assertEquals("XBTEUR,ETHEUR", server.takeRequest().url.queryParameter("pair"))

            val history = provider.history("bitcoin", "BTC", QuoteCurrency.EUR, ChartRange.WEEK)
            assertTrue(history.isNotEmpty())
            assertTrue(history.all { it.time >= 1796370900000L - ChartRange.WEEK.millis })
        }
    }

    @Test
    fun kraken_onlyClaimsVerifiedPairs() {
        val provider = KrakenProvider(Fixtures.http(), Fixtures.resolver())
        assertTrue(provider.supports(QuoteCurrency.EUR))
        assertTrue(!provider.supports(QuoteCurrency.BTC))
        assertEquals(setOf("BTC", "ETH", "USDT", "USDC"), KrakenProvider.assetsFor(QuoteCurrency.CHF).map { it.symbol }.toSet())
    }

    @Test
    fun moodSources_parseFearGreedAndFees() = runTest {
        withServer { server ->
            server.enqueue(Fixtures.json("fng.json"))
            server.enqueue(Fixtures.json("mempool_fees.json"))
            val fng = AlternativeMeFearGreed(Fixtures.http(), server.url("/")).latest()
            assertEquals(6, fng.value)
            assertEquals(6, fng.history.size)
            assertEquals(1796342400000L, fng.timestamp)
            val fees = MempoolFees(Fixtures.http(), server.url("/api/")).recommended()
            assertEquals(2, fees.fastest)
        }
    }
}
