package com.androidkotlin.timestampkt.presentation.main

import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.androidkotlin.timestampkt.data.local.database.TimeRecordDatabase
import com.androidkotlin.timestampkt.data.repository.LeaveRepositoryImpl
import com.androidkotlin.timestampkt.data.repository.TimeRecordRepositoryImpl
import com.androidkotlin.timestampkt.domain.model.*
import com.androidkotlin.timestampkt.domain.usecase.ExportTimeRecordsBackupUseCase
import com.androidkotlin.timestampkt.domain.usecase.ImportTimeRecordsBackupUseCase
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, UUID.randomUUID().toString()).apply { mkdir() }
    private val db = Room.inMemoryDatabaseBuilder(context, TimeRecordDatabase::class.java).build()
    private val times = TimeRecordRepositoryImpl(db.timeRecordDao())
    private val leaves = LeaveRepositoryImpl(db.leaveDao())
    private val snapshot = ExportTimeRecordsBackupUseCase(times, leaves, db)
    private val apply = ImportTimeRecordsBackupUseCase(times, leaves, db)
    private val record = TimeRecord("shift", 1000, "memo", "gallery-arrival", "gallery-departure", 32401000, true)
    private val data = BackupRecords(listOf(record, TimeRecord("expired", photoUri = EXPIRED_PHOTO)),
        listOf(LeaveRecord(date = "2026-12-01")), listOf(LeaveYearSetting(2026, 15.0)))
    private fun jpeg(color: Int): ByteArray {
        val image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        return try {
            image.eraseColor(color)
            ByteArrayOutputStream().also { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }.toByteArray()
        } finally {
            image.recycle()
        }
    }
    private val photos = mapOf("gallery-arrival" to jpeg(Color.BLUE), "gallery-departure" to jpeg(Color.RED))
    private fun archive(zip: Boolean = true) = File(root, "backup").also { file ->
        writeBackupFile(file, data, zip) { photos.getValue(it).inputStream() }
    }
    private fun prepare(file: File) = file.inputStream().use { prepareBackup(it, root) }

    @After fun cleanup() {
        db.close()
        root.deleteRecursively()
    }

    @Test fun zipRoundTripPreservesBothPhotoSlotsAndLeaveData() = runBlocking {
        val backup = archive()
        times.addRecord(TimeRecord("unrelated"))
        val ready = prepare(backup)
        assertEquals(listOf("unrelated"), snapshot().records.map { it.id })
        assertEquals(2, ready.photos.size)
        ready.install(root) { apply(it) }
        val restored = snapshot()
        val r = restored.records.single { it.id == "shift" }
        assertEquals(record, r.copy(photoUri = record.photoUri, departurePhotoUri = record.departurePhotoUri))
        assertArrayEquals(photos.getValue(record.photoUri!!), internalPhotoFile(root, r.photoUri!!)!!.readBytes())
        assertArrayEquals(photos.getValue(record.departurePhotoUri!!), internalPhotoFile(root, r.departurePhotoUri!!)!!.readBytes())
        assertEquals(EXPIRED_PHOTO, restored.records.single { it.id == "expired" }.photoUri)
        assertEquals(data.leaveRecords, restored.leaveRecords)
        assertEquals(data.leaveYearSettings, restored.leaveYearSettings)
        assertFalse(ready.directory.exists())
    }

    @Test fun legacyAndNewJsonHaveNoPhotoLinks() {
        val legacy = """{"schemaVersion":1,"records":[{"id":"old","timestamp":1,"photoUri":"ignored"}]}"""
        assertNull(prepareBackup(legacy.byteInputStream(), root).data.records.single().photoUri)
        val ready = prepare(archive(false))
        assertFalse(ready.includesPhotos)
        assertEquals(record.copy(photoUri = null, departurePhotoUri = null), ready.data.records.first())
        assertTrue(ready.photos.isEmpty())
    }

    @Test fun malformedOrIncompleteZipNeverReachesLiveStorage() {
        val original = archive()
        val truncated = original.readBytes().dropLast(22).toByteArray()
        assertTrue(runCatching { prepareBackup(truncated.inputStream(), root) }.isFailure)
        val missing = File(root, "missing.zip")
        ZipFile(original).use { source ->
            ZipOutputStream(missing.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("workday-v1.json"))
                source.getInputStream(source.getEntry("workday-v1.json")).use { it.copyTo(zip) }
            }
        }
        assertTrue(runCatching { prepare(missing) }.isFailure)
        assertTrue(root.listFiles()!!.none { it.isDirectory })
    }

    @Test fun failedDatabaseCommitKeepsOldRecordsAndRemovesInstalledPhotos() = runBlocking {
        times.addRecord(TimeRecord("original"))
        db.openHelper.writableDatabase.execSQL("""CREATE TRIGGER fail_import BEFORE INSERT ON leave_records
            BEGIN SELECT RAISE(ABORT, 'rollback test'); END""")
        val ready = prepare(archive())
        assertTrue(runCatching { ready.install(root) { apply(it) } }.isFailure)
        assertEquals(listOf("original"), snapshot().records.map { it.id })
        assertTrue(File(root, "photos").listFiles().orEmpty().isEmpty())
    }
}
