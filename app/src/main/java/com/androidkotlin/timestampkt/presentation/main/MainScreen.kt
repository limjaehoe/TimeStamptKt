// presentation/main/MainScreen.kt
package com.androidkotlin.timestampkt.presentation.main

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import androidx.core.content.FileProvider
import com.androidkotlin.timestampkt.data.preferences.SettingsManager
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.presentation.settings.SettingsScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    settingsManager: SettingsManager,
    onNavigateToSettings: () -> Unit
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDeletePhotoDialog by remember { mutableStateOf(false) }
    var selectedPhotoType by remember { mutableStateOf(PhotoType.ARRIVAL) }
    var currentRecord by remember { mutableStateOf<TimeRecord?>(null) }
    var noteText by remember { mutableStateOf("") }

    // 앱 시작 시 자동 기록 추가
    val scope = rememberCoroutineScope()
    var automaticRecordId by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var cameraRecordId by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPhotoType by rememberSaveable { mutableStateOf<String?>(null) }
    var previousPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    val photoPrompt by viewModel.photoPrompt.collectAsState()
    val foregroundCount by viewModel.foregroundCount.collectAsState()
    LaunchedEffect(Unit) {
        settingsManager.photoRetentionMonths.collect { months ->
            viewModel.cleanupExpiredPhotos(context.applicationContext, months)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        viewModel.clearForegroundSuppression()
        val recordId = cameraRecordId
        val file = cameraFilePath?.let(::File)
        val oldPhoto = previousPhoto
        val type = cameraPhotoType?.let { name -> PhotoType.entries.firstOrNull { it.name == name } }
        cameraRecordId = null
        cameraFilePath = null
        previousPhoto = null
        cameraPhotoType = null
        if (success && recordId != null && file != null && type != null) {
            scope.launch {
                try {
                    val reference = withContext(Dispatchers.IO) { saveWatermarkedPhoto(context.applicationContext, file) }
                    val attached = try { viewModel.attachPhoto(recordId, type, oldPhoto, reference) } catch (e: Exception) {
                        photoFile(context, reference)?.delete()
                        throw e
                    }
                    if (attached) {
                        oldPhoto?.let { photoFile(context, it)?.delete() }
                    } else {
                        photoFile(context, reference)?.delete()
                    }
                    Toast.makeText(context, if (attached) "${type.label} 사진이 저장되었습니다" else "기록 또는 사진이 변경되었습니다", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "사진을 저장하지 못했습니다", Toast.LENGTH_LONG).show()
                } finally {
                    file.delete()
                }
            }
        } else {
            file?.delete()
        }
    }

    val photoViewerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.clearForegroundSuppression()
    }

    val launchCamera = {
        try {
            val directory = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("workday_", ".jpg", directory)
            cameraFilePath = file.absolutePath
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
            viewModel.suppressNextForeground()
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            viewModel.clearForegroundSuppression()
            cameraFilePath?.let { File(it).delete() }
            cameraFilePath = null
            cameraRecordId = null
            cameraPhotoType = null
            previousPhoto = null
            Toast.makeText(context, "카메라를 열 수 없습니다", Toast.LENGTH_LONG).show()
        }
    }
    val takePhoto: (TimeRecord, PhotoType) -> Unit = { record, type ->
        cameraRecordId = record.id
        cameraPhotoType = type.name
        previousPhoto = type.reference(record)
        launchCamera()
    }

    LaunchedEffect(foregroundCount) {
        if (foregroundCount == 0 || !viewModel.claimForeground(foregroundCount)) return@LaunchedEffect
        viewModel.setPhotoPrompt(null)
        if (settingsManager.shouldAddAutoRecord()) {
            val recordId = viewModel.addAutomaticRecord()
            settingsManager.updateLastAutoRecordDate()
            automaticRecordId = recordId
        }
        if (settingsManager.photoPromptEnabled.first()) {
            val schedule = settingsManager.photoPromptSchedule.first()
            viewModel.setPhotoPrompt(photoPromptFor(Calendar.getInstance(), viewModel.allRecords.first(), schedule))
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0.dp),
                title = { Text("회사 출근 기록") },
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "설정"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        TimeStampScreen(
            modifier = Modifier.padding(innerPadding),
            viewModel = viewModel,
            automaticRecordId = automaticRecordId,
            onAutomaticRecordShown = { automaticRecordId = null },
            onTakePhoto = takePhoto,
            onViewPhoto = { record, type ->
                try {
                    val uri = photoContentUri(context, requireNotNull(type.reference(record)))
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { }
                        ?: error("Photo not found")
                    viewModel.suppressNextForeground()
                    photoViewerLauncher.launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) {
                    viewModel.clearForegroundSuppression()
                    Toast.makeText(context, "사진을 찾거나 열 수 없습니다", Toast.LENGTH_LONG).show()
                }
            },
            onSharePhoto = { record, type ->
                try {
                    val uri = photoContentUri(context, requireNotNull(type.reference(record)))
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { } ?: error("Photo not found")
                    val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    viewModel.suppressNextForeground()
                    photoViewerLauncher.launch(Intent.createChooser(intent, "사진 공유"))
                } catch (e: Exception) {
                    viewModel.clearForegroundSuppression()
                    Toast.makeText(context, "사진을 찾거나 공유할 수 없습니다", Toast.LENGTH_LONG).show()
                }
            },
            onDeletePhoto = { record, type -> currentRecord = record; selectedPhotoType = type; showDeletePhotoDialog = true },
            onEditRecord = { record ->
                currentRecord = record
                noteText = record.note
                showEditDialog = true
            },
            onDeleteRecord = { record ->
                currentRecord = record
                showDeleteDialog = true
            }
        )
    }

    photoPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.setPhotoPrompt(null) },
            title = { Text(if (prompt.record == null) "출근 기록이 없어요" else "${prompt.type.label} 사진 촬영") },
            text = {
                Text(if (prompt.record == null) "사진을 연결할 날짜의 출근 기록이 없어요."
                    else "출근 기록에 ${prompt.type.label} 사진을 추가할까요?")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setPhotoPrompt(null)
                    prompt.record?.let { takePhoto(it, prompt.type) }
                }) { Text(if (prompt.record == null) "확인" else "촬영") }
            },
            dismissButton = {
                if (prompt.record != null) {
                    TextButton(onClick = { viewModel.setPhotoPrompt(null) }) { Text("나중에") }
                }
            }
        )
    }

    if (showDeletePhotoDialog && currentRecord != null) {
        AlertDialog(
            onDismissRequest = { showDeletePhotoDialog = false },
            title = { Text("${selectedPhotoType.label} 사진 삭제") },
            text = { Text(if (currentRecord?.let { selectedPhotoType.reference(it) }?.startsWith(INTERNAL_PHOTO_PREFIX) == true)
                "사진을 삭제하시겠습니까? 출근 기록은 유지됩니다."
                else "기록에서 사진 연결을 삭제합니다. 갤러리 사진은 유지됩니다.") },
            confirmButton = {
                TextButton(onClick = {
                    val record = currentRecord
                    val type = selectedPhotoType
                    showDeletePhotoDialog = false
                    if (record != null) scope.launch {
                        try {
                            if (!viewModel.removePhoto(context.applicationContext, record, type))
                                Toast.makeText(context, "사진이 이미 변경되었습니다", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(context, "사진을 삭제하지 못했습니다", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { showDeletePhotoDialog = false }) { Text("취소") } }
        )
    }

    // 수정 다이얼로그
    if (showEditDialog && currentRecord != null) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("메모 수정") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("메모") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        currentRecord?.let {
                            viewModel.updateRecord(
                                it.copy(note = noteText)
                            )
                        }
                        showEditDialog = false
                    }
                ) {
                    Text("저장")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEditDialog = false }
                ) {
                    Text("취소")
                }
            }
        )
    }

    // 삭제 확인 다이얼로그
    if (showDeleteDialog && currentRecord != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("기록 삭제") },
            text = { Text("이 출근 기록을 삭제하시겠습니까?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        currentRecord?.let {
                            viewModel.deleteRecord(it)
                        }
                        showDeleteDialog = false
                    }
                ) {
                    Text("삭제")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false }
                ) {
                    Text("취소")
                }
            }
        )
    }
}

