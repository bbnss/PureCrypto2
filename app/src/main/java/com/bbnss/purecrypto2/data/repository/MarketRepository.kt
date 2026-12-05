package com.bbnss.purecrypto2.data.repository

import com.bbnss.purecrypto2.core.net.ProviderException
import com.bbnss.purecrypto2.core.time.Clock
import com.bbnss.purecrypto2.data.local.CachedHistory
import com.bbnss.purecrypto2.data.local.MarketStore
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.Divergence
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.MarketStatus
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.domain.model.StoredCoin
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Which providers to use, in which order. Backed by the user's settings. */
data class ProviderPolicy(
    val order: List<ProviderId> = ProviderId.entries,
    val disabled: Set<ProviderId> = emptySet(),
)

sealed interface RefreshOutcome {
    data class Updated(val source: ProviderId, val count: Int, val partial: Boolean) : RefreshOutcome
    data class Failed(val errors: Map<ProviderId, String>) : RefreshOutcome
    /** A refresh happened moments ago; nothing was done. */
    data object Skipped : RefreshOutcome
}

data class HistoryResult(
    val points: List<PricePoint>,
    val source: ProviderId?,
    val fetchedAt: Long?,
    /** True if this is an expired cached copy shown because every source failed. */
    val outdated: Boolean = false,
    val error: String? = null,
)

/**
 * The resilient market repository: tries providers in order, rejects frozen data, cross-checks
 * prices against an independent source, and stores everything locally (the UI only reads Room).
 */
