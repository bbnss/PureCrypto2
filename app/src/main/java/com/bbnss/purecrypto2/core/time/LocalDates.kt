package com.bbnss.purecrypto2.core.time

import java.util.Calendar
import java.util.TimeZone

/**
 * Bridges between local timestamps and the UTC-midnight millis that Material's DatePicker uses
 * for a calendar day. Written with Calendar so it works on API 24 (no java.time).
 */
object LocalDates {
    private val UTC = TimeZone.getTimeZone("UTC")

    /** The calendar day of [time] in [zone], as UTC midnight millis (DatePicker's format). */
    fun toPickerDay(time: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val local = Calendar.getInstance(zone).apply { timeInMillis = time }
        return Calendar.getInstance(UTC).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
    }

    /**
     * The local timestamp for a day picked in the DatePicker. Today keeps the current time (so
     * a transaction entered now sorts after earlier ones); other days use noon, away from DST
     * changes and midnight edges.
     */
    fun fromPickerDay(pickerDay: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        if (pickerDay == toPickerDay(now, zone)) return now
        val day = Calendar.getInstance(UTC).apply { timeInMillis = pickerDay }
        return Calendar.getInstance(zone).apply {
            clear()
            set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), 12, 0)
        }.timeInMillis
    }
}
