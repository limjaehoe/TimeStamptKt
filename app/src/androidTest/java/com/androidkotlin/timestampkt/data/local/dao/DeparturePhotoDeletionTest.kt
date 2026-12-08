package com.androidkotlin.timestampkt.data.local.dao

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.androidkotlin.timestampkt.data.local.database.TimeRecordDatabase
import com.androidkotlin.timestampkt.data.local.entity.TimeRecordEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeparturePhotoDeletionTest {
    @Test fun onlyExplicitDepartureRemovalClearsTime() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TimeRecordDatabase::class.java).build()
        try {
            val dao = db.timeRecordDao()
            val record = TimeRecordEntity("id", 1000L, "note", "arrival", "departure", 32401000L, true)
            suspend fun stored() = dao.getAllRecords().first().single()

            dao.insert(record)
            assertEquals(0, dao.replaceDeparturePhoto(record.id, "stale", null))
            assertEquals(record, stored())
            dao.replaceDeparturePhoto(record.id, "departure", null)
            assertEquals(record.copy(departurePhotoUri = null, departureAt = null, departureTimeManual = false), stored())

            dao.insert(record)
            dao.replaceArrivalPhoto(record.id, "arrival", null)
            dao.replaceDeparturePhoto(record.id, "departure", "workday-photo-expired")
            assertEquals(record.copy(photoUri = null, departurePhotoUri = "workday-photo-expired"), stored())
        } finally {
            db.close()
        }
    }
}
