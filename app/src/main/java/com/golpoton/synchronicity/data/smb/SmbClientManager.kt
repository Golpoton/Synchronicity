package com.golpoton.synchronicity.data.smb

import android.content.Context
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.data.model.SmbConfig
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.msfscc.fileinformation.FileStandardInformation
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.rapid7.client.dcerpc.mssrvs.ServerService
import com.rapid7.client.dcerpc.transport.SMBTransportFactories
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Metadata for a visible SMB disk share returned by SRVSVC enumeration. */
data class SmbShareInfo(
    val name: String,
    val remark: String = ""
)

/** Directory or file item inside an SMB share used by the server file explorer. */
data class SmbDirectoryEntry(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean = true,
    val sizeBytes: Long = 0L
)

/** Result status of a single file upload attempt. */
enum class SmbUploadOutcome {
    UPLOADED,
    SKIPPED_ALREADY_EXISTS
}

/** Final outcome, resolved remote path (accounting for collision renames), and verified size. */
data class SmbUploadResult(
    val outcome: SmbUploadOutcome,
    val finalRemotePath: String,
    val remoteSize: Long
)

/**
 * Holds an active SMB client/connection/session/share chain and closes all resources safely.
 */
class SmbSessionHandle(
    private val client: SMBClient,
    private val connection: Connection,
    private val session: Session,
    val diskShare: DiskShare
) : AutoCloseable {
    override fun close() {
        runCatching { diskShare.close() }
        runCatching { session.close() }
        runCatching { connection.close() }
        runCatching { client.close() }
    }
}

/**
 * Wraps SMBJ and Rapid7 DCERPC operations for SMB2/SMB3 communication:
 * - Share discovery (SRVSVC)
 * - Directory browsing and creation
 * - Atomic uploads (.tmp -> rename -> size verification)
 * - Remote existence & size verification prior to local deletion
 */
class SmbClientManager(private val context: Context) {

