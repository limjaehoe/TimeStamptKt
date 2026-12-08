package com.androidkotlin.timestampkt.data.local.entity

import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeRecordPhotoMappingTest {
    @Test
    fun `legacy photo remains arrival photo`() {
        val record = TimeRecordEntity("id", 123L, "note", "old-photo").toDomainModel()

        assertEquals("old-photo", PhotoType.ARRIVAL.reference(record))
        assertNull(PhotoType.DEPARTURE.reference(record))
        assertNull(record.departureAt)
    }

    @Test
    fun `both photos survive entity round trip`() {
        val record = TimeRecord("id", 123L, "note", "arrival-photo", "departure-photo", 456L, true)
        val restored = TimeRecordEntity.fromDomainModel(record).toDomainModel()

        assertEquals(record, restored)
        assertEquals("arrival-photo", PhotoType.ARRIVAL.reference(restored))
        assertEquals("departure-photo", PhotoType.DEPARTURE.reference(restored))
    }
}
