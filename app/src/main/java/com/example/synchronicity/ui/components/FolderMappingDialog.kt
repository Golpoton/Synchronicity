package com.example.synchronicity.ui.components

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
import androidx.compose.ui.unit.dp
import com.example.synchronicity.data.model.FolderMapping
import com.example.synchronicity.data.model.MediaFilter
import com.example.synchronicity.data.model.SmbConfig
import com.example.synchronicity.data.model.SortMode
import com.example.synchronicity.sync.StoragePathHelper
import com.example.synchronicity.ui.SmbBrowserState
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

    var localPath by remember(existing) { mutableStateOf(existing?.localPath ?: defaultCamera) }
    var remoteShareName by remember(existing, smbConfig.shareName) {
        mutableStateOf(existing?.remoteShareName?.ifBlank { smbConfig.shareName } ?: smbConfig.shareName)
    }
    var remotePath by remember(existing) { mutableStateOf(existing?.remoteRelativePath ?: "Fotky") }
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
                pickerError = "Vybranou složku se nepodařilo převést na cestu. Zkuste interní prohlížeč níže."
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
            Text(if (existing == null) "Přidat složku k synchronizaci" else "Upravit složku")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "1. Odkud zálohovat (Telefon / SD karta)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                FilledTonalButton(
                    onClick = { systemFolderPickerLauncher.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Vybrat v systému (Interní i SD karta)")
                }

                TextButton(
                    onClick = { showFallbackLocalPicker = true },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Nebo procházet ručně (včetně Stažené)")
                }

                OutlinedTextField(
                    value = localPath,
                    onValueChange = { localPath = it },
                    label = { Text("Vybraná složka v telefonu") },
                    supportingText = {
                        Text(StoragePathHelper.formatDisplayPath(localPath))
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
                    text = "2. Kam ukládat na serveru",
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
                        Text("Vybrat disk a složku na serveru")
                    }
                }

                OutlinedTextField(
                    value = remoteShareName,
                    onValueChange = { remoteShareName = it },
                    label = { Text("Sdílený disk na serveru") },
                    placeholder = { Text("např. Disk1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = remotePath,
                    onValueChange = { remotePath = it },
                    label = { Text("Cílová složka na disku") },
                    placeholder = { Text("např. Fotky (nechte prázdné pro kořen)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "3. Jaké soubory a jak třídit",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                FilterOptionRow(
                    selected = mediaFilter == MediaFilter.PHOTOS_AND_VIDEOS,
                    title = "Fotky a videa",
                    subtitle = "Obrázky (JPG, PNG, HEIC, RAW…) a videa",
                    onClick = { mediaFilter = MediaFilter.PHOTOS_AND_VIDEOS }
                )
                FilterOptionRow(
                    selected = mediaFilter == MediaFilter.ALL_FILES,
                    title = "Všechny soubory",
                    subtitle = "Jakýkoliv soubor ve vybrané složce",
                    onClick = { mediaFilter = MediaFilter.ALL_FILES }
                )

                Spacer(modifier = Modifier.height(2.dp))

                FilterOptionRow(
                    selected = sortMode == SortMode.BY_YEAR,
                    title = "Fotky podle roku",
                    subtitle = "Např. 2026/IMG_1234.jpg (z EXIF / data pořízení)",
                    onClick = { sortMode = SortMode.BY_YEAR }
                )
                FilterOptionRow(
                    selected = sortMode == SortMode.BY_YEAR_KEEP_SUBFOLDERS,
                    title = "Podle roku + zachovat podsložky",
                    subtitle = "Např. 2026/Dovolená/IMG_1234.jpg",
                    onClick = { sortMode = SortMode.BY_YEAR_KEEP_SUBFOLDERS }
                )
                FilterOptionRow(
                    selected = sortMode == SortMode.KEEP_STRUCTURE,
                    title = "Zachovat původní strukturu",
                    subtitle = "Bez třídění podle roku (vhodné pro obecné soubory)",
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
                Text("Uložit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Zrušit")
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
