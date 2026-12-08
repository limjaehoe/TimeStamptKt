package com.androidkotlin.timestampkt.data.local.dao

import androidx.paging.PagingSource
import androidx.room.*
import com.androidkotlin.timestampkt.data.local.entity.TimeRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TimeRecordDao {
    @Query("SELECT * FROM time_records ORDER BY timestamp DESC")
    fun getAllRecords(): Flow<List<TimeRecordEntity>>

    @Query("SELECT * FROM time_records ORDER BY timestamp DESC")
    fun getPagedRecords(): PagingSource<Int, TimeRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: TimeRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<TimeRecordEntity>)

    @Update
    suspend fun update(record: TimeRecordEntity)

    @Query("UPDATE time_records SET photoUri = :newUri WHERE id = :recordId AND photoUri IS :oldUri")
    suspend fun replaceArrivalPhoto(recordId: String, oldUri: String?, newUri: String?): Int

    // Expiry replaces the reference with a marker; explicit removal passes null.
    @Query("""UPDATE time_records SET departurePhotoUri = :newUri,
        departureAt = CASE WHEN :newUri IS NULL THEN NULL ELSE departureAt END,
        departureTimeManual = CASE WHEN :newUri IS NULL THEN 0 ELSE departureTimeManual END
        WHERE id = :recordId AND departurePhotoUri IS :oldUri AND :oldUri IS NOT NULL""")
    suspend fun replaceDeparturePhoto(recordId: String, oldUri: String?, newUri: String?): Int

    @Query("""UPDATE time_records SET departurePhotoUri = :newUri, departureAt = :capturedAt,
        departureTimeManual = 0 WHERE id = :recordId AND departurePhotoUri IS :oldUri""")
    suspend fun attachDeparturePhoto(recordId: String, oldUri: String?, newUri: String, capturedAt: Long): Int

    @Query("""UPDATE time_records SET departureAt = :enteredAt, departureTimeManual = 1
        WHERE id = :recordId AND departurePhotoUri = :photo AND departureAt IS :previousAt
        AND (departureAt IS NULL OR departureTimeManual = 1)""")
    suspend fun enterDepartureTime(recordId: String, photo: String, previousAt: Long?, enteredAt: Long): Int

    @Delete
    suspend fun delete(record: TimeRecordEntity)

    @Query("DELETE FROM time_records")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(records: List<TimeRecordEntity>) {
        deleteAll()
        insertAll(records)
    }

    @Query("SELECT COUNT(*) FROM time_records")
    suspend fun getCount(): Int
}
