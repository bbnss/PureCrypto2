package com.bbnss.purecrypto2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One coin: price and 24h change; at 2×2 and up also the 7-day line. */
class CoinWidget : GlanceAppWidget() {
    // The real size, not a bucket: the price is fitted to the width it actually has.
    override val sizeMode = SizeMode.Exact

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

/** Below this height the widget is one row high. */
private val SQUARE_HEIGHT = 130.dp
private val WIDE_WIDTH = 220.dp

@Composable
private fun CoinContent(ref: WidgetCoinRef, data: CoinWidgetData?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val coin = data?.coin
    val symbol = coin?.symbol?.ifEmpty { null } ?: ref.symbol
    val name = coin?.name ?: ref.name
    val locale = context.widgetLocale()
    val currency = data?.currency ?: QuoteCurrency.USD
    val change = changeText(coin?.change24h, locale)
    val open = actionStartActivity(MainActivity.coinIntent(context, ref.id, symbol, name))
    val fit = WidgetText(context)
    val text = GlanceTheme.colors.onSurface
    val muted = GlanceTheme.colors.onSurfaceVariant

    when {
        size.height >= SQUARE_HEIGHT -> {
            val pad = 14.dp
            val inner = size.width - pad * 2
            val (price, priceSp) = fit.price(coin?.price, currency, locale, inner, max = 26f, min = 14f)
            // Header, price and change on top; the chart takes whatever height is left.
            val textHeight = maxOf(fit.lineHeight(15f) + fit.lineHeight(11f), 28.dp) +
                fit.lineHeight(priceSp.value) + fit.lineHeight(13f)
            val updated = context.updatedLabel(coin?.fetchedAt)
            val chart = size.height - pad * 2 - textHeight - 8.dp
            val showUpdated = updated != null && chart - fit.lineHeight(10f) >= 40.dp
            Column(GlanceModifier.widgetSurface().padding(pad).clickable(open)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CoinBadge(coin?.icon, symbol, 28.dp)
                    Spacer(GlanceModifier.width(8.dp))
                    Column(GlanceModifier.defaultWeight()) {
                        Text(symbol, style = TextStyle(color = text, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        Text(name, style = TextStyle(color = muted, fontSize = 11.sp), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                Text(price, style = TextStyle(color = text, fontSize = priceSp, fontWeight = FontWeight.Bold), maxLines = 1)
                ChangeLabel(coin?.change24h, 13.sp)
                // Drawn at the estimated size, then stretched to the height really left over.
                val lineHeight = if (showUpdated) chart - fit.lineHeight(10f) - 4.dp else chart
                if (lineHeight >= 24.dp) {
                    Spacer(GlanceModifier.height(4.dp))
                    SparklineImage(
                        coin?.sparkline, width = inner, height = lineHeight, fill = true,
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    )
                } else {
                    Spacer(GlanceModifier.defaultWeight())
                }
                if (showUpdated) {
                    Text(updated, style = TextStyle(color = muted, fontSize = 10.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp))
                }
            }
        }
        size.width >= WIDE_WIDTH -> {
            val inner = size.width - 28.dp
            // Shrink everything a little if a large system font wouldn't fit one row.
            val factor = minOf(
                fit.heightFactor(size.height, 12.dp, 15f, 11f),
                fit.heightFactor(size.height, 12.dp, 17f, 12f),
            )
            val (price, priceSp) = fit.price(coin?.price, currency, locale, (inner - 38.dp) * 0.62f, max = 17f * factor, min = 10f)
            Row(
                GlanceModifier.widgetSurface().padding(horizontal = 14.dp, vertical = 6.dp).clickable(open),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoinBadge(coin?.icon, symbol, 28.dp)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(symbol, style = TextStyle(color = text, fontSize = (15f * factor).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(name, style = TextStyle(color = muted, fontSize = (11f * factor).sp), maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(price, style = TextStyle(color = text, fontSize = priceSp, fontWeight = FontWeight.Bold), maxLines = 1)
                    ChangeLabel(coin?.change24h, (12f * factor).sp)
                }
            }
        }
        else -> {
            val inner = size.width - 24.dp
            val factor = fit.heightFactor(size.height, 12.dp, 13f, 17f)
            val (price, priceSp) = fit.price(coin?.price, currency, locale, inner, max = 17f * factor, min = 9f)
            // Symbol and change share the top line.
            val top = factor * fit.widthFactor(inner - 18.dp - 6.dp - 8.dp, symbol to 13f * factor, change to 11f * factor)
            val changeSp = (11f * top).sp
            Column(
                GlanceModifier.widgetSurface().padding(horizontal = 12.dp, vertical = 6.dp).clickable(open),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CoinBadge(coin?.icon, symbol, 18.dp)
                    Spacer(GlanceModifier.width(6.dp))
                    Text(symbol, style = TextStyle(color = text, fontSize = (13f * top).sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    ChangeLabel(coin?.change24h, changeSp)
                }
                Text(price, style = TextStyle(color = text, fontSize = priceSp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
}
