package com.bbnss.purecrypto2.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.domain.model.ProviderId
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.LocalNotificationAccess
import com.bbnss.purecrypto2.work.BackgroundWork

/** Debug builds only: simulate failing or frozen sources to test failover and the warnings. */
@Composable
fun DebugScreen(onBack: () -> Unit, vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)) {
    val failing by vm.debugFlags.failing.collectAsStateWithLifecycle()
    val frozen by vm.debugFlags.frozen.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notifications = LocalNotificationAccess.current
    AppScaffold(stringResource(R.string.debug_title), onBack = onBack) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SectionTitle(stringResource(R.string.debug_failing))
            ProviderId.entries.forEach { id ->
                SwitchItem(id.displayName, null, id in failing, { vm.debugFlags.toggleFailing(id) })
            }
            SectionTitle(stringResource(R.string.debug_frozen))
            ProviderId.entries.forEach { id ->
                SwitchItem(id.displayName, null, id in frozen, { vm.debugFlags.toggleFrozen(id) })
            }
            Text(
                stringResource(R.string.debug_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(16.dp),
            )
            Button(onClick = vm::forceRefresh, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(stringResource(R.string.debug_force_refresh))
            }
            SectionTitle(stringResource(R.string.debug_background))
            Button(
                onClick = { notifications.request(); BackgroundWork.checkAlertsNow(context) },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text(stringResource(R.string.debug_check_alerts)) }
            Button(
                onClick = { notifications.request(); BackgroundWork.sendBriefingNow(context) },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text(stringResource(R.string.debug_send_briefing)) }
        }
    }
}
