package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.drive.GoogleDriveMemoryClient
import com.example.data.settings.CapacityPreset
import com.example.data.settings.TabulaSettings
import com.example.engine.BrainMetrics
import com.example.ui.DriveSyncUiState
import com.example.ui.theme.LocalTabulaColors
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: TabulaSettings,
    metrics: BrainMetrics,
    driveSyncState: DriveSyncUiState,
    memoryBank: List<MemoryBankEntryEntity>,
    hasDriveToken: Boolean,
    onBack: () -> Unit,
    onDriveTokenGranted: (String, String?) -> Unit,
    onToggleUseGoogleDrive: (Boolean) -> Unit,
    onToggleAutoSyncDrive: (Boolean) -> Unit,
    onDisconnectDrive: () -> Unit,
    onSyncDriveNow: () -> Unit,
    onRestoreDriveNow: () -> Unit,
    onSaveDeviceBackup: () -> Unit,
    onRestoreDeviceBackup: () -> Unit,
    onApplyPreset: (CapacityPreset) -> Unit,
    onUpdateCustomParameters: (Int, Int, Int, Int, Int) -> Unit,
    onConsolidateMemoryBank: () -> Unit,
    onToggleMemoryPinned: (MemoryBankEntryEntity) -> Unit,
    onDeleteMemoryEntry: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val semantic = LocalTabulaColors.current
    var pendingDriveAction by remember { mutableStateOf<String?>(null) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (activity == null) return@rememberLauncherForActivityResult
        try {
            val authResult = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                onDriveTokenGranted(token, pendingDriveAction)
            } else {
                onShowMessage("Google Drive authorization was cancelled")
            }
        } catch (e: ApiException) {
            onShowMessage("Google Drive auth failed (${e.statusCode})")
        } finally {
            pendingDriveAction = null
        }
    }

    fun requestDriveAuthorization(actionAfterAuth: String? = null) {
        if (activity == null) {
            onShowMessage("Activity unavailable for Google Sign-In")
            return
        }
        pendingDriveAction = actionAfterAuth
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GoogleDriveMemoryClient.DRIVE_FILE_SCOPE)))
            .build()
        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { authResult ->
                if (authResult.hasResolution()) {
                    val intentSender = authResult.pendingIntent?.intentSender
                    if (intentSender != null) {
                        authLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        onDriveTokenGranted(token, actionAfterAuth)
                        pendingDriveAction = null
                    }
                }
            }
            .addOnFailureListener { err ->
                pendingDriveAction = null
                onShowMessage("Google Drive unavailable on this device: ${err.localizedMessage ?: "error"}")
            }
    }

    // Local slider state synced with settings
    var triplesSlider by remember(settings.maxTriplesCapacity) { mutableFloatStateOf(settings.maxTriplesCapacity.toFloat()) }
    var docsSlider by remember(settings.maxDocumentsCapacity) { mutableFloatStateOf(settings.maxDocumentsCapacity.toFloat()) }
    var hopsSlider by remember(settings.inferenceHops) { mutableFloatStateOf(settings.inferenceHops.toFloat()) }
    var crawlDepthSlider by remember(settings.crawlDepth) { mutableFloatStateOf(settings.crawlDepth.toFloat()) }
    var memoryLimitSlider by remember(settings.memoryBankLimit) { mutableFloatStateOf(settings.memoryBankLimit.toFloat()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Top Header with Back Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("settings_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back_to_workspace)
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Google Drive Storage Expansion Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (settings.useGoogleDrive) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = if (settings.useGoogleDrive) semantic.nodeWeb else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Column {
                                Text(
                                    text = "Google Drive Storage",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (settings.useGoogleDrive) {
                                        "Expand memory_bank & knowledge storage to Google Drive"
                                    } else {
                                        "On-device local storage only"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Switch(
                            checked = settings.useGoogleDrive,
                            onCheckedChange = { enabled ->
                                if (enabled && !hasDriveToken) {
                                    requestDriveAuthorization(actionAfterAuth = null)
                                } else {
                                    onToggleUseGoogleDrive(enabled)
                                }
                            },
                            modifier = Modifier.testTag("toggle_google_drive")
                        )
                    }

                    if (settings.driveAccountEmail.isNotBlank() || driveSyncState.quotaSummary.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (settings.driveAccountEmail.isNotBlank()) {
                                    Text(
                                        text = "Account: ${settings.driveAccountEmail}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (driveSyncState.quotaSummary.isNotBlank()) {
                                    Text(
                                        text = "Drive Space: ${driveSyncState.quotaSummary}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (settings.lastDriveSyncAt > 0L) {
                                    Text(
                                        text = "Last Drive Sync: ${formatTime(settings.lastDriveSyncAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.nodeTaught
                                    )
                                }
                            }
                        }
                    }

                    if (driveSyncState.isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    if (settings.useGoogleDrive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Auto-sync memory_bank after learning",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = settings.autoSyncDrive,
                                onCheckedChange = onToggleAutoSyncDrive
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (hasDriveToken) onSyncDriveNow()
                                    else requestDriveAuthorization(actionAfterAuth = "SYNC")
                                },
                                enabled = !driveSyncState.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sync_drive_button")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Drive")
                            }

                            OutlinedButton(
                                onClick = {
                                    if (hasDriveToken) onRestoreDriveNow()
                                    else requestDriveAuthorization(actionAfterAuth = "RESTORE")
                                },
                                enabled = !driveSyncState.isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("restore_drive_button")
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }

                        OutlinedButton(
                            onClick = onDisconnectDrive,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Disconnect Google Drive")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { requestDriveAuthorization(actionAfterAuth = null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("connect_drive_button")
                        ) {
                            Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Connect Google Drive Account")
                        }
                    }
                }
            }

            // 2. Model & Brain Capacity Parameters Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Column {
                            Text(
                                text = "Brain & Parameter Size",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Profile: ${settings.capacityPreset.label} • Using ${metrics.tripleCount}/${settings.maxTriplesCapacity} facts",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            CapacityPreset.COMPACT,
                            CapacityPreset.STANDARD,
                            CapacityPreset.EXTENDED,
                            CapacityPreset.RESEARCH
                        ).forEach { preset ->
                            FilterChip(
                                selected = settings.capacityPreset == preset,
                                onClick = { onApplyPreset(preset) },
                                label = { Text("${preset.label} (${preset.maxTriples})") },
                                modifier = Modifier.testTag("preset_${preset.name.lowercase()}")
                            )
                        }
                    }

                    ParameterSliderRow(
                        label = "Max Symbolic Facts",
                        valueText = "${triplesSlider.roundToInt()} facts",
                        value = triplesSlider,
                        valueRange = 250f..25000f,
                        onValueChange = { triplesSlider = it },
                        onValueChangeFinished = {
                            onUpdateCustomParameters(
                                triplesSlider.roundToInt(),
                                docsSlider.roundToInt(),
                                hopsSlider.roundToInt(),
                                crawlDepthSlider.roundToInt(),
                                memoryLimitSlider.roundToInt()
                            )
                        }
                    )

                    ParameterSliderRow(
                        label = "Max Web Documents Cache",
                        valueText = "${docsSlider.roundToInt()} pages",
                        value = docsSlider,
                        valueRange = 20f..1000f,
                        onValueChange = { docsSlider = it },
                        onValueChangeFinished = {
                            onUpdateCustomParameters(
                                triplesSlider.roundToInt(),
                                docsSlider.roundToInt(),
                                hopsSlider.roundToInt(),
                                crawlDepthSlider.roundToInt(),
                                memoryLimitSlider.roundToInt()
                            )
                        }
                    )

                    ParameterSliderRow(
                        label = "Memory Bank Retention Cap",
                        valueText = "${memoryLimitSlider.roundToInt()} memories",
                        value = memoryLimitSlider,
                        valueRange = 50f..2000f,
                        onValueChange = { memoryLimitSlider = it },
                        onValueChangeFinished = {
                            onUpdateCustomParameters(
                                triplesSlider.roundToInt(),
                                docsSlider.roundToInt(),
                                hopsSlider.roundToInt(),
                                crawlDepthSlider.roundToInt(),
                                memoryLimitSlider.roundToInt()
                            )
                        }
                    )

                    ParameterSliderRow(
                        label = "Graph Inference Depth",
                        valueText = "${hopsSlider.roundToInt()} hop(s)",
                        value = hopsSlider,
                        valueRange = 1f..3f,
                        steps = 1,
                        onValueChange = { hopsSlider = it },
                        onValueChangeFinished = {
                            onUpdateCustomParameters(
                                triplesSlider.roundToInt(),
                                docsSlider.roundToInt(),
                                hopsSlider.roundToInt(),
                                crawlDepthSlider.roundToInt(),
                                memoryLimitSlider.roundToInt()
                            )
                        }
                    )

                    ParameterSliderRow(
                        label = "Autonomous Web Crawl Depth",
                        valueText = "${crawlDepthSlider.roundToInt()} hop(s)",
                        value = crawlDepthSlider,
                        valueRange = 1f..3f,
                        steps = 1,
                        onValueChange = { crawlDepthSlider = it },
                        onValueChangeFinished = {
                            onUpdateCustomParameters(
                                triplesSlider.roundToInt(),
                                docsSlider.roundToInt(),
                                hopsSlider.roundToInt(),
                                crawlDepthSlider.roundToInt(),
                                memoryLimitSlider.roundToInt()
                            )
                        }
                    )
                }
            }

            // 3. Persistent memory_bank Retention Card (On-Device or Drive)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = semantic.nodeTaught
                            )
                            Column {
                                Text(
                                    text = "memory_bank Retention",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${memoryBank.size} / ${settings.memoryBankLimit} retained • ${if (settings.useGoogleDrive) "Device + Drive" else "On-Device"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onConsolidateMemoryBank,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("consolidate_memory_button")
                    ) {
                        Text("Consolidate Core Facts into memory_bank")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onSaveDeviceBackup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_device_backup_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save Device")
                        }
                        OutlinedButton(
                            onClick = onRestoreDeviceBackup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("restore_device_backup_button")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Load Device")
                        }
                    }

                    if (driveSyncState.deviceBackupSizeBytes > 0L) {
                        Text(
                            text = "On-device backup: ${driveSyncState.deviceBackupSizeBytes / 1024 + 1} KB" +
                                if (settings.lastDeviceBackupAt > 0L) " (${formatTime(settings.lastDeviceBackupAt)})" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (memoryBank.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "Retained Memories (${memoryBank.size})",
                            style = MaterialTheme.typography.labelLarge
                        )
                        memoryBank.take(20).forEach { entry ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = entry.content,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${entry.category} • ${entry.retainedTarget} • recalled ${entry.recallCount}x",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = semantic.nodeWeb
                                        )
                                    }
                                    IconButton(onClick = { onToggleMemoryPinned(entry) }) {
                                        Icon(
                                            imageVector = if (entry.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                            contentDescription = if (entry.pinned) "Unpin memory" else "Pin memory",
                                            tint = if (entry.pinned) semantic.nodeInferred else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteMemoryEntry(entry.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete memory",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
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
}

@Composable
private fun ParameterSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}

private fun formatTime(timestamp: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
