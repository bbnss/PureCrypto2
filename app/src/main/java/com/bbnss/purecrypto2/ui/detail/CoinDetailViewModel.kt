package com.bbnss.purecrypto2.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.data.repository.Favorite
import com.bbnss.purecrypto2.data.repository.HistoryResult
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.StoredCoin
import com.bbnss.purecrypto2.domain.portfolio.Holding
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.ui.appViewModelFactory
import com.bbnss.purecrypto2.ui.navigation.CoinRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ChartState(
    val loading: Boolean = true,
    val result: HistoryResult? = null,
)

data class CoinDetailUiState(
    val id: String,
    val symbol: String,
    val name: String,
    val currency: QuoteCurrency = QuoteCurrency.USD,
    /** Latest quote; kept even if the row later disappears from the cache. */
    val coin: StoredCoin? = null,
    val isFavorite: Boolean = false,
    val range: ChartRange = ChartRange.DAY,
    val chart: ChartState = ChartState(),
    /** True once a first attempt to fetch the quote finished. */
    val quoteChecked: Boolean = false,
    val transactions: List<Transaction> = emptyList(),
    /** What the user holds now; null if nothing (or no transactions). */
    val position: Holding? = null,
    val otherCostCurrencies: Set<QuoteCurrency> = emptySet(),
    val hideAmounts: Boolean = false,
)

private data class PositionData(
    val transactions: List<Transaction>,
    val position: Holding?,
    val otherCostCurrencies: Set<QuoteCurrency>,
    val hideAmounts: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CoinDetailViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val route = handle.toRoute<CoinRoute>()
    val routeImageUrl: String? get() = route.imageUrl
    private val range = MutableStateFlow(ChartRange.DAY)
    private val chart = MutableStateFlow(ChartState())
    private val quoteChecked = MutableStateFlow(false)
    private val currency = c.settings.settings.map { it.currency }.distinctUntilChanged()

    private val coin = currency.flatMapLatest { cur ->
        // Remember the last non-null quote per currency.
        c.market.observeCoin(cur, route.id).runningFold(null as StoredCoin?) { last, next -> next ?: last }
    }

    private val positionData = combine(
        currency, coin, c.portfolio.observeForCoin(route.id), c.settings.settings.map { it.hideAmounts }.distinctUntilChanged(),
    ) { cur, stored, txs, hide ->
        val prices = stored?.let { mapOf(route.id to it.coin) }.orEmpty()
        PositionData(
            transactions = txs,
            position = PortfolioCalculator.compute(txs, prices, cur).holdings.firstOrNull(),
            otherCostCurrencies = PortfolioCalculator.otherCostCurrencies(txs, cur),
            hideAmounts = hide,
        )
    }

    val state: StateFlow<CoinDetailUiState> = combine(
        currency, coin, combine(c.watchlist.observeIsFavorite(route.id), quoteChecked, ::Pair), combine(range, chart, ::Pair), positionData,
    ) { cur, stored, (fav, checked), (r, ch), pos ->
        CoinDetailUiState(
            id = route.id,
            symbol = stored?.coin?.symbol ?: route.symbol,
            name = stored?.coin?.name ?: route.name,
            currency = cur,
            coin = stored,
            isFavorite = fav,
            range = r,
            chart = ch,
            quoteChecked = checked,
            transactions = pos.transactions,
            position = pos.position,
            otherCostCurrencies = pos.otherCostCurrencies,
            hideAmounts = pos.hideAmounts,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoinDetailUiState(route.id, route.symbol, route.name))

    init {
        viewModelScope.launch {
            combine(currency, range, ::Pair).collectLatest { (cur, r) -> loadChart(cur, r, force = false) }
        }
    }

    /** While visible: keep the quote fresh (cheap if the market list was just refreshed). */
    suspend fun autoRefresh() {
        c.settings.settings.map { it.currency to it.refreshIntervalSec }.distinctUntilChanged().collectLatest { (cur, seconds) ->
            while (true) {
                attempt { c.market.ensureCoins(cur, listOf(route.id)) }
                quoteChecked.value = true
                delay(seconds.coerceAtLeast(30) * 1000L)
            }
        }
    }

    fun setRange(value: ChartRange) {
        range.value = value
    }

    fun retryChart() {
        viewModelScope.launch {
            val cur = currency.first()
            loadChart(cur, range.value, force = true)
        }
    }

    private suspend fun loadChart(cur: QuoteCurrency, r: ChartRange, force: Boolean) {
        chart.value = ChartState(loading = true)
        val symbol = state.value.symbol
        val result = attempt { c.market.history(route.id, symbol, cur, r, force) }
        chart.value = ChartState(loading = false, result = result)
    }

    fun toggleFavorite() {
        val s = state.value
        val image = s.coin?.coin?.imageUrl ?: route.imageUrl
        viewModelScope.launch { c.watchlist.toggle(Favorite(route.id, s.symbol, s.name, image), s.isFavorite) }
    }

    companion object {
        val Factory = appViewModelFactory { CoinDetailViewModel(it, createSavedStateHandle()) }
    }
}
