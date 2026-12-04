package com.bbnss.purecrypto2.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.BuildConfig
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.ui.common.AppScaffold

object Links {
    const val SOURCE = "https://github.com/bbnss/PureCrypto2"
    const val ISSUES = "$SOURCE/issues"
    const val PRIVACY = "$SOURCE/blob/master/PRIVACY.md"
    const val LICENSE = "https://www.gnu.org/licenses/gpl-3.0.html"
}

private data class Credit(val name: String, val url: String, val what: Int)

private val DataCredits = listOf(
    Credit("CoinGecko", "https://www.coingecko.com", R.string.credit_prices),
    Credit("CoinPaprika", "https://coinpaprika.com", R.string.credit_prices),
    Credit("CoinMarketCap", "https://coinmarketcap.com", R.string.credit_prices),
    Credit("Kraken", "https://www.kraken.com", R.string.credit_kraken),
    Credit("alternative.me", "https://alternative.me/crypto/fear-and-greed-index/", R.string.credit_fng),
    Credit("mempool.space", "https://mempool.space", R.string.credit_fees),
)

private val Libraries = listOf(
    "AndroidX, Jetpack Compose, Room, DataStore, WorkManager, Glance — Apache 2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization — Apache 2.0",
    "OkHttp — Apache 2.0",
    "Coil — Apache 2.0",
    "Material Symbols — Apache 2.0",
)

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    val appName = stringResource(R.string.app_name)
    AppScaffold(stringResource(R.string.about_title, appName), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(56.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(appName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.padding(8.dp))
            Text(stringResource(R.string.about_tagline), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.padding(4.dp))
            Text(stringResource(R.string.about_privacy_short), style = MaterialTheme.typography.bodyMedium)

            SectionTitle(stringResource(R.string.about_project))
            ClickItem(stringResource(R.string.about_source), Links.SOURCE) { uri.openUri(Links.SOURCE) }
            ClickItem(stringResource(R.string.about_issues), stringResource(R.string.about_issues_summary)) { uri.openUri(Links.ISSUES) }
            ClickItem(stringResource(R.string.about_license), "GNU GPL v3.0") { uri.openUri(Links.LICENSE) }
            ClickItem(stringResource(R.string.about_privacy), stringResource(R.string.about_privacy_summary)) { uri.openUri(Links.PRIVACY) }

            SectionTitle(stringResource(R.string.about_data))
            DataCredits.forEach { credit ->
                ClickItem(credit.name, stringResource(credit.what)) { uri.openUri(credit.url) }
            }
            Text(
                stringResource(R.string.about_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.about_libraries))
            Libraries.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
        }
    }
}

/** The launcher icon drawn from its two layers (painterResource can't load adaptive icons). */
@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(26)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        // The foreground canvas is 108dp of which 72dp are visible: scale it up by 1.5.
        Image(painterResource(R.mipmap.ic_launcher_foreground), contentDescription = null, modifier = Modifier.matchParentSize().scale(1.5f))
    }
}