class MarketRepository(
    providers: List<MarketDataProvider>,
    private val store: MarketStore,
    private val policy: suspend () -> ProviderPolicy,
    private val health: ProviderHealth,
    private val trackedIds: suspend () -> Set<String>,
    private val clock: Clock = Clock.System,
) {
    private val providers = providers.associateBy { it.id }
    private val refreshMutex = Mutex()
    /** When the whole loaded list was last refreshed, per currency (guarded by [refreshMutex]). */
    private val extraPagesAt = mutableMapOf<QuoteCurrency, Long>()

    val providerHealth get() = health.states

    fun observeTopList(currency: QuoteCurrency): Flow<List<StoredCoin>> = store.observeTopList(currency)

    fun observeCoins(currency: QuoteCurrency, ids: List<String>): Flow<List<StoredCoin>> = store.observeCoins(currency, ids)

    fun observeCoin(currency: QuoteCurrency, id: String): Flow<StoredCoin?> = store.observeCoin(currency, id)

    fun observeStatus(currency: QuoteCurrency): Flow<MarketStatus> =
        store.observeStatus(currency).map { it ?: MarketStatus(currency) }

    /**
     * Refreshes the market list plus tracked coins. The first page is refreshed every time; the
     * other loaded pages (infinite scroll) only every [EXTRA_PAGES_TTL_MILLIS], to stay within the
     * free rate limits. [pages] forces a page count. Unless [force], does nothing if the last
     * attempt was less than [MIN_INTERVAL_MILLIS] ago.
     */
    suspend fun refresh(currency: QuoteCurrency, force: Boolean = false, pages: Int? = null): RefreshOutcome =
        refreshMutex.withLock {
            val status = store.status(currency) ?: MarketStatus(currency)
            val now = clock.now()
            val last = status.lastAttemptAt
            if (!force && last != null && now - last in 0 until MIN_INTERVAL_MILLIS) return RefreshOutcome.Skipped

            val loaded = status.loadedPages.coerceIn(1, MAX_PAGES)
            val extraDue = extraPagesAt[currency]?.let { now - it !in 0 until EXTRA_PAGES_TTL_MILLIS } ?: true
            val pageCount = (pages ?: if (extraDue) loaded else 1).coerceIn(1, MAX_PAGES)
            if (pageCount >= loaded) extraPagesAt[currency] = now
            val wantSparkline = status.sparklineFetchedAt?.let { now - it > SPARKLINE_TTL_MILLIS } ?: true
            val errors = linkedMapOf<ProviderId, String>()

            for (provider in orderedProviders(currency)) {
                try {
                    val sparkline = wantSparkline && provider.providesSparkline
                    val fetched = fetchPages(provider, currency, pageCount, sparkline)
                    val dataTimestamp = validateFreshness(provider, fetched.coins, now)
                    val check = crossCheck(provider, currency, fetched.coins, status, now)
                    if (check.gross) {
                        val divergence = check.divergence!!
                        health.suspend(provider.id, SUSPECT_COOLDOWN_MILLIS, ProviderError.Disagrees(divergence.maxDiffPct, divergence.otherSource))
                        errors[provider.id] = "prices differ ${"%.1f".format(Locale.ROOT, divergence.maxDiffPct)}% from ${divergence.otherSource.displayName}"
                        continue
                    }
                    health.recordSuccess(provider.id)
                    val merged = mergeWithCache(currency, fetched.coins, provider.id)
                    val full = provider.providesFullMarket
                    // Only the head was refreshed (by choice, or a later page failed): keep the rest of
                    // the list as it is, so it doesn't shrink from 1000 coins back to 250.
                    val headOnly = full && !fetched.exhausted && fetched.pages < loaded
                    if (headOnly) {
                        store.updateTopListHead(currency, merged, provider.id, now)
                    } else if (full) {
                        store.replaceTopList(currency, 0, merged, provider.id, now, trackedIds())
                    } else {
                        store.saveCoins(currency, merged, provider.id, now)
                    }
                    store.saveStatus(
                        status.copy(
                            source = provider.id,
                            fetchedAt = now,
                            dataTimestamp = dataTimestamp,
                            lastError = null,
                            lastAttemptAt = now,
                            allSourcesFailed = false,
                            divergence = check.divergence,
                            crossCheckedAt = check.checkedAt,
                            sparklineFetchedAt = if (sparkline) now else status.sparklineFetchedAt,
                            loadedPages = when {
                                headOnly -> loaded
                                full -> fetched.pages
                                else -> status.loadedPages
                            },
                            partial = !full,
                        )
                    )
                    refreshTrackedMissing(currency, merged.map { it.id }.toSet(), now)
                    return@withLock RefreshOutcome.Updated(provider.id, merged.size, partial = !full)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    health.recordFailure(provider.id, e)
                    errors[provider.id] = ProviderHealth.describe(e)
                }
            }
            store.saveStatus(
                status.copy(lastAttemptAt = now, allSourcesFailed = true, lastError = errors.values.firstOrNull() ?: "no source available")
            )
            RefreshOutcome.Failed(errors)
        }

    /** Appends the next page of the market list (infinite scroll). */
    suspend fun loadNextPage(currency: QuoteCurrency): RefreshOutcome = refreshMutex.withLock {
        val status = store.status(currency) ?: return@withLock RefreshOutcome.Skipped
        if (status.partial || status.loadedPages >= MAX_PAGES) return@withLock RefreshOutcome.Skipped
        val nextPage = status.loadedPages + 1
        val now = clock.now()
        val errors = linkedMapOf<ProviderId, String>()
        val candidates = orderedProviders(currency).filter { it.providesFullMarket }
            .sortedBy { if (it.id == status.source) 0 else 1 }
        for (provider in candidates) {
            try {
                val coins = provider.topCoins(currency, nextPage, PER_PAGE, sparkline = false)
                if (coins.isEmpty()) return@withLock RefreshOutcome.Skipped
                validateFreshness(provider, coins, now)
                health.recordSuccess(provider.id)
                val existing = store.topList(currency).map { it.id }.toSet()
                val merged = mergeWithCache(currency, coins.filterNot { it.id in existing }, provider.id)
                store.replaceTopList(currency, existing.size, merged, provider.id, now, trackedIds())
                store.saveStatus(status.copy(loadedPages = nextPage))
                return@withLock RefreshOutcome.Updated(provider.id, merged.size, partial = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                health.recordFailure(provider.id, e)
                errors[provider.id] = ProviderHealth.describe(e)
            }
        }
        RefreshOutcome.Failed(errors)
    }

    /** Makes sure quotes exist for specific coins (detail screen, favourites, widgets). */
    suspend fun ensureCoins(currency: QuoteCurrency, ids: Collection<String>, maxAgeMillis: Long = ENSURE_MAX_AGE_MILLIS): Boolean {
        if (ids.isEmpty()) return true
        val now = clock.now()
        val fetchedAt = store.storedCoins(currency, ids).associate { it.coin.id to it.fetchedAt }
        val missing = ids.filter { id -> fetchedAt[id]?.let { now - it > maxAgeMillis } ?: true }
        if (missing.isEmpty()) return true
        return fetchCoins(currency, missing, now)
    }

    private suspend fun refreshTrackedMissing(currency: QuoteCurrency, inList: Set<String>, now: Long) {
        val missing = trackedIds().filterNot { it in inList }
        if (missing.isNotEmpty()) fetchCoins(currency, missing, now)
    }

    private suspend fun fetchCoins(currency: QuoteCurrency, ids: List<String>, now: Long): Boolean {
        var remaining = ids.toSet()
        for (provider in orderedProviders(currency)) {
            if (remaining.isEmpty()) break
            try {
                val coins = provider.coinsByIds(remaining, currency)
                if (coins.isEmpty()) continue
                validateFreshness(provider, coins, now, minimumCount = 1)
                health.recordSuccess(provider.id)
                store.saveCoins(currency, mergeWithCache(currency, coins, provider.id), provider.id, now)
                remaining = remaining - coins.map { it.id }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                health.recordFailure(provider.id, e)
            }
        }
        return remaining.isEmpty()
    }

    suspend fun history(coinId: String, symbol: String, currency: QuoteCurrency, range: ChartRange, force: Boolean = false): HistoryResult {
        val now = clock.now()
        val cached = store.history(coinId, currency, range)
        if (!force && cached != null && now - cached.fetchedAt < historyTtl(range)) {
            return HistoryResult(cached.points, cached.source, cached.fetchedAt)
        }
        var lastError: String? = null
        for (provider in orderedProviders(currency)) {
            try {
                val points = provider.history(coinId, symbol, currency, range)
                if (points.size < 2) continue
                health.recordSuccess(provider.id)
                store.saveHistory(coinId, currency, range, CachedHistory(points, provider.id, now))
                return HistoryResult(points, provider.id, now)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ProviderException.Unsupported) {
                // Not this provider's job; no penalty.
            } catch (e: Exception) {
                health.recordFailure(provider.id, e)
                lastError = ProviderHealth.describe(e)
            }
        }
        return if (cached != null) {
            HistoryResult(cached.points, cached.source, cached.fetchedAt, outdated = true, error = lastError)
        } else {
            HistoryResult(emptyList(), null, null, error = lastError ?: "no source available")
        }
    }

    /** Local matches first (instant, offline), then CoinGecko search for coins outside the list. */
    suspend fun search(currency: QuoteCurrency, query: String): List<SearchResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val local = store.search(currency, q, 30).map { SearchResult(it.id, it.symbol, it.name, it.imageUrl, it.rank) }
        if (q.length < 2) return local
        val remote = orderedProviders(currency).firstNotNullOfOrNull { provider ->
            try {
                provider.search(q).take(30)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }.orEmpty()
        return (local + remote).distinctBy { it.id }
    }

    // --- internals -------------------------------------------------------------------------

    private suspend fun orderedProviders(currency: QuoteCurrency): List<MarketDataProvider> {
        val p = policy()
        val enabled = (p.order + ProviderId.entries).distinct()
            .filterNot { it in p.disabled }
            .mapNotNull { providers[it] }
            .filter { it.supports(currency) }
        val available = enabled.filter { health.isAvailable(it.id) }
        // If everything is cooling down, still try the one that recovers first rather than nothing.
        return available.ifEmpty { enabled.sortedBy { health.state(it.id).cooldownUntil }.take(1) }
    }

    /** [exhausted]: the provider has no more coins than these, so they are the whole list. */
    private class Fetched(val coins: List<MarketCoin>, val pages: Int, val exhausted: Boolean)

    private suspend fun fetchPages(provider: MarketDataProvider, currency: QuoteCurrency, pages: Int, sparkline: Boolean): Fetched {
        val all = mutableListOf<MarketCoin>()
        val seen = HashSet<String>()
        var fetchedPages = 0
        var exhausted = false
        for (page in 1..pages) {
            val list = try {
                provider.topCoins(currency, page, PER_PAGE, sparkline && page == 1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (page == 1) throw e else break // keep what we have
            }
            all += list.filter { seen.add(it.id) }
            fetchedPages = page
            if (list.size < PER_PAGE || !provider.providesFullMarket) {
                exhausted = true
                break
            }
        }
        return Fetched(all, fetchedPages.coerceAtLeast(1), exhausted)
    }

    /** Throws if the data is empty or frozen; returns the representative data timestamp. */
    private fun validateFreshness(provider: MarketDataProvider, coins: List<MarketCoin>, now: Long, minimumCount: Int? = null): Long {
        val min = minimumCount ?: if (provider.providesFullMarket) 10 else 1
        if (coins.size < min) throw ProviderException.InvalidData("only ${coins.size} coins")
        val timestamps = coins.take(25).mapNotNull { it.lastUpdated }.sorted()
        if (timestamps.isEmpty()) return now
        val median = timestamps[timestamps.size / 2]
        val age = now - median
        if (age > MAX_DATA_AGE_MILLIS) throw ProviderException.Stale(age)
        return median.coerceAtMost(now)
    }

    private class CrossCheck(val divergence: Divergence?, val checkedAt: Long?, val gross: Boolean)

    /**
     * Every [CROSS_CHECK_INTERVAL_MILLIS], compares BTC/ETH with an independent provider.
     * Kraken (an exchange) is preferred as the referee because it does not aggregate others.
     */
    private suspend fun crossCheck(
        primary: MarketDataProvider,
        currency: QuoteCurrency,
        coins: List<MarketCoin>,
        status: MarketStatus,
        now: Long,
    ): CrossCheck {
        val lastCheck = status.crossCheckedAt
        if (lastCheck != null && now - lastCheck in 0 until CROSS_CHECK_INTERVAL_MILLIS) {
            return CrossCheck(status.divergence.takeIf { status.source == primary.id }, lastCheck, gross = false)
        }
        val reference = coins.filter { it.id in REFERENCE_COINS }
        if (reference.isEmpty()) return CrossCheck(null, status.crossCheckedAt, gross = false)
        val p = policy()
        val referee = (listOf(ProviderId.KRAKEN) + p.order).distinct()
            .filter { it != primary.id && it !in p.disabled && health.isAvailable(it) }
            .mapNotNull { providers[it] }
            .firstOrNull { it.supports(currency) }
            ?: return CrossCheck(null, now, gross = false)
        val other = try {
            referee.coinsByIds(reference.map { it.id }, currency).associateBy { it.id }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            health.recordFailure(referee.id, e)
            return CrossCheck(status.divergence.takeIf { status.source == primary.id }, now, gross = false)
        }
        val maxDiff = reference.mapNotNull { coin ->
            val ref = other[coin.id]?.price ?: return@mapNotNull null
            if (ref <= 0) null else abs(coin.price - ref) / ref * 100
        }.maxOrNull() ?: return CrossCheck(null, now, gross = false)
        val divergence = if (maxDiff >= DIVERGENCE_WARN_PCT) Divergence(referee.id, maxDiff, now) else null
        return CrossCheck(divergence, now, gross = maxDiff >= DIVERGENCE_GROSS_PCT)
    }

    /** Fills fields the new provider doesn't have (icon, rank, supplies) from what we already know. */
    private suspend fun mergeWithCache(currency: QuoteCurrency, coins: List<MarketCoin>, source: ProviderId): List<MarketCoin> {
        if (coins.isEmpty()) return coins
        val known = store.anyCurrency(coins.map { it.id })
        val sameCurrency = store.coins(currency, coins.map { it.id }).associateBy { it.id }
        return coins.map { coin ->
            val old = known[coin.id] ?: return@map coin
            val oldSame = sameCurrency[coin.id]
            coin.copy(
                // Keep icons consistent across providers (CoinGecko's are the reference).
                imageUrl = if (source == ProviderId.COINGECKO) coin.imageUrl ?: old.imageUrl else old.imageUrl ?: coin.imageUrl,
                rank = coin.rank ?: old.rank,
                circulatingSupply = coin.circulatingSupply ?: old.circulatingSupply,
                totalSupply = coin.totalSupply ?: old.totalSupply,
                maxSupply = coin.maxSupply ?: old.maxSupply,
                marketCap = coin.marketCap ?: oldSame?.marketCap?.let { cap ->
                    // Same supply, new price: scale the old cap.
                    oldSame.price.takeIf { it > 0 }?.let { cap * coin.price / it }
                },
                ath = coin.ath ?: oldSame?.ath,
            )
        }
    }

    companion object {
        const val PER_PAGE = 250
        const val MAX_PAGES = 4
        const val MIN_INTERVAL_MILLIS = 20_000L
        const val ENSURE_MAX_AGE_MILLIS = 2 * 60_000L
        /** Data older than this is refused and the next provider is tried. */
        const val MAX_DATA_AGE_MILLIS = 30 * 60_000L
        const val SPARKLINE_TTL_MILLIS = 45 * 60_000L
        const val EXTRA_PAGES_TTL_MILLIS = 5 * 60_000L
        const val CROSS_CHECK_INTERVAL_MILLIS = 10 * 60_000L
        const val DIVERGENCE_WARN_PCT = 3.0
        const val DIVERGENCE_GROSS_PCT = 10.0
        const val SUSPECT_COOLDOWN_MILLIS = 30 * 60_000L
        val REFERENCE_COINS = setOf("bitcoin", "ethereum")

        fun historyTtl(range: ChartRange): Long = when (range) {
            ChartRange.DAY -> 5 * 60_000L
            ChartRange.WEEK -> 30 * 60_000L
            ChartRange.MONTH -> 2 * 60 * 60_000L
            ChartRange.YEAR -> 12 * 60 * 60_000L
        }
    }
}
