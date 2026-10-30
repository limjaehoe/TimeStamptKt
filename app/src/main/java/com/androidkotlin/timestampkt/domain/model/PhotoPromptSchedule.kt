package com.androidkotlin.timestampkt.domain.model

data class PhotoTimeWindow(val start: Int, val end: Int) {
    fun isValid(): Boolean = start in 0 until 1440 && end in 0 until 1440 && start != end

    fun contains(minute: Int): Boolean = isValid() && minute in 0 until 1440 &&
        if (start < end) minute >= start && minute < end else minute >= start || minute < end

    val crossesMidnight: Boolean get() = isValid() && start > end
}

data class PhotoPromptSchedule(
    val arrival: PhotoTimeWindow = PhotoTimeWindow(360, 540),
    val departure: PhotoTimeWindow = PhotoTimeWindow(960, 1080)
) {
    fun isValid(): Boolean = arrival.isValid() && departure.isValid() &&
        (0 until 1440).none { arrival.contains(it) && departure.contains(it) }
}
