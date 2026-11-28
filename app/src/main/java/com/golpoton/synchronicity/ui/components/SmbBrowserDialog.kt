package com.golpoton.synchronicity.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.sync.NotificationHelper
import com.golpoton.synchronicity.ui.SmbBrowserState

/**
 * Remote SMB file explorer dialog supporting share selection (multi-disk NAS setups),
 * folder navigation, file inspection, and new remote directory creation.
 */
@Composable
fun SmbBrowserDialog(
    serverHost: String,
    browserState: SmbBrowserState,
    onNavigate: (shareName: String, relativePath: String) -> Unit,
    onCreateFolder: (shareName: String, parentPath: String, folderName: String) -> Unit,
    onSelectLocation: (shareName: String, relativePath: String) -> Unit,
    onDismiss: () -> Unit
) {
    var showCreateField by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val inShare = browserState.currentShare.isNotBlank()
    val displayPath = when {
        !inShare -> stringResource(R.string.smb_browser_root_title, serverHost)
        browserState.currentPath.isBlank() -> "\\\\$serverHost\\${browserState.currentShare}"
        else -> "\\\\$serverHost\\${browserState.currentShare}\\${browserState.currentPath.replace('/', '\\')}"
    }

    val density = LocalDensity.current
    val windowHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val maxListHeight = if (windowHeightDp > 0.dp && windowHeightDp < 500.dp) 140.dp else 260.dp

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.smb_browser_title),
                    style = MaterialTheme.typography.titleLarge
                )
                if (inShare) {
                    IconButton(onClick = { showCreateField = !showCreateField }) {
                        Icon(
                            Icons.Rounded.CreateNewFolder,
                            contentDescription = stringResource(R.string.smb_browser_create_folder_cd)
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (inShare) {
                        IconButton(
                            onClick = {
                                showCreateField = false
                                if (browserState.currentPath.isBlank()) {
                                    // Navigate back up to the server's share list
                                    onNavigate("", "")
                                } else {
                                    val parent = browserState.currentPath
                                        .trim('/')
                                        .substringBeforeLast('/', "")
                                    onNavigate(browserState.currentShare, parent)
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.smb_browser_up_cd)
                            )
                        }
                    }
                    Text(
                        text = displayPath,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (showCreateField && inShare) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newFolderName,
                            onValueChange = { newFolderName = it },
                            label = { Text(stringResource(R.string.smb_browser_new_folder_label)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (newFolderName.isNotBlank()) {
                                    onCreateFolder(
                                        browserState.currentShare,
                                        browserState.currentPath,
                                        newFolderName
                                    )
                                    newFolderName = ""
                                    showCreateField = false
                                }
                            }
                        ) {
                            Text(stringResource(R.string.smb_browser_create_btn))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                when {
                    browserState.isLoading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }

                    browserState.error != null -> {
                        Text(
                            text = browserState.error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    !inShare -> {
                        if (browserState.shares.isEmpty()) {
                            Text(
                                text = stringResource(R.string.smb_browser_no_shares),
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
                                items(browserState.shares, key = { it.name }) { share ->
                                    ListItem(
                                        headlineContent = { Text(share.name) },
                                        supportingContent = if (share.remark.isNotBlank()) {
                                            { Text(share.remark) }
                                        } else {
                                            { Text(stringResource(R.string.smb_browser_share_subtitle)) }
                                        },
                                        leadingContent = {
                                            Icon(
                                                imageVector = Icons.Rounded.Storage,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        modifier = Modifier.clickable {
                                            onNavigate(share.name, "")
                                        }
                                    )
                                }
                            }
                        }
                    }

                    browserState.entries.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.smb_browser_empty_folder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 100.dp, max = maxListHeight)
                        ) {
                            items(
                                items = browserState.entries,
                                key = { "${it.isDirectory}:${it.relativePath}" }
                            ) { entry ->
                                if (entry.isDirectory) {
                                    ListItem(
                                        headlineContent = { Text(entry.name) },
                                        leadingContent = {
                                            Icon(
                                                imageVector = Icons.Rounded.Folder,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        modifier = Modifier.clickable {
                                            onNavigate(browserState.currentShare, entry.relativePath)
                                        }
                                    )
                                } else {
                                    ListItem(
                                        headlineContent = {
                                            Text(
                                                text = entry.name,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        supportingContent = {
                                            Text(NotificationHelper.formatSize(entry.sizeBytes))
                                        },
                                        leadingContent = {
                                            Icon(
                                                imageVector = Icons.Rounded.InsertDriveFile,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (inShare) {
                Button(
                    onClick = {
                        onSelectLocation(browserState.currentShare, browserState.currentPath)
                    }
                ) {
                    Text(
                        if (browserState.currentPath.isBlank()) {
                            stringResource(R.string.smb_browser_select_share, browserState.currentShare)
                        } else {
                            stringResource(R.string.smb_browser_select_folder)
                        }
                    )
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
