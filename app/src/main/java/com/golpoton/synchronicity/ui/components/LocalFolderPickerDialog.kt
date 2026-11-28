package com.golpoton.synchronicity.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.sync.StoragePathHelper
import java.io.File

/**
 * Fallback multi-volume directory browser supporting both Internal Storage and removable SD cards.
 * Useful for system-restricted directories (such as Download) that Android's SAF picker hides.
 */
@Composable
fun LocalFolderPickerDialog(
    initialPath: String,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val storageRoots = remember { StoragePathHelper.getAvailableStorageRoots(context) }

    var activeRoot by remember(initialPath) {
        mutableStateOf(
            storageRoots.firstOrNull { root ->
                initialPath.startsWith(root.rootDir.absolutePath)
            } ?: storageRoots.first()
        )
    }

    var currentDir by remember(initialPath, activeRoot) {
        val candidate = File(initialPath)
        mutableStateOf(
            if (initialPath.isNotBlank() &&
                initialPath.startsWith(activeRoot.rootDir.absolutePath) &&
                candidate.exists() &&
                candidate.isDirectory
            ) {
                candidate
            } else {
                File(activeRoot.rootDir, "DCIM").takeIf { it.exists() } ?: activeRoot.rootDir
            }
        )
    }

    val subfolders = remember(currentDir, hasStoragePermission) {
        if (!hasStoragePermission) {
            emptyList()
        } else {
            currentDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }
    }

    val density = LocalDensity.current
    val windowHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxListHeight = if (windowHeightDp > 0.dp && windowHeightDp < 500.dp) 140.dp else 240.dp

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.local_picker_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (!hasStoragePermission) {
                    Text(
                        text = stringResource(R.string.local_picker_perm_required),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onRequestStoragePermission) {
                        Text(stringResource(R.string.home_perm_storage_btn))
                    }
                } else {
                    // Storage volume switcher (Internal storage + SD cards)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        storageRoots.forEach { root ->
                            AssistChip(
                                onClick = {
                                    activeRoot = root
                                    currentDir = root.rootDir
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (root.isRemovable) {
                                            Icons.Rounded.SdStorage
                                        } else {
                                            Icons.Rounded.PhoneAndroid
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(root.label) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (currentDir.absolutePath != activeRoot.rootDir.absolutePath) {
                            IconButton(
                                onClick = {
                                    currentDir.parentFile?.let { parent ->
                                        if (parent.absolutePath.startsWith(activeRoot.rootDir.absolutePath)) {
                                            currentDir = parent
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_back)
                                )
                            }
                        }
                        Text(
                            text = StoragePathHelper.formatDisplayPath(context, currentDir.absolutePath),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (subfolders.isEmpty()) {
                        Text(
                            text = stringResource(R.string.local_picker_no_subfolders),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp, max = maxListHeight)
                        ) {
                            items(subfolders, key = { it.absolutePath }) { dir ->
                                ListItem(
                                    headlineContent = { Text(dir.name) },
                                    leadingContent = {
                                        Icon(
                                            imageVector = Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    modifier = Modifier.clickable { currentDir = dir }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (hasStoragePermission) {
                Button(onClick = { onSelectFolder(currentDir.absolutePath) }) {
                    Text(stringResource(R.string.local_picker_select_btn))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
