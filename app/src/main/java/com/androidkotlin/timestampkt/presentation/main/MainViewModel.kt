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
import android.net.Uri
import android.graphics.BitmapFactory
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
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy = _backupBusy.asStateFlow()
    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    internal val restorePreview = _restorePreview.asStateFlow()
    private var pendingRestore: PreparedBackup? = null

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

    private fun backupOperation(failure: String, action: suspend () -> Unit) {
        if (!_backupBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                action()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _backupMessage.value = "$failure ${e.localizedMessage.orEmpty()}"
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun saveBackup(uri: Uri, includePhotos: Boolean) = backupOperation("백업을 저장하지 못했습니다.") {
        withContext(Dispatchers.IO) {
            val temp = File.createTempFile("workday-export-", ".tmp", appContext.cacheDir)
            try {
                photoMutex.withLock {
                    writeBackupFile(temp, exportTimeRecordsBackupUseCase(), includePhotos) { ref ->
                        internalPhotoFile(appContext.filesDir, ref)?.inputStream() ?: run {
                            val legacy = Uri.parse(ref)
                            require(legacy.scheme == "content") { "연결된 사진을 열 수 없습니다." }
                            requireNotNull(appContext.contentResolver.openInputStream(legacy)) { "연결된 사진을 열 수 없습니다." }
                        }
                    }
                }
                requireNotNull(appContext.contentResolver.openOutputStream(uri, "wt")).use { out ->
                    temp.inputStream().use { it.copyTo(out) }
                }
            } finally {
                temp.delete()
            }
        }
        _backupMessage.value = "백업 파일을 저장했습니다."
    }

    fun inspectBackup(uri: Uri) = backupOperation("백업을 확인하지 못했습니다. 현재 기록은 변경되지 않았습니다.") {
        val ready = withContext(Dispatchers.IO) {
            requireNotNull(appContext.contentResolver.openInputStream(uri)).use { input ->
                prepareBackup(input, appContext.cacheDir).also { backup ->
                    try {
                        backup.photos.forEach { file ->
                            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(file.path, options)
                            require(options.outWidth > 0 && options.outHeight > 0 && options.outMimeType == "image/jpeg") {
                                "읽을 수 없는 사진이 있습니다."
                            }
                        }
                    } catch (e: Throwable) {
                        backup.directory.deleteRecursively()
                        throw e
                    }
                }
            }
        }
        pendingRestore = ready
        _restorePreview.value = RestorePreview(ready.data.createdAt, ready.data.records.size,
            ready.data.leaveRecords.size, ready.photos.size, ready.includesPhotos)
    }

    fun cancelRestore() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        _restorePreview.value = null
        viewModelScope.launch(Dispatchers.IO) { pending.directory.deleteRecursively() }
    }

    fun confirmRestore() = backupOperation("복원하지 못했습니다.") {
        val ready = pendingRestore ?: return@backupOperation
        pendingRestore = null
        _restorePreview.value = null
        withContext(Dispatchers.IO + NonCancellable) {
            try {
                photoMutex.withLock {
                    val previous = allRecords.first()
                    ready.install(appContext.filesDir) { importTimeRecordsBackupUseCase(it) }
                    val cleaned = deleteRecordPhotoFiles(appContext.filesDir, previous)
                    _backupMessage.value = if (cleaned) "출근 기록 ${ready.data.records.size}건과 사진 ${ready.photos.size}장을 복원했습니다."
                        else "복원했습니다. 이전 사진 파일 일부는 정리하지 못했습니다."
                }
            } finally {
                ready.directory.deleteRecursively()
            }
        }
    }

    fun clearBackupMessage() {
        _backupMessage.value = null
    }
}

internal data class RestorePreview(val date: Long?, val records: Int, val leaves: Int, val photos: Int, val zip: Boolean)
