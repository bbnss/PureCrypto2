package com.bbnss.purecrypto2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.bbnss.purecrypto2.MainActivity
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import kotlinx.coroutines.flow.first

/** Favourite coins (or the top of the market if there are none), resizable and scrollable. */
class WatchlistWidget : GlanceAppWidget() {
    // The real size, not a bucket: prices and header are fitted to the width they actually have.
    // It also means two layouts (portrait, landscape) per update rather than one per bucket.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.appContainer
        val dynamic = c.settings.current().dynamicColor
        val flow = c.widgets.watchlist()
        val initial = flow.first()
        provideContent {
            val data by flow.collectAsState(initial)
            WidgetTheme(dynamic) { WatchlistContent(data) }
        }
    }

}

@Composable
private fun WatchlistContent(data: WatchlistWidgetData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val muted = GlanceTheme.colors.onSurfaceVariant
    val fit = WidgetText(context)
    val title = context.getString(if (data.favorites) R.string.widget_title_favorites else R.string.widget_title_market)
    // "Updated 10:32", just "10:32" or nothing: the title keeps its room.
    val headerRoom = size.width - 18.dp - 40.dp - 24.dp - fit.width(title, 14f) - 8.dp
    val updated = listOfNotNull(context.updatedLabel(data.updatedAt), context.updatedTime(data.updatedAt))
        .firstOrNull { fit.fits(it, headerRoom, 11f, bold = false) }
    Column(GlanceModifier.widgetSurface().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 4.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                GlanceModifier.defaultWeight().clickable(actionStartActivity(MainActivity.tabIntent(context, MainActivity.TAB_MARKET))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_stat_specula),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.size(18.dp),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    title,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            updated?.let {
                Text(it, style = TextStyle(color = muted, fontSize = 11.sp), maxLines = 1)
            }
            Box(GlanceModifier.size(40.dp).clickable(actionRunCallback<RefreshAction>()), contentAlignment = Alignment.Center) {
                Image(
                    ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = context.getString(R.string.action_refresh_now),
                    colorFilter = ColorFilter.tint(muted),
                    modifier = GlanceModifier.size(20.dp),
                )
            }
        }
        if (data.coins.isEmpty()) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(context.getString(R.string.widget_no_data), style = TextStyle(color = muted, fontSize = 13.sp))
            }
        } else {
            val showSparkline = size.width >= 320.dp
            val locale = context.widgetLocale()
            // One size for every row, the one the longest price fits in; without cents if it must shrink a lot.
            val content = size.width - 18.dp - 10.dp - 34.dp
            val priceWidth = if (showSparkline) PRICE_WIDTH else content * 0.55f
            val longest = data.coins.maxBy { Formatters.price(it.price, data.currency, locale).length }.price
            val (_, priceSp) = fit.price(longest, data.currency, locale, priceWidth, max = 13f, min = 9f)
            val whole = !fit.fits(Formatters.price(longest, data.currency, locale), priceWidth, priceSp.value)
            val prices = data.coins.map { coin ->
                if (whole) Formatters.roundPrice(coin.price, data.currency, locale) else Formatters.price(coin.price, data.currency, locale)
            }
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(data.coins.zip(prices), itemId = { it.first.id.hashCode().toLong() }) { (coin, price) ->
                    CoinRow(coin, price, priceSp, showName = size.width >= 250.dp, showSparkline = showSparkline)
                }
            }
        }
    }
}

private val PRICE_WIDTH = 104.dp

@Composable
private fun CoinRow(coin: WidgetCoin, price: String, priceSize: TextUnit, showName: Boolean, showSparkline: Boolean) {
    val context = LocalContext.current
    val text = GlanceTheme.colors.onSurface
    Row(
        GlanceModifier
            .fillMaxWidth()
            .padding(end = 10.dp, top = 5.dp, bottom = 5.dp)
            .clickable(actionStartActivity(MainActivity.coinIntent(context, coin.id, coin.symbol, coin.name))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinBadge(coin.icon, coin.symbol, 24.dp)
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(coin.symbol, style = TextStyle(color = text, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            if (showName) Text(coin.name, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp), maxLines = 1)
        }
        if (showSparkline) {
            // Lower resolution: a dozen of these travel in one widget update.
            SparklineImage(coin.sparkline, width = 60.dp, height = 22.dp, scale = 0.6f)
            Spacer(GlanceModifier.width(10.dp))
        }
        // Fixed width when there are sparklines, so they line up from row to row.
        Column(horizontalAlignment = Alignment.End, modifier = if (showSparkline) GlanceModifier.width(PRICE_WIDTH) else GlanceModifier) {
            Text(price, style = TextStyle(color = text, fontSize = priceSize, fontWeight = FontWeight.Medium), maxLines = 1)
            ChangeLabel(coin.change24h, minOf(11f, priceSize.value).sp)
        }
    }
}
