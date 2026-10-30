package com.androidkotlin.timestampkt.presentation.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.repository.TimeRecordRepository
import com.androidkotlin.timestampkt.domain.usecase.AddTimeRecordUseCase
import com.androidkotlin.timestampkt.domain.usecase.DeleteAllTimeRecordsUseCase
import com.androidkotlin.timestampkt.domain.usecase.DeleteTimeRecordUseCase
import com.androidkotlin.timestampkt.domain.usecase.ExportTimeRecordsBackupUseCase
import com.androidkotlin.timestampkt.domain.usecase.GetPagedTimeRecordsUseCase
import com.androidkotlin.timestampkt.domain.usecase.GetTimeRecordsUseCase
import com.androidkotlin.timestampkt.domain.usecase.ImportTimeRecordsBackupUseCase
import com.androidkotlin.timestampkt.domain.usecase.UpdateTimeRecordUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import android.content.Context
import java.io.File
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val getTimeRecordsUseCase: GetTimeRecordsUseCase,
    private val getPagedTimeRecordsUseCase: GetPagedTimeRecordsUseCase,
    private val addTimeRecordUseCase: AddTimeRecordUseCase,
    private val updateTimeRecordUseCase: UpdateTimeRecordUseCase,
    private val deleteTimeRecordUseCase: DeleteTimeRecordUseCase,
    private val deleteAllTimeRecordsUseCase: DeleteAllTimeRecordsUseCase,
    private val exportTimeRecordsBackupUseCase: ExportTimeRecordsBackupUseCase,
    private val importTimeRecordsBackupUseCase: ImportTimeRecordsBackupUseCase,
    private val timeRecordRepository: TimeRecordRepository
) : ViewModel() {

    val allRecords: Flow<List<TimeRecord>> = getTimeRecordsUseCase()
    val pagedRecords: Flow<PagingData<TimeRecord>> = getPagedTimeRecordsUseCase().cachedIn(viewModelScope)

    private val _foregroundCount = MutableStateFlow(0)
    val foregroundCount: StateFlow<Int> = _foregroundCount.asStateFlow()
    private val _photoPrompt = MutableStateFlow<PhotoPrompt?>(null)
    internal val photoPrompt: StateFlow<PhotoPrompt?> = _photoPrompt.asStateFlow()
    internal fun setPhotoPrompt(prompt: PhotoPrompt?) { _photoPrompt.value = prompt }
    private var handledForegroundCount = 0
    private var skipNextForeground = false

    fun suppressNextForeground() { skipNextForeground = true }
    fun clearForegroundSuppression() { skipNextForeground = false }
    fun onAppForegrounded() {
        if (skipNextForeground) skipNextForeground = false
        else _foregroundCount.value += 1
    }
    fun claimForeground(count: Int): Boolean {
        if (count <= handledForegroundCount) return false
        handledForegroundCount = count
        return true
    }

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    fun addRecord(note: String = "") {
        viewModelScope.launch {
            addTimeRecordUseCase(note)
        }
    }

    suspend fun addAutomaticRecord(): String = addTimeRecordUseCase("앱 시작 시 자동 기록")

    suspend fun attachPhoto(recordId: String, type: PhotoType, previous: String?, photoUri: String): Boolean =
        timeRecordRepository.replacePhotoIfMatching(recordId, type, previous, photoUri)

    suspend fun removePhoto(context: Context, record: TimeRecord, type: PhotoType): Boolean {
        val reference = type.reference(record) ?: return false
        if (!timeRecordRepository.replacePhotoIfMatching(record.id, type, reference, null)) return false
        withContext(Dispatchers.IO) { photoFile(context, reference)?.delete() }
        return true
    }

    suspend fun cleanupExpiredPhotos(context: Context, months: Int) {
        if (months == 0) return
        withContext(Dispatchers.IO) {
            val cutoff = Calendar.getInstance().apply { add(Calendar.MONTH, -months) }.timeInMillis
            val records = timeRecordRepository.getAllRecords().first()
            val photos = File(context.filesDir, "photos").listFiles().orEmpty()
            for (file in photos) {
                val reference = INTERNAL_PHOTO_PREFIX + file.name
                if (photoFile(context, reference) == null) continue
                val createdAt = file.name.substringBefore('_').toLongOrNull() ?: continue
                if (createdAt > cutoff || !file.delete()) continue
                records.forEach { record ->
                    PhotoType.entries.filter { it.reference(record) == reference }.forEach { type ->
                        timeRecordRepository.replacePhotoIfMatching(record.id, type, reference, EXPIRED_PHOTO)
                    }
                }
            }
        }
    }

    fun updateRecord(record: TimeRecord) {
        viewModelScope.launch {
            updateTimeRecordUseCase(record)
        }
    }

    fun deleteRecord(record: TimeRecord) {
        viewModelScope.launch {
            deleteTimeRecordUseCase(record)
        }
    }

    fun deleteAllRecords() {
        viewModelScope.launch {
            deleteAllTimeRecordsUseCase()
        }
    }

    fun createBackupJson(onBackupCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching {
                exportTimeRecordsBackupUseCase()
            }.onSuccess { backupJson ->
                onBackupCreated(backupJson)
            }.onFailure { error ->
                _backupMessage.value = error.message ?: "백업 파일을 만들지 못했습니다."
            }
        }
    }

    fun restoreBackup(backupJson: String) {
        viewModelScope.launch {
            runCatching {
                importTimeRecordsBackupUseCase(backupJson)
            }.onSuccess { count ->
                _backupMessage.value = "${count}개의 기록을 복원했습니다."
            }.onFailure { error ->
                _backupMessage.value = error.message ?: "백업 파일을 불러오지 못했습니다."
            }
        }
    }

    fun showBackupMessage(message: String) {
        _backupMessage.value = message
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }
}
