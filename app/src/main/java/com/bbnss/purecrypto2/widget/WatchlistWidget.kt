package com.bbnss.purecrypto2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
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
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import kotlinx.coroutines.flow.first

/** Favourite coins (or the top of the market if there are none), resizable and scrollable. */
class WatchlistWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(NARROW, MEDIUM, WIDE))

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

    private companion object {
        val NARROW = DpSize(180.dp, 110.dp)
        val MEDIUM = DpSize(250.dp, 110.dp)
        val WIDE = DpSize(320.dp, 110.dp)
    }
}

@Composable
private fun WatchlistContent(data: WatchlistWidgetData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val muted = GlanceTheme.colors.onSurfaceVariant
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
                    context.getString(if (data.favorites) R.string.widget_title_favorites else R.string.widget_title_market),
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
            context.updatedLabel(data.updatedAt)?.let {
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
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(data.coins, itemId = { it.id.hashCode().toLong() }) { coin ->
                    CoinRow(coin, data.currency, showName = size.width >= 250.dp, showSparkline = size.width >= 320.dp)
                }
            }
        }
    }
}

private val PRICE_WIDTH = 104.dp

@Composable
private fun CoinRow(coin: WidgetCoin, currency: QuoteCurrency, showName: Boolean, showSparkline: Boolean) {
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
            Text(
                coin.price?.let { Formatters.price(it, currency, context.widgetLocale()) } ?: Formatters.PLACEHOLDER,
                style = TextStyle(color = text, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            ChangeLabel(coin.change24h, 11.sp)
        }
    }
}
