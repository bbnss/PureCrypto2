package com.bbnss.purecrypto2.core.time

import java.util.Calendar
import java.util.TimeZone

/** Injectable time source so freshness logic can be tested. */
fun interface Clock {
    fun now(): Long

    companion object {
        val System = Clock { java.lang.System.currentTimeMillis() }
    }
}

private val ISO = Regex(
    """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?(Z|[+-]\d{2}(?::?\d{2})?)?$"""
)

/**
 * Parses ISO-8601 timestamps such as "2026-12-04T07:54:50.000Z" or "2026-12-04T07:55:08+01:00"
 * to epoch millis; null if invalid. Written without java.time so it works on API 24.
 */
fun parseIsoMillis(value: String?): Long? {
    val match = ISO.matchEntire(value?.trim() ?: return null) ?: return null
    val g = match.groupValues
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(g[1].toInt(), g[2].toInt() - 1, g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].ifEmpty { "0" }.toInt())
    }
    val millis = g[7].takeIf { it.isNotEmpty() }?.padEnd(3, '0')?.take(3)?.toLong() ?: 0L
    val offsetMillis = when (val zone = g[8]) {
        "", "Z" -> 0L
        else -> {
            val sign = if (zone[0] == '-') -1 else 1
            val digits = zone.substring(1).replace(":", "")
            val hours = digits.take(2).toLong()
            val minutes = digits.drop(2).ifEmpty { "0" }.toLong()
            sign * (hours * 60 + minutes) * 60_000
        }
    }
    return calendar.timeInMillis + millis - offsetMillis
}