@Composable
fun TimeStampScreen(
    modifier: Modifier = Modifier,
    viewModel: MainViewModel,
    automaticRecordId: String?,
    onAutomaticRecordShown: () -> Unit,
    onTakePhoto: (TimeRecord, PhotoType) -> Unit,
    onViewPhoto: (TimeRecord, PhotoType) -> Unit,
    onSharePhoto: (TimeRecord, PhotoType) -> Unit,
    onDeletePhoto: (TimeRecord, PhotoType) -> Unit,
    onEditRecord: (TimeRecord) -> Unit,
    onDeleteRecord: (TimeRecord) -> Unit
) {
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    val lazyPagingItems = viewModel.pagedRecords.collectAsLazyPagingItems()
    val allRecords by viewModel.allRecords.collectAsState(initial = emptyList())

    // LazyListState 추가
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(automaticRecordId) {
        val recordId = automaticRecordId ?: return@LaunchedEffect
        listState.scrollToItem(0)
        val index = snapshotFlow {
            val snapshot = lazyPagingItems.itemSnapshotList
            val loadedIndex = snapshot.items.indexOfFirst { it.id == recordId }
            if (loadedIndex >= 0) snapshot.placeholdersBefore + loadedIndex else -1
        }.first { it >= 0 }
        listState.scrollToItem(index)
        onAutomaticRecordShown()
    }

    // 1초마다 시간 업데이트
    LaunchedEffect(key1 = true) {
        while (true) {
            delay(1000)
            currentTime = System.currentTimeMillis()
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 현재 시간 표시 카드
        Card(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "현재 시간",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.secondary
                )

                Spacer(modifier = Modifier.height(4.dp))

                val dateFormat = SimpleDateFormat("yyyy년 MM월 dd일 HH:mm:ss", Locale.KOREA)
                Text(
                    text = dateFormat.format(Date(currentTime)),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }

        // 타임스탬프 리스트 헤더
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "출근 기록",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "총 ${allRecords.size}개의 기록",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        // 페이징된 기록 목록
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            state = listState
        ) {
            items(
                count = lazyPagingItems.itemCount,
                key = lazyPagingItems.itemKey { it.id }
            ) { index ->
                val record = lazyPagingItems[index]
                if (record != null) {
                    TimeRecordItem(
                        record = record,
                        onTakePhoto = { type -> onTakePhoto(record, type) },
                        onViewPhoto = { type -> onViewPhoto(record, type) },
                        onSharePhoto = { type -> onSharePhoto(record, type) },
                        onDeletePhoto = { type -> onDeletePhoto(record, type) },
                        onEditClick = { onEditRecord(record) },
                        onDeleteClick = { onDeleteRecord(record) }
                    )
                } else {
                    LoadingTimeRecordItem()
                }
            }

            // 로딩 상태 표시
            when (lazyPagingItems.loadState.append) {
                is LoadState.Loading -> {
                    item { LoadingIndicator() }
                }
                is LoadState.Error -> {
                    item { ErrorItem { lazyPagingItems.retry() } }
                }
                else -> {}
            }
        }

        // 새 기록 추가 버튼
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = {
                    viewModel.addRecord("")
                    scope.launch {
                        delay(100)
                        listState.animateScrollToItem(0)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add"
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "새 출근 기록 추가",
                    fontSize = 16.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}

// LoadingTimeRecordItem, LoadingIndicator, ErrorItem, TimeRecordItem 함수는 기존 코드 유지
@Composable
fun LoadingTimeRecordItem() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(100.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center),
                strokeWidth = 2.dp
            )
        }
    }
}

