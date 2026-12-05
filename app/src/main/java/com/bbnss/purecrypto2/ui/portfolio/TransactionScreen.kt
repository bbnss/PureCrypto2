package com.bbnss.purecrypto2.ui.portfolio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.core.time.LocalDates
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.domain.portfolio.TxType
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.market.currencyLabel
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun TransactionScreen(onDone: () -> Unit, vm: TransactionViewModel = viewModel(factory = TransactionViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val form = state.form
    LaunchedEffect(form.done) { if (form.done) onDone() }
    var confirmDelete by remember { mutableStateOf(false) }

    AppScaffold(
        title = stringResource(if (form.editingId != 0L) R.string.tx_edit else R.string.tx_new),
        onBack = onDone,
        actions = {
            if (form.editingId != 0L) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
            // In the top bar so it stays reachable while the keyboard is open.
            if (form.coin != null) {
                TextButton(onClick = vm::save) { Text(stringResource(R.string.action_save)) }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding).fillMaxSize().imePadding()
        when {
            !form.loaded -> Unit
            form.coin == null -> CoinPicker(state, vm, modifier)
            else -> TransactionForm(state, vm, modifier)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.tx_delete_title)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun CoinPicker(state: TxUiState, vm: TransactionViewModel, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(modifier) {
        OutlinedTextField(
            value = state.query,
            onValueChange = vm::setQuery,
            label = { Text(stringResource(R.string.tx_choose_coin)) },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(16.dp).focusRequester(focus),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(state.results, key = { it.id }) { r ->
                ListItem(
                    headlineContent = { Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(listOfNotNull(r.symbol, r.rank?.takeIf { it > 0 }?.let { "#$it" }).joinToString(" · ")) },
                    leadingContent = { CoinIcon(r.thumbUrl, r.symbol) },
                    modifier = Modifier.clickable { vm.chooseCoin(r) },
                )
            }
            if (state.results.isEmpty() && state.query.trim().length >= 2) {
                item {
                    Text(
                        stringResource(R.string.search_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionForm(state: TxUiState, vm: TransactionViewModel, modifier: Modifier) {
    val form = state.form
    val coin = form.coin ?: return
    val errors = state.errors
    val locale = currentLocale()
    var picking by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoinIcon(coin.imageUrl, coin.symbol, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(coin.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(coin.symbol, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (form.editingId == 0L) {
                TextButton(onClick = vm::clearCoin) { Text(stringResource(R.string.tx_change_coin)) }
            }
        }

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TxType.entries.forEachIndexed { i, type ->
                SegmentedButton(
                    selected = form.type == type,
                    onClick = { vm.setType(type) },
                    shape = SegmentedButtonDefaults.itemShape(i, TxType.entries.size),
                    label = { Text(stringResource(if (type == TxType.BUY) R.string.tx_buy else R.string.tx_sell)) },
                )
            }
        }

        val quantityError = when {
            errors.sellExceeds != null && form.quantity.isNotBlank() ->
                stringResource(R.string.tx_error_sell, "${Formatters.quantity(errors.sellExceeds, locale)} ${coin.symbol}")
            form.showErrors && errors.quantity -> stringResource(R.string.tx_error_quantity)
            else -> null
        }
        OutlinedTextField(
            value = form.quantity,
            onValueChange = vm::setQuantity,
            label = { Text(stringResource(R.string.tx_quantity)) },
            suffix = { Text(coin.symbol) },
            isError = quantityError != null,
            supportingText = quantityError?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.Top) {
            val priceError = form.showErrors && errors.price
            OutlinedTextField(
                value = form.price,
                onValueChange = vm::setPrice,
                label = { Text(stringResource(R.string.tx_price, coin.symbol)) },
                isError = priceError,
                supportingText = { Text(priceHint(state, priceError)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            CurrencyButton(form.currency, vm::setCurrency, Modifier.padding(top = 8.dp))
        }

        state.total?.let { total ->
            Text(
                stringResource(R.string.tx_total, Formatters.price(total, form.currency, locale)),
                style = MaterialTheme.typography.bodyLarge,
            )
        }

        val dateLabel = stringResource(R.string.tx_date)
        val dateText = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(form.timestamp))
        Box {
            OutlinedTextField(
                value = dateText,
                onValueChange = {},
                readOnly = true,
                label = { Text(dateLabel) },
                trailingIcon = { Icon(AppIcons.ExpandMore, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            )
            // A read-only field doesn't report clicks: a clickable layer on top opens the picker
            // and tells screen readers what it is.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(role = Role.Button) { picking = true }
                    .semantics { contentDescription = "$dateLabel: $dateText" },
            )
        }

        OutlinedTextField(
            value = form.note,
            onValueChange = vm::setNote,
            label = { Text(stringResource(R.string.tx_note)) },
            maxLines = 3,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.save() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (picking) {
        val today = remember { LocalDates.toPickerDay(System.currentTimeMillis()) }
        val thisYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = LocalDates.toPickerDay(form.timestamp),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
                override fun isSelectableYear(year: Int) = year <= thisYear
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { vm.setTimestamp(LocalDates.fromPickerDay(it, System.currentTimeMillis())) }
                    picking = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(pickerState)
        }
    }
}

/** Error, or where the pre-filled price comes from while the user hasn't typed one. */
@Composable
private fun priceHint(state: TxUiState, error: Boolean): String {
    val form = state.form
    if (error) return stringResource(R.string.tx_error_price)
    if (form.priceTouched || form.editingId != 0L) return stringResource(R.string.tx_price_hint)
    return when (val s = state.suggestion) {
        PriceSuggestion.Loading -> stringResource(R.string.tx_price_loading)
        PriceSuggestion.Unavailable -> stringResource(R.string.tx_price_unavailable)
        is PriceSuggestion.Historical -> stringResource(
            R.string.tx_price_historical,
            DateFormat.getDateInstance(DateFormat.MEDIUM, currentLocale()).format(Date(s.time)),
            s.source?.displayName ?: "—",
        )
        else -> stringResource(R.string.tx_price_hint)
    }
}

@Composable
private fun CurrencyButton(currency: QuoteCurrency, onChange: (QuoteCurrency) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) {
            Text(currency.name)
            Icon(AppIcons.ExpandMore, contentDescription = stringResource(R.string.tx_currency), modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            QuoteCurrency.entries.forEach { c ->
                DropdownMenuItem(
                    text = { Text(currencyLabel(c)) },
                    onClick = { open = false; onChange(c) },
                    trailingIcon = { if (c == currency) Icon(AppIcons.Check, contentDescription = null) },
                )
            }
        }
    }
}
