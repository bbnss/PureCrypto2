package com.bbnss.purecrypto2.ui.alerts

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.domain.alerts.Alert
import com.bbnss.purecrypto2.domain.alerts.AlertType
import com.bbnss.purecrypto2.domain.model.MarketCoin
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.notify.AlertTexts
import com.bbnss.purecrypto2.notify.Notifier
import com.bbnss.purecrypto2.ui.common.CoinIcon
import com.bbnss.purecrypto2.ui.common.LocalNotificationAccess
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.common.openBatterySettings
import com.bbnss.purecrypto2.ui.icons.AppIcons
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(
    onCreate: () -> Unit,
    onEdit: (Alert) -> Unit,
    vm: AlertsViewModel = viewModel(factory = AlertsViewModel.Factory),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.autoRefresh() }
    }
    val notifications = LocalNotificationAccess.current

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_alerts)) }) },
        floatingActionButton = {
            if (state.rows.isNotEmpty()) {
                ExtendedFloatingActionButton(onClick = onCreate) {
                    Icon(AppIcons.AddAlert, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.alerts_fab))
                }
            }
        },
    ) { padding ->
        when {
            !state.loaded -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.rows.isEmpty() -> EmptyAlerts(onCreate, Modifier.padding(padding))
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                if (state.anyEnabled && !notifications.allowed(Notifier.CHANNEL_ALERTS)) {
                    item { NotificationsOffCard(onTurnOn = notifications::turnOn) }
                }
                items(state.rows, key = { it.alert.id }) { row ->
                    AlertItem(
                        row = row,
                        onClick = { onEdit(row.alert) },
                        onToggle = { enabled ->
                            vm.setEnabled(row.alert, enabled)
                            if (enabled) notifications.request()
                        },
                    )
                }
                item { ScheduleNote(state.checkIntervalMin) }
            }
        }
    }
}

@Composable
private fun AlertItem(row: AlertRow, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    val alert = row.alert
    val resources = LocalResources.current
    val locale = currentLocale()
    val condition = AlertTexts.condition(resources, alert)
    val mode = stringResource(if (alert.repeating) R.string.alert_repeating else R.string.alert_once)
    val status = when {
        // A one-shot alert that already fired: say when, so the user knows why it's off.
        !alert.enabled && alert.lastTriggeredAt != null -> stringResource(
            R.string.alert_triggered,
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(alert.lastTriggeredAt)),
        )
        row.quote != null -> stringResource(R.string.alert_now, nowText(alert.type, row.quote, alert.currency, locale))
        else -> null
    }
    val switchLabel = stringResource(R.string.a11y_alert_switch, "${alert.name}, $condition")
    ListItem(
        headlineContent = { Text(alert.name) },
        supportingContent = {
            Column {
                Text("$condition · $mode")
                if (status != null) Text(status, style = MaterialTheme.typography.bodySmall)
            }
        },
        leadingContent = { CoinIcon(row.quote?.imageUrl, alert.symbol) },
        trailingContent = {
            Switch(
                checked = alert.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = switchLabel },
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** The value an alert of [type] watches, right now. */
internal fun nowText(type: AlertType, quote: MarketCoin, currency: QuoteCurrency, locale: Locale): String = when (type) {
    AlertType.PRICE_ABOVE, AlertType.PRICE_BELOW -> Formatters.price(quote.price, currency, locale)
    AlertType.CHANGE_1H -> Formatters.percent(quote.change1h, locale)
    AlertType.CHANGE_24H -> Formatters.percent(quote.change24h, locale)
}

@Composable
private fun NotificationsOffCard(onTurnOn: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.Warning, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.alerts_notifications_off), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onTurnOn) { Text(stringResource(R.string.action_turn_on)) }
        }
    }
}

@Composable
private fun ScheduleNote(intervalMin: Int) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            pluralStringResource(R.plurals.alerts_schedule, intervalMin, intervalMin),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { context.openBatterySettings() }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(R.string.action_battery_settings))
        }
    }
}

@Composable
private fun EmptyAlerts(onCreate: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(AppIcons.Alerts, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.alerts_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.alerts_empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onCreate) {
            Icon(AppIcons.AddAlert, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.alerts_add))
        }
    }
}
