package com.bbnss.purecrypto2.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import com.bbnss.purecrypto2.data.settings.ThemeMode

// Brand palette from the Specula icon: emerald gem (primary), Roman gold (tertiary), night blue.
internal val LightBrand = lightColorScheme(
    primary = Color(0xFF006C4E), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF8DF7C8), onPrimaryContainer = Color(0xFF002115),
    secondary = Color(0xFF4C6358), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCEE9DA), onSecondaryContainer = Color(0xFF092016),
    tertiary = Color(0xFF755B00), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDF93), onTertiaryContainer = Color(0xFF241A00),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF8FAFA), onBackground = Color(0xFF191C1D),
    surface = Color(0xFFF8FAFA), onSurface = Color(0xFF191C1D),
    surfaceVariant = Color(0xFFDBE4E6), onSurfaceVariant = Color(0xFF3F484A),
    outline = Color(0xFF6F797A), outlineVariant = Color(0xFFBFC8CA),
    inverseSurface = Color(0xFF2E3132), inverseOnSurface = Color(0xFFEFF1F1), inversePrimary = Color(0xFF71DBAD),
    surfaceDim = Color(0xFFD8DADB), surfaceBright = Color(0xFFF8FAFA),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2F4F4),
    surfaceContainer = Color(0xFFECEEEF), surfaceContainerHigh = Color(0xFFE6E8E9),
    surfaceContainerHighest = Color(0xFFE1E3E3),
)

internal val DarkBrand = darkColorScheme(
    primary = Color(0xFF71DBAD), onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF00513A), onPrimaryContainer = Color(0xFF8DF7C8),
    secondary = Color(0xFFB2CCBF), onSecondary = Color(0xFF1E352B),
    secondaryContainer = Color(0xFF354B41), onSecondaryContainer = Color(0xFFCEE9DA),
    tertiary = Color(0xFFE9C349), onTertiary = Color(0xFF3D2F00),
    tertiaryContainer = Color(0xFF584400), onTertiaryContainer = Color(0xFFFFDF93),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1218), onBackground = Color(0xFFE1E2E6),
    surface = Color(0xFF0E1218), onSurface = Color(0xFFE1E2E6),
    surfaceVariant = Color(0xFF40484F), onSurfaceVariant = Color(0xFFC0C7CF),
    outline = Color(0xFF8A9199), outlineVariant = Color(0xFF40474F),
    inverseSurface = Color(0xFFE1E2E6), inverseOnSurface = Color(0xFF2E3137), inversePrimary = Color(0xFF006C4E),
    surfaceDim = Color(0xFF0E1218), surfaceBright = Color(0xFF343940),
    surfaceContainerLowest = Color(0xFF090C11), surfaceContainerLow = Color(0xFF161A21),
    surfaceContainer = Color(0xFF1A1F26), surfaceContainerHigh = Color(0xFF252A31),
    surfaceContainerHighest = Color(0xFF30353C),
)

/** Up/down colours stay fixed (not dynamic) so gains and losses always read the same way. */
@Immutable
data class MarketColors(val up: Color, val down: Color, val neutral: Color)

internal val LightMarket = MarketColors(up = Color(0xFF137333), down = Color(0xFFC5221F), neutral = Color(0xFF5F6368))
internal val DarkMarket = MarketColors(up = Color(0xFF81C995), down = Color(0xFFF28B82), neutral = Color(0xFF9AA0A6))

val LocalMarketColors = staticCompositionLocalOf { LightMarket }

/** Brand gold, for small accents that should not follow the dynamic palette. */
val SpeculaGold = Color(0xFFD4AF37)

@Composable
fun isAppInDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun SpeculaTheme(themeMode: ThemeMode, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = isAppInDarkTheme(themeMode)
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkBrand
        else -> LightBrand
    }
    CompositionLocalProvider(LocalMarketColors provides if (dark) DarkMarket else LightMarket) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Tabular figures, so prices in a column line up and don't jitter when they update. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")
