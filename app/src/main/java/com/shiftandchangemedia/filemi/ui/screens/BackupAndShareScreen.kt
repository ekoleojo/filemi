package com.shiftandchangemedia.filemi.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.ui.components.CreateBackupJobDialog
import com.shiftandchangemedia.filemi.ui.components.SingleInputDialog
import com.shiftandchangemedia.filemi.ui.components.WifiShareConfigDialog
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.theme.CyanAccent
import com.shiftandchangemedia.filemi.ui.theme.EmeraldCloud
import com.shiftandchangemedia.filemi.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupAndShareScreen(
    state: FilemiUiState,
    wifiState: WifiShareState,
    backupProgress: BackupProgress?,
    viewModel: FilemiViewModel,
    onShowQr: (String, String, String) -> Unit
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }
    var showCreateBackupDialog by remember { mutableStateOf(false) }
    var showWifiConfigDialog by remember { mutableStateOf(false) }
    var showPublishPathDialog by remember { mutableStateOf(false) }
    var restoreTargetJob by remember { mutableStateOf<BackupJob?>(null) }
    val clipboard = LocalClipboardManager.current

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text("Backup & Online Sharing") })
                TabRow(selectedTabIndex = selectedSubTab) {
                    Tab(
                        selected = selectedSubTab == 0,
                        onClick = { selectedSubTab = 0 },
                        text = { Text("GDrive Backup") },
                        icon = { Icon(Icons.Default.CloudUpload, contentDescription = null) }
                    )
                    Tab(
                        selected = selectedSubTab == 1,
                        onClick = { selectedSubTab = 1 },
                        text = { Text("Public Online Share") },
                        icon = { Icon(Icons.Default.Public, contentDescription = null) }
                    )
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Active backup/restore progress banner
            backupProgress?.let { p ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${p.jobName} (${p.processedFiles}/${p.totalFiles})", fontWeight = FontWeight.Bold)
                        Text(p.currentFile, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            state.publishStatusMessage?.let { msg ->
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(msg, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = EmeraldCloud)
            }

            if (selectedSubTab == 0) {
                // ==================== TAB 1: EASY GDRIVE BACKUP ====================
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("1-Tap Quick Backup to Google Drive", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Pick a common device folder for instant incremental backup (only uploads new or modified files).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val presets = listOf(
                                    "Camera" to "DCIM/Camera",
                                    "Documents" to "Documents",
                                    "Downloads" to "Download",
                                    "Screenshots" to "Pictures/Screenshots",
                                    "Music" to "Music"
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    presets.take(3).forEach { (label, rel) ->
                                        FilledTonalButton(
                                            onClick = { viewModel.quickCreatePresetBackup(label, rel) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                        ) { Text(label, maxLines = 1) }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    presets.drop(3).forEach { (label, rel) ->
                                        FilledTonalButton(
                                            onClick = { viewModel.quickCreatePresetBackup(label, rel) },
                                            modifier = Modifier.weight(1f)
                                        ) { Text(label, maxLines = 1) }
                                    }
                                    Button(
                                        onClick = { showCreateBackupDialog = true },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("+ Custom") }
                                }
                            }
                        }
                    }

                    item {
                        Text("Scheduled & Manual Backup Jobs (${state.backupJobs.size})", style = MaterialTheme.typography.titleMedium)
                    }

                    if (state.backupJobs.isEmpty()) {
                        item {
                            Text(
                                "No backup jobs configured yet. Tap a preset above or '+ Custom' to start backing up folders to Google Drive.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(state.backupJobs, key = { it.id }) { job ->
                            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Backup, contentDescription = null, tint = EmeraldCloud)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(job.name, fontWeight = FontWeight.Bold)
                                            Text(job.localFolderPath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { viewModel.deleteBackupJob(job) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete job")
                                        }
                                    }
                                    Text(
                                        "Drive: Filemi Backups/${job.driveTargetFolderName} • ${job.schedule.label}" +
                                            (if (job.wifiOnly) " • Wi-Fi" else "") +
                                            (if (job.chargingOnly) " • Charging" else ""),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanAccent
                                    )
                                    Text(
                                        "Last run: ${Formatters.formatRelativeTime(job.lastRunAtMs)} — ${job.lastRunStatus}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { viewModel.runBackupNow(job) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Back Up Now")
                                        }
                                        OutlinedButton(
                                            onClick = { restoreTargetJob = job },
                                            enabled = job.driveTargetFolderId.isNotBlank(),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Restore")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.backupLogs.isNotEmpty()) {
                        item {
                            Text("Recent Backup Activity", style = MaterialTheme.typography.titleMedium)
                        }
                        items(state.backupLogs.take(10), key = { it.id }) { log ->
                            ListItem(
                                headlineContent = { Text(log.jobName) },
                                supportingContent = { Text("${log.message} • ${Formatters.formatBytes(log.bytesTransferred)}") },
                                trailingContent = { Text(Formatters.formatRelativeTime(log.finishedAtMs), style = MaterialTheme.typography.labelSmall) },
                                leadingContent = {
                                    Icon(
                                        if (log.success) Icons.Default.CheckCircle else Icons.Default.Error,
                                        contentDescription = null,
                                        tint = if (log.success) EmeraldCloud else MaterialTheme.colorScheme.error
                                    )
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                        }
                    }
                }
            } else {
                // ==================== TAB 2: PUBLIC ONLINE SHARING ====================
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Card A: Built-in Wi-Fi Live Web Server
                    item {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.WifiTethering, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(28.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Instant Wi-Fi Web Server (LAN)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Turn any folder into a live web browser portal with media streaming, ZIP download, optional password, and QR code.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (wifiState.isRunning) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("LIVE: ${wifiState.url}", fontWeight = FontWeight.Bold, color = EmeraldCloud)
                                            Text("Folder: ${wifiState.folderName} • Requests served: ${wifiState.requestsServed}", style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                (if (wifiState.readOnly) "Read-only" else "Uploads enabled") +
                                                    if (wifiState.passwordProtected) " • Password protected" else " • Open on Wi-Fi",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                onShowQr("Wi-Fi Live Share QR", "Scan on any phone or laptop on the same Wi-Fi to browse '${wifiState.folderName}'.", wifiState.url)
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("QR Code")
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.stopWifiShare() },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Stop Server") }
                                    }
                                } else {
                                    Button(
                                        onClick = { showWifiConfigDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Configure & Start Wi-Fi Web Server")
                                    }
                                }
                            }
                        }
                    }

                    // Card B: 1-Tap 24/7 Public Online Folders via Google Drive
                    item {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Public, contentDescription = null, tint = EmeraldCloud, modifier = Modifier.size(28.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("24/7 Public Online Folders", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Publish any folder on your phone to a public Google Drive viewer link & QR code. Stays online even when your phone is asleep or offline!",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { showPublishPathDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Publish Local Folder Online")
                                }
                            }
                        }
                    }

                    if (state.publishedFolders.isNotEmpty()) {
                        item {
                            Text("Published Online Folders (${state.publishedFolders.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        items(state.publishedFolders, key = { it.id }) { pub ->
                            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.FolderShared, contentDescription = null, tint = EmeraldCloud)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(pub.folderName, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${pub.fileCount} files • ${Formatters.formatBytes(pub.totalSizeBytes)} • Synced ${Formatters.formatRelativeTime(pub.lastSyncedAtMs)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(pub.publicUrl, style = MaterialTheme.typography.labelSmall, color = CyanAccent, maxLines = 1)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilledTonalButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(pub.publicUrl))
                                                viewModel.emitMessage("Copied public link!")
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Copy") }
                                        FilledTonalButton(
                                            onClick = {
                                                onShowQr(pub.folderName, "Public 24/7 online link hosted on Google Drive.", pub.publicUrl)
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("QR") }
                                        FilledTonalButton(
                                            onClick = { viewModel.resyncPublishedFolder(pub) },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Sync") }
                                        OutlinedButton(
                                            onClick = { viewModel.unpublishFolder(pub) },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Revoke") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateBackupDialog) {
        CreateBackupJobDialog(
            defaultLocalPath = state.activeTab?.currentPath ?: viewModel.container.localFiles.primaryStoragePath(),
            accounts = state.driveAccounts,
            onDismiss = { showCreateBackupDialog = false },
            onCreate = { job ->
                viewModel.createOrUpdateBackupJob(job)
                showCreateBackupDialog = false
            }
        )
    }

    if (showWifiConfigDialog) {
        WifiShareConfigDialog(
            defaultPath = state.activeTab?.currentPath ?: viewModel.container.localFiles.primaryStoragePath(),
            onDismiss = { showWifiConfigDialog = false },
            onStart = { cfg ->
                viewModel.startWifiShare(cfg)
                showWifiConfigDialog = false
            }
        )
    }

    if (showPublishPathDialog) {
        SingleInputDialog(
            title = "Publish Local Folder Online",
            label = "Local folder path to publish",
            initialValue = state.activeTab?.currentPath ?: viewModel.container.localFiles.primaryStoragePath(),
            confirmLabel = "Publish 24/7",
            onDismiss = { showPublishPathDialog = false },
            onConfirm = { path ->
                showPublishPathDialog = false
                viewModel.publishLocalFolderOnline(path) { pub ->
                    onShowQr(pub.folderName, "Anyone with this link can view your folder online 24/7.", pub.publicUrl)
                }
            }
        )
    }

    restoreTargetJob?.let { job ->
        SingleInputDialog(
            title = "Restore Backup: ${job.name}",
            label = "Restore destination folder path",
            initialValue = job.localFolderPath,
            confirmLabel = "Restore Files",
            onDismiss = { restoreTargetJob = null },
            onConfirm = { dest ->
                restoreTargetJob = null
                viewModel.restoreBackupJob(job, dest)
            }
        )
    }
}
