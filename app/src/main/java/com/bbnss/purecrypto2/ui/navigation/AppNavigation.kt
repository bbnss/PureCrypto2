package com.bbnss.purecrypto2.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.bbnss.purecrypto2.BuildConfig
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.ui.alerts.AlertEditScreen
import com.bbnss.purecrypto2.ui.alerts.AlertsScreen
import com.bbnss.purecrypto2.ui.common.LocalNotificationAccess
import com.bbnss.purecrypto2.ui.common.rememberNotificationAccess
import com.bbnss.purecrypto2.ui.detail.CoinDetailScreen
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.market.MarketScreen
import com.bbnss.purecrypto2.ui.portfolio.PortfolioScreen
import com.bbnss.purecrypto2.ui.portfolio.TransactionScreen
import com.bbnss.purecrypto2.ui.settings.AboutScreen
import com.bbnss.purecrypto2.ui.settings.BackupScreen
import com.bbnss.purecrypto2.ui.settings.DebugScreen
import com.bbnss.purecrypto2.ui.settings.SettingsScreen
import com.bbnss.purecrypto2.ui.settings.SourcesScreen
import kotlinx.serialization.Serializable

@Serializable object MarketRoute
@Serializable object PortfolioRoute
@Serializable object AlertsRoute
@Serializable object SettingsRoute
@Serializable data class CoinRoute(val id: String, val symbol: String, val name: String, val imageUrl: String? = null)
@Serializable object SourcesRoute
@Serializable object BackupRoute
/** Add a transaction (optionally for a given coin), or edit [txId] when it isn't 0. */
@Serializable data class TransactionRoute(
    val txId: Long = 0,
    val coinId: String? = null,
    val symbol: String? = null,
    val name: String? = null,
    val imageUrl: String? = null,
)
/** Create an alert (optionally for a given coin), or edit [alertId] when it isn't 0. */
@Serializable data class AlertEditRoute(
    val alertId: Long = 0,
    val coinId: String? = null,
    val symbol: String? = null,
    val name: String? = null,
    val imageUrl: String? = null,
)
@Serializable object AboutRoute
@Serializable object DebugRoute

private enum class TopLevel(val route: Any, val icon: ImageVector, @StringRes val label: Int) {
    MARKET(MarketRoute, AppIcons.Market, R.string.nav_market),
    PORTFOLIO(PortfolioRoute, AppIcons.Portfolio, R.string.nav_portfolio),
    ALERTS(AlertsRoute, AppIcons.Alerts, R.string.nav_alerts),
    SETTINGS(SettingsRoute, AppIcons.Settings, R.string.nav_settings),
}

@Composable
fun SpeculaNavHost(pending: Any? = null, onPendingHandled: () -> Unit = {}) {
    val nav = rememberNavController()
    val notifications = rememberNotificationAccess()
    // From a notification or widget tap: a coin's page, or a main tab.
    LaunchedEffect(pending) {
        when (pending) {
            null -> return@LaunchedEffect
            is CoinRoute -> nav.navigate(pending)
            else -> nav.navigate(pending) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        onPendingHandled()
    }
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val showBar = TopLevel.entries.any { destination?.hasRoute(it.route::class) == true }
    val openCoin: (String, String, String) -> Unit = { id, symbol, name -> nav.navigate(CoinRoute(id, symbol, name)) }

    CompositionLocalProvider(LocalNotificationAccess provides notifications) {
        Scaffold(
            // Each screen handles its own insets; the bar below only reserves its own height.
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (showBar) {
                    NavigationBar {
                        TopLevel.entries.forEach { item ->
                            val selected = destination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    nav.navigate(item.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(item.icon, contentDescription = null) },
                                label = {
                                    Text(
                                        stringResource(item.label),
                                        maxLines = 1,
                                        // The minimum is a size on screen: 8sp would itself grow with the font scale.
                                        autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 9.dp.toSp() }, maxFontSize = MaterialTheme.typography.labelMedium.fontSize),
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                NavHost(nav, startDestination = MarketRoute) {
                    composable<MarketRoute> {
                        MarketScreen(onOpenCoin = openCoin, onManageSources = { nav.navigate(SourcesRoute) })
                    }
                    composable<PortfolioRoute> {
                        PortfolioScreen(
                            onOpenCoin = openCoin,
                            onAddTransaction = { nav.navigate(TransactionRoute()) },
                            onOpenBackup = { nav.navigate(BackupRoute) },
                        )
                    }
                    composable<AlertsRoute> {
                        AlertsScreen(
                            onCreate = { nav.navigate(AlertEditRoute()) },
                            onEdit = { alert -> nav.navigate(AlertEditRoute(alertId = alert.id)) },
                        )
                    }
                    composable<AlertEditRoute> { AlertEditScreen(onDone = { nav.popBackStack() }) }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            onOpenSources = { nav.navigate(SourcesRoute) },
                            onOpenBackup = { nav.navigate(BackupRoute) },
                            onOpenAbout = { nav.navigate(AboutRoute) },
                            onOpenDebug = if (BuildConfig.DEBUG) ({ nav.navigate(DebugRoute) }) else null,
                        )
                    }
                    composable<CoinRoute> {
                        CoinDetailScreen(
                            onBack = { nav.popBackStack() },
                            onAddTransaction = { coin -> nav.navigate(TransactionRoute(coinId = coin.id, symbol = coin.symbol, name = coin.name, imageUrl = coin.imageUrl)) },
                            onEditTransaction = { id -> nav.navigate(TransactionRoute(txId = id)) },
                            onCreateAlert = { coin -> nav.navigate(AlertEditRoute(coinId = coin.id, symbol = coin.symbol, name = coin.name, imageUrl = coin.imageUrl)) },
                        )
                    }
                    composable<TransactionRoute> { TransactionScreen(onDone = { nav.popBackStack() }) }
                    composable<BackupRoute> { BackupScreen(onBack = { nav.popBackStack() }) }
                    composable<SourcesRoute> { SourcesScreen(onBack = { nav.popBackStack() }) }
                    composable<AboutRoute> { AboutScreen(onBack = { nav.popBackStack() }) }
                    if (BuildConfig.DEBUG) {
                        composable<DebugRoute> { DebugScreen(onBack = { nav.popBackStack() }) }
                    }
                }
            }
        }
    }
}
