package com.bbnss.purecrypto2.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.bbnss.purecrypto2.domain.briefing.BriefingSchedule
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Schedules the background work; nothing runs unless alerts, widgets or the briefing are on. */
object BackgroundWork {
    private const val REFRESH = "refresh"
    private const val REFRESH_NOW = "refresh-now"
    /** Name used by early v2 builds, before widgets: cancelled so it doesn't run twice. */
    private const val LEGACY_ALERTS = "alert-check"
    private const val BRIEFING = "briefing"
    private const val BRIEFING_NOW = "briefing-now"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun briefingTag(minutes: Int) = "briefing-at-$minutes"

    fun syncRefresh(context: Context, active: Boolean, intervalMinutes: Int) {
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(LEGACY_ALERTS)
        if (!active) {
            work.cancelUniqueWork(REFRESH)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(intervalMinutes.coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
            .setConstraints(online)
            .build()
        // UPDATE keeps the current timing and only applies a changed interval.
        work.enqueueUniquePeriodicWork(REFRESH, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    suspend fun syncBriefing(context: Context, enabled: Boolean, minutes: Int) {
        val work = WorkManager.getInstance(context)
        if (!enabled) {
            work.cancelUniqueWork(BRIEFING)
            return
        }
        // Already planned for this time (possibly the run in progress): leave it alone.
        val pending = work.getWorkInfosForUniqueWorkFlow(BRIEFING).first().filterNot { it.state.isFinished }
        if (pending.any { briefingTag(minutes) in it.tags }) return
        enqueueBriefing(context, minutes, ExistingWorkPolicy.REPLACE)
    }

    /** From the running briefing: queue tomorrow's after this one completes. */
    fun scheduleNextBriefing(context: Context, minutes: Int) =
        enqueueBriefing(context, minutes, ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun enqueueBriefing(context: Context, minutes: Int, policy: ExistingWorkPolicy) {
        val now = System.currentTimeMillis()
        val at = BriefingSchedule.nextRun(now, minutes)
        val request = OneTimeWorkRequestBuilder<BriefingWorker>()
            .setInitialDelay(at - now, TimeUnit.MILLISECONDS)
            .setConstraints(online)
            .setInputData(workDataOf(BriefingWorker.KEY_AT to at))
            .addTag(briefingTag(minutes))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(BRIEFING, policy, request)
    }

    /** Refresh widgets and check alerts right away (widget button, permission just granted, debug). */
    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(online)
            .setInputData(workDataOf(RefreshWorker.KEY_FORCE to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(REFRESH_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** Developer tools: send a briefing now without touching the daily schedule. */
    fun sendBriefingNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<BriefingWorker>()
            .setInputData(workDataOf(BriefingWorker.KEY_TEST to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(BRIEFING_NOW, ExistingWorkPolicy.REPLACE, request)
    }
}
