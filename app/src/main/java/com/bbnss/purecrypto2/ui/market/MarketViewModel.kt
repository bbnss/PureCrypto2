package com.bbnss.purecrypto2.ui.market

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.data.repository.Favorite
import com.bbnss.purecrypto2.data.repository.MarketMood
import com.bbnss.purecrypto2.data.repository.MarketRepository
import com.bbnss.purecrypto2.data.repository.ProviderHealth
import com.bbnss.purecrypto2.data.settings.AppSettings
import com.bbnss.purecrypto2.data.settings.SortField
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.MarketStatus
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.ui.appViewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers

enum class MarketFilter { ALL, FAVORITES }

data class MarketUiState(
    val loaded: Boolean = false,
    val currency: QuoteCurrency = QuoteCurrency.USD,
    val coins: List<MarketCoin> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val filter: MarketFilter = MarketFilter.ALL,
    val sortField: SortField = SortField.RANK,
    val sortAscending: Boolean = true,
    val query: String = "",
    /** Search hits outside the loaded list (from the provider's search). */
    val otherResults: List<SearchResult> = emptyList(),
    val status: MarketStatus = MarketStatus(QuoteCurrency.USD),
    val mood: MarketMood = MarketMood(),
    val showMood: Boolean = true,
    /** The mood card opens compact at every launch; this is just for the session. */
    val moodExpanded: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val canLoadMore: Boolean = false,
    val health: Map<ProviderId, ProviderHealth.State> = emptyMap(),
    val disabledProviders: Set<ProviderId> = emptySet(),
    /** Total coins in the cached list, before filtering. */
    val totalCount: Int = 0,
)

private data class Controls(
    val query: String,
    val filter: MarketFilter,
    val refreshing: Boolean,
    val loadingMore: Boolean,
    val otherResults: List<SearchResult>,
)

