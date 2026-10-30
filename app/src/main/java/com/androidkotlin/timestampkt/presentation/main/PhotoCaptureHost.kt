package com.androidkotlin.timestampkt.presentation.main

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import java.io.File

@Composable
internal fun rememberPhotoCapture(viewModel: MainViewModel): (TimeRecord, PhotoType) -> Unit {
    val context = LocalContext.current
    var recordId by rememberSaveable { mutableStateOf<String?>(null) }
    var filePath by rememberSaveable { mutableStateOf<String?>(null) }
    var photoType by rememberSaveable { mutableStateOf<String?>(null) }
    var previousPhoto by rememberSaveable { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        viewModel.clearForegroundSuppression()
        val id = recordId
        val file = filePath?.let(::File)
        val type = photoType?.let { name -> PhotoType.entries.firstOrNull { it.name == name } }
        val previous = previousPhoto
        recordId = null
        filePath = null
        photoType = null
        previousPhoto = null
        if (success && id != null && file != null && type != null) {
            viewModel.saveCapturedPhoto(id, type, previous, file)
        } else {
            file?.delete()
        }
    }

    return { record, type ->
        try {
            val directory = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File.createTempFile("workday_", ".jpg", directory)
            recordId = record.id
            filePath = file.absolutePath
            photoType = type.name
            previousPhoto = type.reference(record)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
            viewModel.suppressNextForeground()
            launcher.launch(uri)
        } catch (e: Exception) {
            viewModel.clearForegroundSuppression()
            filePath?.let { File(it).delete() }
            recordId = null
            filePath = null
            photoType = null
            previousPhoto = null
            Toast.makeText(context, "카메라를 열 수 없습니다", Toast.LENGTH_LONG).show()
        }
    }
}
