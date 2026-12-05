package com.bbnss.purecrypto2

import android.graphics.Color
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.ui.navigation.CoinRoute
import com.bbnss.purecrypto2.ui.navigation.MarketRoute
import com.bbnss.purecrypto2.ui.navigation.PortfolioRoute
import com.bbnss.purecrypto2.widget.Widgets
import kotlinx.coroutines.launch
import com.bbnss.purecrypto2.ui.navigation.SpeculaNavHost
import kotlinx.coroutines.flow.MutableStateFlow
import com.bbnss.purecrypto2.ui.theme.SpeculaTheme
import com.bbnss.purecrypto2.ui.theme.isAppInDarkTheme

class MainActivity : ComponentActivity() {
    /** Where a notification or widget tap asked to go: a CoinRoute or a top-level route. */
    private val pending = MutableStateFlow<Any?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // After a rotation the original intent comes back: it was already handled.
        if (savedInstanceState == null) handleIntent(intent)
        val container = (application as SpeculaApp).container
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            // Settings load in a few milliseconds; waiting avoids flashing the wrong theme.
            val s = settings ?: return@setContent
            val dark = isAppInDarkTheme(s.themeMode)
            DisposableEffect(dark) {
                // System bar icons must follow the app theme, which may differ from the system one.
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            SpeculaTheme(s.themeMode, s.dynamicColor) {
                val destination by pending.collectAsStateWithLifecycle()
                Surface(color = MaterialTheme.colorScheme.background) {
                    SpeculaNavHost(pending = destination, onPendingHandled = { pending.value = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app: let the widgets show what the user just saw.
        if (!isChangingConfigurations && Widgets.count(this) > 0) {
            val app = application as SpeculaApp
            app.container.appScope.launch { attempt { Widgets.updateAll(app) } }
        }
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val id = intent.getStringExtra(EXTRA_COIN_ID)
        pending.value = when {
            id != null -> CoinRoute(id, intent.getStringExtra(EXTRA_COIN_SYMBOL).orEmpty(), intent.getStringExtra(EXTRA_COIN_NAME).orEmpty())
            intent.getStringExtra(EXTRA_TAB) == TAB_PORTFOLIO -> PortfolioRoute
            intent.getStringExtra(EXTRA_TAB) == TAB_MARKET -> MarketRoute
            else -> return
        }
    }

    companion object {
        private const val EXTRA_COIN_ID = "com.bbnss.purecrypto2.extra.COIN_ID"
        private const val EXTRA_COIN_SYMBOL = "com.bbnss.purecrypto2.extra.COIN_SYMBOL"
        private const val EXTRA_COIN_NAME = "com.bbnss.purecrypto2.extra.COIN_NAME"
        private const val EXTRA_TAB = "com.bbnss.purecrypto2.extra.TAB"
        const val TAB_MARKET = "market"
        const val TAB_PORTFOLIO = "portfolio"

        /** Opens the app on a coin's page (from notifications and widgets). */
        fun coinIntent(context: Context, id: String, symbol: String, name: String): Intent =
            launchIntent(context).putExtra(EXTRA_COIN_ID, id).putExtra(EXTRA_COIN_SYMBOL, symbol).putExtra(EXTRA_COIN_NAME, name)

        /** Opens the app on a main tab. */
        fun tabIntent(context: Context, tab: String): Intent = launchIntent(context).putExtra(EXTRA_TAB, tab)

        private fun launchIntent(context: Context) = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        // Same scrims as the AndroidX defaults, used with 3-button navigation.
        private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}
