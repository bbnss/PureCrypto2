package com.bbnss.purecrypto2

import android.graphics.Color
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
import com.bbnss.purecrypto2.ui.navigation.SpeculaNavHost
import com.bbnss.purecrypto2.ui.theme.SpeculaTheme
import com.bbnss.purecrypto2.ui.theme.isAppInDarkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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
                Surface(color = MaterialTheme.colorScheme.background) { SpeculaNavHost() }
            }
        }
    }

    private companion object {
        // Same scrims as the AndroidX defaults, used with 3-button navigation.
        val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }
}
