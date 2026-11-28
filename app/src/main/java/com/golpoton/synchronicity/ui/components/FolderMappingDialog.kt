package com.golpoton.synchronicity.ui.components

import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.MediaFilter
import com.golpoton.synchronicity.data.model.SmbConfig
import com.golpoton.synchronicity.data.model.SortMode
import com.golpoton.synchronicity.sync.StoragePathHelper
import com.golpoton.synchronicity.ui.SmbBrowserState
import java.io.File
import java.util.UUID

/**
 * Dialog for creating or editing a [FolderMapping]:
 * 1. Pick a local directory (via Android's native system picker or multi-volume fallback).
 * 2. Pick a target SMB share and directory via [SmbBrowserDialog].
 * 3. Choose file filter ([MediaFilter]) and sorting mode ([SortMode]).
 */
@Composable
fun FolderMappingDialog(
    existing: FolderMapping?,
    smbConfig: SmbConfig,
    smbBrowserState: SmbBrowserState,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onBrowseSmb: (shareName: String, relativePath: String) -> Unit,
    onCreateSmbFolder: (shareName: String, parent: String, name: String) -> Unit,
    onSave: (FolderMapping) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val defaultCamera = remember {
        File(Environment.getExternalStorageDirectory(), "DCIM/Camera").absolutePath
    }
    val defaultRemoteFolder = stringResource(R.string.mapping_default_remote_folder)

    var localPath by remember(existing) { mutableStateOf(existing?.localPath ?: defaultCamera) }
    var remoteShareName by remember(existing, smbConfig.shareName) {
        mutableStateOf(existing?.remoteShareName?.ifBlank { smbConfig.shareName } ?: smbConfig.shareName)
    }
    var remotePath by remember(existing) { mutableStateOf(existing?.remoteRelativePath ?: defaultRemoteFolder) }
    var mediaFilter by remember(existing) {
        mutableStateOf(existing?.mediaFilter ?: MediaFilter.PHOTOS_AND_VIDEOS)
    }
    var sortMode by remember(existing) { mutableStateOf(existing?.sortMode ?: SortMode.BY_YEAR) }
    var pickerError by remember { mutableStateOf<String?>(null) }

    var showFallbackLocalPicker by remember { mutableStateOf(false) }
    var showSmbPicker by remember { mutableStateOf(false) }

    // Native Android system folder picker (exposes Internal storage + SD card + USB OTG)
    val systemFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val resolved = StoragePathHelper.resolveTreeUriToPath(context, treeUri)
            if (resolved != null) {
                localPath = resolved
                pickerError = null
            } else {
                pickerError = context.getString(R.string.mapping_picker_uri_error)
            }
        }
    }

    if (showFallbackLocalPicker) {
        LocalFolderPickerDialog(
            initialPath = localPath,
            hasStoragePermission = hasStoragePermission,
            onRequestStoragePermission = onRequestStoragePermission,
            onSelectFolder = { selected ->
                localPath = selected
                pickerError = null
                showFallbackLocalPicker = false
            },
            onDismiss = { showFallbackLocalPicker = false }
        )
    }

    if (showSmbPicker) {
        SmbBrowserDialog(
            serverHost = smbConfig.host,
            browserState = smbBrowserState,
            onNavigate = onBrowseSmb,
            onCreateFolder = onCreateSmbFolder,
            onSelectLocation = { selectedShare, selectedPath ->
                remoteShareName = selectedShare
                remotePath = selectedPath
                showSmbPicker = false
            },
            onDismiss = { showSmbPicker = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (existing == null) R.string.mapping_dialog_add_title else R.string.mapping_dialog_edit_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.mapping_step1_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                FilledTonalButton(
                    onClick = { systemFolderPickerLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.mapping_pick_system_btn))
                }

                TextButton(
                    onClick = { showFallbackLocalPicker = true },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.mapping_pick_manual_btn))
                }

                OutlinedTextField(
                    value = localPath,
                    onValueChange = { localPath = it },
                    label = { Text(stringResource(R.string.mapping_local_folder_label)) },
                    supportingText = {
                        Text(StoragePathHelper.formatDisplayPath(context, localPath))
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (pickerError != null) {
                    Text(
                        text = pickerError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = stringResource(R.string.mapping_step2_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                if (smbConfig.host.isNotBlank()) {
                    FilledTonalButton(
                        onClick = {
                            onBrowseSmb(remoteShareName.trim(), remotePath.trim('/'))
                            showSmbPicker = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.mapping_pick_smb_btn))
                    }
                }

                OutlinedTextField(
                    value = remoteShareName,
                    onValueChange = { remoteShareName = it },
                    label = { Text(stringResource(R.string.mapping_smb_share_label)) },
                    placeholder = { Text(stringResource(R.string.mapping_smb_share_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = remotePath,
                    onValueChange = { remotePath = it },
                    label = { Text(stringResource(R.string.mapping_smb_folder_label)) },
                    placeholder = { Text(stringResource(R.string.mapping_smb_folder_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = stringResource(R.string.mapping_step3_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                FilterOptionRow(
                    selected = mediaFilter == MediaFilter.PHOTOS_AND_VIDEOS,
                    title = stringResource(R.string.mapping_filter_media_title),
                    subtitle = stringResource(R.string.mapping_filter_media_desc),
                    onClick = { mediaFilter = MediaFilter.PHOTOS_AND_VIDEOS }
                )
                FilterOptionRow(
                    selected = mediaFilter == MediaFilter.ALL_FILES,
                    title = stringResource(R.string.mapping_filter_all_title),
                    subtitle = stringResource(R.string.mapping_filter_all_desc),
                    onClick = { mediaFilter = MediaFilter.ALL_FILES }
                )

                Spacer(modifier = Modifier.height(2.dp))

                FilterOptionRow(
                    selected = sortMode == SortMode.BY_YEAR,
                    title = stringResource(R.string.mapping_sort_year_title),
                    subtitle = stringResource(R.string.mapping_sort_year_desc),
                    onClick = { sortMode = SortMode.BY_YEAR }
                )
                FilterOptionRow(
                    selected = sortMode == SortMode.BY_YEAR_KEEP_SUBFOLDERS,
                    title = stringResource(R.string.mapping_sort_year_sub_title),
                    subtitle = stringResource(R.string.mapping_sort_year_sub_desc),
                    onClick = { sortMode = SortMode.BY_YEAR_KEEP_SUBFOLDERS }
                )
                FilterOptionRow(
                    selected = sortMode == SortMode.KEEP_STRUCTURE,
                    title = stringResource(R.string.mapping_sort_keep_title),
                    subtitle = stringResource(R.string.mapping_sort_keep_desc),
                    onClick = { sortMode = SortMode.KEEP_STRUCTURE }
                )
            }
        },
        confirmButton = {
            Button(
                enabled = localPath.isNotBlank() && remoteShareName.isNotBlank(),
                onClick = {
                    onSave(
                        FolderMapping(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            localPath = localPath.trim(),
                            remoteShareName = remoteShareName.trim(),
                            remoteRelativePath = remotePath.trim().trim('/'),
                            mediaFilter = mediaFilter,
                            sortMode = sortMode,
                            enabled = existing?.enabled ?: true
                        )
                    )
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun FilterOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
