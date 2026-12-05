package com.bbnss.purecrypto2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.bbnss.purecrypto2.MainActivity
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.core.format.Formatters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One coin: price and 24h change; at 2×2 and up also the 7-day line. */
class CoinWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, SQUARE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.appContainer
        val dynamic = c.settings.current().dynamicColor
        val initialRef = refOf(getAppWidgetState(context, PreferencesGlanceStateDefinition, id))
        // A coin outside the market list may have no quote yet: fetch it, the widget follows.
        c.appScope.launch { attempt { c.market.ensureCoins(c.settings.current().currency, listOf(initialRef.id), maxAgeMillis = Long.MAX_VALUE) } }
        val initial = c.widgets.coin(initialRef).first()
        provideContent {
            val ref = refOf(currentState())
            val data by remember(ref) { c.widgets.coin(ref) }.collectAsState(if (ref == initialRef) initial else null)
            WidgetTheme(dynamic) { CoinContent(ref, data) }
        }
    }

    companion object {
        private val SMALL = DpSize(110.dp, 40.dp)
        private val WIDE = DpSize(220.dp, 40.dp)
        private val SQUARE = DpSize(110.dp, 110.dp)

        private val KEY_ID = stringPreferencesKey("coin_id")
        private val KEY_SYMBOL = stringPreferencesKey("coin_symbol")
        private val KEY_NAME = stringPreferencesKey("coin_name")
        private val KEY_IMAGE = stringPreferencesKey("coin_image")

        fun refOf(prefs: Preferences): WidgetCoinRef {
            val id = prefs[KEY_ID] ?: return WidgetCoinRef.DEFAULT
            return WidgetCoinRef(id, prefs[KEY_SYMBOL].orEmpty(), prefs[KEY_NAME].orEmpty(), prefs[KEY_IMAGE])
        }

        fun save(prefs: MutablePreferences, ref: WidgetCoinRef) {
            prefs[KEY_ID] = ref.id
            prefs[KEY_SYMBOL] = ref.symbol
            prefs[KEY_NAME] = ref.name
            if (ref.imageUrl != null) prefs[KEY_IMAGE] = ref.imageUrl else prefs.remove(KEY_IMAGE)
        }
    }
}

@Composable
private fun CoinContent(ref: WidgetCoinRef, data: CoinWidgetData?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val coin = data?.coin
    val symbol = coin?.symbol?.ifEmpty { null } ?: ref.symbol
    val price = if (coin?.price != null) Formatters.price(coin.price, data.currency, context.widgetLocale()) else Formatters.PLACEHOLDER
    val open = actionStartActivity(MainActivity.coinIntent(context, ref.id, symbol, coin?.name ?: ref.name))
    val text = GlanceTheme.colors.onSurface
    val muted = GlanceTheme.colors.onSurfaceVariant

    when {
        size.height >= 100.dp -> Column(GlanceModifier.widgetSurface().padding(14.dp).clickable(open)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoinBadge(coin?.icon, symbol, 24.dp)
                Spacer(GlanceModifier.width(8.dp))
                Text(symbol, style = TextStyle(color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(price, style = TextStyle(color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            ChangeLabel(coin?.change24h, 13.sp)
            Spacer(GlanceModifier.defaultWeight())
            SparklineImage(coin?.sparkline, width = size.width - 28.dp, height = 28.dp)
            if (size.height >= 160.dp) {
                context.updatedLabel(coin?.fetchedAt)?.let {
                    Text(it, style = TextStyle(color = muted, fontSize = 10.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp))
                }
            }
        }
        size.width >= 220.dp -> Row(
            GlanceModifier.widgetSurface().padding(horizontal = 14.dp, vertical = 6.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoinBadge(coin?.icon, symbol, 28.dp)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(symbol, style = TextStyle(color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(coin?.name ?: ref.name, style = TextStyle(color = muted, fontSize = 11.sp), maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(price, style = TextStyle(color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                ChangeLabel(coin?.change24h, 12.sp)
            }
        }
        else -> Column(
            GlanceModifier.widgetSurface().padding(horizontal = 12.dp, vertical = 6.dp).clickable(open),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CoinBadge(coin?.icon, symbol, 18.dp)
                Spacer(GlanceModifier.width(6.dp))
                Text(symbol, style = TextStyle(color = text, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                ChangeLabel(coin?.change24h, 11.sp)
            }
            Text(price, style = TextStyle(color = text, fontSize = 17.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}
