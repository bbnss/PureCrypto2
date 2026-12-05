package com.bbnss.purecrypto2.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bbnss.purecrypto2.R
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.domain.model.SearchResult
import com.bbnss.purecrypto2.ui.appViewModelFactory
import com.bbnss.purecrypto2.ui.common.AppScaffold
import com.bbnss.purecrypto2.ui.common.CoinPicker
import com.bbnss.purecrypto2.ui.common.coinChoices
import com.bbnss.purecrypto2.ui.theme.SpeculaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shown when a coin widget is added (or reconfigured): pick the coin it shows. */
class CoinWidgetConfigActivity : ComponentActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Leaving without choosing cancels adding the widget.
        setResult(RESULT_CANCELED, resultIntent())
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val container = appContainer
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings ?: return@setContent
            val vm: CoinChoiceViewModel = viewModel(factory = CoinChoiceViewModel.Factory)
            val query by vm.query.collectAsStateWithLifecycle()
            val results by vm.results.collectAsStateWithLifecycle()
            SpeculaTheme(s.themeMode, s.dynamicColor) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AppScaffold(stringResource(R.string.widget_choose_coin), onBack = ::finish) { padding ->
                        CoinPicker(query, results, vm::setQuery, ::choose, Modifier.padding(padding).fillMaxSize().imePadding())
                    }
                }
            }
        }
    }

    private fun choose(result: SearchResult) {
        val c = appContainer
        val ref = WidgetCoinRef(result.id, result.symbol, result.name, result.thumbUrl)
        lifecycleScope.launch {
            val context = applicationContext
            val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(widgetId)
            updateAppWidgetState(context, glanceId) { CoinWidget.save(it, ref) }
            CoinWidget().update(context, glanceId)
            Widgets.refreshState(context)
            // Get a quote if this coin has none yet, then redraw with it.
            c.appScope.launch {
                attempt { c.market.ensureCoins(c.settings.current().currency, listOf(ref.id)) }
                attempt { CoinWidget().update(context, glanceId) }
            }
            setResult(RESULT_OK, resultIntent())
            finish()
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
}

class CoinChoiceViewModel(c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val results = c.coinChoices(query).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(value: String) {
        query.value = value
    }

    companion object {
        val Factory = appViewModelFactory { CoinChoiceViewModel(it) }
    }
}
