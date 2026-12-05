package com.bbnss.purecrypto2.ui.portfolio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.PortfolioSummary
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.ui.appViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PortfolioUiState(
    val loaded: Boolean = false,
    val currency: QuoteCurrency = QuoteCurrency.USD,
    val summary: PortfolioSummary? = null,
    val hideAmounts: Boolean = false,
    /** Purchase currencies other than [currency]: the reason a gain can't be computed. */
    val otherCostCurrencies: Set<QuoteCurrency> = emptySet(),
    val hasTransactions: Boolean = false,
    val refreshing: Boolean = false,
)

private data class PortfolioData(
    val currency: QuoteCurrency,
    val transactions: List<Transaction>,
    val prices: Map<String, MarketCoin>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PortfolioViewModel(private val c: AppContainer) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val transactions = c.portfolio.observeTransactions()
    private val currency = c.settings.settings.map { it.currency }.distinctUntilChanged()
    private val coinIds: Flow<List<String>> =
        transactions.map { txs -> txs.map { it.coinId }.distinct().sorted() }.distinctUntilChanged()

    // Prices are read for the same currency they are computed in, so a currency switch never
    // mixes old prices with the new currency.
    private val data = combine(currency, coinIds, ::Pair).flatMapLatest { (cur, ids) ->
        val prices = if (ids.isEmpty()) flowOf(emptyMap())
        else c.market.observeCoins(cur, ids).map { list -> list.associate { it.coin.id to it.coin } }
        combine(transactions, prices) { txs, p -> PortfolioData(cur, txs, p) }
    }

    val state: StateFlow<PortfolioUiState> = combine(c.settings.settings, data, refreshing) { s, d, r ->
        PortfolioUiState(
            loaded = true,
            currency = d.currency,
            summary = PortfolioCalculator.compute(d.transactions, d.prices, d.currency),
            hideAmounts = s.hideAmounts,
            otherCostCurrencies = PortfolioCalculator.otherCostCurrencies(d.transactions, d.currency),
            hasTransactions = d.transactions.isNotEmpty(),
            refreshing = r,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortfolioUiState())

    /** While visible: keeps the quotes of the coins held fresh. */
    suspend fun autoRefresh() {
        combine(currency, coinIds, c.settings.settings.map { it.refreshIntervalSec }.distinctUntilChanged()) { cur, ids, sec ->
            Triple(cur, ids, sec)
        }.collectLatest { (cur, ids, seconds) ->
            if (ids.isEmpty()) return@collectLatest
            while (true) {
                attempt { c.market.ensureCoins(cur, ids) }
                delay(seconds.coerceAtLeast(30) * 1000L)
            }
        }
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                val cur = currency.first()
                val ids = coinIds.first()
                attempt { c.market.ensureCoins(cur, ids, maxAgeMillis = 0) }
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setHideAmounts(hide: Boolean) {
        viewModelScope.launch { c.settings.setHideAmounts(hide) }
    }

    companion object {
        val Factory = appViewModelFactory { PortfolioViewModel(it) }
    }
}
