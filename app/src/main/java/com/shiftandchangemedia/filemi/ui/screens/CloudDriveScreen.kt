package com.shiftandchangemedia.filemi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveAuthManager
import com.shiftandchangemedia.filemi.model.DriveSection
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.ui.components.FileListRow
import com.shiftandchangemedia.filemi.ui.components.SingleInputDialog
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.theme.EmeraldCloud
import com.shiftandchangemedia.filemi.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudDriveScreen(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onShowQr: (String, String, String) -> Unit
) {
    var showConnectDialog by remember { mutableStateOf(false) }
    var showPublicUrlDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var selectedDriveItem by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var searchQuery by remember { mutableStateOf(state.driveSearchQuery) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Google Drive") },
                actions = {
                    IconButton(onClick = { showPublicUrlDialog = true }) {
                        Icon(Icons.Default.Link, contentDescription = "Open public Drive folder link")
                    }
                    IconButton(onClick = { viewModel.loadDriveCurrentFolder() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = { showConnectDialog = true }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Manage Google accounts")
                    }
                }
            )
        },
        floatingActionButton = {
            if (state.activeDriveAccount != null && state.activeDriveSection == DriveSection.MY_DRIVE) {
                FloatingActionButton(onClick = { showNewFolderDialog = true }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New Drive Folder")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Multi-account selector strip
            if (state.driveAccounts.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.driveAccounts) { acc ->
                        FilterChip(
                            selected = acc.id == state.activeDriveAccount?.id,
                            onClick = { viewModel.selectDriveAccount(acc.id) },
                            label = { Text(acc.email) },
                            leadingIcon = { Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
                state.activeDriveAccount?.let { acc ->
                    if (acc.storageLimitBytes > 0L) {
                        val frac = (acc.storageUsedBytes.toFloat() / acc.storageLimitBytes.toFloat()).coerceIn(0f, 1f)
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(5.dp))
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${Formatters.formatBytes(acc.storageUsedBytes)} of ${Formatters.formatBytes(acc.storageLimitBytes)} used",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Drive Section Tabs (My Drive, Shared with me, Shared Drives, Starred, Recent, Trash)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    listOf(
                        DriveSection.MY_DRIVE,
                        DriveSection.SHARED_WITH_ME,
                        DriveSection.SHARED_DRIVES,
                        DriveSection.STARRED,
                        DriveSection.RECENT,
                        DriveSection.TRASH
                    )
                ) { sec ->
                    FilterChip(
                        selected = state.activeDriveSection == sec,
                        onClick = { viewModel.selectDriveSection(sec) },
                        label = { Text(sec.label) }
                    )
                }
            }

            // Search bar
            if (state.activeDriveAccount != null) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Google Drive & Shared folders…") },
                    trailingIcon = {
                        IconButton(onClick = { viewModel.searchDrive(searchQuery) }) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // Breadcrumbs
            if (state.driveFolderStack.size > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(state.driveFolderStack) { idx, seg ->
                        if (idx > 0) Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            seg.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (idx == state.driveFolderStack.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { viewModel.navigateDriveBreadcrumb(idx) }.padding(4.dp)
                        )
                    }
                }
            }

            // Main content
            if (state.driveAccounts.isEmpty() && state.activeDriveSection != DriveSection.PUBLIC_FOLDER) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.CloudQueue, contentDescription = null, tint = EmeraldCloud, modifier = Modifier.size(60.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Connect Google Drive", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Browse My Drive, Shared with me, and Shared Drives, cache files offline, automate incremental backups, and publish local device folders online 24/7.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = { showConnectDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Login, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sign In / Connect Google Drive")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showPublicUrlDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Link, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open Public Shared Folder Link")
                    }
                }
            } else if (state.driveLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.driveError != null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.driveError, color = MaterialTheme.colorScheme.error)
                        Button(onClick = { viewModel.loadDriveCurrentFolder() }) { Text("Retry") }
                    }
                }
            } else if (state.driveItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No files in this section", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.driveItems, key = { it.id }) { item ->
                        FileListRow(
                            item = item,
                            selected = false,
                            onClick = { viewModel.openFileItem(item) },
                            onLongClick = { selectedDriveItem = item },
                            onMoreClick = { selectedDriveItem = item }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    }
                }
            }
        }
    }

    // Device Code active modal
    state.deviceCodeSession?.let { session ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelDeviceCodeSignIn() },
            title = { Text("Authorize on Any Browser") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Open ${session.verificationUrl}")
                    Text("2. Enter code:", style = MaterialTheme.typography.labelMedium)
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            session.userCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    Text("Waiting for approval…", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.cancelDeviceCodeSignIn() }) { Text("Cancel") }
            }
        )
    }

    if (showConnectDialog) {
        DriveConnectDialog(
            initialClientId = viewModel.container.prefs.driveClientId,
            initialClientSecret = viewModel.container.prefs.driveClientSecret,
            initialApiKey = viewModel.container.prefs.driveApiKey,
            accounts = state.driveAccounts,
            onDismiss = { showConnectDialog = false },
            onPkceSignIn = { cid, secret ->
                showConnectDialog = false
                viewModel.startGoogleDriveSignIn(cid, secret)
            },
            onDeviceCodeSignIn = { cid, secret ->
                showConnectDialog = false
                viewModel.startDeviceCodeSignIn(cid, secret)
            },
            onDirectToken = { token ->
                showConnectDialog = false
                viewModel.connectWithAccessToken(token)
            },
            onSaveApiKey = { cid, secret, key ->
                viewModel.saveDriveOAuthConfig(cid, secret, key)
            },
            onRemoveAccount = { viewModel.removeDriveAccount(it) }
        )
    }

    if (showPublicUrlDialog) {
        SingleInputDialog(
            title = "Open Public Drive Folder",
            label = "Paste drive.google.com/drive/folders/... link or folder ID",
            confirmLabel = "Open",
            onDismiss = { showPublicUrlDialog = false },
            onConfirm = { url ->
                showPublicUrlDialog = false
                viewModel.openPublicDriveUrl(url)
            }
        )
    }

    if (showNewFolderDialog) {
        SingleInputDialog(
            title = "New Google Drive Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { viewModel.createDriveFolder(it); showNewFolderDialog = false }
        )
    }

    selectedDriveItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedDriveItem = null },
            title = { Text(item.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!item.isDirectory) {
                        TextButton(onClick = { selectedDriveItem = null; viewModel.openFileItem(item) }) {
                            Text("Preview / Open")
                        }
                        TextButton(onClick = { selectedDriveItem = null; viewModel.downloadDriveFileToDownloads(item) }) {
                            Text("Download to Device Downloads")
                        }
                        TextButton(onClick = { selectedDriveItem = null; viewModel.cacheDriveFileOffline(item) }) {
                            Text("Save for Offline Access")
                        }
                    }
                    TextButton(onClick = {
                        selectedDriveItem = null
                        viewModel.makeDriveItemPublic(item) { link ->
                            onShowQr("Public Drive Link", "Anyone with this link can view '${item.name}'.", link)
                        }
                    }) {
                        Text("Create Public Viewer Link & QR")
                    }
                    TextButton(onClick = { selectedDriveItem = null; viewModel.toggleDriveStar(item) }) {
                        Text(if (item.isStarred) "Unstar" else "Add to Starred")
                    }
                    TextButton(onClick = { selectedDriveItem = null; renameTarget = item }) {
                        Text("Rename")
                    }
                    TextButton(onClick = { selectedDriveItem = null; viewModel.deleteItems(listOf(item)) }) {
                        Text("Move to Drive Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedDriveItem = null }) { Text("Close") } }
        )
    }

    renameTarget?.let { target ->
        SingleInputDialog(
            title = "Rename on Google Drive",
            label = "New name",
            initialValue = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { viewModel.renameItem(target, it); renameTarget = null }
        )
    }
}

