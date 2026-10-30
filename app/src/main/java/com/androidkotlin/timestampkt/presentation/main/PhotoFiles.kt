package com.androidkotlin.timestampkt.presentation.main

import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.model.TimeRecord
import java.io.File

internal const val INTERNAL_PHOTO_PREFIX = "workday-photo:"

internal fun internalPhotoFile(filesDir: File, reference: String): File? {
    if (!reference.startsWith(INTERNAL_PHOTO_PREFIX)) return null
    val name = reference.removePrefix(INTERNAL_PHOTO_PREFIX)
    if (!name.matches(Regex("[0-9]+_[a-f0-9-]+\\.jpg"))) return null
    return File(filesDir, "photos/$name")
}

internal fun deleteRecordPhotoFiles(filesDir: File, records: List<TimeRecord>): Boolean {
    var success = true
    records.flatMap { record -> PhotoType.entries.mapNotNull { it.reference(record) } }
        .distinct().mapNotNull { internalPhotoFile(filesDir, it) }.forEach { file ->
            if (file.exists() && !file.delete()) success = false
        }
    return success
}
