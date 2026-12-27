package com.shiftandchangemedia.filemi.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.ui.components.AddNetworkDriveDialog
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.theme.*
import com.shiftandchangemedia.filemi.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsAndVaultScreen(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onRequestBiometricUnlock: () -> Unit,
    onRequestAllFilesPermission: () -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }
    var showAddNetworkDialog by remember { mutableStateOf(false) }

    val tabs = listOf("Analyzer", "Duplicates", "LAN Drives", "Vault", "Trash & More")

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text("Power Tools & Vault") })
                ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 8.dp) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = subTab == idx,
                            onClick = { subTab = idx },
                            text = { Text(label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (subTab) {
                0 -> StorageAnalyzerTab(state, viewModel)
                1 -> DuplicateFinderTab(state, viewModel)
                2 -> NetworkDrivesTab(state, viewModel, onAdd = { showAddNetworkDialog = true })
                3 -> EncryptedVaultTab(state, viewModel, onRequestBiometricUnlock)
                4 -> TrashAndSettingsTab(state, viewModel, onRequestAllFilesPermission)
            }
        }
    }

    if (showAddNetworkDialog) {
        AddNetworkDriveDialog(
            onDismiss = { showAddNetworkDialog = false },
            onSave = { conn ->
                viewModel.saveNetworkConnection(conn)
                showAddNetworkDialog = false
            }
        )
    }
}

