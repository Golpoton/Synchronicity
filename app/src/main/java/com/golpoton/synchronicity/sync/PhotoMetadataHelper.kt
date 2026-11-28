package com.golpoton.synchronicity.sync

import androidx.exifinterface.media.ExifInterface
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.SortMode
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Inspects file types, extracts EXIF capture timestamps, and computes destination paths
 * on the SMB server according to the mapping's [SortMode].
 */
object PhotoMetadataHelper {

    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "heic", "heif", "webp", "dng", "raw", "cr2", "cr3", "nef", "arw", "raf", "orf"
    )

    private val videoExtensions = setOf(
        "mp4", "mov", "mkv", "3gp", "avi", "m4v", "webm"
    )

    private val exifFormats = listOf(
        "yyyy:MM:dd HH:mm:ss",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy:MM:dd HH:mm:ssXXX"
    )

    /** Returns true if [file] has a recognized photo/RAW image extension. */
    fun isImageFile(file: File): Boolean {
        return file.extension.lowercase(Locale.ROOT) in imageExtensions
    }

    /** Returns true if [file] has a recognized video extension. */
    fun isVideoFile(file: File): Boolean {
        return file.extension.lowercase(Locale.ROOT) in videoExtensions
    }

    /** Returns true if [file] is either a recognized photo or video file. */
    fun isMediaFile(file: File): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in imageExtensions || ext in videoExtensions
    }

    /** Filters out hidden files, Android MediaStore pending/trashed placeholders, and temp files. */
    fun shouldSkipFile(file: File): Boolean {
        val name = file.name
        return !file.isFile ||
            name.startsWith(".") ||
            name.startsWith(".trashed-") ||
            name.startsWith(".pending-") ||
            name.endsWith(".tmp")
    }

    /**
     * Reads the original photo capture time from EXIF headers (`DateTimeOriginal`,
     * `DateTimeDigitized`, or `DateTime`), falling back to filesystem `lastModified`.
     */
    fun extractCaptureTimestampMs(file: File): Long {
        if (isImageFile(file)) {
            val exifTs = runCatching {
                val exif = ExifInterface(file.absolutePath)
                val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                parseExifDate(raw)
            }.getOrNull()
            if (exifTs != null && exifTs > 0L) {
                return exifTs
            }
        }
        return file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
    }

    private fun parseExifDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
        for (pattern in exifFormats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(cleaned)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return null
    }

    /**
     * Computes the target relative SMB path inside the share for [file], applying
     * year sorting and/or preserving phone subdirectories based on [mapping.sortMode].
     */
    fun computeRemoteRelativePath(
        mapping: FolderMapping,
        rootDir: File,
        file: File,
        capturedAtMs: Long
    ): String {
        val base = mapping.remoteRelativePath.replace('\\', '/').trim('/')
        val parentFile = file.parentFile
        val relativeSubdir = if (parentFile != null) {
            runCatching {
                parentFile.relativeTo(rootDir).path.replace('\\', '/').trim('/')
            }.getOrDefault("")
        } else {
            ""
        }

        val year = Instant.ofEpochMilli(capturedAtMs)
            .atZone(ZoneId.systemDefault())
            .year
            .toString()

        val isMedia = isMediaFile(file)
        val segments = mutableListOf<String>()
        if (base.isNotEmpty()) segments.add(base)

        when (mapping.sortMode) {
            SortMode.BY_YEAR -> {
                if (isMedia) {
                    segments.add(year)
                } else if (relativeSubdir.isNotEmpty()) {
                    segments.add(relativeSubdir)
                }
            }

            SortMode.BY_YEAR_KEEP_SUBFOLDERS -> {
                if (isMedia) {
                    segments.add(year)
                }
                if (relativeSubdir.isNotEmpty()) {
                    segments.add(relativeSubdir)
                }
            }

            SortMode.KEEP_STRUCTURE -> {
                if (relativeSubdir.isNotEmpty()) {
                    segments.add(relativeSubdir)
                }
            }
        }

        segments.add(file.name)
        return segments.filter { it.isNotBlank() }.joinToString("/")
    }
}