@Composable
fun LoadingIndicator() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(32.dp),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
fun ErrorItem(onRetry: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "데이터를 불러오는 중 오류가 발생했습니다",
                color = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = onRetry) {
                Text("다시 시도")
            }
        }
    }
}

@Composable
fun TimeRecordItem(
    record: TimeRecord,
    onTakePhoto: (PhotoType) -> Unit,
    onViewPhoto: (PhotoType) -> Unit,
    onSharePhoto: (PhotoType) -> Unit,
    onDeletePhoto: (PhotoType) -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val dateFormat = SimpleDateFormat("yyyy년 MM월 dd일 (E)", Locale.KOREA)
    val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.KOREA)

    var expanded by remember { mutableStateOf(false) }
    var showSharePhotoDialog by remember { mutableStateOf(false) }
    val availablePhotos = PhotoType.entries.filter { type ->
        type.reference(record)?.let { it != EXPIRED_PHOTO } == true
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateFormat.format(Date(record.timestamp)),
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = timeFormat.format(Date(record.timestamp)),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (record.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = record.note,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PhotoType.entries.forEach { type ->
                        val reference = type.reference(record)
                        if (reference == EXPIRED_PHOTO) {
                            Text("${type.label} 사진 보관 기간 만료", style = MaterialTheme.typography.bodySmall)
                        } else if (reference != null) {
                            TextButton(onClick = { onViewPhoto(type) }) {
                                Icon(Icons.Default.Photo, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("${type.label} 사진 보기")
                            }
                        }
                    }
                }

                Box {
                    IconButton(onClick = { expanded = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More Options"
                        )
                    }

                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        PhotoType.entries.forEach { type ->
                            val reference = type.reference(record)
                            val hasPhoto = reference != null && reference != EXPIRED_PHOTO
                            DropdownMenuItem(
                                text = { Text("${type.label} 사진 ${if (hasPhoto) "다시 촬영" else "촬영"}") },
                                onClick = { expanded = false; onTakePhoto(type) },
                                leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) }
                            )
                            if (hasPhoto) {
                                DropdownMenuItem(
                                    text = { Text("${type.label} 사진 삭제") },
                                    onClick = { expanded = false; onDeletePhoto(type) },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) }
                                )
                            }
                        }
                        if (availablePhotos.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("사진 공유") },
                                onClick = {
                                    expanded = false
                                    if (availablePhotos.size == 1) onSharePhoto(availablePhotos.single())
                                    else showSharePhotoDialog = true
                                },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("메모 수정") },
                            onClick = {
                                onEditClick()
                                expanded = false
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Edit"
                                )
                            }
                        )

                        DropdownMenuItem(
                            text = { Text("기록 삭제") },
                            onClick = {
                                onDeleteClick()
                                expanded = false
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete"
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showSharePhotoDialog) {
        AlertDialog(
            onDismissRequest = { showSharePhotoDialog = false },
            title = { Text("공유할 사진 선택") },
            text = {
                Column {
                    availablePhotos.forEach { type ->
                        TextButton(onClick = {
                            showSharePhotoDialog = false
                            onSharePhoto(type)
                        }) { Text("${type.label} 사진") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSharePhotoDialog = false }) { Text("취소") }
            }
        )
    }
}

