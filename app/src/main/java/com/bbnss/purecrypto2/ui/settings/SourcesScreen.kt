package com.bbnss.purecrypto2.ui.settings

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.data.repository.ProviderHealth
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.relativeTime
import com.bbnss.purecrypto2.ui.common.rememberNow
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.market.providerErrorText
import com.bbnss.purecrypto2.ui.theme.LocalMarketColors
import java.util.Date

private const val COINGECKO_API_URL = "https://www.coingecko.com/en/api/pricing"

@Composable
fun SourcesScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val now = rememberNow()
    val s = settings ?: return
    val uri = LocalUriHandler.current

    AppScaffold(stringResource(R.string.settings_sources), onBack = onBack) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.sources_intro), style = MaterialTheme.typography.bodyMedium)
            s.providerOrder.forEachIndexed { index, id ->
                ProviderCard(
                    id = id,
                    position = index,
                    count = s.providerOrder.size,
                    enabled = id !in s.disabledProviders,
                    canDisable = s.disabledProviders.size < ProviderId.entries.size - 1,
                    state = health[id] ?: ProviderHealth.State(),
                    now = now,
                    onEnabled = { vm.setProviderEnabled(id, it) },
                    onMove = { vm.move(id, it) },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.sources_key_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sources_key_explainer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ApiKeyField(s.coinGeckoApiKey, onSave = vm::setCoinGeckoKey)
            TextButton(onClick = { uri.openUri(COINGECKO_API_URL) }) {
                Text(stringResource(R.string.sources_key_get))
                Icon(AppIcons.OpenInNew, contentDescription = null, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun providerDescription(id: ProviderId) = stringResource(
    when (id) {
        ProviderId.COINGECKO -> R.string.provider_desc_coingecko
        ProviderId.COINPAPRIKA -> R.string.provider_desc_coinpaprika
        ProviderId.COINMARKETCAP -> R.string.provider_desc_cmc
        ProviderId.KRAKEN -> R.string.provider_desc_kraken
    },
)

@Composable
private fun ProviderCard(
    id: ProviderId,
    position: Int,
    count: Int,
    enabled: Boolean,
    canDisable: Boolean,
    state: ProviderHealth.State,
    now: Long,
    onEnabled: (Boolean) -> Unit,
    onMove: (Int) -> Unit,
) {
    val timeFormat = DateFormat.getTimeFormat(LocalContext.current)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${position + 1}. ${id.displayName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(providerDescription(id), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val (text, color) = when {
                    !enabled -> stringResource(R.string.provider_disabled) to MaterialTheme.colorScheme.outline
                    state.cooldownUntil > now -> stringResource(R.string.provider_paused, timeFormat.format(Date(state.cooldownUntil)), providerErrorText(state.lastError)) to
                        MaterialTheme.colorScheme.error
                    state.lastSuccessAt != null -> stringResource(R.string.provider_ok, relativeTime(state.lastSuccessAt, now)) to LocalMarketColors.current.up
                    else -> stringResource(R.string.provider_standby) to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(text, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.padding(top = 4.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = enabled, onCheckedChange = onEnabled, enabled = !enabled || canDisable)
                Row {
                    IconButton(onClick = { onMove(-1) }, enabled = position > 0) {
                        Icon(AppIcons.ArrowUp, contentDescription = stringResource(R.string.a11y_move_up, id.displayName))
                    }
                    IconButton(onClick = { onMove(1) }, enabled = position < count - 1) {
                        Icon(AppIcons.ArrowDown, contentDescription = stringResource(R.string.a11y_move_down, id.displayName))
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiKeyField(current: String, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(current) }
    var visible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(current) { text = current }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.trim() },
        label = { Text(stringResource(R.string.sources_key_label)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) AppIcons.VisibilityOff else AppIcons.Visibility,
                    contentDescription = stringResource(if (visible) R.string.a11y_hide_key else R.string.a11y_show_key),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { onSave(text) }, enabled = text != current) { Text(stringResource(R.string.action_save)) }
        if (current.isNotEmpty()) {
            TextButton(onClick = { text = ""; onSave("") }) { Text(stringResource(R.string.action_remove)) }
        }
    }
}
