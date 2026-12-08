package com.androidkotlin.timestampkt.presentation.main

import com.androidkotlin.timestampkt.domain.model.BackupRecords
import com.androidkotlin.timestampkt.domain.model.PhotoType
import com.androidkotlin.timestampkt.domain.usecase.parseBackupJson
import com.androidkotlin.timestampkt.domain.usecase.toBackupJson
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val MANIFEST = "workday-v1.json"
private const val JSON_LIMIT = 16L * 1024 * 1024
private const val PHOTO_LIMIT = 32L * 1024 * 1024
private const val ARCHIVE_LIMIT = 2L * 1024 * 1024 * 1024
private const val MAX_PHOTOS = 4096
private val archivedPhoto = Regex("""photos/([0-9]{1,16})_[a-f0-9-]{36}\.jpg""")

private fun InputStream.transferChecked(out: OutputStream, limit: Long, crc: CRC32? = null): Long {
    val buffer = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        val n = read(buffer)
        if (n == -1) return size
        size += n
        require(size <= limit) { "백업 파일의 크기 제한을 초과했습니다." }
        out.write(buffer, 0, n)
        crc?.update(buffer, 0, n)
    }
}

internal fun writeBackupFile(
    output: File, data: BackupRecords, includePhotos: Boolean,
    openPhoto: (String) -> InputStream
) {
    fun manifest(records: BackupRecords, links: Boolean): ByteArray =
        records.toBackupJson(links).toByteArray(Charsets.UTF_8).also {
            require(it.size <= JSON_LIMIT) { "기록이 너무 많아 백업할 수 없습니다." }
        }
    if (!includePhotos) {
        output.writeBytes(manifest(data, false))
        return
    }
    ZipOutputStream(output.outputStream().buffered()).use { zip ->
        zip.setLevel(1)
        var count = 0
        var total = 0L
        fun archive(ref: String?): String? {
            if (ref == null || ref == EXPIRED_PHOTO) return ref
            require(++count <= MAX_PHOTOS) { "사진 수가 백업 한도를 초과했습니다." }
            val timestamp = ref.takeIf { it.startsWith(INTERNAL_PHOTO_PREFIX) }
                ?.removePrefix(INTERNAL_PHOTO_PREFIX)?.substringBefore('_')?.toLongOrNull()
                ?: System.currentTimeMillis()
            val name = "photos/${timestamp}_${UUID.randomUUID()}.jpg"
            zip.putNextEntry(ZipEntry(name))
            val size = openPhoto(ref).use { it.transferChecked(zip, minOf(PHOTO_LIMIT, ARCHIVE_LIMIT - total)) }
            require(size > 0) { "비어 있는 사진은 백업할 수 없습니다." }
            total += size
            zip.closeEntry()
            return name
        }
        val records = data.records.map { it.copy(photoUri = archive(it.photoUri), departurePhotoUri = archive(it.departurePhotoUri)) }
        val json = manifest(data.copy(records = records), true)
        require(total + json.size <= ARCHIVE_LIMIT) { "백업 파일이 너무 큽니다." }
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(json)
        zip.closeEntry()
    }
    require(output.length() <= ARCHIVE_LIMIT) { "백업 파일이 너무 큽니다." }
}

internal data class PreparedBackup(
    val data: BackupRecords,
    val directory: File,
    val photos: List<File>,
    val includesPhotos: Boolean
) {
    // Install under fresh names before committing the links. Never overwrite live photos.
    suspend fun install(filesDir: File, replaceRecords: suspend (BackupRecords) -> Unit) {
        val installed = mutableListOf<File>()
        try {
            for (file in photos) {
                val target = requireNotNull(internalPhotoFile(filesDir, INTERNAL_PHOTO_PREFIX + file.name))
                val folder = requireNotNull(target.parentFile)
                check(folder.isDirectory || folder.mkdirs()) { "사진 폴더를 만들지 못했습니다." }
                check(!target.exists() && file.renameTo(target)) { "사진을 복원하지 못했습니다. 저장 공간을 확인해 주세요." }
                installed.add(target)
            }
            replaceRecords(data)
        } catch (error: Throwable) {
            installed.forEach { it.delete() }
            throw error
        } finally {
            directory.deleteRecursively()
        }
    }
}

internal fun prepareBackup(input: InputStream, cacheDir: File): PreparedBackup {
    val directory = File(cacheDir, "workday-restore-${UUID.randomUUID()}")
    check(directory.mkdir()) { "복원용 임시 폴더를 만들지 못했습니다." }
    try {
        val stream = input.buffered()
        stream.mark(4)
        val isZip = stream.read() == 0x50 && stream.read() == 0x4b
        stream.reset()
        if (!isZip) {
            val json = ByteArrayOutputStream().also { stream.transferChecked(it, JSON_LIMIT) }.toString("UTF-8")
            return PreparedBackup(parseBackupJson(json.removePrefix("\uFEFF"), false), directory, emptyList(), false)
        }
        // ZipFile also requires the central directory, so a truncated archive is not accepted.
        val source = File(directory, "input.zip")
        source.outputStream().use { stream.transferChecked(it, ARCHIVE_LIMIT) }
        return ZipFile(source).use { zip ->
            require(zip.size() in 1..MAX_PHOTOS + 1) { "지원하지 않는 ZIP 백업입니다." }
            val entries = zip.entries().asSequence().associateBy { it.name }
            require(entries.size == zip.size()) { "백업 파일에 중복된 항목이 있습니다." }
            fun extract(entry: ZipEntry, out: OutputStream, limit: Long) {
                require(entry.size in 1..limit) { "백업 항목 크기가 올바르지 않습니다." }
                val crc = CRC32()
                val size = zip.getInputStream(entry).use { it.transferChecked(out, entry.size, crc) }
                require(size == entry.size && crc.value == entry.crc) { "백업 파일이 손상되었습니다." }
            }
            val manifest = requireNotNull(entries[MANIFEST]) { "워크데이 사진 백업 ZIP이 아닙니다." }
            val json = ByteArrayOutputStream().also { extract(manifest, it, JSON_LIMIT) }.toString("UTF-8")
            val data = parseBackupJson(json, true)
            val links = data.records.flatMap { record -> PhotoType.entries.mapNotNull { it.reference(record) } }
                .filterNot { it == EXPIRED_PHOTO }
            require(links.size == entries.size - 1 && links.toSet() == entries.keys - MANIFEST) {
                "사진과 기록이 일치하지 않는 백업입니다."
            }
            val staged = mutableMapOf<String, File>()
            var total = manifest.size
            for (link in links) {
                val match = requireNotNull(archivedPhoto.matchEntire(link)) { "백업 사진 이름이 올바르지 않습니다." }
                val file = File(directory, "${match.groupValues[1]}_${UUID.randomUUID()}.jpg")
                val entry = entries.getValue(link)
                file.outputStream().use { extract(entry, it, minOf(PHOTO_LIMIT, ARCHIVE_LIMIT - total)) }
                total += entry.size
                staged[link] = file
            }
            fun reference(link: String?) = staged[link]?.let { INTERNAL_PHOTO_PREFIX + it.name } ?: link
            PreparedBackup(data.copy(records = data.records.map {
                it.copy(photoUri = reference(it.photoUri), departurePhotoUri = reference(it.departurePhotoUri))
            }), directory, staged.values.toList(), true)
        }.also { source.delete() }
    } catch (error: Throwable) {
        directory.deleteRecursively()
        throw error
    }
}
