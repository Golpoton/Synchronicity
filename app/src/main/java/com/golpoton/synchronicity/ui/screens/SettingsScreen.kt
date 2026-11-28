package com.golpoton.synchronicity.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.golpoton.synchronicity.BuildConfig
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.data.model.AppLanguage
import com.golpoton.synchronicity.data.model.AppSettings
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.MediaFilter
import com.golpoton.synchronicity.data.model.SmbConfig
import com.golpoton.synchronicity.data.model.SortMode
import com.golpoton.synchronicity.data.model.SyncFrequencyMode
import com.golpoton.synchronicity.data.model.ThemeMode
import com.golpoton.synchronicity.ui.EnvironmentStatus
import com.golpoton.synchronicity.ui.MainUiState
import com.golpoton.synchronicity.ui.components.FolderMappingDialog
import com.golpoton.synchronicity.ui.components.ServerDiscoveryDialog
import com.golpoton.synchronicity.ui.theme.SuccessGreenDark
import com.golpoton.synchronicity.ui.theme.SuccessGreenLight
import com.golpoton.synchronicity.ui.theme.SynchronicityTheme

/** Sub-pages reachable from the main Settings hub list. */
enum class SettingsSection(@StringRes val titleRes: Int) {
    SERVER(R.string.settings_section_server),
    FOLDERS(R.string.settings_section_folders),
    SCHEDULE(R.string.settings_section_schedule),
    WIFI(R.string.settings_section_wifi),
    AUTO_DELETE(R.string.settings_section_auto_delete),
    APPEARANCE(R.string.settings_section_appearance),
    LANGUAGE(R.string.settings_section_language),
    PERMISSIONS(R.string.settings_section_permissions)
}

