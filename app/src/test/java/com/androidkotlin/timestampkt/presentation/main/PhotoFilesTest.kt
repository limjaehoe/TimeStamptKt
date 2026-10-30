package com.androidkotlin.timestampkt.presentation.main

import com.androidkotlin.timestampkt.domain.model.TimeRecord
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PhotoFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `deleting records removes both linked internal photos and preserves unrelated files`() {
        val photos = folder.newFolder("photos")
        val arrival = File(photos, "123_aa.jpg").apply { writeText("arrival") }
        val departure = File(photos, "124_bb.jpg").apply { writeText("departure") }
        val unrelated = File(photos, "125_cc.jpg").apply { writeText("keep") }
        val records = listOf(
            TimeRecord("a", 1, "", "workday-photo:123_aa.jpg", "workday-photo:124_bb.jpg"),
            TimeRecord("b", 2, "", "content://media/external/images/123", null)
        )

        assertTrue(deleteRecordPhotoFiles(folder.root, records))
        assertFalse(arrival.exists())
        assertFalse(departure.exists())
        assertTrue(unrelated.exists())
    }

    @Test
    fun `gallery and invalid paths cannot resolve to internal photo files`() {
        assertNull(internalPhotoFile(folder.root, "content://media/external/images/123"))
        assertNull(internalPhotoFile(folder.root, "workday-photo:../private.jpg"))
        assertNull(internalPhotoFile(folder.root, EXPIRED_PHOTO))
    }
}
