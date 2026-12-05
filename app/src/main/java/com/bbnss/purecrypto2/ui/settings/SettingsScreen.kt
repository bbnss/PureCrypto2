package com.bbnss.purecrypto2.ui.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.data.settings.ThemeMode
import com.bbnss.purecrypto2.domain.model.QuoteCurrency
import com.bbnss.purecrypto2.notify.Notifier
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.LocalNotificationAccess
import com.bbnss.purecrypto2.ui.common.currentLocale
import com.bbnss.purecrypto2.ui.icons.AppIcons
import com.bbnss.purecrypto2.ui.market.currencyLabel
import com.bbnss.purecrypto2.widget.WidgetKind
import com.bbnss.purecrypto2.widget.Widgets
import java.text.DateFormat
import java.util.Calendar

private enum class SettingsDialog { CURRENCY, THEME, REFRESH, BRIEFING_TIME, BACKGROUND }

@Composable
fun SettingsScreen(
    onOpenSources: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDebug: (() -> Unit)?,
    vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    val s = settings ?: return
    val notifications = LocalNotificationAccess.current
    val context = LocalContext.current

    AppScaffold(stringResource(R.string.nav_settings)) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            SectionTitle(stringResource(R.string.settings_section_data))
            ClickItem(stringResource(R.string.settings_currency), currencyLabel(s.currency)) { dialog = SettingsDialog.CURRENCY }
            ClickItem(stringResource(R.string.settings_refresh), refreshLabel(s.refreshIntervalSec)) { dialog = SettingsDialog.REFRESH }
            ClickItem(stringResource(R.string.settings_sources), stringResource(R.string.settings_sources_summary), chevron = true, onClick = onOpenSources)
            ClickItem(stringResource(R.string.backup_title), stringResource(R.string.backup_summary), chevron = true, onClick = onOpenBackup)

            SectionTitle(stringResource(R.string.settings_section_notifications))
            if (s.briefingEnabled && !notifications.allowed(Notifier.CHANNEL_BRIEFING)) {
                WarningItem(stringResource(R.string.settings_notifications_off), stringResource(R.string.settings_notifications_off_summary), notifications::turnOn)
            }
            SwitchItem(
                stringResource(R.string.settings_briefing),
                if (s.briefingEnabled) stringResource(R.string.settings_briefing_summary, timeLabel(s.briefingMinutes)) else stringResource(R.string.settings_briefing_off),
                s.briefingEnabled,
                { enabled ->
                    vm.setBriefing(enabled, s.briefingMinutes)
                    if (enabled) notifications.request()
                },
            )
            if (s.briefingEnabled) {
                ClickItem(stringResource(R.string.settings_briefing_time), timeLabel(s.briefingMinutes)) { dialog = SettingsDialog.BRIEFING_TIME }
            }
            ClickItem(stringResource(R.string.settings_background), stringResource(R.string.settings_background_summary, s.backgroundIntervalMin)) { dialog = SettingsDialog.BACKGROUND }

            if (Widgets.canPin(context)) {
                SectionTitle(stringResource(R.string.settings_section_widgets))
                WidgetKind.entries.forEach { kind ->
                    AddItem(widgetLabel(kind), widgetDescription(kind)) { Widgets.requestPin(context, kind) }
                }
            }

            SectionTitle(stringResource(R.string.settings_section_look))
            ClickItem(stringResource(R.string.settings_theme), themeLabel(s.themeMode)) { dialog = SettingsDialog.THEME }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SwitchItem(stringResource(R.string.settings_dynamic_color), stringResource(R.string.settings_dynamic_color_summary), s.dynamicColor, vm::setDynamicColor)
            }
            SwitchItem(stringResource(R.string.settings_show_mood), stringResource(R.string.settings_show_mood_summary), s.showMood, vm::setShowMood)

            SectionTitle(stringResource(R.string.settings_section_info))
            ClickItem(stringResource(R.string.about_title, stringResource(R.string.app_name)), stringResource(R.string.about_summary), chevron = true, onClick = onOpenAbout)
            if (onOpenDebug != null) {
                ClickItem(stringResource(R.string.debug_title), stringResource(R.string.debug_summary), chevron = true, onClick = onOpenDebug)
            }
        }
    }

    when (dialog) {
        SettingsDialog.CURRENCY -> ChoiceDialog(
            title = stringResource(R.string.settings_currency),
            options = QuoteCurrency.entries,
            selected = s.currency,
            label = { currencyLabel(it) },
            onSelect = { vm.setCurrency(it); dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.THEME -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries,
            selected = s.themeMode,
            label = { themeLabel(it) },
            onSelect = { vm.setThemeMode(it); dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.REFRESH -> ChoiceDialog(
            title = stringResource(R.string.settings_refresh),
            options = SettingsViewModel.REFRESH_OPTIONS,
            selected = s.refreshIntervalSec,
            label = { refreshLabel(it) },
            onSelect = { vm.setRefreshInterval(it); dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.BACKGROUND -> ChoiceDialog(
            title = stringResource(R.string.settings_background),
            options = SettingsViewModel.BACKGROUND_OPTIONS,
            selected = s.backgroundIntervalMin,
            label = { backgroundLabel(it) },
            onSelect = { vm.setBackgroundInterval(it); dialog = null },
            onDismiss = { dialog = null },
        )
        SettingsDialog.BRIEFING_TIME -> TimeDialog(
            title = stringResource(R.string.settings_briefing_time),
            minutes = s.briefingMinutes,
            onConfirm = { vm.setBriefing(true, it); dialog = null },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

@Composable
private fun backgroundLabel(minutes: Int) = stringResource(R.string.background_every_min, minutes)

/** "08:00" or "8:00 AM", following the app language. */
@Composable
private fun timeLabel(minutesOfDay: Int): String {
    val locale = currentLocale()
    val calendar = Calendar.getInstance().apply {
        clear()
        set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
        set(Calendar.MINUTE, minutesOfDay % 60)
    }
    return DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(calendar.time)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, minutes: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state = rememberTimePickerState(
        initialHour = minutes / 60,
        initialMinute = minutes % 60,
        is24Hour = android.text.format.DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun widgetLabel(kind: WidgetKind) = stringResource(
    when (kind) {
        WidgetKind.COIN -> R.string.widget_coin_label
        WidgetKind.WATCHLIST -> R.string.widget_watchlist_label
        WidgetKind.PORTFOLIO -> R.string.widget_portfolio_label
    },
)

@Composable
private fun widgetDescription(kind: WidgetKind) = stringResource(
    when (kind) {
        WidgetKind.COIN -> R.string.widget_coin_description
        WidgetKind.WATCHLIST -> R.string.widget_watchlist_description
        WidgetKind.PORTFOLIO -> R.string.widget_portfolio_description
    },
)

@Composable
private fun AddItem(title: String, summary: String, onClick: () -> Unit) {
    val action = stringResource(R.string.widget_add)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(AppIcons.Add, contentDescription = null) },
        modifier = Modifier.clickable(onClickLabel = action, onClick = onClick),
    )
}

@Composable
private fun WarningItem(title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        leadingContent = { Icon(AppIcons.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun themeLabel(mode: ThemeMode) = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    },
)

@Composable
private fun refreshLabel(seconds: Int) = stringResource(R.string.refresh_every_min, seconds / 60)

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
fun ClickItem(title: String, summary: String?, chevron: Boolean = false, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = if (chevron) ({ Icon(AppIcons.ChevronRight, contentDescription = null) }) else null,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun SwitchItem(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.selectable(selected = checked, enabled = enabled, role = Role.Switch, onClick = { onChange(!checked) }),
    )
}

@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
