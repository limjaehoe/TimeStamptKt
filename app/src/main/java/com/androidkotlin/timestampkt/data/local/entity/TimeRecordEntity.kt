
package com.androidkotlin.timestampkt.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import com.androidkotlin.timestampkt.domain.model.TimeRecord

@Entity(tableName = "time_records")
data class TimeRecordEntity(
    @PrimaryKey
    val id: String,
    val timestamp: Long,
    val note: String,
    val photoUri: String? = null,
    val departurePhotoUri: String? = null,
    val departureAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val departureTimeManual: Boolean = false
) {
    fun toDomainModel(): TimeRecord {
        return TimeRecord(
            id = id,
            timestamp = timestamp,
            note = note,
            photoUri = photoUri,
            departurePhotoUri = departurePhotoUri,
            departureAt = departureAt,
            departureTimeManual = departureTimeManual
        )
    }

    companion object {
        fun fromDomainModel(domainModel: TimeRecord): TimeRecordEntity {
            return TimeRecordEntity(
                id = domainModel.id,
                timestamp = domainModel.timestamp,
                note = domainModel.note,
                photoUri = domainModel.photoUri,
                departurePhotoUri = domainModel.departurePhotoUri,
                departureAt = domainModel.departureAt,
                departureTimeManual = domainModel.departureTimeManual
            )
        }
    }
}
