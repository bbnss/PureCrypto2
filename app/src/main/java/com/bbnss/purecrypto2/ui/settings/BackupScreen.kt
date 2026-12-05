package com.bbnss.purecrypto2.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import java.text.DateFormat
import java.util.Date

@Composable
fun BackupScreen(onBack: () -> Unit, vm: BackupViewModel = viewModel(factory = BackupViewModel.Factory)) {
    val counts by vm.counts.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val locale = currentLocale()

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            val message = when (event) {
                BackupEvent.EXPORTED -> R.string.backup_exported
                BackupEvent.RESTORED -> R.string.backup_restored
                BackupEvent.INVALID -> R.string.backup_error_invalid
                BackupEvent.NEWER -> R.string.backup_error_newer
                BackupEvent.IO_ERROR -> R.string.backup_error_io
            }
            snackbar.showSnackbar(resources.getString(message))
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.export(uri)
    }
    // Some file managers label .json files as text or binary: accept those too, the parser decides.
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.open(uri)
    }

    AppScaffold(stringResource(R.string.backup_title), onBack = onBack) { padding ->
        Scaffold(
            modifier = Modifier.padding(padding),
            snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        ) { inner ->
            Column(
                Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.backup_intro), style = MaterialTheme.typography.bodyMedium)

                BackupCard(stringResource(R.string.backup_export_title), contentsText(counts.favorites, counts.transactions, counts.alerts)) {
                    Button(onClick = { exportLauncher.launch(vm.suggestedFileName()) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_export_button))
                    }
                }

                BackupCard(stringResource(R.string.backup_restore_title), stringResource(R.string.backup_restore_text)) {
                    OutlinedButton(
                        onClick = { openLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(AppIcons.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_restore_button))
                    }
                }
            }
        }
    }

    pending?.let { file ->
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(file.exportedAt))
        AlertDialog(
            onDismissRequest = vm::cancelRestore,
            title = { Text(stringResource(R.string.backup_confirm_title)) },
            text = {
                Text(stringResource(R.string.backup_confirm_text, date, contentsText(file.favorites.size, file.transactions.size, file.alerts.size)))
            },
            confirmButton = { TextButton(onClick = vm::confirmRestore) { Text(stringResource(R.string.backup_restore_title)) } },
            dismissButton = { TextButton(onClick = vm::cancelRestore) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun contentsText(favorites: Int, transactions: Int, alerts: Int): String = listOf(
    pluralStringResource(R.plurals.backup_favorites, favorites, favorites),
    pluralStringResource(R.plurals.backup_transactions, transactions, transactions),
    pluralStringResource(R.plurals.backup_alerts, alerts, alerts),
).joinToString(" · ")

@Composable
private fun BackupCard(title: String, text: String, action: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            action()
        }
    }
}
