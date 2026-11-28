package com.golpoton.synchronicity.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for querying and maintaining verified synced-file records.
 */
@Dao
interface SyncedFileDao {

    /** Finds a previously synced record for a specific local path and folder mapping. */
    @Query("SELECT * FROM synced_files WHERE localPath = :localPath AND mappingId = :mappingId LIMIT 1")
    suspend fun findByLocalPathAndMapping(localPath: String, mappingId: String): SyncedFileEntity?

    /** Inserts or updates a verified synced file entry. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncedFileEntity)

    /** Returns verified files older than [cutoffMs] that are eligible for remote re-check before deletion. */
    @Query("SELECT * FROM synced_files WHERE mappingId = :mappingId AND verifiedOnServer = 1 AND capturedAtMs <= :cutoffMs")
    suspend fun getDeletionCandidates(mappingId: String, cutoffMs: Long): List<SyncedFileEntity>

    /** Deletes a single record after the local file has been deleted or removed from disk. */
    @Query("DELETE FROM synced_files WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Removes all records associated with a deleted folder mapping. */
    @Query("DELETE FROM synced_files WHERE mappingId = :mappingId")
    suspend fun deleteByMappingId(mappingId: String)

    /** Observes the total count of verified backed-up files. */
    @Query("SELECT COUNT(*) FROM synced_files WHERE verifiedOnServer = 1")
    fun observeSyncedFileCount(): Flow<Int>

    /** Observes the cumulative size in bytes of verified backed-up files. */
    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM synced_files WHERE verifiedOnServer = 1")
    fun observeTotalSyncedBytes(): Flow<Long>

    /** Clears the entire sync tracking table. */
    @Query("DELETE FROM synced_files")
    suspend fun clearAll()
}