    private fun createClient(): SMBClient {
        val cfg = com.hierynomus.smbj.SmbConfig.builder()
            .withTimeout(30, TimeUnit.SECONDS)
            .withSoTimeout(60, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build()
        return SMBClient(cfg)
    }

    private fun buildAuthContext(config: SmbConfig): AuthenticationContext {
        if (config.anonymous || config.username.isBlank()) {
            return AuthenticationContext.anonymous()
        }
        val rawUser = config.username.trim()
        return if (rawUser.contains("\\")) {
            val parts = rawUser.split("\\", limit = 2)
            AuthenticationContext(parts[1], config.password.toCharArray(), parts[0])
        } else {
            AuthenticationContext(rawUser, config.password.toCharArray(), null)
        }
    }

    /**
     * Connects to the SMB server, authenticates, and opens a [DiskShare] session.
     * Callers are responsible for closing the returned [SmbSessionHandle].
     */
    suspend fun openShareSession(config: SmbConfig, shareOverride: String? = null): Result<SmbSessionHandle> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetShare = shareOverride?.trim()?.takeIf { it.isNotEmpty() } ?: config.shareName.trim()
                require(config.host.isNotBlank()) { context.getString(R.string.smb_err_host_empty) }
                require(targetShare.isNotBlank()) { context.getString(R.string.smb_err_share_empty) }

                val client = createClient()
                try {
                    val connection = client.connect(config.host.trim(), config.port)
                    val session = connection.authenticate(buildAuthContext(config))
                    val share = session.connectShare(targetShare)
                    val diskShare = (share as? DiskShare)
                        ?: error(context.getString(R.string.smb_err_not_disk_share, targetShare))
                    SmbSessionHandle(client, connection, session, diskShare)
                } catch (t: Throwable) {
                    runCatching { client.close() }
                    throw t
                }
            }
        }

    /**
     * Enumerates available disk shares on the SMB server using the SRVSVC RPC service,
     * filtering out administrative hidden shares ending with '$'.
     */
    suspend fun listShares(config: SmbConfig): Result<List<SmbShareInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.host.isNotBlank()) { context.getString(R.string.smb_err_enter_host) }
            val client = createClient()
            try {
                client.connect(config.host.trim(), config.port).use { connection ->
                    connection.authenticate(buildAuthContext(config)).use { session ->
                        val transport = SMBTransportFactories.SRVSVC.getTransport(session)
                        val service = ServerService(transport)
                        val shares = runCatching {
                            service.shares1
                                .filter { info ->
                                    val baseType = info.type and 0x0FFFFFFF
                                    baseType == 0 && !info.netName.endsWith("$")
                                }
                                .map { info ->
                                    SmbShareInfo(
                                        name = info.netName,
                                        remark = info.remark.orEmpty()
                                    )
                                }
                        }.getOrElse {
                            service.shares0
                                .filter { !it.netName.endsWith("$") }
                                .map { SmbShareInfo(name = it.netName) }
                        }
                        shares.sortedBy { it.name.lowercase() }
                    }
                }
            } finally {
                runCatching { client.close() }
            }
        }
    }

    /**
     * Tests server reachability and authentication, optionally listing discovered shares
     * or verifying access to a specific share.
     */
    suspend fun testConnection(config: SmbConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.host.isNotBlank()) { context.getString(R.string.smb_err_enter_host) }
            val client = createClient()
            try {
                client.connect(config.host.trim(), config.port).use { connection ->
                    connection.authenticate(buildAuthContext(config)).use { session ->
                        if (config.shareName.isBlank()) {
                            val discovered = runCatching {
                                val transport = SMBTransportFactories.SRVSVC.getTransport(session)
                                ServerService(transport).shares1
                                    .filter { (it.type and 0x0FFFFFFF) == 0 && !it.netName.endsWith("$") }
                                    .map { it.netName }
                            }.getOrDefault(emptyList())

                            if (discovered.isNotEmpty()) {
                                context.getString(
                                    R.string.smb_test_ok_with_shares,
                                    config.host,
                                    config.port,
                                    connection.negotiatedProtocol.dialect.toString(),
                                    discovered.joinToString(", ")
                                )
                            } else {
                                context.getString(
                                    R.string.smb_test_ok,
                                    config.host,
                                    config.port,
                                    connection.negotiatedProtocol.dialect.toString()
                                )
                            }
                        } else {
                            val share = session.connectShare(config.shareName.trim())
                            val diskShare = (share as? DiskShare)
                                ?: error(context.getString(R.string.smb_err_share_not_volume, config.shareName))
                            diskShare.use {
                                it.list("")
                            }
                            context.getString(
                                R.string.smb_test_ok_share,
                                config.host,
                                config.shareName,
                                connection.negotiatedProtocol.dialect.toString()
                            )
                        }
                    }
                }
            } finally {
                runCatching { client.close() }
            }
        }
    }

    /**
     * Lists subdirectories and files inside [shareName]/[relativePath], hiding ".", "..", and ".tmp_*".
     */
    suspend fun listEntries(
        config: SmbConfig,
        shareName: String,
        relativePath: String
    ): Result<List<SmbDirectoryEntry>> = withContext(Dispatchers.IO) {
        openShareSession(config, shareOverride = shareName).mapCatching { handle ->
            handle.use {
                val smbPath = normalizeToSmbPath(relativePath)
                val items = it.diskShare.list(smbPath)
                items.asSequence()
                    .mapNotNull { info ->
                        val name = info.fileName
                        if (name == "." || name == ".." || name.startsWith(".tmp_")) {
                            return@mapNotNull null
                        }
                        val isDir = EnumWithValue.EnumUtils.isSet(
                            info.fileAttributes,
                            FileAttributes.FILE_ATTRIBUTE_DIRECTORY
                        )
                        val childRel = if (relativePath.trim('/').isEmpty()) {
                            name
                        } else {
                            "${relativePath.trim('/')}/$name"
                        }
                        SmbDirectoryEntry(
                            name = name,
                            relativePath = childRel,
                            isDirectory = isDir,
                            sizeBytes = info.endOfFile
                        )
                    }
                    .sortedWith(compareBy<SmbDirectoryEntry> { !it.isDirectory }.thenBy { entry -> entry.name.lowercase() })
                    .toList()
            }
        }
    }

    /** Creates [relativePath] (and any missing parent directories) on [shareName]. */
    suspend fun createDirectory(
        config: SmbConfig,
        shareName: String,
        relativePath: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        openShareSession(config, shareOverride = shareName).mapCatching { handle ->
            handle.use {
                ensureDirectoriesExist(it.diskShare, relativePath)
            }
        }
    }

    /** Recursively ensures every segment of [relativeDirPath] exists on [diskShare]. */
    fun ensureDirectoriesExist(diskShare: DiskShare, relativeDirPath: String) {
        val parts = relativeDirPath.replace('\\', '/').trim('/').split('/').filter { it.isNotBlank() }
        var current = ""
        for (part in parts) {
            current = if (current.isEmpty()) part else "$current\\$part"
            if (!diskShare.folderExists(current)) {
                diskShare.mkdir(current)
            }
        }
    }

    /** Queries the remote file byte size (`endOfFile`), or returns null if the file does not exist. */
    fun getRemoteFileSize(diskShare: DiskShare, relativeFilePath: String): Long? {
        val smbPath = normalizeToSmbPath(relativeFilePath)
        if (!diskShare.fileExists(smbPath)) return null
        return runCatching {
            diskShare.getFileInformation(smbPath, FileStandardInformation::class.java).endOfFile
        }.getOrNull()
    }

    /** Verifies directly on the SMB server that [remoteRelativePath] exists and matches [expectedSize]. */
    fun verifyRemoteFileExists(
        diskShare: DiskShare,
        remoteRelativePath: String,
        expectedSize: Long
    ): Boolean {
        val remoteSize = getRemoteFileSize(diskShare, remoteRelativePath)
        return remoteSize != null && remoteSize == expectedSize
    }

    /**
     * Safely uploads [localFile] to [desiredRelativePath] on [diskShare]:
     * 1. Resolves filename collisions (same size -> skip; different size -> append `_1`, `_2`, ...).
     * 2. Streams data into a temporary `.tmp_<uuid>_<filename>` file.
     * 3. Atomically renames the temp file to the final destination name.
     * 4. Re-queries remote size to verify transfer integrity; cleans up temp file on error.
     */
    fun uploadFileSafely(
        diskShare: DiskShare,
        localFile: File,
        desiredRelativePath: String,
        shouldAbort: () -> Boolean = { false }
    ): SmbUploadResult {
        require(localFile.exists() && localFile.isFile) {
            context.getString(R.string.smb_err_local_missing, localFile.absolutePath)
        }
        val localSize = localFile.length()

        val normalized = desiredRelativePath.replace('\\', '/').trim('/')
        val lastSlash = normalized.lastIndexOf('/')
        val parentDir = if (lastSlash > 0) normalized.substring(0, lastSlash) else ""
        val originalFileName = if (lastSlash >= 0) normalized.substring(lastSlash + 1) else normalized

        if (parentDir.isNotEmpty()) {
            ensureDirectoriesExist(diskShare, parentDir)
        }

        val resolvedRelativePath = resolveDestinationPath(
            diskShare = diskShare,
            parentDir = parentDir,
            fileName = originalFileName,
            localSize = localSize
        )

        val existingSize = getRemoteFileSize(diskShare, resolvedRelativePath)
        if (existingSize != null && existingSize == localSize) {
            return SmbUploadResult(
                outcome = SmbUploadOutcome.SKIPPED_ALREADY_EXISTS,
                finalRemotePath = resolvedRelativePath,
                remoteSize = existingSize
            )
        }

        val finalSmbPath = normalizeToSmbPath(resolvedRelativePath)
        val tempFileName = ".tmp_${UUID.randomUUID().toString().take(8)}_$originalFileName"
        val tempRelativePath = if (parentDir.isEmpty()) tempFileName else "$parentDir/$tempFileName"
        val tempSmbPath = normalizeToSmbPath(tempRelativePath)

        try {
            // Stream file contents into hidden temporary file using pipelined SMB2/3 async writes
            // (up to MAX_IN_FLIGHT_WRITES x 512 KB chunks) so Wi-Fi RTT does not stall large videos.
            diskShare.openFile(
                tempSmbPath,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OVERWRITE_IF,
                null
            ).use { smbFile ->
                val inFlight = ArrayDeque<Pair<java.util.concurrent.Future<Long>, Long>>(MAX_IN_FLIGHT_WRITES)
                try {
                    localFile.inputStream().buffered(BUFFER_SIZE).use { input ->
                        var fileOffset = 0L
                        while (true) {
                            if (shouldAbort()) {
                                throw CancellationException(context.getString(R.string.smb_err_transfer_paused))
                            }
                            val chunk = ByteArray(BUFFER_SIZE)
                            var totalRead = 0
                            while (totalRead < BUFFER_SIZE) {
                                val read = input.read(chunk, totalRead, BUFFER_SIZE - totalRead)
                                if (read <= 0) break
                                totalRead += read
                            }
                            if (totalRead <= 0) break

                            val future = smbFile.writeAsync(chunk, fileOffset, 0, totalRead)
                            inFlight.addLast(future to totalRead.toLong())
                            fileOffset += totalRead

                            while (inFlight.size >= MAX_IN_FLIGHT_WRITES) {
                                if (shouldAbort()) {
                                    throw CancellationException(context.getString(R.string.smb_err_transfer_paused))
                                }
                                val (oldestFuture, expectedBytes) = inFlight.removeFirst()
                                val written = oldestFuture.get(60, TimeUnit.SECONDS)
                                check(written == expectedBytes) {
                                    context.getString(
                                        R.string.smb_err_write_mismatch,
                                        written,
                                        expectedBytes,
                                        resolvedRelativePath
                                    )
                                }
                            }
                        }

                        while (inFlight.isNotEmpty()) {
                            if (shouldAbort()) {
                                throw CancellationException(context.getString(R.string.smb_err_transfer_paused))
                            }
                            val (future, expectedBytes) = inFlight.removeFirst()
                            val written = future.get(60, TimeUnit.SECONDS)
                            check(written == expectedBytes) {
                                context.getString(
                                    R.string.smb_err_write_mismatch,
                                    written,
                                    expectedBytes,
                                    resolvedRelativePath
                                )
                            }
                        }
                    }
                } catch (t: Throwable) {
                    inFlight.forEach { (future, _) -> runCatching { future.cancel(true) } }
                    throw t
                }
            }

            // Atomically rename temp file to its final name
            diskShare.openFile(
                tempSmbPath,
                EnumSet.of(AccessMask.DELETE, AccessMask.SYNCHRONIZE),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { tempHandle ->
                tempHandle.rename(finalSmbPath, false)
            }

            // Confirm the final file exists and has the exact expected byte length
            val verifiedSize = getRemoteFileSize(diskShare, resolvedRelativePath)
                ?: error(context.getString(R.string.smb_err_verify_missing, resolvedRelativePath))
            check(verifiedSize == localSize) {
                context.getString(
                    R.string.smb_err_verify_size,
                    verifiedSize,
                    localSize,
                    resolvedRelativePath
                )
            }

            return SmbUploadResult(
                outcome = SmbUploadOutcome.UPLOADED,
                finalRemotePath = resolvedRelativePath,
                remoteSize = verifiedSize
            )
        } catch (t: Throwable) {
            runCatching {
                if (diskShare.fileExists(tempSmbPath)) {
                    diskShare.rm(tempSmbPath)
                }
            }
            throw t
        }
    }

    /**
     * Resolves filename collisions without overwriting different files:
     * if a remote file exists with a different size, appends `_1`, `_2`, etc.
     */
    private fun resolveDestinationPath(
        diskShare: DiskShare,
        parentDir: String,
        fileName: String,
        localSize: Long
    ): String {
        val candidateBase = if (parentDir.isEmpty()) fileName else "$parentDir/$fileName"
        val baseSize = getRemoteFileSize(diskShare, candidateBase)
        if (baseSize == null || baseSize == localSize) {
            return candidateBase
        }

        val dotIdx = fileName.lastIndexOf('.')
        val stem = if (dotIdx > 0) fileName.substring(0, dotIdx) else fileName
        val ext = if (dotIdx > 0) fileName.substring(dotIdx) else ""

        var index = 1
        while (index <= 999) {
            val altName = "${stem}_$index$ext"
            val altPath = if (parentDir.isEmpty()) altName else "$parentDir/$altName"
            val altSize = getRemoteFileSize(diskShare, altPath)
            if (altSize == null || altSize == localSize) {
                return altPath
            }
            index++
        }
        return candidateBase
    }

    private fun normalizeToSmbPath(relativePath: String): String {
        return relativePath.replace('/', '\\').trim('\\')
    }

    companion object {
        private const val BUFFER_SIZE = 512 * 1024
        private const val MAX_IN_FLIGHT_WRITES = 3
    }
}
