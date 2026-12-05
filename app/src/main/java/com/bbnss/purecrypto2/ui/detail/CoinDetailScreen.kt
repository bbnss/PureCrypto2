package com.bbnss.purecrypto2.ui.detail

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.domain.model.ChartRange
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.PricePoint
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.ui.common.ChangeText
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.common.relativeTime
import com.bbnss.purecrypto2.ui.common.rememberNow
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.portfolio.CoinRef
import com.bbnss.purecrypto2.ui.portfolio.PositionSection
import com.bbnss.purecrypto2.ui.theme.LocalMarketColors
import com.bbnss.purecrypto2.ui.theme.SpeculaGold
import com.bbnss.purecrypto2.ui.theme.tabular
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoinDetailScreen(
    onBack: () -> Unit,
    onAddTransaction: (CoinRef) -> Unit,
    onEditTransaction: (Long) -> Unit,
    onCreateAlert: (CoinRef) -> Unit,
    vm: CoinDetailViewModel = viewModel(factory = CoinDetailViewModel.Factory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.autoRefresh() }
    }
    val locale = currentLocale()
    val now = rememberNow()
    val coin = state.coin?.coin
    var scrub by remember { mutableStateOf<PricePoint?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(AppIcons.Back, contentDescription = stringResource(R.string.a11y_back)) }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CoinIcon(coin?.imageUrl, state.symbol, size = 28.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(state.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(coin?.rank?.takeIf { it > 0 }?.let { "#$it" }, state.symbol).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onCreateAlert(CoinRef(state.id, state.symbol, state.name, coin?.imageUrl ?: vm.routeImageUrl)) }) {
                        Icon(AppIcons.AddAlert, contentDescription = stringResource(R.string.alerts_add))
                    }
                    IconButton(onClick = vm::toggleFavorite) {
                        Icon(
                            if (state.isFavorite) AppIcons.Star else AppIcons.StarBorder,
                            contentDescription = stringResource(if (state.isFavorite) R.string.a11y_unfavorite else R.string.a11y_favorite),
                            tint = if (state.isFavorite) SpeculaGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            val points = state.chart.result?.points.orEmpty()
            val rangeChange = if (points.size >= 2) (points.last().price / points.first().price - 1) * 100 else null
            PriceHeader(
                price = scrub?.price ?: coin?.price,
                currency = state.currency,
                subtitle = scrub?.let { formatPointTime(it.time, state.range) },
                change = if (scrub != null && points.isNotEmpty()) (scrub!!.price / points.first().price - 1) * 100
                else rangeChange ?: coin?.change24h,
                rangeLabel = rangeLabel(state.range),
            )
            Spacer(Modifier.height(8.dp))
            ChartBlock(state, onRetry = vm::retryChart, onScrub = { scrub = it })
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                ChartRange.entries.forEachIndexed { i, r ->
                    SegmentedButton(
                        selected = state.range == r,
                        onClick = { vm.setRange(r) },
                        shape = SegmentedButtonDefaults.itemShape(i, ChartRange.entries.size),
                        label = { Text(rangeLabel(r)) },
                        icon = {},
                    )
                }
            }
            PositionSection(
                symbol = state.symbol,
                currency = state.currency,
                transactions = state.transactions,
                position = state.position,
                hideAmounts = state.hideAmounts,
                otherCostCurrencies = state.otherCostCurrencies,
                onAdd = { onAddTransaction(CoinRef(state.id, state.symbol, state.name, coin?.imageUrl ?: vm.routeImageUrl)) },
                onEdit = onEditTransaction,
            )
            val stored = state.coin
            if (stored != null) {
                Stats(stored.coin, state.currency)
                val updated = stored.coin.lastUpdated ?: stored.fetchedAt
                Text(
                    stringResource(R.string.detail_source, stored.source.displayName, relativeTime(updated, now)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            } else if (state.quoteChecked) {
                Text(
                    stringResource(R.string.detail_no_quote),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun PriceHeader(price: Double?, currency: QuoteCurrency, subtitle: String?, change: Double?, rangeLabel: String) {
    val locale = currentLocale()
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            Formatters.price(price, currency, locale),
            style = MaterialTheme.typography.headlineMedium.tabular(),
            fontWeight = FontWeight.SemiBold,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChangeText(change, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Text(
                subtitle ?: rangeLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChartBlock(state: CoinDetailUiState, onRetry: () -> Unit, onScrub: (PricePoint?) -> Unit) {
    val locale = currentLocale()
    val now = rememberNow()
    val result = state.chart.result
    val points = result?.points.orEmpty()
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        when {
            points.size >= 2 -> {
                val up = points.last().price >= points.first().price
                val colors = LocalMarketColors.current
                val min = points.minOf { it.price }
                val max = points.maxOf { it.price }
                val description = stringResource(
                    R.string.a11y_chart,
                    rangeLabel(state.range),
                    Formatters.price(min, state.currency, locale),
                    Formatters.price(max, state.currency, locale),
                    Formatters.percent((points.last().price / points.first().price - 1) * 100, locale),
                )
                Column(Modifier.fillMaxSize()) {
                    Text(
                        Formatters.price(max, state.currency, locale),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                    PriceChart(
                        points = points,
                        lineColor = if (up) colors.up else colors.down,
                        guideColor = MaterialTheme.colorScheme.outlineVariant,
                        description = description,
                        onScrub = onScrub,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    Text(
                        Formatters.price(min, state.currency, locale),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp),
                    )
                }
                if (state.chart.loading) {
                    CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.TopEnd).padding(end = 16.dp), strokeWidth = 2.dp)
                }
            }
            state.chart.loading -> CircularProgressIndicator()
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.chart_unavailable), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        }
    }
    if (result != null && points.size >= 2) {
        val source = result.source?.displayName.orEmpty()
        val text = if (result.outdated) {
            stringResource(R.string.chart_outdated, source, result.fetchedAt?.let { relativeTime(it, now) }.orEmpty())
        } else {
            stringResource(R.string.chart_source, source)
        }
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = if (result.outdated) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Stats(coin: MarketCoin, currency: QuoteCurrency) {
    val locale = currentLocale()
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatRow(
                stringResource(R.string.stat_market_cap) to Formatters.compact(coin.marketCap, currency, locale),
                stringResource(R.string.stat_volume) to Formatters.compact(coin.volume24h, currency, locale),
            )
            StatRow(
                stringResource(R.string.stat_high_24h) to Formatters.price(coin.high24h, currency, locale),
                stringResource(R.string.stat_low_24h) to Formatters.price(coin.low24h, currency, locale),
            )
            Row {
                ChangeStat(stringResource(R.string.stat_change_1h), coin.change1h, Modifier.weight(1f))
                ChangeStat(stringResource(R.string.stat_change_24h), coin.change24h, Modifier.weight(1f))
                ChangeStat(stringResource(R.string.stat_change_7d), coin.change7d, Modifier.weight(1f))
            }
            StatRow(
                stringResource(R.string.stat_ath) to Formatters.price(coin.ath, currency, locale),
                stringResource(R.string.stat_from_ath) to Formatters.percent(coin.athChangePct, locale),
            )
            StatRow(
                stringResource(R.string.stat_circulating) to supply(coin.circulatingSupply, coin.symbol),
                stringResource(R.string.stat_max_supply) to (coin.maxSupply?.let { supply(it, coin.symbol) } ?: stringResource(R.string.stat_unlimited)),
            )
        }
    }
}

@Composable
private fun supply(value: Double?, symbol: String): String =
    value?.let { Formatters.compact(it, null, currentLocale()) + " " + symbol } ?: Formatters.PLACEHOLDER

@Composable
private fun StatRow(left: Pair<String, String>, right: Pair<String, String>) {
    Row {
        Stat(left.first, left.second, Modifier.weight(1f))
        Stat(right.first, right.second, Modifier.weight(1f))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge.tabular(), fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun ChangeStat(label: String, value: Double?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChangeText(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun rangeLabel(range: ChartRange): String = stringResource(
    when (range) {
        ChartRange.DAY -> R.string.range_day
        ChartRange.WEEK -> R.string.range_week
        ChartRange.MONTH -> R.string.range_month
        ChartRange.YEAR -> R.string.range_year
    },
)

@Composable
private fun formatPointTime(time: Long, range: ChartRange): String {
    val context = LocalContext.current
    val date = Date(time)
    val day = DateFormat.getMediumDateFormat(context).format(date)
    return if (range == ChartRange.YEAR) day else day + " " + DateFormat.getTimeFormat(context).format(date)
}
