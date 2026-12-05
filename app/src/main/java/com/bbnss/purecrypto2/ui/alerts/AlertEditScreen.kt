package com.bbnss.purecrypto2.ui.alerts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.CoinPicker
import com.bbnss.purecrypto2.ui.common.CurrencyButton
import com.bbnss.purecrypto2.ui.common.LocalNotificationAccess
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.settings.SwitchItem

@Composable
fun AlertEditScreen(onDone: () -> Unit, vm: AlertEditViewModel = viewModel(factory = AlertEditViewModel.Factory)) {
    val state by vm.state.collectAsStateWithLifecycle()
    val form = state.form
    val notifications = LocalNotificationAccess.current
    LaunchedEffect(form.done) { if (form.done) onDone() }
    var confirmDelete by remember { mutableStateOf(false) }

    AppScaffold(
        title = stringResource(if (form.editing != null) R.string.alert_edit else R.string.alert_new),
        onBack = onDone,
        actions = {
            if (form.editing != null) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete))
                }
            }
            if (form.coin != null) {
                // Ask for notifications right when they become useful.
                TextButton(onClick = { if (vm.save()) notifications.request() }) { Text(stringResource(R.string.action_save)) }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding).fillMaxSize().imePadding()
        when {
            !form.loaded -> Unit
            form.coin == null -> CoinPicker(state.query, state.results, vm::setQuery, vm::chooseCoin, modifier)
            else -> AlertForm(state, vm, modifier)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.alert_delete_title)) },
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
private fun AlertForm(state: AlertEditState, vm: AlertEditViewModel, modifier: Modifier) {
    val form = state.form
    val coin = form.coin ?: return
    val locale = currentLocale()
    Column(
        modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            CoinIcon(coin.imageUrl, coin.symbol)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(coin.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(coin.symbol, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (form.editing == null) {
                TextButton(onClick = vm::clearCoin) { Text(stringResource(R.string.tx_change_coin)) }
            }
        }

        Column(Modifier.selectableGroup().padding(horizontal = 8.dp)) {
            AlertType.entries.forEach { type ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = type == form.type, role = Role.RadioButton, onClick = { vm.setType(type) })
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = type == form.type, onClick = null)
                    Text(typeLabel(type), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }

        val error = form.showErrors && state.thresholdError
        val hint = when {
            error -> stringResource(R.string.alert_error_threshold)
            state.alreadyMet -> stringResource(R.string.alert_already_met)
            state.quote != null -> stringResource(R.string.alert_now, nowText(form.type, state.quote, form.currency, locale))
            else -> null
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                value = form.threshold,
                onValueChange = vm::setThreshold,
                label = { Text(stringResource(if (form.type.isPrice) R.string.alert_threshold_price else R.string.alert_threshold_change)) },
                suffix = if (form.type.isPrice) null else ({ Text("%") }),
                isError = error,
                supportingText = hint?.let { { Text(it, color = if (state.alreadyMet && !error) MaterialTheme.colorScheme.tertiary else Color.Unspecified) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                modifier = Modifier.weight(1f),
            )
            if (form.type.isPrice) {
                Spacer(Modifier.width(8.dp))
                CurrencyButton(form.currency, vm::setCurrency, Modifier.padding(top = 8.dp))
            }
        }

        SwitchItem(
            stringResource(R.string.alert_repeat),
            stringResource(R.string.alert_repeat_summary),
            form.repeating,
            vm::setRepeating,
        )
    }
}

@Composable
private fun typeLabel(type: AlertType) = stringResource(
    when (type) {
        AlertType.PRICE_ABOVE -> R.string.alert_type_above
        AlertType.PRICE_BELOW -> R.string.alert_type_below
        AlertType.CHANGE_1H -> R.string.alert_type_1h
        AlertType.CHANGE_24H -> R.string.alert_type_24h
    },
)
