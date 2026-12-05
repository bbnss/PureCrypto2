package com.bbnss.purecrypto2.ui.market

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.data.repository.MarketMood
import com.bbnss.purecrypto2.domain.model.FearGreedLevel
import com.bbnss.purecrypto2.notify.labelRes
import com.bbnss.purecrypto2.ui.common.ChangeText
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.theme.tabular
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun fearGreedLabel(level: FearGreedLevel): String = stringResource(level.labelRes())

private const val MEMPOOL = "mempool.space"

private val GaugeColors = listOf(Color(0xFFD93025), Color(0xFFF29900), Color(0xFFFBBC04), Color(0xFF9CCC65), Color(0xFF1E8E3E))

/**
 * Starts compact (gauge, value and total market cap on one row); tapping it shows everything.
 * The sources stay visible in both forms because alternative.me and CoinGecko ask for credit next
 * to their data.
 */
@Composable
fun MoodCard(mood: MarketMood, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        if (expanded) FullMood(mood, onToggle) else CompactMood(mood, onToggle)
    }
}

@Composable
private fun CompactMood(mood: MarketMood, onToggle: () -> Unit) {
    val locale = currentLocale()
    val fng = mood.fearGreed
    val global = mood.global
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.a11y_expand), onClick = onToggle)
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (fng != null) {
            // The gauge tells screen readers "Fear & greed 62, Greed": the texts beside it would repeat it.
            FearGreedGauge(fng.value, Modifier.size(width = 52.dp, height = 28.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                fng.value.toString(),
                style = MaterialTheme.typography.titleLarge.tabular(),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    fearGreedLabel(fng.level),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                mood.fearGreedSource?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Text(stringResource(R.string.mood_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        }
        if (global?.totalMarketCap != null) {
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    stringResource(R.string.mood_cap_short, Formatters.compact(global.totalMarketCap, global.currency, locale)),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                if (global.marketCapChange24h != null) ChangeText(global.marketCapChange24h, style = MaterialTheme.typography.labelSmall)
            }
        }
        Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
private fun FullMood(mood: MarketMood, onToggle: () -> Unit) {
    val locale = currentLocale()
    val fng = mood.fearGreed
    val global = mood.global
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.a11y_collapse), onClick = onToggle)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.mood_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(AppIcons.ExpandLess, contentDescription = null, modifier = Modifier.padding(start = 4.dp))
    }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(124.dp)) {
                if (fng != null) {
                    FearGreedGauge(fng.value, Modifier.size(width = 104.dp, height = 56.dp))
                    Text(
                        fng.value.toString(),
                        style = MaterialTheme.typography.titleLarge.tabular(),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        fearGreedLabel(fng.level),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                    )
                    fng.history.getOrNull(1)?.let { yesterday ->
                        Text(
                            stringResource(R.string.fng_yesterday, yesterday),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(Formatters.PLACEHOLDER, style = MaterialTheme.typography.headlineSmall)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                MoodStat(stringResource(R.string.mood_market_cap)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Formatters.compact(global?.totalMarketCap, global?.currency, locale),
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            fontWeight = FontWeight.Medium,
                        )
                        if (global?.marketCapChange24h != null) {
                            Spacer(Modifier.width(6.dp))
                            ChangeText(global.marketCapChange24h, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                MoodStat(stringResource(R.string.mood_volume)) {
                    Text(
                        Formatters.compact(global?.totalVolume24h, global?.currency, locale),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        fontWeight = FontWeight.Medium,
                    )
                }
                MoodStat(stringResource(R.string.mood_btc_dominance)) {
                    Text(
                        global?.btcDominance?.let { Formatters.plain(it, 1, locale) + "%" } ?: Formatters.PLACEHOLDER,
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        fontWeight = FontWeight.Medium,
                    )
                }
                MoodStat(stringResource(R.string.mood_btc_fees)) {
                    Text(
                        mood.fees?.let { stringResource(R.string.mood_fees_value, it.fastest, it.halfHour, it.hour) }
                            ?: Formatters.PLACEHOLDER,
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        // alternative.me and CoinGecko ask for the source next to their data: one short line.
        val sources = listOfNotNull(
            mood.fearGreedSource,
            global?.source?.displayName,
            mood.fees?.let { MEMPOOL },
        ).distinct().joinToString(" · ")
        if (sources.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.mood_sources, sources),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MoodStat(label: String, value: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        value()
    }
}

/** Semicircular gauge 0..100 split into the five standard bands, with a needle. */
@Composable
fun FearGreedGauge(value: Int, modifier: Modifier = Modifier) {
    val needle = MaterialTheme.colorScheme.onSurface
    val description = stringResource(R.string.a11y_fng, value, fearGreedLabel(FearGreedLevel.fromValue(value)))
    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = size.height * 0.2f
            val diameter = minOf(size.width, size.height * 2) - stroke
            val topLeft = Offset((size.width - diameter) / 2, size.height - diameter / 2 - stroke / 2)
            val bands = listOf(0 to 25, 25 to 45, 45 to 56, 56 to 76, 76 to 100)
            bands.forEachIndexed { i, (from, to) ->
                drawArc(
                    color = GaugeColors[i],
                    startAngle = 180f + from * 1.8f + 1f,
                    sweepAngle = (to - from) * 1.8f - 2f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
            }
            val angle = Math.toRadians(180.0 + value.coerceIn(0, 100) * 1.8)
            val center = Offset(size.width / 2, size.height - stroke / 2)
            val length = diameter / 2 - stroke * 0.2f
            drawLine(
                needle,
                center,
                Offset(center.x + (length * cos(angle)).toFloat(), center.y + (length * sin(angle)).toFloat()),
                strokeWidth = stroke * 0.25f,
                cap = StrokeCap.Round,
            )
            drawCircle(needle, radius = stroke * 0.3f, center = center)
        }
    }
}