@Composable
private fun DriveConnectDialog(
    initialClientId: String,
    initialClientSecret: String,
    initialApiKey: String,
    accounts: List<com.shiftandchangemedia.filemi.model.DriveAccount>,
    onDismiss: () -> Unit,
    onPkceSignIn: (String, String) -> Unit,
    onDeviceCodeSignIn: (String, String) -> Unit,
    onDirectToken: (String) -> Unit,
    onSaveApiKey: (String, String, String) -> Unit,
    onRemoveAccount: (String) -> Unit
) {
    var clientId by remember { mutableStateOf(initialClientId) }
    var clientSecret by remember { mutableStateOf(initialClientSecret) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var directToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Google Drive Accounts & OAuth") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (accounts.isNotEmpty()) {
                    Text("Connected Accounts", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    accounts.forEach { acc ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(acc.email, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { onRemoveAccount(acc.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Disconnect", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    HorizontalDivider()
                }
                Text(
                    "Redirect URI: ${GoogleDriveAuthManager.REDIRECT_URI}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(value = clientId, onValueChange = { clientId = it }, label = { Text("Google OAuth Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = clientSecret, onValueChange = { clientSecret = it }, label = { Text("Client Secret (for Desktop/Device Code)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onPkceSignIn(clientId, clientSecret) }, modifier = Modifier.weight(1f)) {
                        Text("Sign In (Browser)")
                    }
                    OutlinedButton(onClick = { onDeviceCodeSignIn(clientId, clientSecret) }, modifier = Modifier.weight(1f)) {
                        Text("Device Code")
                    }
                }
                HorizontalDivider()
                OutlinedTextField(value = directToken, onValueChange = { directToken = it }, label = { Text("Or Paste OAuth Access Token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (directToken.isNotBlank()) {
                    FilledTonalButton(onClick = { onDirectToken(directToken) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Connect with Token")
                    }
                }
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Optional API Key (for public links)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { onSaveApiKey(clientId, clientSecret, apiKey) }) {
                    Text("Save API Settings")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
