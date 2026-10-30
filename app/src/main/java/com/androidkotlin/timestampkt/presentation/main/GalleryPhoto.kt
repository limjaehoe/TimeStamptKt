package com.androidkotlin.timestampkt.presentation.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val INTERNAL_PHOTO_PREFIX = "workday-photo:"
internal const val EXPIRED_PHOTO = "workday-photo-expired"

internal fun photoFile(context: Context, reference: String): File? {
    if (!reference.startsWith(INTERNAL_PHOTO_PREFIX)) return null
    val name = reference.removePrefix(INTERNAL_PHOTO_PREFIX)
    if (!name.matches(Regex("[0-9]+_[a-f0-9-]+\\.jpg"))) return null
    return File(context.filesDir, "photos/$name")
}

internal fun photoContentUri(context: Context, reference: String): android.net.Uri {
    val file = photoFile(context, reference)
    return if (file != null) FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
    else android.net.Uri.parse(reference)
}

internal fun saveWatermarkedPhoto(context: Context, file: File): String {
    val exif = ExifInterface(file.absolutePath)
    val capturedAt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        ?.let { runCatching { SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(it) }.getOrNull() }
        ?: Date(file.lastModified().takeIf { it > 0 } ?: System.currentTimeMillis())
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    require(options.outWidth > 0 && options.outHeight > 0) { "사진을 읽을 수 없습니다" }
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > 2560) sample *= 2
    val decoded = requireNotNull(BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
        inSampleSize = sample
    })) { "사진을 읽을 수 없습니다" }
    val matrix = Matrix().apply {
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
        }
    }
    val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (oriented !== decoded) decoded.recycle()
    val bitmap = oriented.copy(Bitmap.Config.ARGB_8888, true)
    oriented.recycle()
    try {
        val canvas = Canvas(bitmap)
        val text = SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.KOREA).format(capturedAt)
        val margin = bitmap.width * 0.035f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = bitmap.width * 0.045f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            setShadowLayer(textSize * 0.12f, 1f, 2f, Color.BLACK)
        }
        val baseline = bitmap.height - margin - paint.descent()
        val textWidth = paint.measureText(text)
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRoundRect(margin / 2, baseline + paint.ascent() - margin / 2,
            margin + textWidth + margin / 2, baseline + paint.descent() + margin / 2,
            margin / 2, margin / 2, background)
        canvas.drawText(text, margin, baseline, paint)

        val name = "${System.currentTimeMillis()}_${java.util.UUID.randomUUID()}.jpg"
        val directory = File(context.filesDir, "photos")
        check(directory.exists() || directory.mkdirs()) { "사진 폴더를 만들 수 없습니다" }
        val output = File(directory, name)
        try {
            output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            return INTERNAL_PHOTO_PREFIX + name
        } catch (error: Exception) {
            output.delete()
            throw error
        }
    } finally {
        bitmap.recycle()
    }
}
