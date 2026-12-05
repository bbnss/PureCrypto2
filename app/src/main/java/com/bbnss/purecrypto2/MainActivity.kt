package com.bbnss.purecrypto2

import android.graphics.Color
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
import com.bbnss.purecrypto2.ui.navigation.CoinRoute
import com.bbnss.purecrypto2.ui.navigation.SpeculaNavHost
import kotlinx.coroutines.flow.MutableStateFlow
import com.bbnss.purecrypto2.ui.theme.SpeculaTheme
import com.bbnss.purecrypto2.ui.theme.isAppInDarkTheme

class MainActivity : ComponentActivity() {
    /** A coin to open, from a notification tap. */
    private val openCoin = MutableStateFlow<CoinRoute?>(null)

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
                val coin by openCoin.collectAsStateWithLifecycle()
                Surface(color = MaterialTheme.colorScheme.background) {
                    SpeculaNavHost(pendingCoin = coin, onCoinOpened = { openCoin.value = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_COIN_ID) ?: return
        openCoin.value = CoinRoute(id, intent.getStringExtra(EXTRA_COIN_SYMBOL).orEmpty(), intent.getStringExtra(EXTRA_COIN_NAME).orEmpty())
    }

    companion object {
        const val EXTRA_COIN_ID = "com.bbnss.purecrypto2.extra.COIN_ID"
        const val EXTRA_COIN_SYMBOL = "com.bbnss.purecrypto2.extra.COIN_SYMBOL"
        const val EXTRA_COIN_NAME = "com.bbnss.purecrypto2.extra.COIN_NAME"

        // Same scrims as the AndroidX defaults, used with 3-button navigation.
        private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}
