package com.bbnss.purecrypto2

import android.app.Application
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.bbnss.purecrypto2.core.attempt
import com.bbnss.purecrypto2.di.AppContainer
import com.bbnss.purecrypto2.notify.Notifier
import com.bbnss.purecrypto2.widget.Widgets
import com.bbnss.purecrypto2.work.BackgroundWork
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SpeculaApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    private lateinit var lastConfig: Configuration

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        lastConfig = Configuration(resources.configuration)
        Notifier.createChannels(this)
        scheduleBackgroundWork()
    }

    /** Keeps WorkManager in step with the settings: background refresh only while alerts or widgets need it. */
    private fun scheduleBackgroundWork() {
        val c = container
        c.appScope.launch { Widgets.refreshState(this@SpeculaApp) }
        c.appScope.launch {
            combine(c.settings.settings, c.alerts.observeEnabledCount(), c.widgetCount) { s, enabledAlerts, widgets ->
                WorkPlan(enabledAlerts > 0 || widgets > 0, s.backgroundIntervalMin, s.briefingEnabled, s.briefingMinutes)
            }.distinctUntilChanged().collect { plan ->
                attempt {
                    BackgroundWork.syncRefresh(this@SpeculaApp, plan.refresh, plan.intervalMinutes)
                    BackgroundWork.syncBriefing(this@SpeculaApp, plan.briefing, plan.briefingMinutes)
                }
            }
        }
    }

    // Widget text is sized for the font, density and language it was laid out with:
    // when one of them changes, lay the widgets out again.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val changes = lastConfig.diff(newConfig)
        lastConfig = Configuration(newConfig)
        val widgetChanges = ActivityInfo.CONFIG_FONT_SCALE or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_LOCALE
        if (changes and widgetChanges == 0) return
        container.widgetLayoutVersion.update { it + 1 }
        // A widget whose session has ended needs a new one to be laid out again.
        if (container.widgetCount.value > 0) {
            container.appScope.launch { attempt { Widgets.updateAll(this@SpeculaApp) } }
        }
    }

    private data class WorkPlan(val refresh: Boolean, val intervalMinutes: Int, val briefing: Boolean, val briefingMinutes: Int)

    /** Coin icons: shared OkHttp client and a disk cache, so icons work offline once seen. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttp })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coin_icons"))
                    .maxSizeBytes(30L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
}
