package com.bbnss.purecrypto2.ui.market

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.format.Formatters
import com.bbnss.purecrypto2.data.repository.ProviderError
import com.bbnss.purecrypto2.data.repository.ProviderHealth
import com.bbnss.purecrypto2.domain.model.MarketStatus
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.common.relativeTime
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.theme.LocalMarketColors
import java.util.Date

enum class DataHealth { LOADING, OK, WARNING, OFFLINE }

fun MarketStatus.health(now: Long): DataHealth = when {
    fetchedAt == null -> if (allSourcesFailed) DataHealth.OFFLINE else DataHealth.LOADING
    allSourcesFailed -> DataHealth.OFFLINE
    isStale(now) || divergence != null || partial -> DataHealth.WARNING
    else -> DataHealth.OK
}

@Composable
private fun healthColor(health: DataHealth): Color = when (health) {
    DataHealth.OK -> LocalMarketColors.current.up
    DataHealth.WARNING -> MaterialTheme.colorScheme.tertiary
    DataHealth.OFFLINE -> MaterialTheme.colorScheme.error
    DataHealth.LOADING -> MaterialTheme.colorScheme.outline
}

/** "CoinGecko · 1 min ago": always tells where prices come from and how old they are. */
@Composable
fun DataStatusChip(status: MarketStatus, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val health = status.health(now)
    val age = (status.dataTimestamp ?: status.fetchedAt)?.let { relativeTime(it, now) }
    val label = when {
        status.fetchedAt == null && status.allSourcesFailed -> stringResource(R.string.status_no_connection)
        status.fetchedAt == null -> stringResource(R.string.status_loading)
        status.allSourcesFailed -> stringResource(R.string.status_offline_age, age.orEmpty())
        else -> stringResource(R.string.status_source_age, status.source?.displayName.orEmpty(), age.orEmpty())
    }
    AssistChip(
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = {
            Box(Modifier.size(8.dp).clip(CircleShape).background(healthColor(health)))
        },
        colors = AssistChipDefaults.assistChipColors(),
        modifier = modifier,
    )
}

/** Warnings shown above the list; at most one at a time, the most serious first. */
@Composable
fun DataBanner(status: MarketStatus, now: Long, onDetails: () -> Unit, modifier: Modifier = Modifier) {
    val locale = currentLocale()
    val age = (status.dataTimestamp ?: status.fetchedAt)?.let { relativeTime(it, now) }
    val (icon, text, error) = when {
        status.fetchedAt == null -> return
        status.allSourcesFailed -> Triple(AppIcons.CloudOff, stringResource(R.string.banner_offline, age.orEmpty()), true)
        status.isStale(now) -> Triple(AppIcons.Warning, stringResource(R.string.banner_stale, age.orEmpty()), true)
        status.divergence != null -> Triple(
            AppIcons.Warning,
            stringResource(
                R.string.banner_divergence,
                status.source?.displayName.orEmpty(),
                status.divergence.otherSource.displayName,
                Formatters.percent(status.divergence.maxDiffPct, locale, signed = false),
            ),
            false,
        )
        status.partial -> Triple(AppIcons.Info, stringResource(R.string.banner_partial, status.source?.displayName.orEmpty()), false)
        else -> return
    }
    val container = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer
    val content = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onDetails) { Text(stringResource(R.string.action_details)) }
        }
    }
}

/** Full transparency: current source, data age, cross-check result and each provider's state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataStatusSheet(
    status: MarketStatus,
    health: Map<ProviderId, ProviderHealth.State>,
    disabled: Set<ProviderId>,
    now: Long,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onManageSources: () -> Unit,
) {
    val locale = currentLocale()
    val context = LocalContext.current
    val timeFormat = DateFormat.getTimeFormat(context)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.status_title), style = MaterialTheme.typography.titleLarge)
            StatusLine(
                stringResource(R.string.status_current_source),
                status.source?.displayName ?: stringResource(R.string.status_none),
            )
            status.dataTimestamp?.let {
                StatusLine(stringResource(R.string.status_data_time), relativeTime(it, now))
            }
            status.fetchedAt?.let {
                StatusLine(stringResource(R.string.status_downloaded), relativeTime(it, now))
            }
            val crossCheck = when {
                status.divergence != null -> stringResource(
                    R.string.status_crosscheck_diff,
                    Formatters.percent(status.divergence.maxDiffPct, locale, signed = false),
                    status.divergence.otherSource.displayName,
                )
                status.crossCheckedAt != null -> stringResource(R.string.status_crosscheck_ok, relativeTime(status.crossCheckedAt, now))
                else -> stringResource(R.string.status_crosscheck_none)
            }
            StatusLine(stringResource(R.string.status_crosscheck), crossCheck)
            Text(
                stringResource(R.string.status_explainer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text(stringResource(R.string.status_sources), style = MaterialTheme.typography.titleMedium)
            ProviderId.entries.forEach { id ->
                val state = health[id] ?: ProviderHealth.State()
                val (text, color) = when {
                    id in disabled -> stringResource(R.string.provider_disabled) to MaterialTheme.colorScheme.outline
                    state.cooldownUntil > now -> stringResource(
                        R.string.provider_paused,
                        timeFormat.format(Date(state.cooldownUntil)),
                        providerErrorText(state.lastError),
                    ) to MaterialTheme.colorScheme.error
                    state.lastSuccessAt != null -> stringResource(R.string.provider_ok, relativeTime(state.lastSuccessAt, now)) to
                        LocalMarketColors.current.up
                    state.lastError != null -> stringResource(R.string.provider_error, providerErrorText(state.lastError)) to MaterialTheme.colorScheme.error
                    else -> stringResource(R.string.provider_standby) to MaterialTheme.colorScheme.onSurfaceVariant
                }
                ProviderLine(id.displayName, text, color)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onRefresh(); onDismiss() }) {
                    Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_refresh_now))
                }
                TextButton(onClick = { onDismiss(); onManageSources() }) { Text(stringResource(R.string.action_manage_sources)) }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1.4f))
    }
}

@Composable
private fun ProviderLine(name: String, state: String, color: Color, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (icon != null) Icon(icon, contentDescription = null)
    }
}

/** A provider's last failure, in the user's language. */
@Composable
fun providerErrorText(error: ProviderError?): String = when (error) {
    null, ProviderError.Other -> stringResource(R.string.provider_err_other)
    ProviderError.RateLimited -> stringResource(R.string.provider_err_rate_limited)
    is ProviderError.Http -> stringResource(R.string.provider_err_http, error.code)
    ProviderError.InvalidData -> stringResource(R.string.provider_err_invalid)
    ProviderError.Stale -> stringResource(R.string.provider_err_stale)
    ProviderError.Network -> stringResource(R.string.provider_err_network)
    is ProviderError.Disagrees -> stringResource(
        R.string.provider_err_disagrees,
        Formatters.percent(error.diffPercent, currentLocale(), signed = false),
        error.other.displayName,
    )
}
