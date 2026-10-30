package com.androidkotlin.timestampkt.data.preferences

import android.content.Context
import android.content.Context.MODE_PRIVATE
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.androidkotlin.timestampkt.domain.model.PhotoPromptSchedule
import com.androidkotlin.timestampkt.domain.model.PhotoTimeWindow
import com.androidkotlin.timestampkt.domain.model.PhotoType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Context 확장 함수로 DataStore 인스턴스 생성
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")


class SettingsManager(private val context: Context) {

    private val sharedPreferences = context.getSharedPreferences("app_settings", MODE_PRIVATE)

    // 자동 기록 설정의 키 정의
    private val AUTO_RECORD_KEY = booleanPreferencesKey("auto_record_enabled")
    // 마지막 자동 기록 날짜 키 추가
    private val LAST_AUTO_RECORD_DATE_KEY = stringPreferencesKey("last_auto_record_date")
    private val PHOTO_RETENTION_KEY = intPreferencesKey("photo_retention_months")
    private val PHOTO_PROMPT_KEY = booleanPreferencesKey("photo_prompt_enabled")
    private val ARRIVAL_START = intPreferencesKey("photo_arrival_start")
    private val ARRIVAL_END = intPreferencesKey("photo_arrival_end")
    private val DEPARTURE_START = intPreferencesKey("photo_departure_start")
    private val DEPARTURE_END = intPreferencesKey("photo_departure_end")

    private fun readPhotoSchedule(preferences: Preferences): PhotoPromptSchedule {
        val schedule = PhotoPromptSchedule(
            arrival = PhotoTimeWindow(preferences[ARRIVAL_START] ?: 360, preferences[ARRIVAL_END] ?: 540),
            departure = PhotoTimeWindow(preferences[DEPARTURE_START] ?: 960, preferences[DEPARTURE_END] ?: 1080)
        )
        return if (schedule.isValid()) schedule else PhotoPromptSchedule()
    }

    val photoPromptSchedule: Flow<PhotoPromptSchedule> = context.dataStore.data.map(::readPhotoSchedule)

    suspend fun setPhotoPromptWindow(type: PhotoType, window: PhotoTimeWindow): Boolean {
        var saved = false
        context.dataStore.edit { preferences ->
            val current = readPhotoSchedule(preferences)
            val updated = when (type) {
                PhotoType.ARRIVAL -> current.copy(arrival = window)
                PhotoType.DEPARTURE -> current.copy(departure = window)
            }
            if (updated.isValid()) {
                when (type) {
                    PhotoType.ARRIVAL -> { preferences[ARRIVAL_START] = window.start; preferences[ARRIVAL_END] = window.end }
                    PhotoType.DEPARTURE -> { preferences[DEPARTURE_START] = window.start; preferences[DEPARTURE_END] = window.end }
                }
                saved = true
            }
        }
        return saved
    }

    val photoPromptEnabled: Flow<Boolean> = context.dataStore.data.map { it[PHOTO_PROMPT_KEY] ?: true }

    suspend fun setPhotoPromptEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PHOTO_PROMPT_KEY] = enabled }
    }

    val photoRetentionMonths: Flow<Int> = context.dataStore.data.map { it[PHOTO_RETENTION_KEY] ?: 6 }

    suspend fun setPhotoRetentionMonths(months: Int) {
        require(months in listOf(0, 3, 6))
        context.dataStore.edit { it[PHOTO_RETENTION_KEY] = months }
    }

    // 자동 기록 활성화 여부를 Flow로 제공
    val autoRecordEnabled: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[AUTO_RECORD_KEY] ?: true
        }

    // 현재 설정값을 직접 가져오는 일회성 함수 추가
    suspend fun getAutoRecordEnabled(): Boolean {
        return context.dataStore.data.first()[AUTO_RECORD_KEY] ?: true
    }

    // 자동 기록 설정 변경 함수
    suspend fun setAutoRecordEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[AUTO_RECORD_KEY] = enabled
        }
    }

    // 오늘 이미 자동 기록했는지 확인하는 함수
    suspend fun shouldAddAutoRecord(): Boolean {
        val preferences = context.dataStore.data.first()
        val isAutoEnabled = preferences[AUTO_RECORD_KEY] ?: true

        if (!isAutoEnabled) return false

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val lastRecordDate = preferences[LAST_AUTO_RECORD_DATE_KEY]

        return lastRecordDate != today
    }

    // 자동 기록 날짜 업데이트
    suspend fun updateLastAutoRecordDate() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        context.dataStore.edit { preferences ->
            preferences[LAST_AUTO_RECORD_DATE_KEY] = today
        }
    }

    fun isDarkModeEnabled(): Boolean {
        return sharedPreferences.getBoolean(DARK_MODE_ENABLED_KEY, false)
    }

    fun setDarkModeEnabled(enabled: Boolean) {
        sharedPreferences.edit()
            .putBoolean(DARK_MODE_ENABLED_KEY, enabled)
            .apply()
    }

    companion object {
        private const val DARK_MODE_ENABLED_KEY = "dark_mode_enabled"
    }
}
