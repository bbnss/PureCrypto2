package com.bbnss.purecrypto2.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.ui.icons.AppIcons
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/** Coins to pick from: the top of the market list, or search results once the user types. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
fun AppContainer.coinChoices(query: Flow<String>): Flow<List<SearchResult>> =
    query.map { it.trim() }.distinctUntilChanged().debounce(300).mapLatest { q ->
        val currency = settings.settings.first().currency
        if (q.isEmpty()) {
            market.observeTopList(currency).first().take(50)
                .map { SearchResult(it.coin.id, it.coin.symbol, it.coin.name, it.coin.imageUrl, it.coin.rank) }
        } else {
            attempt { market.search(currency, q) }.orEmpty()
        }
    }

/** Search field plus the list of coins to choose from. */
@Composable
fun CoinPicker(
    query: String,
    results: List<SearchResult>,
    onQuery: (String) -> Unit,
    onChoose: (SearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            label = { Text(stringResource(R.string.tx_choose_coin)) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(results, key = { it.id }) { r ->
                ListItem(
                    headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(listOfNotNull(r.symbol, r.rank?.takeIf { it > 0 }?.let { "#$it" }).joinToString(" · ")) },
                    leadingContent = { CoinIcon(r.thumbUrl, r.symbol) },
                    modifier = Modifier.clickable { onChoose(r) },
                )
            }
            if (results.isEmpty() && query.trim().length >= 2) {
                item {
                    Text(stringResource(R.string.search_no_results), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}
