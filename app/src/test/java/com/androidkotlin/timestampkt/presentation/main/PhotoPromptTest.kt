package com.androidkotlin.timestampkt.presentation.main

import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.model.PhotoPromptSchedule
import com.androidkotlin.timestampkt.domain.model.PhotoTimeWindow
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PhotoPromptTest {
    private fun time(day: Int, hour: Int, minute: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul")).apply {
            clear()
            set(2026, Calendar.MAY, day, hour, minute)
        }

    private fun record(id: String, day: Int, hour: Int, arrival: String? = null, departure: String? = null) =
        TimeRecord(id, time(day, hour).timeInMillis, "", arrival, departure)

    @Test
    fun `only configured time windows prompt`() {
        assertNull(photoPromptFor(time(12, 5, 59), emptyList()))
        assertEquals(PhotoType.ARRIVAL, photoPromptFor(time(12, 6), emptyList())?.type)
        assertEquals(PhotoType.ARRIVAL, photoPromptFor(time(12, 8, 59), emptyList())?.type)
        assertNull(photoPromptFor(time(12, 9), emptyList()))
        assertNull(photoPromptFor(time(12, 15, 59), emptyList()))
        assertEquals(PhotoType.DEPARTURE, photoPromptFor(time(12, 16), emptyList())?.type)
        assertEquals(PhotoType.DEPARTURE, photoPromptFor(time(12, 17, 59), emptyList())?.type)
        assertNull(photoPromptFor(time(12, 18), emptyList()))
    }

    @Test
    fun `selects latest record today and skips existing matching photo`() {
        val older = record("older", 12, 7, arrival = "saved")
        val latest = record("latest", 12, 8, departure = "saved")
        val yesterday = record("yesterday", 11, 23)
        assertEquals(latest, photoPromptFor(time(12, 8, 30), listOf(older, yesterday, latest))?.record)
        assertNull(photoPromptFor(time(12, 16), listOf(older, latest)))
        assertNull(photoPromptFor(time(12, 8, 30), listOf(older)))
    }

    @Test
    fun `expired photo can prompt and missing today returns guidance`() {
        val expired = record("today", 12, 7, arrival = EXPIRED_PHOTO)
        assertEquals(expired, photoPromptFor(time(12, 8), listOf(expired))?.record)
        val prompt = photoPromptFor(time(12, 16), listOf(record("yesterday", 11, 8)))
        assertEquals(PhotoType.DEPARTURE, prompt?.type)
        assertNull(prompt?.record)
    }

    @Test
    fun `custom windows use inclusive start and exclusive end`() {
        val schedule = PhotoPromptSchedule(PhotoTimeWindow(8 * 60 + 30, 10 * 60), PhotoTimeWindow(18 * 60, 20 * 60))
        assertNull(photoPromptFor(time(12, 8, 29), emptyList(), schedule))
        assertEquals(PhotoType.ARRIVAL, photoPromptFor(time(12, 8, 30), emptyList(), schedule)?.type)
        assertNull(photoPromptFor(time(12, 10), emptyList(), schedule))
        assertEquals(PhotoType.DEPARTURE, photoPromptFor(time(12, 18), emptyList(), schedule)?.type)
    }

    @Test
    fun `overnight departure associates previous day's latest record`() {
        val schedule = PhotoPromptSchedule(PhotoTimeWindow(6 * 60, 9 * 60), PhotoTimeWindow(23 * 60, 60))
        val yesterday = record("yesterday", 11, 22)
        val today = record("today", 12, 0)
        assertEquals(yesterday, photoPromptFor(time(12, 0, 30), listOf(today, yesterday), schedule)?.record)
        assertNull(photoPromptFor(time(12, 1), listOf(yesterday), schedule))
        assertEquals(today, photoPromptFor(time(12, 23), listOf(yesterday, today), schedule)?.record)
    }

    @Test
    fun `rejects equal endpoints and overlaps including across midnight`() {
        assertFalse(PhotoPromptSchedule(PhotoTimeWindow(360, 360), PhotoTimeWindow(960, 1080)).isValid())
        assertFalse(PhotoPromptSchedule(PhotoTimeWindow(360, 540), PhotoTimeWindow(480, 600)).isValid())
        assertFalse(PhotoPromptSchedule(PhotoTimeWindow(30, 120), PhotoTimeWindow(1380, 60)).isValid())
        assertTrue(PhotoPromptSchedule(PhotoTimeWindow(60, 120), PhotoTimeWindow(1380, 60)).isValid())
    }
}
