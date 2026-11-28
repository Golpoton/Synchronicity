package com.golpoton.synchronicity.sync

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.golpoton.synchronicity.R
import java.io.File

/** Describes a mounted storage volume (internal shared storage or removable SD card). */
data class StorageRootInfo(
    val label: String,
    val rootDir: File,
    val isRemovable: Boolean
)

/**
 * Resolves Android storage volumes, converts system SAF `OpenDocumentTree` URIs
 * into filesystem paths (supporting both internal storage and SD cards), and formats display labels.
 */
object StoragePathHelper {

    /** Returns all mounted storage volumes (internal + removable SD cards) visible to the app. */
    fun getAvailableStorageRoots(context: Context): List<StorageRootInfo> {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val volumes = sm?.storageVolumes.orEmpty()
        val roots = volumes.mapNotNull { vol ->
            val dir = vol.directory ?: return@mapNotNull null
            if (!dir.exists()) return@mapNotNull null
            val label = when {
                vol.isPrimary -> context.getString(R.string.storage_internal)
                vol.isRemovable -> vol.getDescription(context).takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.storage_sd_card)
                else -> vol.getDescription(context).takeIf { it.isNotBlank() } ?: dir.name
            }
            StorageRootInfo(
                label = label,
                rootDir = dir,
                isRemovable = vol.isRemovable
            )
        }
        if (roots.isNotEmpty()) return roots
        val primary = Environment.getExternalStorageDirectory()
        return listOf(
            StorageRootInfo(
                label = context.getString(R.string.storage_internal),
                rootDir = primary,
                isRemovable = false
            )
        )
    }

    /**
     * Converts an `ACTION_OPEN_DOCUMENT_TREE` [treeUri] (e.g., `primary:DCIM/Camera`
     * or `3742-130D:DCIM`) into an absolute filesystem path, or null if unsupported.
     */
    fun resolveTreeUriToPath(context: Context, treeUri: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val parts = docId.split(":", limit = 2)
        val volumeId = parts[0]
        val relPath = parts.getOrElse(1) { "" }.trim('/')

        val rootDir: File? = if (volumeId.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory()
        } else {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes
                ?.firstOrNull { it.uuid?.equals(volumeId, ignoreCase = true) == true }
                ?.directory
                ?: File("/storage/$volumeId").takeIf { it.exists() }
        }

        if (rootDir == null) return null
        return if (relPath.isEmpty()) {
            rootDir.absolutePath
        } else {
            File(rootDir, relPath).absolutePath
        }
    }

    /**
     * Formats an absolute local path into a clean localized UI label.
     * Safe to call inside Compose Previews where `Environment.getExternalStorageDirectory()` throws.
     */
    fun formatDisplayPath(context: Context, path: String): String {
        val primaryPrefix = runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrDefault("/storage/emulated/0")
        if (path == primaryPrefix) return context.getString(R.string.storage_internal)
        if (path.startsWith("$primaryPrefix/")) {
            return context.getString(R.string.storage_internal_prefix, path.removePrefix("$primaryPrefix/"))
        }
        val match = Regex("^/storage/([^/]+)(?:/(.*))?$").find(path)
        if (match != null) {
            val vol = match.groupValues[1]
            val rest = match.groupValues[2]
            return if (rest.isBlank()) {
                context.getString(R.string.storage_sd_root, vol)
            } else {
                context.getString(R.string.storage_sd_prefix, vol, rest)
            }
        }
        return path
    }

    /**
     * Fallback non-context formatter for non-UI callers.
     */
    fun formatDisplayPath(path: String): String {
        val primaryPrefix = runCatching { Environment.getExternalStorageDirectory().absolutePath }
            .getOrDefault("/storage/emulated/0")
        if (path == primaryPrefix) return "Internal storage"
        if (path.startsWith("$primaryPrefix/")) {
            return "Internal: ${path.removePrefix("$primaryPrefix/")}"
        }
        val match = Regex("^/storage/([^/]+)(?:/(.*))?$").find(path)
        if (match != null) {
            val vol = match.groupValues[1]
            val rest = match.groupValues[2]
            return if (rest.isBlank()) "SD ($vol)" else "SD ($vol): $rest"
        }
        return path
    }
}
