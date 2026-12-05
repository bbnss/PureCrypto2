package com.bbnss.purecrypto2.ui.alerts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertEvaluator
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.ui.appViewModelFactory
import com.bbnss.purecrypto2.ui.common.coinChoices
import com.bbnss.purecrypto2.ui.navigation.AlertEditRoute
import com.bbnss.purecrypto2.ui.portfolio.CoinRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlertForm(
    val loaded: Boolean = false,
    val editing: Alert? = null,
    val coin: CoinRef? = null,
    val type: AlertType = AlertType.PRICE_ABOVE,
    val threshold: String = "",
    val currency: QuoteCurrency = QuoteCurrency.USD,
    val repeating: Boolean = false,
    val showErrors: Boolean = false,
    val done: Boolean = false,
)

data class AlertEditState(
    val form: AlertForm = AlertForm(),
    val quote: MarketCoin? = null,
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val thresholdError: Boolean = false,
    /** The condition is already true with the latest quote. */
    val alreadyMet: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AlertEditViewModel(private val c: AppContainer, handle: SavedStateHandle) : ViewModel() {
    private val route = handle.toRoute<AlertEditRoute>()
    private val form = MutableStateFlow(AlertForm())
    private val query = MutableStateFlow("")

    private val coinAndCurrency = form.map { it.coin?.id to it.currency }.distinctUntilChanged()

    private val quote = coinAndCurrency.flatMapLatest { (id, cur) ->
        if (id == null) flowOf(null) else c.market.observeCoin(cur, id).map { it?.coin }
    }

    val state: StateFlow<AlertEditState> = combine(form, quote, query, c.coinChoices(query)) { f, q, text, results ->
        val threshold = parseThreshold(f.threshold)
        AlertEditState(
            form = f,
            quote = q,
            query = text,
            results = results,
            thresholdError = threshold == null,
            alreadyMet = threshold != null && q != null &&
                AlertEvaluator.observed(f.type, q)?.let { AlertEvaluator.isMet(f.type, threshold, it) } == true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertEditState())

    init {
        viewModelScope.launch {
            val existing = route.alertId.takeIf { it != 0L }?.let { c.alerts.byId(it) }
            form.value = if (existing != null) {
                val imageUrl = route.imageUrl ?: c.marketStore.anyCurrency(listOf(existing.coinId))[existing.coinId]?.imageUrl
                AlertForm(
                    loaded = true,
                    editing = existing,
                    coin = CoinRef(existing.coinId, existing.symbol, existing.name, imageUrl),
                    type = existing.type,
                    threshold = Formatters.editable(existing.threshold),
                    currency = existing.currency,
                    repeating = existing.repeating,
                )
            } else {
                AlertForm(
                    loaded = true,
                    coin = route.coinId?.let { CoinRef(it, route.symbol.orEmpty(), route.name.orEmpty(), route.imageUrl) },
                    currency = c.settings.current().currency,
                )
            }
        }
        // A fresh quote for the hint "Now …" and the "already true" warning.
        viewModelScope.launch {
            coinAndCurrency.collect { (id, cur) -> if (id != null) attempt { c.market.ensureCoins(cur, listOf(id)) } }
        }
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun chooseCoin(result: SearchResult) {
        form.update { it.copy(coin = CoinRef(result.id, result.symbol, result.name, result.thumbUrl), threshold = if (it.type.isPrice) "" else it.threshold) }
        query.value = ""
    }

    fun clearCoin() = form.update { it.copy(coin = null) }

    fun setType(value: AlertType) = form.update {
        // A price makes no sense as a percentage and vice versa.
        val keep = value.isPrice == it.type.isPrice
        it.copy(type = value, threshold = if (keep) it.threshold else "")
    }

    fun setThreshold(value: String) = form.update { it.copy(threshold = value) }
    fun setCurrency(value: QuoteCurrency) = form.update { it.copy(currency = value, threshold = if (it.type.isPrice) "" else it.threshold) }
    fun setRepeating(value: Boolean) = form.update { it.copy(repeating = value) }

    /** Returns true if the alert was valid and is being saved. */
    fun save(): Boolean {
        val f = form.value
        val coin = f.coin
        val threshold = parseThreshold(f.threshold)
        if (coin == null || threshold == null) {
            form.update { it.copy(showErrors = true) }
            return false
        }
        val base = f.editing ?: Alert(coinId = coin.id, symbol = coin.symbol, name = coin.name, type = f.type, threshold = threshold, currency = f.currency, createdAt = System.currentTimeMillis())
        val alert = base.copy(
            coinId = coin.id,
            symbol = coin.symbol,
            name = coin.name,
            type = f.type,
            threshold = threshold,
            currency = f.currency,
            repeating = f.repeating,
            // Saving means "watch this": switch it on and let it fire again.
            enabled = true,
            armed = true,
        )
        viewModelScope.launch {
            c.alerts.save(alert)
            form.update { it.copy(done = true) }
        }
        return true
    }

    fun delete() {
        val alert = form.value.editing ?: return
        viewModelScope.launch {
            c.alerts.delete(alert)
            form.update { it.copy(done = true) }
        }
    }

    companion object {
        val Factory = appViewModelFactory { AlertEditViewModel(it, createSavedStateHandle()) }

        /** A positive number, with an optional "%" for changes; null if not valid. */
        fun parseThreshold(text: String): Double? =
            Formatters.parseDecimal(text.trim().removeSuffix("%").trim())?.takeIf { it > 0 && it.isFinite() }
    }
}
