package com.bbnss.purecrypto2.data.settings

import android.content.Context
import android.content.res.Resources
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bbnss.purecrypto2.data.repository.ProviderPolicy
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class SortField { RANK, CHANGE_1H, CHANGE_24H, CHANGE_7D, NAME }

data class AppSettings(
    val currency: QuoteCurrency = defaultCurrency(Locale.getDefault()),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Foreground auto-refresh period. */
    val refreshIntervalSec: Int = 120,
    /** Background checks for alerts/widgets. */
    val backgroundIntervalMin: Int = 30,
    val providerOrder: List<ProviderId> = ProviderId.entries,
    val disabledProviders: Set<ProviderId> = emptySet(),
    /** Optional free CoinGecko "Demo" key entered by the user; never shipped in the APK. */
    val coinGeckoApiKey: String = "",
    val hideAmounts: Boolean = false,
    val sortField: SortField = SortField.RANK,
    val sortAscending: Boolean = true,
    val showMood: Boolean = true,
    val briefingEnabled: Boolean = false,
    /** Minutes after midnight, local time. */
    val briefingMinutes: Int = 8 * 60,
) {
    val providerPolicy get() = ProviderPolicy(providerOrder, disabledProviders)

    companion object {
        private val EURO_COUNTRIES = setOf(
            "AT", "BE", "BG", "CY", "DE", "EE", "ES", "FI", "FR", "GR", "HR", "IE", "IT", "LT", "LU", "LV",
            "MT", "NL", "PT", "SI", "SK", "SM", "VA", "MC", "AD", "ME", "XK",
        )

        fun defaultCurrency(locale: Locale): QuoteCurrency = when (locale.country.uppercase()) {
            in EURO_COUNTRIES -> QuoteCurrency.EUR
            "GB", "GG", "JE", "IM" -> QuoteCurrency.GBP
            "CH", "LI" -> QuoteCurrency.CHF
            "JP" -> QuoteCurrency.JPY
            else -> QuoteCurrency.USD
        }
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Kept apart from the other settings so Android cloud backup can exclude it (see xml/backup_rules). */
private val Context.secretStore: DataStore<Preferences> by preferencesDataStore(name = "secrets")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore
    private val secrets = context.applicationContext.secretStore

    private object Keys {
        val currency = stringPreferencesKey("currency")
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val refreshInterval = intPreferencesKey("refresh_interval_sec")
        val backgroundInterval = intPreferencesKey("background_interval_min")
        val providerOrder = stringPreferencesKey("provider_order")
        val disabledProviders = stringPreferencesKey("disabled_providers")
        val coinGeckoKey = stringPreferencesKey("coingecko_key")
        val hideAmounts = booleanPreferencesKey("hide_amounts")
        val sortField = stringPreferencesKey("sort_field")
        val sortAscending = booleanPreferencesKey("sort_ascending")
        // "show_mood" used to mean "expanded"; a new key so nobody finds the card hidden.
        val showMood = booleanPreferencesKey("mood_card_visible")
        val briefingEnabled = booleanPreferencesKey("briefing_enabled")
        val briefingMinutes = intPreferencesKey("briefing_minutes")
    }

    val settings: Flow<AppSettings> = combine(store.data, secrets.data) { prefs, secret ->
        prefs.toSettings(coinGeckoApiKey = secret[Keys.coinGeckoKey] ?: "")
    }.distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    private fun Preferences.toSettings(coinGeckoApiKey: String): AppSettings {
        val defaults = AppSettings()
        val order = this[Keys.providerOrder]?.split(',')?.mapNotNull { ProviderId.fromName(it) }
            ?.let { (it + ProviderId.entries).distinct() } ?: defaults.providerOrder
        return AppSettings(
            currency = QuoteCurrency.fromName(this[Keys.currency]) ?: AppSettings.defaultCurrency(systemLocale()),
            themeMode = this[Keys.themeMode]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: defaults.themeMode,
            dynamicColor = this[Keys.dynamicColor] ?: defaults.dynamicColor,
            refreshIntervalSec = this[Keys.refreshInterval] ?: defaults.refreshIntervalSec,
            backgroundIntervalMin = this[Keys.backgroundInterval] ?: defaults.backgroundIntervalMin,
            providerOrder = order,
            disabledProviders = this[Keys.disabledProviders]?.split(',')?.mapNotNull { ProviderId.fromName(it) }?.toSet()
                ?: defaults.disabledProviders,
            coinGeckoApiKey = coinGeckoApiKey,
            hideAmounts = this[Keys.hideAmounts] ?: defaults.hideAmounts,
            sortField = this[Keys.sortField]?.let { v -> SortField.entries.firstOrNull { it.name == v } } ?: defaults.sortField,
            sortAscending = this[Keys.sortAscending] ?: defaults.sortAscending,
            showMood = this[Keys.showMood] ?: defaults.showMood,
            briefingEnabled = this[Keys.briefingEnabled] ?: defaults.briefingEnabled,
            briefingMinutes = this[Keys.briefingMinutes] ?: defaults.briefingMinutes,
        )
    }

    suspend fun setCurrency(value: QuoteCurrency) = store.edit { it[Keys.currency] = value.name }
    suspend fun setThemeMode(value: ThemeMode) = store.edit { it[Keys.themeMode] = value.name }
    suspend fun setDynamicColor(value: Boolean) = store.edit { it[Keys.dynamicColor] = value }
    suspend fun setRefreshInterval(seconds: Int) = store.edit { it[Keys.refreshInterval] = seconds }
    suspend fun setBackgroundInterval(minutes: Int) = store.edit { it[Keys.backgroundInterval] = minutes.coerceAtLeast(15) }
    suspend fun setProviderOrder(order: List<ProviderId>) = store.edit { it[Keys.providerOrder] = order.joinToString(",") { p -> p.name } }
    suspend fun setProviderEnabled(id: ProviderId, enabled: Boolean) = store.edit { prefs ->
        val current = prefs[Keys.disabledProviders]?.split(',')?.mapNotNull { ProviderId.fromName(it) }?.toSet() ?: emptySet()
        val updated = if (enabled) current - id else current + id
        // Never allow disabling every source.
        if (updated.size < ProviderId.entries.size) prefs[Keys.disabledProviders] = updated.joinToString(",") { it.name }
    }
    suspend fun setCoinGeckoApiKey(value: String) = secrets.edit { it[Keys.coinGeckoKey] = value.trim() }
    suspend fun setHideAmounts(value: Boolean) = store.edit { it[Keys.hideAmounts] = value }
    suspend fun setSort(field: SortField, ascending: Boolean) = store.edit {
        it[Keys.sortField] = field.name
        it[Keys.sortAscending] = ascending
    }
    suspend fun setShowMood(value: Boolean) = store.edit { it[Keys.showMood] = value }
    suspend fun setBriefing(enabled: Boolean, minutes: Int) = store.edit {
        it[Keys.briefingEnabled] = enabled
        it[Keys.briefingMinutes] = minutes.coerceIn(0, 24 * 60 - 1)
    }
}

/**
 * The phone's own locale. The app's language may differ (per-app language, Android 13+): an Italian
 * reading the app in English still pays in euros, and changing the language must not change the currency.
 */
private fun systemLocale(): Locale = Resources.getSystem().configuration.locales.takeUnless { it.isEmpty }?.get(0) ?: Locale.getDefault()
