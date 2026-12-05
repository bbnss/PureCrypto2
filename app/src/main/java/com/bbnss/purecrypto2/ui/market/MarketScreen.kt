package com.bbnss.purecrypto2.ui.market

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.data.settings.SortField
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.ui.common.ChangeText
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.Sparkline
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.common.rememberNow
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.settings.AppLogo
import com.bbnss.purecrypto2.ui.theme.SpeculaGold
import com.bbnss.purecrypto2.ui.theme.tabular
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketScreen(
    onOpenCoin: (id: String, symbol: String, name: String) -> Unit,
    onManageSources: () -> Unit,
    vm: MarketViewModel = viewModel(factory = MarketViewModel.Factory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.autoRefresh() }
    }
    val now = rememberNow()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    var searching by rememberSaveable { mutableStateOf(false) }
    var showStatus by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val favoriteAdded = stringResource(R.string.favorite_added)
    val favoriteRemoved = stringResource(R.string.favorite_removed)

    // Infinite scroll: load the next 250 coins when the end comes into view.
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, state.canLoadMore) {
        if (nearEnd && state.canLoadMore) vm.loadMore()
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            MarketTopBar(
                searching = searching,
                query = state.query,
                currency = state.currency,
                onQuery = vm::setQuery,
                onSearch = { searching = true },
                onCloseSearch = { searching = false; vm.setQuery("") },
                onCurrency = vm::setCurrency,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = vm::refresh,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp), modifier = Modifier.fillMaxSize()) {
                item(key = "status", contentType = "status") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DataStatusChip(state.status, now, onClick = { showStatus = true })
                        Spacer(Modifier.weight(1f))
                        if (state.totalCount > 0) {
                            Text(
                                pluralStringResource(R.plurals.market_count, state.totalCount, state.totalCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item(key = "banner", contentType = "banner") {
                    DataBanner(state.status, now, onDetails = { showStatus = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                if (state.showMood && !searching && state.query.isEmpty()) {
                    item(key = "mood", contentType = "mood") {
                        MoodCard(
                            state.mood,
                            expanded = state.moodExpanded,
                            onToggle = vm::toggleMood,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                item(key = "controls", contentType = "controls") {
                    ListControls(state.filter, state.sortField, state.sortAscending, vm::setFilter, vm::setSort)
                }
                items(state.coins, key = { it.id }, contentType = { "coin" }) { coin ->
                    CoinRow(
                        coin = coin,
                        currency = state.currency,
                        isFavorite = coin.id in state.favorites,
                        onClick = { onOpenCoin(coin.id, coin.symbol, coin.name) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val wasFavorite = coin.id in state.favorites
                            vm.toggleFavorite(coin)
                            scope.launch {
                                snackbar.currentSnackbarData?.dismiss()
                                snackbar.showSnackbar((if (wasFavorite) favoriteRemoved else favoriteAdded).format(coin.name))
                            }
                        },
                    )
                }
                if (state.loadingMore) {
                    item(key = "more", contentType = "progress") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
                if (state.otherResults.isNotEmpty()) {
                    item(key = "others", contentType = "header") {
                        Text(
                            stringResource(R.string.search_other_results),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(state.otherResults, key = { "s-" + it.id }, contentType = { "result" }) { result ->
                        SearchResultRow(result, onClick = { onOpenCoin(result.id, result.symbol, result.name) })
                    }
                }
                if (state.loaded && state.coins.isEmpty() && state.otherResults.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        EmptyState(
                            filter = state.filter,
                            hasQuery = state.query.isNotBlank(),
                            noData = state.totalCount == 0,
                            loading = state.status.fetchedAt == null && !state.status.allSourcesFailed,
                            onRetry = vm::refresh,
                            onDetails = { showStatus = true },
                        )
                    }
                }
            }
        }
    }

    if (showStatus) {
        DataStatusSheet(
            status = state.status,
            health = state.health,
            disabled = state.disabledProviders,
            now = now,
            onDismiss = { showStatus = false },
            onRefresh = vm::refresh,
            onManageSources = onManageSources,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarketTopBar(
    searching: Boolean,
    query: String,
    currency: QuoteCurrency,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onCurrency: (QuoteCurrency) -> Unit,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
    var currencyMenu by remember { mutableStateOf(false) }
    TopAppBar(
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            if (searching) {
                IconButton(onClick = onCloseSearch) { Icon(AppIcons.Back, contentDescription = stringResource(R.string.a11y_close_search)) }
            }
        },
        title = {
            if (searching) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQuery("") }) { Icon(AppIcons.Close, contentDescription = stringResource(R.string.a11y_clear)) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppLogo(Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.app_name), fontWeight = FontWeight.SemiBold)
                }
            }
        },
        actions = {
            if (!searching) {
                IconButton(onClick = onSearch) { Icon(AppIcons.Search, contentDescription = stringResource(R.string.a11y_search)) }
            }
            Box {
                TextButton(onClick = { currencyMenu = true }) {
                    Text(currency.name, style = MaterialTheme.typography.labelLarge)
                    Icon(AppIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                    QuoteCurrency.entries.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(currencyLabel(c)) },
                            onClick = { currencyMenu = false; onCurrency(c) },
                            trailingIcon = { if (c == currency) Icon(AppIcons.Check, contentDescription = null) },
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun currencyLabel(c: QuoteCurrency): String = when (c) {
    QuoteCurrency.BTC -> stringResource(R.string.currency_btc)
    QuoteCurrency.SATS -> stringResource(R.string.currency_sats)
    else -> "${c.name} · ${java.util.Currency.getInstance(c.isoCode).getDisplayName(currentLocale())}"
}

@Composable
private fun ListControls(
    filter: MarketFilter,
    sortField: SortField,
    ascending: Boolean,
    onFilter: (MarketFilter) -> Unit,
    onSort: (SortField) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(selected = filter == MarketFilter.ALL, onClick = { onFilter(MarketFilter.ALL) }, label = { Text(stringResource(R.string.filter_all)) })
        FilterChip(
            selected = filter == MarketFilter.FAVORITES,
            onClick = { onFilter(MarketFilter.FAVORITES) },
            label = { Text(stringResource(R.string.filter_favorites)) },
            leadingIcon = { Icon(AppIcons.Star, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
        Spacer(Modifier.weight(1f))
        Box {
            TextButton(onClick = { menu = true }) {
                Icon(AppIcons.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    sortLabel(sortField) + if (ascending) " ↑" else " ↓",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 11.dp.toSp() }, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                SortField.entries.forEach { field ->
                    DropdownMenuItem(
                        text = { Text(sortLabel(field)) },
                        onClick = { menu = false; onSort(field) },
                        trailingIcon = { if (field == sortField) Text(if (ascending) "↑" else "↓") },
                    )
                }
            }
        }
    }
}

@Composable
private fun sortLabel(field: SortField): String = stringResource(
    when (field) {
        SortField.RANK -> R.string.sort_rank
        SortField.CHANGE_1H -> R.string.sort_1h
        SortField.CHANGE_24H -> R.string.sort_24h
        SortField.CHANGE_7D -> R.string.sort_7d
        SortField.NAME -> R.string.sort_name
    },
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoinRow(coin: MarketCoin, currency: QuoteCurrency, isFavorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val locale = currentLocale()
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                role = Role.Button,
                onLongClickLabel = stringResource(if (isFavorite) R.string.a11y_unfavorite else R.string.a11y_favorite),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinIcon(coin.imageUrl, coin.symbol)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    coin.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isFavorite) {
                    Spacer(Modifier.width(4.dp))
                    Icon(AppIcons.Star, contentDescription = stringResource(R.string.a11y_is_favorite), tint = SpeculaGold, modifier = Modifier.size(14.dp))
                }
            }
            Text(
                listOfNotNull(coin.rank?.takeIf { it > 0 }?.let { "#$it" }, coin.symbol).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        // With large text the sparkline gives its room to the price, which shrinks rather than being cut.
        val largeText = LocalDensity.current.fontScale > LARGE_TEXT_SCALE
        if (!largeText) {
            Sparkline(coin.sparkline7d.orEmpty(), Modifier.width(64.dp).height(28.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(if (largeText) 168.dp else 112.dp)) {
            val priceStyle = MaterialTheme.typography.bodyLarge.tabular()
            Text(
                Formatters.price(coin.price, currency, locale),
                style = priceStyle,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = with(LocalDensity.current) { 11.dp.toSp() }, maxFontSize = priceStyle.fontSize, stepSize = 0.5.sp),
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
            ChangeText(coin.change24h, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SearchResultRow(result: SearchResult, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinIcon(result.thumbUrl, result.symbol, size = 32.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(result.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(result.rank?.let { "#$it" }, result.symbol).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyState(
    filter: MarketFilter,
    hasQuery: Boolean,
    noData: Boolean,
    loading: Boolean,
    onRetry: () -> Unit,
    onDetails: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            loading -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.market_loading), style = MaterialTheme.typography.bodyMedium)
            }
            hasQuery -> Text(stringResource(R.string.search_no_results), style = MaterialTheme.typography.bodyMedium)
            filter == MarketFilter.FAVORITES -> {
                Icon(AppIcons.StarBorder, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.favorites_empty), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
            noData -> {
                Icon(AppIcons.CloudOff, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.market_no_data), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                    TextButton(onClick = onDetails) { Text(stringResource(R.string.action_details)) }
                }
            }
        }
    }
}

/** Above this font scale the market rows drop the sparkline to keep the price readable. */
private const val LARGE_TEXT_SCALE = 1.3f
