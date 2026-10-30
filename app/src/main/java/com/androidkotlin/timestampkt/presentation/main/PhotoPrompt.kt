package com.androidkotlin.timestampkt.presentation.main

import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.model.PhotoPromptSchedule
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import java.util.Calendar

internal data class PhotoPrompt(val type: PhotoType, val record: TimeRecord?)

internal fun photoPromptFor(now: Calendar, records: List<TimeRecord>, schedule: PhotoPromptSchedule = PhotoPromptSchedule()): PhotoPrompt? {
    if (!schedule.isValid()) return null
    val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
    val type = when (minutes) {
        in 0 until 1440 -> when {
            schedule.arrival.contains(minutes) -> PhotoType.ARRIVAL
            schedule.departure.contains(minutes) -> PhotoType.DEPARTURE
            else -> return null
        }
        else -> return null
    }
    val startOfDay = (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (type == PhotoType.DEPARTURE && schedule.departure.crossesMidnight && minutes < schedule.departure.end) {
        startOfDay.add(Calendar.DAY_OF_MONTH, -1)
    }
    val endOfDay = (startOfDay.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
    val record = records.filter { it.timestamp >= startOfDay.timeInMillis && it.timestamp < endOfDay.timeInMillis }
        .maxByOrNull { it.timestamp }
    val photo = record?.let(type::reference)
    return if (photo == null || photo == EXPIRED_PHOTO) PhotoPrompt(type, record) else null
}
