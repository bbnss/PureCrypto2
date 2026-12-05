package com.bbnss.purecrypto2.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.data.repository.ProviderHealth
import com.bbnss.purecrypto2.data.settings.AppSettings
import com.bbnss.purecrypto2.data.settings.ThemeMode
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.ui.appViewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val health: StateFlow<Map<ProviderId, ProviderHealth.State>> = c.health.states
    val debugFlags = c.debugFlags

    fun setCurrency(value: QuoteCurrency) = launch { c.settings.setCurrency(value) }
    fun setThemeMode(value: ThemeMode) = launch { c.settings.setThemeMode(value) }
    fun setDynamicColor(value: Boolean) = launch { c.settings.setDynamicColor(value) }
    fun setRefreshInterval(seconds: Int) = launch { c.settings.setRefreshInterval(seconds) }
    fun setShowMood(value: Boolean) = launch { c.settings.setShowMood(value) }
    fun setProviderEnabled(id: ProviderId, enabled: Boolean) = launch { c.settings.setProviderEnabled(id, enabled) }
    fun setCoinGeckoKey(value: String) = launch { c.settings.setCoinGeckoApiKey(value) }
    fun setBriefing(enabled: Boolean, minutes: Int) = launch { c.settings.setBriefing(enabled, minutes) }
    fun setBackgroundInterval(minutes: Int) = launch { c.settings.setBackgroundInterval(minutes) }

    fun move(id: ProviderId, delta: Int) = launch {
        val order = c.settings.current().providerOrder.toMutableList()
        val i = order.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in order.indices) return@launch
        order.add(j, order.removeAt(i))
        c.settings.setProviderOrder(order)
    }

    /** Debug only: refresh now, ignoring the throttle, to see the effect of simulated faults. */
    fun forceRefresh() = launch {
        val cur = c.settings.current().currency
        attempt { c.market.refresh(cur, force = true) }
        attempt { c.mood.refresh(cur, force = true) }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = appViewModelFactory { SettingsViewModel(it) }
        val REFRESH_OPTIONS = listOf(60, 120, 300, 600)
        /** WorkManager can't run periodic work more often than every 15 minutes. */
        val BACKGROUND_OPTIONS = listOf(15, 30, 60, 120)
    }
}
