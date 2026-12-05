package com.bbnss.purecrypto2.di

import android.content.Context
import com.bbnss.purecrypto2.BuildConfig
import com.bbnss.purecrypto2.core.net.HttpJson
import com.bbnss.purecrypto2.data.identity.CoinIdentityResolver
import com.bbnss.purecrypto2.data.local.MarketStore
import com.bbnss.purecrypto2.data.local.RoomMarketStore
import com.bbnss.purecrypto2.data.local.db.AppDatabase
import com.bbnss.purecrypto2.data.provider.DebugFlags
import com.bbnss.purecrypto2.data.provider.FaultInjectingProvider
import com.bbnss.purecrypto2.data.provider.MarketDataProvider
import com.bbnss.purecrypto2.data.provider.cmc.CmcKeylessProvider
import com.bbnss.purecrypto2.data.provider.coingecko.CoinGeckoProvider
import com.bbnss.purecrypto2.data.provider.coinpaprika.CoinPaprikaProvider
import com.bbnss.purecrypto2.data.provider.extra.AlternativeMeFearGreed
import com.bbnss.purecrypto2.data.provider.extra.MempoolFees
import com.bbnss.purecrypto2.data.provider.kraken.KrakenProvider
import com.bbnss.purecrypto2.data.repository.AlertRepository
import com.bbnss.purecrypto2.data.repository.BackupRepository
import com.bbnss.purecrypto2.data.repository.MarketRepository
import com.bbnss.purecrypto2.data.repository.MoodRepository
import com.bbnss.purecrypto2.data.repository.PortfolioRepository
import com.bbnss.purecrypto2.data.repository.ProviderHealth
import com.bbnss.purecrypto2.data.repository.WatchlistRepository
import com.bbnss.purecrypto2.data.settings.SettingsRepository
import com.bbnss.purecrypto2.widget.WidgetRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Manual dependency injection: one instance per process, created by the Application. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** For work that must outlive a screen (e.g. saving after the user leaves). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .cache(Cache(File(appContext.cacheDir, "http"), 20L * 1024 * 1024))
        // Generic client name: no device or user details are sent.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "Specula/${BuildConfig.VERSION_NAME} (Android)").build())
        }
        .build()

    private val http = HttpJson(okHttp)

    val database: AppDatabase = AppDatabase.create(appContext)
    val settings = SettingsRepository(appContext)
    val debugFlags = DebugFlags()
    val health = ProviderHealth()

    val resolver = CoinIdentityResolver {
        appContext.assets.open("coin_ids.json").bufferedReader().use { it.readText() }
    }

    private val coinGecko = CoinGeckoProvider(http, apiKey = { settings.current().coinGeckoApiKey })
    private val paprika = CoinPaprikaProvider(http, resolver)
    val cmc = CmcKeylessProvider(http, resolver)
    private val kraken = KrakenProvider(http, resolver)

    val providers: List<MarketDataProvider> = listOf(coinGecko, paprika, cmc, kraken).map {
        if (BuildConfig.DEBUG) FaultInjectingProvider(it, debugFlags) else it
    }

    val marketStore: MarketStore = RoomMarketStore(database)

    val watchlist = WatchlistRepository(database.favoriteDao())
    val portfolio = PortfolioRepository(database.transactionDao())
    val alerts = AlertRepository(database.alertDao())
    val backup = BackupRepository(watchlist, portfolio, alerts)

    val market = MarketRepository(
        providers = providers,
        store = marketStore,
        policy = { settings.current().providerPolicy },
        health = health,
        trackedIds = { trackedCoinIds() },
    )

    val mood = MoodRepository(
        globalProviders = providers.filter { it.id != com.bbnss.purecrypto2.domain.model.ProviderId.KRAKEN },
        fearGreed = AlternativeMeFearGreed(http),
        cmc = cmc,
        mempool = MempoolFees(http),
        store = marketStore,
        health = health,
    )

    val widgets = WidgetRepository(appContext, this)
    /** Home screen widgets placed, and the coins the single-coin ones show (see Widgets.refreshState). */
    val widgetCount = MutableStateFlow(0)
    /** Bumped when the font size, density or language changes: widgets measure their text again. */
    val widgetLayoutVersion = MutableStateFlow(0)
    val widgetCoinIds = MutableStateFlow<Set<String>>(emptySet())

    /** Coins we must keep quotes for even if they leave the market list. */
    suspend fun trackedCoinIds(): Set<String> =
        (watchlist.all().map { it.id } + portfolio.coinIds() + alerts.coinIds() + widgetCoinIds.value).toSet()
}
