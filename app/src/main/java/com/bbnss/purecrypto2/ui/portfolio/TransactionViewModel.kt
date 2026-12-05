package com.bbnss.purecrypto2.ui.portfolio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.domain.portfolio.PortfolioCalculator
import com.bbnss.purecrypto2.domain.portfolio.Transaction
import com.bbnss.purecrypto2.domain.portfolio.TxType
import com.bbnss.purecrypto2.ui.appViewModelFactory
import com.bbnss.purecrypto2.ui.navigation.TransactionRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CoinRef(val id: String, val symbol: String, val name: String, val imageUrl: String?)

/** What the user typed; numbers stay text until saved so editing never fights the formatting. */
data class TxForm(
    val loaded: Boolean = false,
    val editingId: Long = 0,
    val coin: CoinRef? = null,
    val type: TxType = TxType.BUY,
    val quantity: String = "",
    val price: String = "",
    /** Once the user edits the price we stop filling in the current one. */
    val priceTouched: Boolean = false,
    val currency: QuoteCurrency = QuoteCurrency.USD,
    val timestamp: Long = 0,
    val note: String = "",
    val showErrors: Boolean = false,
    val done: Boolean = false,
)

data class TxErrors(
    val coin: Boolean = false,
    val quantity: Boolean = false,
    val price: Boolean = false,
    /** Set when selling more than was held at that date: the quantity held. */
    val sellExceeds: Double? = null,
) {
    val any get() = coin || quantity || price || sellExceeds != null
}

data class TxUiState(
    val form: TxForm = TxForm(),
    val currentPrice: Double? = null,
    val held: Double = 0.0,
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val errors: TxErrors = TxErrors(),
    val total: Double? = null,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TransactionViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val route = handle.toRoute<TransactionRoute>()
    private val form = MutableStateFlow(TxForm())
    private val query = MutableStateFlow("")

    private val coinAndCurrency = form.map { it.coin?.id to it.currency }.distinctUntilChanged()

    private val currentPrice = coinAndCurrency.flatMapLatest { (id, cur) ->
        if (id == null) flowOf(null) else c.market.observeCoin(cur, id).map { it?.coin?.price }
    }

    private val held = form.map { Triple(it.coin?.id, it.timestamp, it.editingId) }.distinctUntilChanged()
        .flatMapLatest { (id, time, editing) ->
            if (id == null) flowOf(0.0)
            else c.portfolio.observeForCoin(id).map { PortfolioCalculator.heldQuantity(it, id, time, excludeId = editing) }
        }

    private val results = query.map { it.trim() }.distinctUntilChanged().debounce(300).mapLatest { q ->
        val cur = c.settings.settings.first().currency
        if (q.isEmpty()) {
            c.market.observeTopList(cur).first().take(50).map { SearchResult(it.coin.id, it.coin.symbol, it.coin.name, it.coin.imageUrl, it.coin.rank) }
        } else {
            attempt { c.market.search(cur, q) }.orEmpty()
        }
    }

    val state: StateFlow<TxUiState> = combine(form, currentPrice, held, query, results) { f, price, h, q, r ->
        TxUiState(f, price, h, q, r, validate(f, h), total(f))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TxUiState())

    init {
        viewModelScope.launch {
            val existing = route.txId.takeIf { it != 0L }?.let { c.portfolio.byId(it) }
            form.value = if (existing != null) {
                TxForm(
                    loaded = true,
                    editingId = existing.id,
                    coin = CoinRef(existing.coinId, existing.symbol, existing.name, existing.imageUrl),
                    type = existing.type,
                    quantity = Formatters.editable(existing.quantity),
                    price = existing.price?.let { Formatters.editable(it) }.orEmpty(),
                    priceTouched = true,
                    currency = existing.currency,
                    timestamp = existing.timestamp,
                    note = existing.note.orEmpty(),
                )
            } else {
                TxForm(
                    loaded = true,
                    coin = route.coinId?.let { CoinRef(it, route.symbol.orEmpty(), route.name.orEmpty(), route.imageUrl) },
                    currency = c.settings.settings.first().currency,
                    timestamp = System.currentTimeMillis(),
                )
            }
        }
        // Fetch a quote for the chosen coin and currency, then pre-fill the price with it.
        viewModelScope.launch {
            coinAndCurrency.collect { (id, cur) -> if (id != null) attempt { c.market.ensureCoins(cur, listOf(id)) } }
        }
        viewModelScope.launch {
            currentPrice.collect { price ->
                if (price != null) form.update { if (!it.priceTouched && it.editingId == 0L) it.copy(price = Formatters.editable(price)) else it }
            }
        }
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun chooseCoin(result: SearchResult) {
        form.update { it.copy(coin = CoinRef(result.id, result.symbol, result.name, result.thumbUrl), price = if (it.priceTouched) it.price else "") }
        query.value = ""
    }

    fun clearCoin() {
        form.update { it.copy(coin = null, price = if (it.priceTouched) it.price else "") }
    }

    fun setType(value: TxType) = form.update { it.copy(type = value) }
    fun setQuantity(value: String) = form.update { it.copy(quantity = value) }
    fun setPrice(value: String) = form.update { it.copy(price = value, priceTouched = true) }
    fun setCurrency(value: QuoteCurrency) = form.update { it.copy(currency = value, price = if (it.priceTouched) it.price else "") }
    fun setTimestamp(value: Long) = form.update { it.copy(timestamp = value) }
    fun setNote(value: String) = form.update { it.copy(note = value.take(200)) }

    fun save() {
        val s = state.value
        val f = s.form
        val coin = f.coin
        if (s.errors.any || coin == null) {
            form.update { it.copy(showErrors = true) }
            return
        }
        val tx = Transaction(
            id = f.editingId,
            coinId = coin.id,
            symbol = coin.symbol,
            name = coin.name,
            imageUrl = coin.imageUrl,
            type = f.type,
            quantity = Formatters.parseDecimal(f.quantity) ?: return,
            price = Formatters.parseDecimal(f.price),
            currency = f.currency,
            timestamp = f.timestamp,
            note = f.note.trim().ifEmpty { null },
        )
        viewModelScope.launch {
            c.portfolio.save(tx)
            form.update { it.copy(done = true) }
        }
    }

    fun delete() {
        val id = form.value.editingId.takeIf { it != 0L } ?: return
        viewModelScope.launch {
            c.portfolio.byId(id)?.let { c.portfolio.delete(it) }
            form.update { it.copy(done = true) }
        }
    }

    companion object {
        val Factory = appViewModelFactory { TransactionViewModel(it, createSavedStateHandle()) }

        /** Small tolerance so selling exactly what is shown (rounded to 8 decimals) is accepted. */
        private const val SELL_TOLERANCE = 1e-8

        fun validate(f: TxForm, held: Double): TxErrors {
            val quantity = Formatters.parseDecimal(f.quantity)
            val priceText = f.price.trim()
            val price = Formatters.parseDecimal(priceText)
            return TxErrors(
                coin = f.coin == null,
                quantity = quantity == null || quantity <= 0,
                price = priceText.isNotEmpty() && (price == null || price < 0),
                sellExceeds = if (f.type == TxType.SELL && quantity != null && quantity > held + SELL_TOLERANCE) held else null,
            )
        }

        fun total(f: TxForm): Double? {
            val quantity = Formatters.parseDecimal(f.quantity) ?: return null
            val price = Formatters.parseDecimal(f.price) ?: return null
            return (quantity * price).takeIf { it.isFinite() && quantity > 0 }
        }
    }
}
