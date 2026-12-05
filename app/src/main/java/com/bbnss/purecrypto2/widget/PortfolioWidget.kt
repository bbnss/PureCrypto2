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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.bbnss.purecrypto2.MainActivity
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.ui.portfolio.MASK
import kotlinx.coroutines.flow.first

/** Portfolio total and its 24h change; respects "hide amounts". */
class PortfolioWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 40.dp), DpSize(110.dp, 90.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.appContainer
        val dynamic = c.settings.current().dynamicColor
        val flow = c.widgets.portfolio()
        val initial = flow.first()
        provideContent {
            val data by flow.collectAsState(initial)
            WidgetTheme(dynamic) { PortfolioContent(data) }
        }
    }
}

@Composable
private fun PortfolioContent(data: PortfolioWidgetData) {
    val context = LocalContext.current
    val locale = context.widgetLocale()
    val summary = data.summary
    val text = GlanceTheme.colors.onSurface
    val muted = GlanceTheme.colors.onSurfaceVariant
    Column(
        GlanceModifier.widgetSurface().padding(horizontal = 14.dp, vertical = 8.dp)
            .clickable(actionStartActivity(MainActivity.tabIntent(context, MainActivity.TAB_PORTFOLIO))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(R.drawable.ic_stat_specula),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(14.dp),
            )
            Spacer(GlanceModifier.width(5.dp))
            Text(context.getString(R.string.nav_portfolio), style = TextStyle(color = muted, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
        if (summary == null) {
            Text(context.getString(R.string.widget_portfolio_empty), style = TextStyle(color = text, fontSize = 13.sp), maxLines = 2)
            return@Column
        }
        Text(
            if (data.hidden) MASK else Formatters.price(summary.totalValue, data.currency, locale),
            style = TextStyle(color = text, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            summary.change24hValue?.let { change ->
                Text(
                    if (data.hidden) MASK else Formatters.signedPrice(change, data.currency, locale),
                    style = TextStyle(color = changeColor(change), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
            }
            ChangeLabel(summary.change24hPct, 12.sp)
        }
    }
}