@Composable
private fun StorageAnalyzerTab(state: FilemiUiState, viewModel: FilemiViewModel) {
    val analysis = state.storageAnalysis
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = { viewModel.runStorageAnalysis() },
                enabled = !state.isAnalyzingStorage,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Analytics, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (state.isAnalyzingStorage) "Scanning Storage…" else "Analyze Device Storage")
            }
        }
        if (state.isAnalyzingStorage) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        if (analysis != null) {
            item {
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Scanned ${Formatters.formatBytes(analysis.totalScannedBytes)} across ${analysis.totalFileCount} files",
                            fontWeight = FontWeight.Bold
                        )
                        analysis.categories.forEach { cat ->
                            val frac = if (analysis.totalScannedBytes > 0L) {
                                (cat.totalBytes.toFloat() / analysis.totalScannedBytes.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${cat.category.label} (${cat.fileCount})", style = MaterialTheme.typography.bodyMedium)
                                    Text(Formatters.formatBytes(cat.totalBytes), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(3.dp))
                                LinearProgressIndicator(
                                    progress = { frac },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
            if (analysis.largestFiles.isNotEmpty()) {
                item { Text("Largest Files", style = MaterialTheme.typography.titleMedium) }
                items(analysis.largestFiles.take(15), key = { it.id }) { file ->
                    ListItem(
                        headlineContent = { Text(file.name, maxLines = 1) },
                        supportingContent = { Text(file.path, maxLines = 1) },
                        trailingContent = { Text(Formatters.formatBytes(file.sizeBytes), fontWeight = FontWeight.Bold) },
                        modifier = Modifier.clickable { viewModel.openFileItem(file) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                }
            }
            if (analysis.emptyFolders.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Empty Folders (${analysis.emptyFolders.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.deleteItems(analysis.emptyFolders, permanent = true) }) {
                            Text("Clean All")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateFinderTab(state: FilemiUiState, viewModel: FilemiViewModel) {
    val totalReclaimable = remember(state.duplicateGroups) { state.duplicateGroups.sumOf { it.reclaimableBytes } }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = { viewModel.runDuplicateScan() },
                enabled = !state.isScanningDuplicates,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FileCopy, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (state.isScanningDuplicates) "Scanning (${state.duplicateScanCount} files)…" else "Find Exact Duplicate Files (SHA-256)")
            }
        }
        if (state.duplicateGroups.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "${state.duplicateGroups.size} duplicate group(s) found • Up to ${Formatters.formatBytes(totalReclaimable)} reclaimable",
                        modifier = Modifier.padding(14.dp),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            items(state.duplicateGroups, key = { it.sha256 }) { group ->
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${group.files.size} copies • ${Formatters.formatBytes(group.sizeBytes)} each",
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(onClick = { viewModel.cleanDuplicateCopies(group) }) {
                                Text("Keep 1, Trash Rest")
                            }
                        }
                        group.files.forEachIndexed { idx, file ->
                            Text(
                                (if (idx == 0) "[Keep] " else "[Copy] ") + file.path,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (idx == 0) EmeraldCloud else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkDrivesTab(state: FilemiUiState, viewModel: FilemiViewModel, onAdd: () -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add SMB / SFTP / FTP / WebDAV Drive")
            }
        }
        if (state.networkConnections.isEmpty()) {
            item {
                Text(
                    "Connect Windows/Mac/NAS shared folders (SMB2/SMB3), Linux SSH servers (SFTP), FTP/FTPS servers, or Nextcloud/OwnCloud WebDAV drives.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(state.networkConnections, key = { it.id }) { conn ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.openNetworkConnection(conn) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lan, contentDescription = null, tint = CyanAccent)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(conn.label, fontWeight = FontWeight.Bold)
                            Text(
                                "${conn.protocol.name} • ${conn.host}:${conn.port}/${conn.shareOrBasePath}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteNetworkConnection(conn) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EncryptedVaultTab(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onRequestBiometricUnlock: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    if (!state.vaultUnlocked) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.EnhancedEncryption, contentDescription = null, tint = IndigoBright, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(12.dp))
            Text("AES-256 Encrypted Vault", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (state.vaultPinConfigured) "Authenticate with Biometrics or PIN to access ${state.vaultItems.size} encrypted file(s)."
                else "Set a 4+ digit Vault PIN to protect sensitive files with Android KeyStore AES-256-GCM encryption.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it; pinError = null },
                label = { Text(if (state.vaultPinConfigured) "Enter Vault PIN" else "Create Vault PIN (4+ digits)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (pinError != null) {
                Text(pinError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (!state.vaultPinConfigured) {
                        if (pinInput.length < 4) pinError = "Use at least 4 digits"
                        else { viewModel.setupVaultPin(pinInput); pinInput = "" }
                    } else {
                        if (!viewModel.unlockVaultWithPin(pinInput)) pinError = "Incorrect PIN"
                        else pinInput = ""
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.vaultPinConfigured) "Unlock with PIN" else "Create & Unlock Vault")
            }
            if (state.vaultPinConfigured) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onRequestBiometricUnlock, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock with Biometrics")
                }
            }
        }
    } else {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Vault Unlocked (${state.vaultItems.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Select files in Explorer → Lock icon to encrypt into Vault.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = { viewModel.lockVault() }) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Lock")
                    }
                }
            }
            if (state.vaultItems.isEmpty()) {
                item { Text("Your encrypted vault is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items(state.vaultItems, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.originalName, fontWeight = FontWeight.Bold)
                            Text(
                                "${Formatters.formatBytes(item.originalSizeBytes)} • Locked ${Formatters.formatRelativeTime(item.lockedAtMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { viewModel.decryptVaultItem(item, restore = false) }, modifier = Modifier.weight(1f)) {
                                    Text("Preview")
                                }
                                Button(onClick = { viewModel.decryptVaultItem(item, restore = true) }, modifier = Modifier.weight(1f)) {
                                    Text("Decrypt & Restore")
                                }
                                IconButton(onClick = { viewModel.deleteVaultItem(item) }) {
                                    Icon(Icons.Default.DeleteForever, contentDescription = "Shred", tint = MaterialTheme.colorScheme.error)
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
private fun TrashAndSettingsTab(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onRequestAllFilesPermission: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Dark Mode", modifier = Modifier.weight(1f))
                        Switch(checked = state.darkTheme, onCheckedChange = { viewModel.toggleDarkTheme(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Move deleted files to Recycle Bin", modifier = Modifier.weight(1f))
                        Switch(checked = state.useTrashOnDelete, onCheckedChange = { viewModel.toggleUseTrash(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Show hidden dotfiles by default", modifier = Modifier.weight(1f))
                        Switch(checked = state.showHiddenByDefault, onCheckedChange = { viewModel.toggleShowHiddenDefault(it) })
                    }
                    if (!state.hasAllFilesPermission) {
                        Button(onClick = onRequestAllFilesPermission, modifier = Modifier.fillMaxWidth()) {
                            Text("Grant All Files Access Permission")
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Recycle Bin (${state.trashEntries.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (state.trashEntries.isNotEmpty()) {
                    TextButton(onClick = { viewModel.emptyTrash() }) {
                        Text("Empty Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (state.trashEntries.isEmpty()) {
            item { Text("Recycle Bin is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(state.trashEntries, key = { it.id }) { entry ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.originalName, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${Formatters.formatBytes(entry.sizeBytes)} • Deleted ${Formatters.formatRelativeTime(entry.deletedAtMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { viewModel.restoreTrashEntry(entry) }) { Text("Restore") }
                        IconButton(onClick = { viewModel.deleteTrashEntryForever(entry) }) {
                            Icon(Icons.Default.DeleteForever, contentDescription = "Delete permanently", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