/**
 * Root Settings destination switching between the grouped [SettingsHubList]
 * and individual category detail screens.
 */
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    activeSection: SettingsSection?,
    onSelectSection: (SettingsSection?) -> Unit,
    onSaveSmbConfig: (SmbConfig) -> Unit,
    onTestSmbConnection: (SmbConfig) -> Unit,
    onClearSmbTest: () -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onBrowseSmb: (SmbConfig, String, String) -> Unit,
    onCreateSmbFolder: (SmbConfig, String, String, String) -> Unit,
    onUpsertFolderMapping: (FolderMapping) -> Unit,
    onToggleFolderMapping: (String, Boolean) -> Unit,
    onRemoveFolderMapping: (String) -> Unit,
    onUpdateFrequency: (SyncFrequencyMode, Int, Int) -> Unit,
    onUpdateNetworkRestriction: (Boolean, String) -> Unit,
    onUpdateAutoDelete: (Boolean, Int) -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateAppLanguage: (AppLanguage) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRequestBackgroundLocationPermission: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRefreshEnvironment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val env = uiState.environment
    val isDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val okColor = if (isDark) SuccessGreenDark else SuccessGreenLight

    var host by remember(settings.smbConfig.host) { mutableStateOf(settings.smbConfig.host) }
    var portText by remember(settings.smbConfig.port) { mutableStateOf(settings.smbConfig.port.toString()) }
    var username by remember(settings.smbConfig.username) { mutableStateOf(settings.smbConfig.username) }
    var password by remember(settings.smbConfig.password) { mutableStateOf(settings.smbConfig.password) }
    var anonymous by remember(settings.smbConfig.anonymous) { mutableStateOf(settings.smbConfig.anonymous) }
    var showPassword by remember { mutableStateOf(false) }

    var showDiscoveryDialog by remember { mutableStateOf(false) }
    var editingMapping by remember { mutableStateOf<FolderMapping?>(null) }
    var showMappingDialog by remember { mutableStateOf(false) }

    var ssidInput by remember(settings.allowedWifiSsid) { mutableStateOf(settings.allowedWifiSsid) }

    fun currentEditedSmbConfig(): SmbConfig = SmbConfig(
        host = host.trim(),
        port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 445,
        shareName = settings.smbConfig.shareName,
        username = username.trim(),
        password = password,
        anonymous = anonymous
    )

    BackHandler(enabled = activeSection != null) {
        if (activeSection == SettingsSection.SERVER && host.isNotBlank()) {
            onSaveSmbConfig(currentEditedSmbConfig())
        }
        onSelectSection(null)
    }

    LaunchedEffect(showDiscoveryDialog) {
        if (showDiscoveryDialog) {
            onStartDiscovery()
        } else {
            onStopDiscovery()
        }
    }

    if (showDiscoveryDialog) {
        ServerDiscoveryDialog(
            isDiscovering = uiState.isDiscoveringServers,
            servers = uiState.discoveredServers,
            onRefresh = onStartDiscovery,
            onSelect = { server ->
                host = server.host
                portText = server.port.toString()
                onClearSmbTest()
                showDiscoveryDialog = false
            },
            onDismiss = { showDiscoveryDialog = false }
        )
    }

    if (showMappingDialog) {
        val activeConfig = currentEditedSmbConfig()
        FolderMappingDialog(
            existing = editingMapping,
            smbConfig = activeConfig,
            smbBrowserState = uiState.smbBrowserState,
            hasStoragePermission = env.hasStoragePermission,
            onRequestStoragePermission = onRequestStoragePermission,
            onBrowseSmb = { targetShare, relPath -> onBrowseSmb(activeConfig, targetShare, relPath) },
            onCreateSmbFolder = { targetShare, parent, name ->
                onCreateSmbFolder(activeConfig, targetShare, parent, name)
            },
            onSave = { mapping ->
                onUpsertFolderMapping(mapping)
                showMappingDialog = false
            },
            onDismiss = { showMappingDialog = false }
        )
    }

    if (activeSection == null) {
        SettingsHubList(
            settings = settings,
            env = env,
            okColor = okColor,
            onSelectSection = onSelectSection,
            modifier = modifier
        )
    } else {
        SettingsDetailShell(
            onDone = {
                if (activeSection == SettingsSection.SERVER && host.isNotBlank()) {
                    onSaveSmbConfig(currentEditedSmbConfig())
                }
                onSelectSection(null)
            },
            modifier = modifier
        ) {
            when (activeSection) {
                SettingsSection.SERVER -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_server_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_server_login_title),
                            highlighted = true
                        ) {
                            InnerSettingCard {
                                FilledTonalActionButton(
                                    icon = Icons.Rounded.Search,
                                    label = stringResource(R.string.settings_server_find_auto),
                                    onClick = { showDiscoveryDialog = true }
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = host,
                                        onValueChange = {
                                            host = it
                                            onClearSmbTest()
                                        },
                                        label = { Text(stringResource(R.string.settings_server_host_label)) },
                                        placeholder = { Text("192.168.1.50") },
                                        singleLine = true,
                                        modifier = Modifier.weight(2.2f)
                                    )
                                    OutlinedTextField(
                                        value = portText,
                                        onValueChange = {
                                            portText = it.filter { ch -> ch.isDigit() }
                                            onClearSmbTest()
                                        },
                                        label = { Text(stringResource(R.string.settings_server_port_label)) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            InnerSettingCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stringResource(R.string.settings_server_anonymous),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    )
                                    Switch(
                                        checked = anonymous,
                                        onCheckedChange = {
                                            anonymous = it
                                            onClearSmbTest()
                                        }
                                    )
                                }

                                if (!anonymous) {
                                    OutlinedTextField(
                                        value = username,
                                        onValueChange = {
                                            username = it
                                            onClearSmbTest()
                                        },
                                        label = { Text(stringResource(R.string.settings_server_username)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = password,
                                        onValueChange = {
                                            password = it
                                            onClearSmbTest()
                                        },
                                        label = { Text(stringResource(R.string.settings_server_password)) },
                                        singleLine = true,
                                        visualTransformation = if (showPassword) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            IconButton(onClick = { showPassword = !showPassword }) {
                                                Icon(
                                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = stringResource(R.string.settings_server_show_password)
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            InnerSettingCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        enabled = !uiState.smbTestState.isTesting && host.isNotBlank(),
                                        onClick = { onTestSmbConnection(currentEditedSmbConfig().copy(shareName = "")) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (uiState.smbTestState.isTesting) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text(stringResource(R.string.settings_server_test))
                                        }
                                    }
                                    Button(
                                        enabled = host.isNotBlank(),
                                        onClick = { onSaveSmbConfig(currentEditedSmbConfig()) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.action_save))
                                    }
                                }

                                if (uiState.smbTestState.message.isNotBlank()) {
                                    val isOk = uiState.smbTestState.isSuccess == true
                                    Surface(
                                        color = if (isOk) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else if (uiState.smbTestState.isSuccess == false) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = uiState.smbTestState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSection.FOLDERS -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_folders_info))
                    }
                    if (host.isBlank()) {
                        item {
                            GroupedSectionCard(title = stringResource(R.string.settings_folders_need_server_title)) {
                                InnerSettingCard {
                                    Text(
                                        text = stringResource(R.string.settings_folders_need_server_desc),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    OutlinedButton(
                                        onClick = { onSelectSection(SettingsSection.SERVER) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(stringResource(R.string.settings_folders_open_server))
                                    }
                                }
                            }
                        }
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_folders_card_title),
                            highlighted = true
                        ) {
                            if (settings.folderMappings.isEmpty()) {
                                InnerSettingCard {
                                    Text(
                                        text = stringResource(R.string.settings_folders_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                settings.folderMappings.forEach { mapping ->
                                    val effectiveShare = mapping.effectiveShareName(settings.smbConfig.shareName)
                                    val remoteDisplay = if (mapping.displayRemoteName == "/") {
                                        "\\\\${settings.smbConfig.host}\\$effectiveShare"
                                    } else {
                                        "\\\\${settings.smbConfig.host}\\$effectiveShare\\${mapping.displayRemoteName}"
                                    }

                                    InnerSettingCard {
                                        Text(
                                            text = mapping.displayLocalName(context),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "→ $remoteDisplay",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${mapping.mediaFilter.label()} • ${mapping.sortMode.label()}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Switch(
                                                    checked = mapping.enabled,
                                                    onCheckedChange = { onToggleFolderMapping(mapping.id, it) }
                                                )
                                                Text(
                                                    text = stringResource(
                                                        if (mapping.enabled) {
                                                            R.string.settings_folders_active
                                                        } else {
                                                            R.string.settings_folders_paused
                                                        }
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                            Row {
                                                TextButton(
                                                    onClick = {
                                                        editingMapping = mapping
                                                        showMappingDialog = true
                                                    }
                                                ) {
                                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(R.string.action_edit))
                                                }
                                                IconButton(onClick = { onRemoveFolderMapping(mapping.id) }) {
                                                    Icon(
                                                        Icons.Rounded.DeleteOutline,
                                                        contentDescription = stringResource(R.string.action_remove),
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            FilledTonalActionButton(
                                icon = Icons.Rounded.Add,
                                label = stringResource(R.string.settings_folders_add),
                                onClick = {
                                    editingMapping = null
                                    showMappingDialog = true
                                }
                            )
                        }
                    }
                }

                SettingsSection.SCHEDULE -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_schedule_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_schedule_card_title),
                            highlighted = true
                        ) {
                            InnerSettingCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.PERIODIC,
                                                settings.intervalHours,
                                                settings.immediateDelayMinutes
                                            )
                                        },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.settings_schedule_periodic_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_schedule_periodic_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = settings.frequencyMode == SyncFrequencyMode.PERIODIC,
                                        onCheckedChange = { checked ->
                                            onUpdateFrequency(
                                                if (checked) SyncFrequencyMode.PERIODIC else SyncFrequencyMode.ON_NEW_FILE_DELAYED,
                                                settings.intervalHours,
                                                settings.immediateDelayMinutes
                                            )
                                        }
                                    )
                                }

                                if (settings.frequencyMode == SyncFrequencyMode.PERIODIC) {
                                    StepperRow(
                                        label = stringResource(R.string.settings_schedule_check_every),
                                        valueText = stringResource(R.string.settings_unit_hours, settings.intervalHours),
                                        canDecrement = settings.intervalHours > 1,
                                        canIncrement = settings.intervalHours < 48,
                                        onDecrement = {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.PERIODIC,
                                                (settings.intervalHours - 1).coerceAtLeast(1),
                                                settings.immediateDelayMinutes
                                            )
                                        },
                                        onIncrement = {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.PERIODIC,
                                                (settings.intervalHours + 1).coerceAtMost(48),
                                                settings.immediateDelayMinutes
                                            )
                                        }
                                    )
                                }
                            }

                            InnerSettingCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.ON_NEW_FILE_DELAYED,
                                                settings.intervalHours,
                                                settings.immediateDelayMinutes
                                            )
                                        },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.settings_schedule_new_file_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_schedule_new_file_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = settings.frequencyMode == SyncFrequencyMode.ON_NEW_FILE_DELAYED,
                                        onCheckedChange = { checked ->
                                            onUpdateFrequency(
                                                if (checked) SyncFrequencyMode.ON_NEW_FILE_DELAYED else SyncFrequencyMode.PERIODIC,
                                                settings.intervalHours,
                                                settings.immediateDelayMinutes
                                            )
                                        }
                                    )
                                }

                                if (settings.frequencyMode == SyncFrequencyMode.ON_NEW_FILE_DELAYED) {
                                    StepperRow(
                                        label = stringResource(R.string.settings_schedule_delay_before_upload),
                                        valueText = stringResource(R.string.settings_unit_minutes, settings.immediateDelayMinutes),
                                        canDecrement = settings.immediateDelayMinutes > 1,
                                        canIncrement = settings.immediateDelayMinutes < 60,
                                        onDecrement = {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.ON_NEW_FILE_DELAYED,
                                                settings.intervalHours,
                                                (settings.immediateDelayMinutes - 1).coerceAtLeast(1)
                                            )
                                        },
                                        onIncrement = {
                                            onUpdateFrequency(
                                                SyncFrequencyMode.ON_NEW_FILE_DELAYED,
                                                settings.intervalHours,
                                                (settings.immediateDelayMinutes + 1).coerceAtMost(60)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSection.WIFI -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_wifi_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_section_wifi),
                            highlighted = true
                        ) {
                            InnerSettingCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_wifi_restrict_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_wifi_restrict_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = settings.restrictToWifiSsid,
                                        onCheckedChange = { enabled ->
                                            onUpdateNetworkRestriction(enabled, ssidInput)
                                        }
                                    )
                                }

                                if (settings.restrictToWifiSsid) {
                                    OutlinedTextField(
                                        value = ssidInput,
                                        onValueChange = { ssidInput = it },
                                        label = { Text(stringResource(R.string.settings_wifi_ssid_label)) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    OutlinedButton(
                                        onClick = {
                                            val current = env.currentWifiSsid
                                            if (!current.isNullOrBlank()) {
                                                ssidInput = current
                                                onUpdateNetworkRestriction(true, current)
                                            } else if (!env.isLocationServiceEnabled) {
                                                onOpenLocationSettings()
                                            } else {
                                                onRequestLocationPermission()
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            if (!env.currentWifiSsid.isNullOrBlank()) {
                                                stringResource(R.string.settings_wifi_use_current, env.currentWifiSsid)
                                            } else {
                                                stringResource(R.string.settings_wifi_detect_current)
                                            }
                                        )
                                    }

                                    Button(
                                        onClick = { onUpdateNetworkRestriction(true, ssidInput) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(stringResource(R.string.settings_wifi_save_ssid))
                                    }
                                }
                            }
                        }
                    }

                    if (settings.restrictToWifiSsid) {
                        item {
                            GroupedSectionCard(title = stringResource(R.string.settings_wifi_diag_title)) {
                                InnerSettingCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val currentLabel = env.currentWifiSsid
                                            ?: stringResource(R.string.settings_wifi_unknown)
                                        Text(
                                            text = stringResource(R.string.settings_wifi_current_label, currentLabel),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = onRefreshEnvironment) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = stringResource(R.string.action_refresh)
                                            )
                                        }
                                    }

                                    DiagnosticItemRow(
                                        ok = env.isLocationServiceEnabled,
                                        text = stringResource(
                                            if (env.isLocationServiceEnabled) {
                                                R.string.settings_wifi_gps_on
                                            } else {
                                                R.string.settings_wifi_gps_off
                                            }
                                        ),
                                        okColor = okColor
                                    )
                                    DiagnosticItemRow(
                                        ok = env.hasFineLocationPermission,
                                        text = stringResource(
                                            if (env.hasFineLocationPermission) {
                                                R.string.settings_wifi_loc_ok
                                            } else {
                                                R.string.settings_wifi_loc_missing
                                            }
                                        ),
                                        okColor = okColor
                                    )
                                    DiagnosticItemRow(
                                        ok = env.hasBackgroundLocationPermission,
                                        text = stringResource(
                                            if (env.hasBackgroundLocationPermission) {
                                                R.string.settings_wifi_bg_loc_ok
                                            } else {
                                                R.string.settings_wifi_bg_loc_missing
                                            }
                                        ),
                                        okColor = okColor
                                    )

                                    if (!env.isLocationServiceEnabled) {
                                        OutlinedButton(
                                            onClick = onOpenLocationSettings,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(R.string.settings_wifi_enable_gps_btn))
                                        }
                                    }
                                    if (!env.hasFineLocationPermission) {
                                        OutlinedButton(
                                            onClick = onRequestLocationPermission,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(R.string.settings_wifi_grant_loc_btn))
                                        }
                                    } else if (!env.hasBackgroundLocationPermission) {
                                        OutlinedButton(
                                            onClick = onRequestBackgroundLocationPermission,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(R.string.settings_wifi_grant_bg_loc_btn))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSection.AUTO_DELETE -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_autodelete_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_autodelete_card_title),
                            highlighted = true
                        ) {
                            InnerSettingCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_autodelete_toggle_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_autodelete_toggle_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = settings.autoDeleteEnabled,
                                        onCheckedChange = { enabled ->
                                            onUpdateAutoDelete(enabled, settings.autoDeleteAfterDays)
                                        }
                                    )
                                }

                                if (settings.autoDeleteEnabled) {
                                    StepperRow(
                                        label = stringResource(R.string.settings_autodelete_after_label),
                                        valueText = pluralStringResource(
                                            R.plurals.days_count,
                                            settings.autoDeleteAfterDays,
                                            settings.autoDeleteAfterDays
                                        ),
                                        canDecrement = settings.autoDeleteAfterDays > 1,
                                        canIncrement = settings.autoDeleteAfterDays < 3650,
                                        onDecrement = {
                                            onUpdateAutoDelete(
                                                true,
                                                (settings.autoDeleteAfterDays - 10).coerceAtLeast(1)
                                            )
                                        },
                                        onIncrement = {
                                            onUpdateAutoDelete(
                                                true,
                                                (settings.autoDeleteAfterDays + 10).coerceAtMost(3650)
                                            )
                                        }
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(30, 60, 90, 180, 365).forEach { days ->
                                            FilterChip(
                                                selected = settings.autoDeleteAfterDays == days,
                                                onClick = { onUpdateAutoDelete(true, days) },
                                                label = {
                                                    Text(pluralStringResource(R.plurals.days_count, days, days))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSection.APPEARANCE -> {
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_appearance_card_title),
                            highlighted = true
                        ) {
                            listOf(
                                Triple(
                                    ThemeMode.SYSTEM,
                                    R.string.settings_theme_system_title,
                                    R.string.settings_theme_system_desc
                                ),
                                Triple(
                                    ThemeMode.LIGHT,
                                    R.string.settings_theme_light_title,
                                    R.string.settings_theme_light_desc
                                ),
                                Triple(
                                    ThemeMode.DARK,
                                    R.string.settings_theme_dark_title,
                                    R.string.settings_theme_dark_desc
                                )
                            ).forEach { (mode, labelRes, descRes) ->
                                InnerSettingCard(
                                    onClick = { onUpdateThemeMode(mode) }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(labelRes),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = stringResource(descRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        RadioButton(
                                            selected = settings.themeMode == mode,
                                            onClick = { onUpdateThemeMode(mode) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSection.LANGUAGE -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_language_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_language_card_title),
                            highlighted = true
                        ) {
                            listOf(
                                Triple(
                                    AppLanguage.SYSTEM,
                                    R.string.settings_lang_system_title,
                                    R.string.settings_lang_system_desc
                                ),
                                Triple(
                                    AppLanguage.EN,
                                    R.string.settings_lang_en_title,
                                    R.string.settings_lang_en_desc
                                ),
                                Triple(
                                    AppLanguage.CS,
                                    R.string.settings_lang_cs_title,
                                    R.string.settings_lang_cs_desc
                                ),
                                Triple(
                                    AppLanguage.DE,
                                    R.string.settings_lang_de_title,
                                    R.string.settings_lang_de_desc
                                ),
                                Triple(
                                    AppLanguage.ES,
                                    R.string.settings_lang_es_title,
                                    R.string.settings_lang_es_desc
                                )
                            ).forEach { (language, labelRes, descRes) ->
                                InnerSettingCard(
                                    onClick = { onUpdateAppLanguage(language) }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(labelRes),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = stringResource(descRes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        RadioButton(
                                            selected = env.appLanguage == language,
                                            onClick = { onUpdateAppLanguage(language) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsSection.PERMISSIONS -> {
                    item {
                        InfoNoteRow(text = stringResource(R.string.settings_perms_info))
                    }
                    item {
                        GroupedSectionCard(
                            title = stringResource(R.string.settings_section_permissions),
                            highlighted = true
                        ) {
                            InnerSettingCard {
                                PermissionStatusRow(
                                    title = stringResource(R.string.settings_perms_battery_title),
                                    subtitle = stringResource(R.string.settings_perms_battery_desc),
                                    granted = env.isIgnoringBatteryOptimizations,
                                    okColor = okColor,
                                    onRequest = onRequestBatteryOptimization
                                )
                            }
                            InnerSettingCard {
                                PermissionStatusRow(
                                    title = stringResource(R.string.settings_perms_storage_title),
                                    granted = env.hasStoragePermission,
                                    okColor = okColor,
                                    onRequest = onRequestStoragePermission
                                )
                            }
                            InnerSettingCard {
                                PermissionStatusRow(
                                    title = stringResource(R.string.settings_perms_notif_title),
                                    granted = env.hasNotificationPermission,
                                    okColor = okColor,
                                    onRequest = onRequestNotificationPermission
                                )
                            }
                            InnerSettingCard {
                                PermissionStatusRow(
                                    title = stringResource(R.string.settings_perms_loc_title),
                                    granted = env.hasFineLocationPermission,
                                    okColor = okColor,
                                    onRequest = onRequestLocationPermission
                                )
                            }
                            if (env.hasFineLocationPermission) {
                                InnerSettingCard {
                                    PermissionStatusRow(
                                        title = stringResource(R.string.settings_perms_bg_loc_title),
                                        granted = env.hasBackgroundLocationPermission,
                                        okColor = okColor,
                                        onRequest = onRequestBackgroundLocationPermission
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Main categorized Settings menu showing current summary values and navigation chevrons. */
@Composable
private fun SettingsHubList(
    settings: AppSettings,
    env: EnvironmentStatus,
    okColor: Color,
    onSelectSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeFolders = settings.folderMappings.count { it.enabled }
    val allPermsOk = env.hasStoragePermission &&
        env.hasNotificationPermission &&
        env.isIgnoringBatteryOptimizations &&
        (!settings.restrictToWifiSsid || (env.hasFineLocationPermission && env.hasBackgroundLocationPermission))

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item { SettingsCategoryHeader(stringResource(R.string.settings_cat_backup_server)) }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Dns,
                    title = stringResource(R.string.settings_section_server),
                    value = settings.smbConfig.host.ifBlank {
                        stringResource(R.string.settings_val_not_configured)
                    },
                    onClick = { onSelectSection(SettingsSection.SERVER) }
                )
            }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.FolderCopy,
                    title = stringResource(R.string.settings_section_folders),
                    value = when (settings.folderMappings.size) {
                        0 -> stringResource(R.string.settings_val_none_folders)
                        else -> pluralStringResource(
                            R.plurals.settings_val_active_folders,
                            activeFolders,
                            activeFolders
                        )
                    },
                    onClick = { onSelectSection(SettingsSection.FOLDERS) }
                )
            }

            item { Spacer(modifier = Modifier.height(10.dp)) }
            item { SettingsCategoryHeader(stringResource(R.string.settings_cat_sync_rules)) }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Schedule,
                    title = stringResource(R.string.settings_section_schedule),
                    value = when (settings.frequencyMode) {
                        SyncFrequencyMode.PERIODIC ->
                            stringResource(R.string.settings_val_every_hours, settings.intervalHours)
                        SyncFrequencyMode.ON_NEW_FILE_DELAYED ->
                            stringResource(R.string.settings_val_after_photo, settings.immediateDelayMinutes)
                    },
                    onClick = { onSelectSection(SettingsSection.SCHEDULE) }
                )
            }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Wifi,
                    title = stringResource(R.string.settings_section_wifi),
                    value = if (settings.restrictToWifiSsid) {
                        settings.allowedWifiSsid.ifBlank {
                            stringResource(R.string.settings_val_wifi_not_set)
                        }
                    } else {
                        stringResource(R.string.settings_val_wifi_any)
                    },
                    onClick = { onSelectSection(SettingsSection.WIFI) }
                )
            }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.AutoDelete,
                    title = stringResource(R.string.settings_section_auto_delete),
                    value = if (settings.autoDeleteEnabled) {
                        pluralStringResource(
                            R.plurals.settings_val_after_days,
                            settings.autoDeleteAfterDays,
                            settings.autoDeleteAfterDays
                        )
                    } else {
                        stringResource(R.string.settings_val_disabled)
                    },
                    onClick = { onSelectSection(SettingsSection.AUTO_DELETE) }
                )
            }

            item { Spacer(modifier = Modifier.height(10.dp)) }
            item { SettingsCategoryHeader(stringResource(R.string.settings_cat_app)) }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_section_appearance),
                    value = stringResource(
                        when (settings.themeMode) {
                            ThemeMode.SYSTEM -> R.string.settings_val_theme_system
                            ThemeMode.LIGHT -> R.string.settings_val_theme_light
                            ThemeMode.DARK -> R.string.settings_val_theme_dark
                        }
                    ),
                    onClick = { onSelectSection(SettingsSection.APPEARANCE) }
                )
            }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Language,
                    title = stringResource(R.string.settings_section_language),
                    value = stringResource(
                        when (env.appLanguage) {
                            AppLanguage.SYSTEM -> R.string.settings_val_lang_system
                            AppLanguage.EN -> R.string.settings_val_lang_en
                            AppLanguage.CS -> R.string.settings_val_lang_cs
                            AppLanguage.DE -> R.string.settings_val_lang_de
                            AppLanguage.ES -> R.string.settings_val_lang_es
                        }
                    ),
                    onClick = { onSelectSection(SettingsSection.LANGUAGE) }
                )
            }
            item {
                SettingsMenuRow(
                    icon = Icons.Rounded.Security,
                    title = stringResource(R.string.settings_section_permissions),
                    value = stringResource(
                        if (allPermsOk) {
                            R.string.settings_val_perms_all_granted
                        } else {
                            R.string.settings_val_perms_attention
                        }
                    ),
                    valueColor = if (allPermsOk) okColor else MaterialTheme.colorScheme.error,
                    onClick = { onSelectSection(SettingsSection.PERMISSIONS) }
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
            item {
                Text(
                    text = "${stringResource(R.string.app_name)} • ${stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsCategoryHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    )
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Shared wrapper for Settings detail pages with a "Done" button and auto-save hint. */
@Composable
private fun SettingsDetailShell(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    val density = LocalDensity.current
    val containerHeightPx = LocalWindowInfo.current.containerSize.height
    val windowHeightDp = with(density) { containerHeightPx.toDp() }
    val isCompactHeight = windowHeightDp > 0.dp && windowHeightDp < 500.dp

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            if (isCompactHeight) {
                // In landscape on phones, scroll the Done footer with the list to preserve vertical reading space
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    content()
                    item {
                        SettingsDoneFooter(
                            onDone = onDone,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    content = content
                )

                SettingsDoneFooter(
                    onDone = onDone,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsDoneFooter(
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Button(
            onClick = onDone,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                text = stringResource(R.string.action_done),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = stringResource(R.string.settings_autosave_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun InfoNoteRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Outer rounded section container grouping related [InnerSettingCard] items. */
@Composable
private fun GroupedSectionCard(
    title: String,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.red < 0.2f
    val borderColor = if (highlighted && isDark) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(if (highlighted && isDark) 1.5.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
            )
            content()
        }
    }
}

/** Nested elevated-contrast card inside a [GroupedSectionCard] for a single setting item. */
@Composable
private fun InnerSettingCard(
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

/** Horizontal `-  value  +` pill stepper used for tuning hours, minutes, and retention days. */
@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )

        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = canDecrement, onClick = onDecrement),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.action_decrease),
                        modifier = Modifier.size(18.dp),
                        tint = if (canDecrement) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }

                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp)
                )

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = canIncrement, onClick = onIncrement),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.action_increase),
                        modifier = Modifier.size(18.dp),
                        tint = if (canIncrement) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilledTonalActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun DiagnosticItemRow(
    ok: Boolean,
    text: String,
    okColor: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (ok) okColor else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    okColor: Color,
    onRequest: () -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                contentDescription = null,
                tint = if (granted) okColor else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (granted) {
            Text(
                text = stringResource(R.string.settings_perm_granted),
                style = MaterialTheme.typography.labelMedium,
                color = okColor
            )
        } else {
            TextButton(onClick = onRequest) {
                Text(stringResource(R.string.settings_perm_allow))
            }
        }
    }
}

@Composable
private fun MediaFilter.label(): String = stringResource(
    when (this) {
        MediaFilter.PHOTOS_AND_VIDEOS -> R.string.media_filter_photos_videos
        MediaFilter.ALL_FILES -> R.string.media_filter_all_files
    }
)

@Composable
private fun SortMode.label(): String = stringResource(
    when (this) {
        SortMode.BY_YEAR -> R.string.sort_mode_by_year
        SortMode.BY_YEAR_KEEP_SUBFOLDERS -> R.string.sort_mode_by_year_subfolders
        SortMode.KEEP_STRUCTURE -> R.string.sort_mode_keep_structure
    }
)

@Preview(showBackground = true)
@Composable
private fun SettingsHubLightPreview() {
    SettingsPreviewHost(themeMode = ThemeMode.LIGHT, section = null)
}

@Preview(showBackground = true)
@Composable
private fun SettingsScheduleDarkPreview() {
    SettingsPreviewHost(themeMode = ThemeMode.DARK, section = SettingsSection.SCHEDULE)
}

@Preview(showBackground = true)
@Composable
private fun SettingsScheduleLightPreview() {
    SettingsPreviewHost(themeMode = ThemeMode.LIGHT, section = SettingsSection.SCHEDULE)
}

@Preview(showBackground = true)
@Composable
private fun SettingsLanguageLightPreview() {
    SettingsPreviewHost(themeMode = ThemeMode.LIGHT, section = SettingsSection.LANGUAGE)
}

@Composable
private fun SettingsPreviewHost(themeMode: ThemeMode, section: SettingsSection?) {
    SynchronicityTheme(themeMode = themeMode) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SettingsScreen(
                uiState = MainUiState(
                    settings = AppSettings(
                        smbConfig = SmbConfig(host = "192.168.1.50", port = 445, shareName = "NAS_Share"),
                        folderMappings = listOf(
                            FolderMapping(
                                localPath = "/storage/emulated/0/DCIM/Camera",
                                remoteShareName = "NAS_Share",
                                remoteRelativePath = "Photos/Phone"
                            )
                        ),
                        restrictToWifiSsid = true,
                        allowedWifiSsid = "Home-WiFi",
                        themeMode = themeMode
                    ),
                    environment = EnvironmentStatus(
                        hasStoragePermission = true,
                        hasNotificationPermission = true,
                        hasFineLocationPermission = true,
                        hasBackgroundLocationPermission = true,
                        isLocationServiceEnabled = true,
                        isOnWifi = true,
                        currentWifiSsid = "Home-WiFi"
                    )
                ),
                activeSection = section,
                onSelectSection = {},
                onSaveSmbConfig = {},
                onTestSmbConnection = {},
                onClearSmbTest = {},
                onStartDiscovery = {},
                onStopDiscovery = {},
                onBrowseSmb = { _, _, _ -> },
                onCreateSmbFolder = { _, _, _, _ -> },
                onUpsertFolderMapping = {},
                onToggleFolderMapping = { _, _ -> },
                onRemoveFolderMapping = {},
                onUpdateFrequency = { _, _, _ -> },
                onUpdateNetworkRestriction = { _, _ -> },
                onUpdateAutoDelete = { _, _ -> },
                onUpdateThemeMode = {},
                onUpdateAppLanguage = {},
                onRequestStoragePermission = {},
                onRequestNotificationPermission = {},
                onRequestLocationPermission = {},
                onRequestBackgroundLocationPermission = {},
                onRequestBatteryOptimization = {},
                onOpenLocationSettings = {},
                onRefreshEnvironment = {}
            )
        }
    }
}
