package com.bbnss.purecrypto2.domain.briefing

import java.util.Calendar
import java.util.TimeZone

object BriefingSchedule {
    /**
     * Next occurrence of [minutesOfDay] (local time in [zone]) strictly after [now].
     * Handles DST because the wall-clock time is set on a Calendar for each candidate day.
     */
    fun nextRun(now: Long, minutesOfDay: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val calendar = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
            set(Calendar.MINUTE, minutesOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now + 60_000) calendar.add(Calendar.DAY_OF_YEAR, 1)
        return calendar.timeInMillis
    }
}
