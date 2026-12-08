package com.androidkotlin.timestampkt.presentation.main

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
internal fun WorkDurationLabel(record: TimeRecord, isToday: Boolean) {
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.KOREA) }
    val date = remember { SimpleDateFormat("yyyy.MM.dd", Locale.KOREA) }
    val seconds = workDurationSeconds(record.timestamp, record.departureAt)
    val colors = MaterialTheme.colorScheme
    val text: String
    val color = when {
        seconds == null -> {
            text = if (isToday && record.departureAt == null) {
                val target = Date(record.timestamp + WORK_TARGET_SECONDS * 1000)
                val prefix = if (date.format(target) != date.format(Date(record.timestamp))) "다음 날 " else ""
                "9시간 도달 예정 ${prefix}${time.format(target)}"
            } else "퇴근 시각 미확인"
            colors.onSurfaceVariant
        }
        seconds >= WORK_TARGET_SECONDS -> {
            text = "${formatDuration(seconds)} · 기준 충족"
            colors.primary
        }
        else -> {
            text = "${formatDuration(seconds)} · ${formatDuration(WORK_TARGET_SECONDS - seconds)} 부족"
            colors.error
        }
    }
    record.departureAt?.let {
        val departure = Date(it)
        val day = if (date.format(departure) == date.format(Date(record.timestamp))) "" else "${date.format(departure)} "
        val source = if (record.departureTimeManual) "직접 입력" else "사진 촬영"
        Text("퇴근 ${day}${time.format(departure)} · $source", style = MaterialTheme.typography.bodySmall)
    }
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun DepartureTimeDialog(
    record: TimeRecord,
    onViewPhoto: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val context = LocalContext.current
    var dayMillis by rememberSaveable { mutableStateOf(record.departureAt ?: record.timestamp) }
    val day = remember(dayMillis) { Calendar.getInstance().apply { timeInMillis = dayMillis } }
    var digits by rememberSaveable {
        mutableStateOf(record.departureAt?.let { SimpleDateFormat("HHmmss", Locale.KOREA).format(Date(it)) }.orEmpty())
    }
    val entered = remember(dayMillis, digits) { parseDepartureTime(day, digits) }
    val error = when {
        digits.length < 6 -> null
        entered == null -> "올바른 시각을 입력해 주세요."
        workDurationSeconds(record.timestamp, entered) == null -> "퇴근 시각이 출근 시각보다 빠릅니다."
        entered > System.currentTimeMillis() -> "미래 시각은 입력할 수 없습니다."
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("퇴근 시각 " + if (record.departureAt == null) "입력" else "수정") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = onViewPhoto) { Text("퇴근 사진 보기") }
                TextButton(onClick = {
                    DatePickerDialog(context, { _, year, month, date ->
                        dayMillis = (day.clone() as Calendar).apply { set(year, month, date) }.timeInMillis
                    }, day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)).apply {
                        datePicker.minDate = record.timestamp.coerceAtMost(System.currentTimeMillis())
                        datePicker.maxDate = System.currentTimeMillis()
                    }.show()
                }) { Text("퇴근 날짜: " + SimpleDateFormat("yyyy.MM.dd", Locale.KOREA).format(day.time)) }
                OutlinedTextField(
                    value = digits,
                    onValueChange = { if (it.length <= 6 && it.all { c -> c in '0'..'9' }) digits = it },
                    label = { Text("워터마크 시각 (시분초)") },
                    placeholder = { Text("예: 170530") },
                    supportingText = { Text(error ?: if (entered == null) "17:05:30 → 170530" else
                        SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(Date(entered))) },
                    isError = error != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(enabled = entered != null && error == null, onClick = { entered?.let(onConfirm) }) { Text("저장") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}