private data class MarketData(
    val top: List<MarketCoin>,
    val favorites: List<MarketCoin>,
    val favoriteIds: Set<String>,
    val status: MarketStatus,
    val mood: MarketMood,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MarketViewModel(private val c: AppContainer) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(MarketFilter.ALL)
    private val refreshing = MutableStateFlow(false)
    private val loadingMore = MutableStateFlow(false)
    private val otherResults = MutableStateFlow<List<SearchResult>>(emptyList())

    private val settings: StateFlow<AppSettings?> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val currency = c.settings.settings.map { it.currency }.distinctUntilChanged()

    private val data = combine(currency, c.watchlist.observeIds()) { cur, ids -> cur to ids }
        .flatMapLatest { (cur, ids) ->
            combine(
                c.market.observeTopList(cur),
                c.market.observeCoins(cur, ids.toList()),
                c.market.observeStatus(cur),
                c.mood.observe(cur),
            ) { top, favs, status, mood ->
                MarketData(top.map { it.coin }, favs.map { it.coin }, ids, status, mood)
            }
        }

    private val controls = combine(query, filter, refreshing, loadingMore, otherResults, ::Controls)

    private val moodExpanded = MutableStateFlow(false)

    val state: StateFlow<MarketUiState> = combine(
        c.settings.settings, data, controls, c.market.providerHealth, moodExpanded,
    ) { s, d, ctl, health, expanded ->
        val q = ctl.query.trim()
        val base = when (ctl.filter) {
            MarketFilter.ALL -> d.top
            MarketFilter.FAVORITES -> d.favorites
        }
        val filtered = if (q.isEmpty()) base else base.filter {
            it.name.contains(q, ignoreCase = true) || it.symbol.contains(q, ignoreCase = true)
        }
        val visibleIds = filtered.mapTo(HashSet()) { it.id }
        MarketUiState(
            loaded = true,
            currency = s.currency,
            coins = sort(filtered, s.sortField, s.sortAscending),
            favorites = d.favoriteIds,
            filter = ctl.filter,
            sortField = s.sortField,
            sortAscending = s.sortAscending,
            query = ctl.query,
            otherResults = if (q.isEmpty()) emptyList() else ctl.otherResults.filter { it.id !in visibleIds },
            status = d.status,
            mood = d.mood,
            showMood = s.showMood,
            moodExpanded = expanded,
            refreshing = ctl.refreshing,
            loadingMore = ctl.loadingMore,
            canLoadMore = ctl.filter == MarketFilter.ALL && q.isEmpty() && !d.status.partial &&
                d.top.isNotEmpty() && d.status.loadedPages in 1 until MarketRepository.MAX_PAGES,
            health = health,
            disabledProviders = s.disabledProviders,
            totalCount = d.top.size,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MarketUiState())

    init {
        // Remote search for coins outside the loaded list, debounced.
        viewModelScope.launch {
            query.map { it.trim() }.distinctUntilChanged().debounce(400).mapLatest { q ->
                val cur = settings.value?.currency ?: return@mapLatest emptyList()
                if (q.length < 2) emptyList() else attempt { c.market.search(cur, q) }.orEmpty()
            }.collect { otherResults.value = it }
        }
    }

    /** Runs while the screen is visible: refreshes now, then every refresh interval. */
    suspend fun autoRefresh() {
        c.settings.settings.map { it.currency to it.refreshIntervalSec }.distinctUntilChanged().collectLatest { (cur, seconds) ->
            while (true) {
                // An unexpected error must not end the loop: the next tick retries.
                attempt { c.market.refresh(cur) }
                attempt { c.mood.refresh(cur) }
                delay(seconds.coerceAtLeast(30) * 1000L)
            }
        }
    }

    fun refresh() {
        val cur = settings.value?.currency ?: return
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                attempt { c.market.refresh(cur, force = true) }
                attempt { c.mood.refresh(cur) }
            } finally {
                refreshing.value = false
            }
        }
    }

    fun loadMore() {
        val cur = settings.value?.currency ?: return
        if (loadingMore.value) return
        viewModelScope.launch {
            loadingMore.value = true
            try {
                attempt { c.market.loadNextPage(cur) }
            } finally {
                loadingMore.value = false
            }
        }
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: MarketFilter) {
        filter.value = value
    }

    fun setSort(field: SortField) {
        val s = settings.value ?: return
        // Tapping the active field flips the direction; a new field starts with its natural direction.
        val ascending = if (field == s.sortField) !s.sortAscending else field == SortField.RANK || field == SortField.NAME
        viewModelScope.launch { c.settings.setSort(field, ascending) }
    }

    fun setCurrency(value: QuoteCurrency) {
        viewModelScope.launch { c.settings.setCurrency(value) }
    }

    fun toggleMood() = moodExpanded.update { !it }

    fun toggleFavorite(coin: MarketCoin) {
        val isFavorite = coin.id in state.value.favorites
        viewModelScope.launch { c.watchlist.toggle(Favorite(coin.id, coin.symbol, coin.name, coin.imageUrl), isFavorite) }
    }

    companion object {
        val Factory = appViewModelFactory { MarketViewModel(it) }

        fun sort(coins: List<MarketCoin>, field: SortField, ascending: Boolean): List<MarketCoin> {
            // Missing values always go last, whatever the direction.
            fun <T : Comparable<T>> by(key: (MarketCoin) -> T?): List<MarketCoin> {
                val (known, unknown) = coins.partition { key(it) != null }
                val sorted = known.sortedBy { key(it)!! }
                return (if (ascending) sorted else sorted.reversed()) + unknown
            }
            return when (field) {
                SortField.RANK -> by { it.rank?.takeIf { r -> r > 0 } }
                SortField.CHANGE_1H -> by { it.change1h }
                SortField.CHANGE_24H -> by { it.change24h }
                SortField.CHANGE_7D -> by { it.change7d }
                SortField.NAME -> by { it.name.lowercase() }
            }
        }
    }
}
