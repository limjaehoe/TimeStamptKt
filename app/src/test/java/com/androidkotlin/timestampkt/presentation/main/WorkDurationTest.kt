package com.androidkotlin.timestampkt.presentation.main

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class WorkDurationTest {
    private val day = Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul")).apply {
        clear()
        set(2026, Calendar.MAY, 12)
    }
    private fun at(hhmmss: String) = requireNotNull(parseDepartureTime(day, hhmmss))

    @Test fun thresholdUsesVisibleSecondsIncludingLunch() {
        val start = at("080000") + 999
        assertEquals(WORK_TARGET_SECONDS, workDurationSeconds(start, at("170000")))
        assertEquals(WORK_TARGET_SECONDS - 1, workDurationSeconds(start, at("165959")))
        assertEquals("8시간 59분", formatDuration(workDurationSeconds(start, at("165900"))!!))
        assertEquals("1초", formatDuration(WORK_TARGET_SECONDS - workDurationSeconds(start, at("165959"))!!))
        assertEquals(WORK_TARGET_SECONDS + 1, workDurationSeconds(start, at("170001")))
    }

    @Test fun overnightShiftUsesTheSelectedDate() {
        val next = (day.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        assertEquals(WORK_TARGET_SECONDS, workDurationSeconds(at("220000"), parseDepartureTime(next, "070000")))
    }

    @Test fun missingOrInvalidTimeIsNotAShortShift() {
        assertNull(workDurationSeconds(at("080000"), null))
        assertNull(workDurationSeconds(at("080000"), at("075959")))
        for (invalid in listOf("", "1234", "240000", "126000", "165960")) {
            assertNull(parseDepartureTime(day, invalid))
        }
    }
}
