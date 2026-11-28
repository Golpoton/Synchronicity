package com.golpoton.synchronicity

import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.SortMode
import com.golpoton.synchronicity.sync.PhotoMetadataHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

/**
 * Unit tests verifying remote path computation, year sorting, and media file detection.
 */
class PhotoMetadataHelperTest {

    @Test
    fun computeRemoteRelativePath_sortsPhotosByYear() {
        val root = File("/storage/emulated/0/DCIM/Camera")
        val photo = File("/storage/emulated/0/DCIM/Camera/IMG_20250412.jpg")
        val mapping = FolderMapping(
            localPath = root.absolutePath,
            remoteRelativePath = "Fotky",
            sortMode = SortMode.BY_YEAR
        )
        val ts = ZonedDateTime.of(2025, 4, 12, 14, 30, 0, 0, java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()

        val result = PhotoMetadataHelper.computeRemoteRelativePath(mapping, root, photo, ts)
        assertEquals("Fotky/2025/IMG_20250412.jpg", result)
    }

    @Test
    fun computeRemoteRelativePath_preservesSubfoldersWithYear() {
        val root = File("/storage/emulated/0/Pictures")
        val photo = File("/storage/emulated/0/Pictures/Dovolena/beach.png")
        val mapping = FolderMapping(
            localPath = root.absolutePath,
            remoteRelativePath = "Obrázky",
            sortMode = SortMode.BY_YEAR_KEEP_SUBFOLDERS
        )
        val ts = ZonedDateTime.of(2024, 7, 20, 10, 0, 0, 0, java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()

        val result = PhotoMetadataHelper.computeRemoteRelativePath(mapping, root, photo, ts)
        assertEquals("Obrázky/2024/Dovolena/beach.png", result)
    }

    @Test
    fun computeRemoteRelativePath_keepsStructureForGeneralFiles() {
        val root = File("/storage/emulated/0/Documents")
        val doc = File("/storage/emulated/0/Documents/Faktury/2026/faktura.pdf")
        val mapping = FolderMapping(
            localPath = root.absolutePath,
            remoteRelativePath = "Dokumenty",
            sortMode = SortMode.KEEP_STRUCTURE
        )

        val result = PhotoMetadataHelper.computeRemoteRelativePath(mapping, root, doc, 0L)
        assertEquals("Dokumenty/Faktury/2026/faktura.pdf", result)
    }

    @Test
    fun isMediaFile_detectsPhotosAndVideos() {
        assertTrue(PhotoMetadataHelper.isMediaFile(File("test.jpg")))
        assertTrue(PhotoMetadataHelper.isMediaFile(File("test.HEIC")))
        assertTrue(PhotoMetadataHelper.isMediaFile(File("clip.mp4")))
        assertFalse(PhotoMetadataHelper.isMediaFile(File("report.pdf")))
    }
}
