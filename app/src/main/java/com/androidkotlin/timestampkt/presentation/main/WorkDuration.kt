package com.androidkotlin.timestampkt.presentation.main

import java.util.Calendar

internal const val WORK_TARGET_SECONDS = 9 * 3600L

// Compare the seconds visible in the arrival record and the photo watermark.
internal fun workDurationSeconds(arrival: Long, departure: Long?): Long? =
    departure?.let { it / 1000 - arrival / 1000 }?.takeIf { it >= 0 }

internal fun formatDuration(seconds: Long): String = buildList {
    if (seconds >= 3600) add("${seconds / 3600}시간")
    if (seconds / 60 % 60 != 0L) add("${seconds / 60 % 60}분")
    if (seconds % 60 != 0L || seconds == 0L) add("${seconds % 60}초")
}.joinToString(" ")

internal fun parseDepartureTime(day: Calendar, digits: String): Long? {
    if (!digits.matches(Regex("[0-9]{6}"))) return null
    val value = (day.clone() as Calendar).apply {
        isLenient = false
        set(Calendar.HOUR_OF_DAY, digits.take(2).toInt())
        set(Calendar.MINUTE, digits.substring(2, 4).toInt())
        set(Calendar.SECOND, digits.takeLast(2).toInt())
        set(Calendar.MILLISECOND, 0)
    }
    return runCatching { value.timeInMillis }.getOrNull()
}
