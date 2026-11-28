package com.golpoton.synchronicity.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room database record tracking a file that has been uploaded and size-verified on the SMB server.
 * Used both for incremental sync (skipping unchanged files) and safe auto-deletion lookup.
 */
@Entity(
    tableName = "synced_files",
    indices = [
        Index(value = ["localPath", "mappingId"], unique = true),
        Index(value = ["mappingId"])
    ]
)
data class SyncedFileEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val mappingId: String,
    val localPath: String,
    val fileName: String,
    val fileSize: Long,
    val lastModifiedMs: Long,
    /** EXIF capture timestamp (or file mtime fallback) used to calculate retention age. */
    val capturedAtMs: Long,
    val remoteShare: String,
    val remotePath: String,
    val syncedAtMs: Long,
    val verifiedOnServer: Boolean = true
)
