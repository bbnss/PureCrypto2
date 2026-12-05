package com.bbnss.purecrypto2.ui.portfolio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.domain.portfolio.Holding
import com.bbnss.purecrypto2.domain.portfolio.PortfolioSummary
import com.bbnss.purecrypto2.ui.common.ChangeText
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.changeColor
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.theme.tabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioScreen(
    onOpenCoin: (id: String, symbol: String, name: String) -> Unit,
    onAddTransaction: () -> Unit,
    onOpenBackup: () -> Unit,
    vm: PortfolioViewModel = viewModel(factory = PortfolioViewModel.Factory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.autoRefresh() }
    }
    var menu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_portfolio)) },
                actions = {
                    if (state.hasTransactions) {
                        IconButton(onClick = { vm.setHideAmounts(!state.hideAmounts) }) {
                            Icon(
                                if (state.hideAmounts) AppIcons.Visibility else AppIcons.VisibilityOff,
                                contentDescription = stringResource(if (state.hideAmounts) R.string.portfolio_show else R.string.portfolio_hide),
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(AppIcons.MoreVert, contentDescription = stringResource(R.string.a11y_more))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.backup_title)) },
                                onClick = { menu = false; onOpenBackup() },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (state.hasTransactions) {
                // The content-slot variant: the animated one hides its label from screen readers.
                ExtendedFloatingActionButton(onClick = onAddTransaction) {
                    Icon(AppIcons.Add, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.portfolio_fab))
                }
            }
        },
    ) { padding ->
        val summary = state.summary
        when {
            !state.loaded || summary == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            !state.hasTransactions -> EmptyPortfolio(onAddTransaction, onOpenBackup, Modifier.padding(padding))
            else -> PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = vm::refresh,
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    item { SummaryCard(state, summary) }
                    if (summary.holdings.isNotEmpty()) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Text(stringResource(R.string.portfolio_holdings), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(
                                    stringResource(R.string.portfolio_holdings_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    items(summary.holdings, key = { it.coinId }) { h ->
                        HoldingRow(h, state, onClick = { onOpenCoin(h.coinId, h.symbol, h.name) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(state: PortfolioUiState, summary: PortfolioSummary) {
    val hide = state.hideAmounts
    val currency = state.currency
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.portfolio_total_value),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                money(summary.totalValue, currency, hide),
                style = MaterialTheme.typography.headlineMedium.tabular(),
                fontWeight = FontWeight.SemiBold,
            )
            if (summary.change24hValue != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        signedMoney(summary.change24hValue, currency, hide),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        color = changeColor(summary.change24hValue),
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(8.dp))
                    ChangeText(summary.change24hPct)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stat_change_24h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            val anyPriced = summary.holdings.any { it.value != null }
            if (summary.totalCost != null && anyPriced) {
                Spacer(Modifier.height(16.dp))
                Row {
                    Column(Modifier.weight(1f)) {
                        SmallLabel(stringResource(R.string.portfolio_invested))
                        Text(money(summary.totalCost, currency, hide), style = MaterialTheme.typography.bodyLarge.tabular(), fontWeight = FontWeight.Medium)
                    }
                    Column(Modifier.weight(1f)) {
                        SmallLabel(stringResource(R.string.portfolio_gain))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                signedMoney(summary.totalPnl, currency, hide),
                                style = MaterialTheme.typography.bodyLarge.tabular(),
                                color = changeColor(summary.totalPnl),
                                fontWeight = FontWeight.Medium,
                            )
                            if (summary.totalPnlPct != null) {
                                Spacer(Modifier.width(6.dp))
                                ChangeText(summary.totalPnlPct, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            } else if (anyPriced) {
                Spacer(Modifier.height(12.dp))
                Note(
                    if (state.otherCostCurrencies.isNotEmpty()) {
                        stringResource(R.string.portfolio_gain_other_currency, currency.name, state.otherCostCurrencies.joinToString(", ") { it.name })
                    } else {
                        stringResource(R.string.portfolio_gain_missing_price)
                    },
                )
            }
            if (summary.unpricedCount > 0) {
                Spacer(Modifier.height(8.dp))
                Note(pluralStringResource(R.plurals.portfolio_unpriced, summary.unpricedCount, summary.unpricedCount))
            }
            if (anyPriced && summary.totalValue > 0) {
                Spacer(Modifier.height(16.dp))
                AllocationBar(summary.holdings)
            }
        }
    }
}

@Composable
private fun SmallLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Note(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(AppIcons.Info, contentDescription = null, modifier = Modifier.size(16.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private data class Segment(val label: String, val pct: Double, val color: Color)

@Composable
fun allocationPercent(pct: Double): String = allocationPercent(pct, currentLocale())

fun allocationPercent(pct: Double, locale: java.util.Locale): String =
    if (pct < 1) "<1%" else Formatters.plain(pct, 0, locale) + "%"

/** Stacked bar of the five largest holdings plus "others", with a legend. */
@Composable
private fun AllocationBar(holdings: List<Holding>) {
    val priced = holdings.filter { (it.allocationPct ?: 0.0) > 0.0 }
    val shown = priced.take(if (priced.size > AllocationColors.size) AllocationColors.size - 1 else AllocationColors.size)
    val rest = priced.drop(shown.size).sumOf { it.allocationPct!! }
    val others = stringResource(R.string.portfolio_others)
    val segments = shown.mapIndexed { i, h -> Segment(h.symbol, h.allocationPct!!, AllocationColors[i]) } +
        listOfNotNull(if (rest > 0) Segment(others, rest, MaterialTheme.colorScheme.outline) else null)
    val locale = currentLocale()
    val description = stringResource(
        R.string.a11y_allocation,
        segments.joinToString(", ") { "${it.label} ${allocationPercent(it.pct, locale)}" },
    )
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        Row(
            Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            segments.forEach { s ->
                Box(Modifier.weight(s.pct.toFloat().coerceAtLeast(0.5f)).fillMaxHeight().background(s.color))
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            segments.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(s.color))
                    Spacer(Modifier.width(4.dp))
                    Text("${s.label} ${allocationPercent(s.pct)}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(h: Holding, state: PortfolioUiState, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinIcon(h.imageUrl, h.symbol)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(coinAmount(h.quantity, h.symbol, state.hideAmounts), h.allocationPct?.let { allocationPercent(it) })
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                money(h.value, state.currency, state.hideAmounts),
                style = MaterialTheme.typography.bodyLarge.tabular(),
                fontWeight = FontWeight.Medium,
            )
            if (h.pnlPct != null) {
                ChangeText(h.pnlPct, style = MaterialTheme.typography.bodySmall)
            } else {
                Text(Formatters.PLACEHOLDER, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyPortfolio(onAdd: () -> Unit, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(AppIcons.Portfolio, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.portfolio_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.portfolio_empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onAdd) {
            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.portfolio_add))
        }
        TextButton(onClick = onRestore) { Text(stringResource(R.string.portfolio_restore)) }
    }
}
