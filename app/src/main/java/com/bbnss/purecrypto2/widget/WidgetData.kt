package com.bbnss.purecrypto2.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.StoredCoin
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.PortfolioSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/** The coin a single-coin widget shows, as saved by its configuration screen. */
data class WidgetCoinRef(val id: String, val symbol: String, val name: String, val imageUrl: String?) {
    companion object {
        val DEFAULT = WidgetCoinRef("bitcoin", "BTC", "Bitcoin", null)
    }
}

data class WidgetCoin(
    val id: String,
    val symbol: String,
    val name: String,
    val price: Double?,
    val change24h: Double?,
    /** Last 7 days, oldest first, if the source gave it. */
    val sparkline: List<Double>?,
    val icon: Bitmap?,
    val fetchedAt: Long?,
)

data class CoinWidgetData(val currency: QuoteCurrency, val coin: WidgetCoin)

data class WatchlistWidgetData(
    val currency: QuoteCurrency,
    val coins: List<WidgetCoin>,
    /** False when there are no favourites and the top of the market is shown instead. */
    val favorites: Boolean,
) {
    val updatedAt: Long? get() = coins.mapNotNull { it.fetchedAt }.minOrNull()
}

data class PortfolioWidgetData(
    val currency: QuoteCurrency,
    val summary: PortfolioSummary?,
    val hidden: Boolean,
    val updatedAt: Long?,
)

/** What the home screen widgets show: read from the local database, like the app. */
@OptIn(ExperimentalCoroutinesApi::class)
class WidgetRepository(private val context: Context, private val c: AppContainer) {
    private val icons = LruCache<String, Bitmap>(48)

    private val currency = c.settings.settings.map { it.currency }.distinctUntilChanged()

    fun coin(ref: WidgetCoinRef): Flow<CoinWidgetData> = currency.flatMapLatest { cur ->
        c.market.observeCoin(cur, ref.id).mapLatest { stored ->
            CoinWidgetData(cur, stored?.let { toWidget(it) } ?: WidgetCoin(ref.id, ref.symbol, ref.name, null, null, null, icon(ref.imageUrl), null))
        }
    }

    fun watchlist(): Flow<WatchlistWidgetData> = combine(currency, c.watchlist.observeIds()) { cur, ids -> cur to ids }
        .distinctUntilChanged()
        .flatMapLatest { (cur, ids) ->
            val coins = if (ids.isEmpty()) {
                c.market.observeTopList(cur).map { it.take(MAX_ROWS) }
            } else {
                // Same order as the app's default: by market cap rank.
                c.market.observeCoins(cur, ids.toList()).map { list -> list.sortedBy { it.coin.rank ?: Int.MAX_VALUE }.take(MAX_ROWS) }
            }
            coins.distinctUntilChanged().mapLatest { list -> WatchlistWidgetData(cur, list.map { toWidget(it) }, favorites = ids.isNotEmpty()) }
        }

    fun portfolio(): Flow<PortfolioWidgetData> = c.settings.settings
        .map { it.currency to it.hideAmounts }
        .distinctUntilChanged()
        .flatMapLatest { (cur, hidden) ->
            c.portfolio.observeTransactions().flatMapLatest { txs ->
                val ids = txs.map { it.coinId }.distinct()
                c.market.observeCoins(cur, ids).map { stored ->
                    val prices = stored.associate { it.coin.id to it.coin }
                    PortfolioWidgetData(
                        currency = cur,
                        summary = txs.takeIf { it.isNotEmpty() }?.let { PortfolioCalculator.compute(it, prices, cur) },
                        hidden = hidden,
                        updatedAt = stored.minOfOrNull { it.fetchedAt },
                    )
                }
            }
        }

    /** Coins the installed widgets show, so the background refresh can fetch them. */
    suspend fun coinsToRefresh(singleCoins: Collection<String>, watchlist: Boolean, portfolio: Boolean): Set<String> {
        val cur = c.settings.current().currency
        val ids = mutableSetOf<String>()
        ids += singleCoins
        if (watchlist) {
            val favorites = c.watchlist.all().map { it.id }
            ids += favorites.ifEmpty { c.marketStore.topList(cur).take(MAX_ROWS).map { it.id } }
        }
        if (portfolio) ids += c.portfolio.coinIds()
        return ids
    }

    private suspend fun toWidget(stored: StoredCoin): WidgetCoin {
        val coin = stored.coin
        return WidgetCoin(coin.id, coin.symbol, coin.name, coin.price, coin.change24h, coin.sparkline7d, icon(coin.imageUrl), stored.fetchedAt)
    }

    /** Coin icon from Coil's disk cache (or the network), as a software bitmap widgets can carry. */
    private suspend fun icon(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        icons.get(url)?.let { return it }
        val request = ImageRequest.Builder(context).data(url).size(ICON_PX).allowHardware(false).build()
        val bitmap = attempt { (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap(ICON_PX, ICON_PX) }
            ?: return null
        icons.put(url, bitmap)
        return bitmap
    }

    companion object {
        /** Bitmaps travel inside the widget update: keep the list and icons small. */
        const val MAX_ROWS = 12
        private const val ICON_PX = 56
    }
}
