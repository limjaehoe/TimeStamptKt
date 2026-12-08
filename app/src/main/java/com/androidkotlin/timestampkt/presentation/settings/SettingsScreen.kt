package com.androidkotlin.timestampkt.presentation.settings

import android.app.TimePickerDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.androidkotlin.timestampkt.data.preferences.SettingsManager
import com.androidkotlin.timestampkt.domain.model.PhotoPromptSchedule
import com.androidkotlin.timestampkt.domain.model.PhotoTimeWindow
import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.presentation.main.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    settingsManager: SettingsManager,
    onBackClick: () -> Unit,
    darkModeEnabled: Boolean,
    onDarkModeChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val autoRecordEnabled = settingsManager.autoRecordEnabled.collectAsState(initial = true)
    val photoPromptEnabled by settingsManager.photoPromptEnabled.collectAsState(initial = true)
    val photoSchedule by settingsManager.photoPromptSchedule.collectAsState(initial = PhotoPromptSchedule())
    val photoRetentionMonths by settingsManager.photoRetentionMonths.collectAsState(initial = 6)
    val backupMessage by viewModel.backupMessage.collectAsState()
    var pendingBackupJson by remember { mutableStateOf<String?>(null) }

    // 삭제 확인 다이얼로그 상태
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val backupJson = pendingBackupJson
        pendingBackupJson = null

        if (uri == null || backupJson == null) return@rememberLauncherForActivityResult

        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val outputStream = context.contentResolver.openOutputStream(uri)
                        ?: error("백업 파일을 열 수 없습니다.")

                    outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(backupJson)
                    }
                }
            }.onSuccess {
                viewModel.showBackupMessage("백업 파일을 저장했습니다.")
            }.onFailure { error ->
                viewModel.showBackupMessage(error.message ?: "백업 파일을 저장하지 못했습니다.")
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult

        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val inputStream = context.contentResolver.openInputStream(uri)
                        ?: error("백업 파일을 열 수 없습니다.")

                    inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.readText()
                    }
                }
            }.onSuccess { backupJson ->
                viewModel.restoreBackup(backupJson)
            }.onFailure { error ->
                viewModel.showBackupMessage(error.message ?: "백업 파일을 불러오지 못했습니다.")
            }
        }
    }

    LaunchedEffect(backupMessage) {
        backupMessage?.let { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.clearBackupMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0.dp),
                title = { Text("설정") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "뒤로가기"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "화면 모드",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !darkModeEnabled,
                            onClick = { onDarkModeChange(false) },
                            label = { Text("일반 모드") },
                            leadingIcon = if (!darkModeEnabled) ({
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = darkModeEnabled,
                            onClick = { onDarkModeChange(true) },
                            label = { Text("다크 모드") },
                            leadingIcon = if (darkModeEnabled) ({
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            }) else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "기본값은 일반 모드입니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 앱 기본 설정 카드
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "앱 기본 설정",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "앱 시작 시 자동 기록",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "앱을 시작할 때 자동으로 출근 기록 추가",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Switch(
                            checked = autoRecordEnabled.value,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    settingsManager.setAutoRecordEnabled(checked)
                                }
                            }
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("앱 시작 시 사진 촬영 제안", style = MaterialTheme.typography.bodyLarge)
                            Text("설정한 시간대에 사진 촬영 제안", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = photoPromptEnabled, onCheckedChange = { enabled ->
                            scope.launch { settingsManager.setPhotoPromptEnabled(enabled) }
                        })
                    }
                    if (photoPromptEnabled) {
                        PhotoType.entries.forEach { type ->
                            val window = if (type == PhotoType.ARRIVAL) photoSchedule.arrival else photoSchedule.departure
                            val formatted = String.format(Locale.KOREA, "%02d:%02d ~ %02d:%02d%s",
                                window.start / 60, window.start % 60, window.end / 60, window.end % 60,
                                if (window.crossesMidnight) " (다음 날)" else "")
                            Spacer(modifier = Modifier.height(8.dp))
                            val selectTime: () -> Unit = {
                                val use24Hour = android.text.format.DateFormat.is24HourFormat(context)
                                TimePickerDialog(context, { _, startHour, startMinute ->
                                    TimePickerDialog(context, { _, endHour, endMinute ->
                                        val updated = PhotoTimeWindow(startHour * 60 + startMinute, endHour * 60 + endMinute)
                                        scope.launch {
                                            if (!settingsManager.setPhotoPromptWindow(type, updated)) {
                                                Toast.makeText(context, "시작과 종료 시간을 다르게 설정하고 다른 시간대와 겹치지 않게 해주세요", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }, window.end / 60, window.end % 60, use24Hour).apply {
                                        setTitle("${type.label} 제안 종료 시간")
                                        show()
                                    }
                                }, window.start / 60, window.start % 60, use24Hour).apply {
                                    setTitle("${type.label} 제안 시작 시간")
                                    show()
                                }
                            }
                            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                val minRowWidth = if (window.crossesMidnight) 320.dp else 260.dp
                                if (maxWidth < minRowWidth || LocalDensity.current.fontScale > 1.2f) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text("${type.label} 시간대")
                                        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = selectTime) {
                                            Text(formatted)
                                        }
                                    }
                                } else {
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${type.label} 시간대")
                                        Spacer(modifier = Modifier.width(8.dp))
                                        OutlinedButton(onClick = selectTime) { Text(formatted) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text("사진 보관 기간", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    listOf(3 to "3개월", 6 to "6개월", 0 to "직접 삭제할 때까지").forEach { (months, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = photoRetentionMonths == months, onClick = {
                                scope.launch { settingsManager.setPhotoRetentionMonths(months) }
                            })
                            Text(label)
                        }
                    }
                    Text("앱을 열 때 기간이 지난 사진만 삭제합니다. 이전에 갤러리에 저장한 사진은 삭제되지 않습니다.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "백업 / 복원",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = {
                            viewModel.createBackupJson { backupJson ->
                                pendingBackupJson = backupJson
                                val timestamp = SimpleDateFormat(
                                    "yyyyMMdd_HHmmss",
                                    Locale.KOREA
                                ).format(Date())
                                createBackupLauncher.launch("timestamp_backup_$timestamp.json")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("백업 파일 저장")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            openBackupLauncher.launch(
                                arrayOf("application/json", "text/*", "*/*")
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileUpload,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("백업 파일 불러오기")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "불러오면 현재 출근 기록이 백업 파일 내용으로 교체됩니다. 사진과 사진 연결은 백업되지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 데이터 관리 카드 추가
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "데이터 관리",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // 전체 기록 삭제 버튼
                    OutlinedButton(
                        onClick = { showDeleteAllDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteForever,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "모든 출근 기록 삭제",
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "경고: 이 작업은 실행 취소할 수 없습니다",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }

    // 전체 삭제 확인 다이얼로그
    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("모든 출근 기록 삭제") },
            text = {
                Text(
                    "모든 출근 기록과 앱에 저장된 해당 사진을 삭제하시겠습니까? 갤러리 사진은 유지됩니다.\n\n이 작업은 되돌릴 수 없습니다."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAllRecords()
                        showDeleteAllDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("삭제")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteAllDialog = false }
                ) {
                    Text("취소")
                }
            }
        )
    }
}
