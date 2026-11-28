package com.golpoton.synchronicity.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Determines which files inside a mapped local directory are included in synchronization.
 */
@Serializable
enum class MediaFilter {
    /** Only image and video files (JPG, HEIC, RAW, MP4, MOV, etc.). */
    PHOTOS_AND_VIDEOS,
    /** Every regular file found inside the local directory tree. */
    ALL_FILES
}

/**
 * Determines how files are organized inside the target directory on the SMB share.
 */
@Serializable
enum class SortMode {
    /** Places media files into year subfolders based on EXIF capture date (e.g., 2026/IMG_01.jpg). */
    BY_YEAR,
    /** Places media files into year subfolders while preserving their relative phone subfolder path. */
    BY_YEAR_KEEP_SUBFOLDERS,
    /** Preserves the exact relative directory hierarchy from the phone without year grouping. */
    KEEP_STRUCTURE
}

/**
 * Defines a single synchronization rule mapping a local phone/SD folder to an SMB share folder.
 *
 * @property id Unique identifier used to link synced file records in Room.
 * @property localPath Absolute filesystem path on internal storage or removable SD card.
 * @property remoteShareName Target SMB share name (e.g., "Server_HQ" or "Disk2").
 * @property remoteRelativePath Relative subdirectory inside [remoteShareName].
 * @property mediaFilter Filter controlling which file types are synchronized.
 * @property sortMode Folder organization strategy on the server.
 * @property enabled Whether this mapping participates in scheduled/manual sync runs.
 */
@Serializable
data class FolderMapping(
    val id: String = UUID.randomUUID().toString(),
    val localPath: String,
    val remoteShareName: String = "",
    val remoteRelativePath: String,
    val mediaFilter: MediaFilter = MediaFilter.PHOTOS_AND_VIDEOS,
    val sortMode: SortMode = SortMode.BY_YEAR,
    val enabled: Boolean = true
) {
    /** Human-readable local path label (e.g., "Interní: DCIM/Camera" or "SD (xxxx): DCIM"). */
    val displayLocalName: String
        get() = com.golpoton.synchronicity.sync.StoragePathHelper.formatDisplayPath(localPath)

    /** Localized human-readable local path label using [context] resources. */
    fun displayLocalName(context: android.content.Context): String =
        com.golpoton.synchronicity.sync.StoragePathHelper.formatDisplayPath(context, localPath)

    /** Human-readable relative remote path ("/" when targeting the share root). */
    val displayRemoteName: String
        get() = remoteRelativePath.trim('/').ifBlank { "/" }

    /** Returns this mapping's share name, falling back to [defaultShare] for legacy configs. */
    fun effectiveShareName(defaultShare: String): String =
        remoteShareName.trim().ifBlank { defaultShare.trim() }
}
