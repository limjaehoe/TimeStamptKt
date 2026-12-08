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
import dagger.hilt.android.qualifiers.ApplicationContext
import com.androidkotlin.timestampkt.data.preferences.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val timeRecordRepository: TimeRecordRepository,
    private val settingsManager: SettingsManager,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    val allRecords: Flow<List<TimeRecord>> = getTimeRecordsUseCase()
    val pagedRecords: Flow<PagingData<TimeRecord>> = getPagedTimeRecordsUseCase().cachedIn(viewModelScope)

    private val _photoPrompt = MutableStateFlow<PhotoPrompt?>(null)
    internal val photoPrompt: StateFlow<PhotoPrompt?> = _photoPrompt.asStateFlow()
    internal fun setPhotoPrompt(prompt: PhotoPrompt?) { _photoPrompt.value = prompt }
    private val _automaticRecordId = MutableStateFlow<String?>(null)
    val automaticRecordId: StateFlow<String?> = _automaticRecordId.asStateFlow()
    private val _operationMessage = MutableStateFlow<String?>(null)
    val operationMessage: StateFlow<String?> = _operationMessage.asStateFlow()
    private val photoMutex = Mutex()
    private val startupMutex = Mutex()
    private var skipNextForeground = false

    fun suppressNextForeground() { skipNextForeground = true }
    fun clearForegroundSuppression() { skipNextForeground = false }
    fun onAppForegrounded() {
        if (skipNextForeground) skipNextForeground = false
        else viewModelScope.launch {
            startupMutex.withLock {
                _photoPrompt.value = null
                if (settingsManager.shouldAddAutoRecord()) {
                    val recordId = addTimeRecordUseCase("앱 시작 시 자동 기록")
                    settingsManager.updateLastAutoRecordDate()
                    _automaticRecordId.value = recordId
                }
                if (settingsManager.photoPromptEnabled.first()) {
                    val schedule = settingsManager.photoPromptSchedule.first()
                    photoMutex.withLock {
                        _photoPrompt.value = photoPromptFor(Calendar.getInstance(), allRecords.first(), schedule)
                    }
                }
            }
        }
    }
    fun clearAutomaticRecordId(id: String) {
        if (_automaticRecordId.value == id) _automaticRecordId.value = null
    }
    fun clearOperationMessage() { _operationMessage.value = null }

    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage.asStateFlow()

    fun addRecord(note: String = "") {
        viewModelScope.launch {
            addTimeRecordUseCase(note)
        }
    }

    fun saveCapturedPhoto(recordId: String, type: PhotoType, previous: String?, file: File) {
        viewModelScope.launch {
            withContext(Dispatchers.IO + NonCancellable) {
                photoMutex.withLock {
                    var reference: String? = null
                    try {
                        val saved = saveWatermarkedPhoto(appContext, file)
                        reference = saved.reference
                        val attached = when (type) {
                            PhotoType.DEPARTURE -> timeRecordRepository.attachDeparturePhoto(recordId, previous, reference, saved.capturedAt)
                            PhotoType.ARRIVAL -> timeRecordRepository.replacePhotoIfMatching(recordId, type, previous, reference)
                        }
                        if (attached) {
                            previous?.let { photoFile(appContext, it)?.delete() }
                            _operationMessage.value = "${type.label} 사진이 저장되었습니다"
                        } else {
                            photoFile(appContext, reference)?.delete()
                            _operationMessage.value = "기록 또는 사진이 변경되었습니다"
                        }
                    } catch (e: Exception) {
                        reference?.let { photoFile(appContext, it)?.delete() }
                        _operationMessage.value = "사진을 저장하지 못했습니다"
                    } finally {
                        file.delete()
                    }
                }
            }
        }
    }

    suspend fun removePhoto(context: Context, record: TimeRecord, type: PhotoType): Boolean {
        return photoMutex.withLock {
            val reference = type.reference(record) ?: return@withLock false
            if (!timeRecordRepository.replacePhotoIfMatching(record.id, type, reference, null)) return@withLock false
            withContext(Dispatchers.IO) { photoFile(context, reference)?.delete() }
            true
        }
    }

    suspend fun cleanupExpiredPhotos(context: Context, months: Int) {
        if (months == 0) return
        withContext(Dispatchers.IO) {
            photoMutex.withLock {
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
    }

    fun enterDepartureTime(record: TimeRecord, enteredAt: Long) {
        val photo = record.departurePhotoUri ?: return
        if (photo == EXPIRED_PHOTO || workDurationSeconds(record.timestamp, enteredAt) == null ||
            enteredAt > System.currentTimeMillis()) return
        viewModelScope.launch {
            photoMutex.withLock {
                _operationMessage.value = try {
                    if (timeRecordRepository.enterDepartureTime(record.id, photo, record.departureAt, enteredAt))
                        "퇴근 시각을 저장했습니다" else "기록 또는 사진이 변경되었습니다"
                } catch (e: Exception) {
                    "퇴근 시각을 저장하지 못했습니다"
                }
            }
        }
    }

    fun updateRecord(record: TimeRecord) {
        viewModelScope.launch {
            photoMutex.withLock {
                val current = timeRecordRepository.getAllRecords().first().firstOrNull { it.id == record.id }
                    ?: return@withLock
                updateTimeRecordUseCase(current.copy(note = record.note))
            }
        }
    }

    fun deleteRecord(record: TimeRecord) {
        viewModelScope.launch {
            photoMutex.withLock {
                val current = timeRecordRepository.getAllRecords().first().firstOrNull { it.id == record.id }
                    ?: return@withLock
                deleteTimeRecordUseCase(current)
                deleteInternalPhotos(listOf(current))
            }
        }
    }

    fun deleteAllRecords() {
        viewModelScope.launch {
            photoMutex.withLock {
                val records = timeRecordRepository.getAllRecords().first()
                deleteAllTimeRecordsUseCase()
                deleteInternalPhotos(records)
            }
        }
    }

    private suspend fun deleteInternalPhotos(records: List<TimeRecord>) {
        withContext(Dispatchers.IO) {
            if (!deleteRecordPhotoFiles(appContext.filesDir, records)) {
                _operationMessage.value = "기록은 삭제했지만 일부 사진 파일을 삭제하지 못했습니다"
            }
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
