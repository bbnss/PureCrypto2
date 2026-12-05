package com.bbnss.purecrypto2.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
    // The real size: amounts are fitted to the width they actually have.
    override val sizeMode = SizeMode.Exact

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
    val size = LocalSize.current
    val locale = context.widgetLocale()
    val summary = data.summary
    val text = GlanceTheme.colors.onSurface
    val muted = GlanceTheme.colors.onSurfaceVariant
    val fit = WidgetText(context)
    val inner = size.width - 28.dp
    // A large system font shrinks a little rather than spill out of a one-row widget.
    val factor = fit.heightFactor(size.height, 16.dp, 12f, 20f, 12f)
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
            Text(context.getString(R.string.nav_portfolio), style = TextStyle(color = muted, fontSize = (12f * factor).sp, fontWeight = FontWeight.Medium), maxLines = 1)
        }
        if (summary == null) {
            Text(context.getString(R.string.widget_portfolio_empty), style = TextStyle(color = text, fontSize = (13f * factor).sp), maxLines = 2)
            return@Column
        }
        val (total, totalSp) = if (data.hidden) MASK to (20f * factor).sp
        else fit.price(summary.totalValue, data.currency, locale, inner, max = 20f * factor, min = 11f)
        Text(total, style = TextStyle(color = text, fontSize = totalSp, fontWeight = FontWeight.Bold), maxLines = 1)
        val pct = summary.change24hPct
        val change = summary.change24hValue?.let { if (data.hidden) MASK else Formatters.signedPrice(it, data.currency, locale) }
        val pctText = changeText(pct, locale)
        // Both amount and percentage when they fit; otherwise the percentage alone.
        val both = change?.let { "$it  $pctText" }
        val showValue = both != null && fit.fits(both, inner, 9f, bold = false)
        val smallSp = fit.fit(if (showValue) both else pctText, inner, max = 12f * factor, min = 9f, bold = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showValue && change != null) {
                Text(
                    change,
                    style = TextStyle(color = changeColor(summary.change24hValue), fontSize = smallSp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
            }
            ChangeLabel(pct, smallSp)
        }
    }
}
