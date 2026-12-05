package com.bbnss.purecrypto2.ui.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.ui.appViewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlertRow(val alert: Alert, val quote: MarketCoin?)

data class AlertsUiState(
    val loaded: Boolean = false,
    val rows: List<AlertRow> = emptyList(),
    val checkIntervalMin: Int = 30,
) {
    val anyEnabled get() = rows.any { it.alert.enabled }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AlertsViewModel(private val c: AppContainer) : ViewModel() {
    private val alerts = c.alerts.observe()

    // Latest quote for each (coin, currency) the alerts watch.
    private val quotes = alerts
        .map { list -> list.groupBy({ it.currency }, { it.coinId }).mapValues { (_, ids) -> ids.distinct().sorted() } }
        .distinctUntilChanged()
        .flatMapLatest { groups ->
            if (groups.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(groups.map { (cur, ids) -> c.market.observeCoins(cur, ids).map { list -> list.map { (it.coin.id to cur) to it.coin } } }) { parts ->
                    parts.flatMap { it }.toMap()
                }
            }
        }

    val state: StateFlow<AlertsUiState> = combine(alerts, quotes, c.settings.settings) { list, q, s ->
        AlertsUiState(
            loaded = true,
            rows = list
                .sortedWith(compareByDescending<Alert> { it.enabled }.thenBy { it.name.lowercase() }.thenBy { it.createdAt })
                .map { AlertRow(it, q[it.coinId to it.currency]) },
            checkIntervalMin = s.backgroundIntervalMin,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertsUiState())

    /** While the screen is visible: keep the "now" prices fresh. */
    suspend fun autoRefresh() {
        while (true) {
            val groups: Map<QuoteCurrency, List<String>> = c.alerts.all().groupBy({ it.currency }, { it.coinId })
            groups.forEach { (cur, ids) -> attempt { c.market.ensureCoins(cur, ids.distinct()) } }
            delay(c.settings.current().refreshIntervalSec * 1000L)
        }
    }

    fun setEnabled(alert: Alert, enabled: Boolean) {
        viewModelScope.launch { c.alerts.save(alert.copy(enabled = enabled, armed = true)) }
    }

    companion object {
        val Factory = appViewModelFactory { AlertsViewModel(it) }
    }
}
