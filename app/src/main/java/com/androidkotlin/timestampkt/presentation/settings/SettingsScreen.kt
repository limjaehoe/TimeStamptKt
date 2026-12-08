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
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.launch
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
    val backupBusy by viewModel.backupBusy.collectAsState()
    val preview by viewModel.restorePreview.collectAsState()
    var showBackupOptions by rememberSaveable { mutableStateOf(false) }
    var includePhotos by rememberSaveable { mutableStateOf(true) }

    // 삭제 확인 다이얼로그 상태
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> viewModel.clearForegroundSuppression(); uri?.let { viewModel.saveBackup(it, false) } }
    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> viewModel.clearForegroundSuppression(); uri?.let { viewModel.saveBackup(it, true) } }
    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> viewModel.clearForegroundSuppression(); uri?.let(viewModel::inspectBackup) }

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
                            showBackupOptions = true
                        },
                        enabled = !backupBusy && preview == null,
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
                            viewModel.suppressNextForeground()
                            openBackupLauncher.launch(
                                arrayOf("*/*")
                            )
                        },
                        enabled = !backupBusy && preview == null,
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
                        text = "사진 포함 백업은 ZIP, 기록만 백업하면 JSON으로 저장됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (backupBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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

    if (showBackupOptions) {
        AlertDialog(
            onDismissRequest = { showBackupOptions = false },
            title = { Text("백업 파일 저장") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("사진 포함")
                        Text(if (includePhotos) "기록과 출퇴근 사진 · ZIP" else "출근·연차 기록만 · JSON",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = includePhotos, onCheckedChange = { includePhotos = it })
                }
            },
            confirmButton = { TextButton(onClick = {
                showBackupOptions = false
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date())
                viewModel.suppressNextForeground()
                if (includePhotos) createZipLauncher.launch("timestamp_backup_$stamp.zip")
                else createJsonLauncher.launch("timestamp_backup_$stamp.json")
            }) { Text("저장 위치 선택") } },
            dismissButton = { TextButton(onClick = { showBackupOptions = false }) { Text("취소") } }
        )
    }
    preview?.let { info ->
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text("백업을 복원할까요?") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(info.date?.let { SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(it)) }
                    ?: "백업 날짜 미상")
                Text("출근 ${info.records}건 · 연차 ${info.leaves}건 · 사진 ${info.photos}장")
                Text(if (info.zip) "현재 출근·연차 기록과 앱 내부 사진을 이 백업으로 교체합니다. 복원한 사진에도 설정된 보관 기간이 적용됩니다."
                    else "사진이 없는 JSON 백업입니다. 현재 출근·연차 기록이 교체되고, 현재 기록에 연결된 앱 내부 사진도 삭제됩니다.")
            } },
            confirmButton = { TextButton(onClick = viewModel::confirmRestore) { Text("교체 및 복원") } },
            dismissButton = { TextButton(onClick = viewModel::cancelRestore) { Text("취소") } }
        )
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
