package com.androidkotlin.timestampkt.domain.usecase

import com.androidkotlin.timestampkt.domain.model.LeaveRecord
import com.androidkotlin.timestampkt.domain.model.BackupRecords
import androidx.room.withTransaction
import com.androidkotlin.timestampkt.data.local.database.TimeRecordDatabase
import com.androidkotlin.timestampkt.domain.model.LeaveYearSetting
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import com.androidkotlin.timestampkt.domain.repository.LeaveRepository
import com.androidkotlin.timestampkt.domain.repository.TimeRecordRepository
import org.json.JSONObject
import javax.inject.Inject

class ImportTimeRecordsBackupUseCase @Inject constructor(
    private val repository: TimeRecordRepository,
    private val leaveRepository: LeaveRepository,
    private val database: TimeRecordDatabase
) {
    suspend operator fun invoke(backup: BackupRecords) = database.withTransaction {
        repository.replaceAllRecords(backup.records)
        leaveRepository.replaceAll(backup.leaveRecords, backup.leaveYearSettings)
    }
}

internal fun parseBackupJson(backupJson: String, photoLinks: Boolean): BackupRecords {
        val root = JSONObject(backupJson)
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion in 1..2) { "지원하지 않는 백업 파일입니다." }

        val recordsJson = root.getJSONArray("records")
        val records = buildList {
            for (index in 0 until recordsJson.length()) {
                val item = recordsJson.getJSONObject(index)
                add(
                    TimeRecord(
                        id = item.getString("id"),
                        timestamp = item.getLong("timestamp"),
                        note = item.optString("note", ""),
                        photoUri = if (photoLinks && !item.isNull("arrivalPhoto")) item.getString("arrivalPhoto") else null,
                        departurePhotoUri = if (photoLinks && !item.isNull("departurePhoto")) item.getString("departurePhoto") else null,
                        departureAt = if (item.isNull("departureAt")) null else item.getLong("departureAt"),
                        departureTimeManual = !item.isNull("departureAt") && item.optBoolean("departureTimeManual")
                    )
                )
            }
        }

        val leaveRecordsJson = if (schemaVersion >= 2 || root.has("leaveRecords")) root.getJSONArray("leaveRecords") else null
        val leaveRecords = buildList {
            if (leaveRecordsJson != null) {
                for (index in 0 until leaveRecordsJson.length()) {
                    val item = leaveRecordsJson.getJSONObject(index)
                    add(
                        LeaveRecord(
                            id = item.getString("id"),
                            type = item.getString("type"),
                            date = item.getString("date"),
                            amount = item.getDouble("amount"),
                            note = item.optString("note", "")
                        )
                    )
                }
            }
        }

        val leaveYearSettingsJson = if (schemaVersion >= 2 || root.has("leaveYearSettings")) root.getJSONArray("leaveYearSettings") else null
        val leaveYearSettings = buildList {
            if (leaveYearSettingsJson != null) {
                for (index in 0 until leaveYearSettingsJson.length()) {
                    val item = leaveYearSettingsJson.getJSONObject(index)
                    add(
                        LeaveYearSetting(
                            year = item.getInt("year"),
                            totalDays = item.getDouble("totalDays")
                        )
                    )
                }
            }
        }

        require(records.distinctBy { it.id }.size == records.size &&
            leaveRecords.distinctBy { it.id }.size == leaveRecords.size &&
            leaveYearSettings.distinctBy { it.year }.size == leaveYearSettings.size) { "백업에 중복된 기록이 있습니다." }
        return BackupRecords(records, leaveRecords, leaveYearSettings,
            if (root.isNull("createdAt")) null else root.getLong("createdAt"))
}
