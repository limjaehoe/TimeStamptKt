package com.androidkotlin.timestampkt.domain.repository

import androidx.paging.PagingData
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import com.androidkotlin.timestampkt.domain.model.PhotoType
import kotlinx.coroutines.flow.Flow

interface TimeRecordRepository {
    fun getAllRecords(): Flow<List<TimeRecord>>
    fun getPagedRecords(): Flow<PagingData<TimeRecord>>
    suspend fun addRecord(record: TimeRecord)
    suspend fun updateRecord(record: TimeRecord)
    suspend fun replacePhotoIfMatching(recordId: String, type: PhotoType, oldUri: String?, newUri: String?): Boolean
    suspend fun attachDeparturePhoto(recordId: String, oldUri: String?, newUri: String, capturedAt: Long): Boolean
    suspend fun enterDepartureTime(recordId: String, photo: String, previousAt: Long?, enteredAt: Long): Boolean
    suspend fun deleteRecord(record: TimeRecord)
    suspend fun deleteAllRecords()
    suspend fun replaceAllRecords(records: List<TimeRecord>)
    suspend fun getRecordCount(): Int
}
