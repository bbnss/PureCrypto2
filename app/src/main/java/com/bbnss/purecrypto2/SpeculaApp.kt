package com.bbnss.purecrypto2

import android.app.Application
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
import kotlinx.coroutines.launch

class SpeculaApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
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
