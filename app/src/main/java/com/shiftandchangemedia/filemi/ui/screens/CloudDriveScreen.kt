package com.shiftandchangemedia.filemi.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveAuthManager
import com.shiftandchangemedia.filemi.model.DriveAccount
import com.shiftandchangemedia.filemi.model.DriveSection
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.ui.components.FileListRow
import com.shiftandchangemedia.filemi.ui.components.SingleInputDialog
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.theme.CyanAccent
import com.shiftandchangemedia.filemi.ui.theme.EmeraldCloud
import com.shiftandchangemedia.filemi.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudDriveScreen(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onSignInWithGoogle: (chooseAccountFirst: Boolean) -> Unit,
    onShowQr: (String, String, String) -> Unit
) {
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showAccountsDialog by remember { mutableStateOf(false) }
    var showAdvancedOAuthDialog by remember { mutableStateOf(false) }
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
                        Icon(Icons.Default.Link, contentDescription = "Open shared folder link")
                    }
                    if (state.activeDriveAccount != null) {
                        IconButton(onClick = { viewModel.loadDriveCurrentFolder() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Add Google Account") },
                                leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onSignInWithGoogle(true)
                                }
                            )
                            if (state.driveAccounts.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Manage Connected Accounts") },
                                    leadingIcon = { Icon(Icons.Default.ManageAccounts, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showAccountsDialog = true
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Open Shared Link") },
                                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showPublicUrlDialog = true
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Developer OAuth Settings") },
                                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showAdvancedOAuthDialog = true
                                }
                            )
                        }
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
            // Multi-account switcher strip + 1-tap Add Account chip
            if (state.driveAccounts.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(state.driveAccounts) { acc ->
                        FilterChip(
                            selected = acc.id == state.activeDriveAccount?.id,
                            onClick = { viewModel.selectDriveAccount(acc.id) },
                            label = { Text(acc.email) },
                            leadingIcon = { Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { onSignInWithGoogle(true) },
                            label = { Text("Add Account") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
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

                // Drive Section Tabs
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
            if (state.driveFolderStack.size > 1 || state.activeDriveSection == DriveSection.PUBLIC_FOLDER) {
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

            // Main Content
            if (state.driveAccounts.isEmpty() && state.activeDriveSection != DriveSection.PUBLIC_FOLDER) {
                SimpleGoogleSignInEmptyState(
                    onContinueWithGoogle = { onSignInWithGoogle(true) },
                    onOpenSharedLink = { showPublicUrlDialog = true }
                )
            } else if (state.driveLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.driveError != null) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(40.dp))
                        Text(state.driveError, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.loadDriveCurrentFolder() }) { Text("Retry") }
                            if (state.driveAccounts.isEmpty()) {
                                OutlinedButton(onClick = { onSignInWithGoogle(true) }) { Text("Sign in with Google") }
                            }
                        }
                    }
                }
            } else if (state.driveItems.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No files in this folder", color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    // Device Code modal (only shown if triggered from Developer OAuth Settings)
    state.deviceCodeSession?.let { session ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelDeviceCodeSignIn() },
            title = { Text("Enter Code on Another Device") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Open ${session.verificationUrl}")
                    Text("2. Enter this code:", style = MaterialTheme.typography.labelMedium)
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            session.userCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                    Text("Waiting for sign-in confirmation…", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.cancelDeviceCodeSignIn() }) { Text("Cancel") }
            }
        )
    }

    // Clean Account Management modal (non-technical!)
    if (showAccountsDialog) {
        AlertDialog(
            onDismissRequest = { showAccountsDialog = false },
            title = { Text("Google Accounts") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.driveAccounts.forEach { acc ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, tint = EmeraldCloud, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(acc.displayName, fontWeight = FontWeight.SemiBold)
                                Text(acc.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { viewModel.removeDriveAccount(acc.id) }) {
                                Text("Sign Out", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            showAccountsDialog = false
                            onSignInWithGoogle(true)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add Another Google Account")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAccountsDialog = false }) { Text("Done") } }
        )
    }

    // Hidden Developer OAuth Settings modal (only via ⋮ menu)
    if (showAdvancedOAuthDialog) {
        DeveloperOAuthDialog(
            initialClientId = viewModel.container.prefs.driveClientId,
            initialClientSecret = viewModel.container.prefs.driveClientSecret,
            initialApiKey = viewModel.container.prefs.driveApiKey,
            onDismiss = { showAdvancedOAuthDialog = false },
            onPkceSignIn = { cid, secret ->
                showAdvancedOAuthDialog = false
                viewModel.startGoogleDriveSignIn(cid, secret)
            },
            onDeviceCodeSignIn = { cid, secret ->
                showAdvancedOAuthDialog = false
                viewModel.startDeviceCodeSignIn(cid, secret)
            },
            onDirectToken = { token ->
                showAdvancedOAuthDialog = false
                viewModel.connectWithAccessToken(token)
            },
            onSaveApiKey = { cid, secret, key ->
                viewModel.saveDriveOAuthConfig(cid, secret, key)
            }
        )
    }

    if (showPublicUrlDialog) {
        SingleInputDialog(
            title = "Open Shared Drive Folder",
            label = "Paste a Google Drive folder link",
            confirmLabel = "Open Folder",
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
                    if (state.activeDriveAccount != null) {
                        TextButton(onClick = {
                            selectedDriveItem = null
                            viewModel.makeDriveItemPublic(item) { link ->
                                onShowQr("Public Drive Link", "Anyone with this link can view '${item.name}'.", link)
                            }
                        }) {
                            Text("Share Public Link & QR Code")
                        }
                        TextButton(onClick = { selectedDriveItem = null; viewModel.toggleDriveStar(item) }) {
                            Text(if (item.isStarred) "Remove Star" else "Add to Starred")
                        }
                        TextButton(onClick = { selectedDriveItem = null; renameTarget = item }) {
                            Text("Rename")
                        }
                        TextButton(onClick = { selectedDriveItem = null; viewModel.deleteItems(listOf(item)) }) {
                            Text("Move to Drive Trash", color = MaterialTheme.colorScheme.error)
                        }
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

/**
 * Clean, consumer-friendly 1-tap Google Sign-In landing screen (zero technical OAuth jargon).
 */
@Composable
private fun SimpleGoogleSignInEmptyState(
    onContinueWithGoogle: () -> Unit,
    onOpenSharedLink: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(EmeraldCloud.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.CloudQueue,
                contentDescription = null,
                tint = EmeraldCloud,
                modifier = Modifier.size(46.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Sign in to Google Drive",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Just pick your Google account on this phone to view your Drive, open shared folders, back up files automatically, and share folders online.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(26.dp))

        // Official-style Google Sign-In button
        Surface(
            onClick = onContinueWithGoogle,
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, Color(0xFFDADCE0)),
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4285F4)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("G", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Continue with Google",
                    color = Color(0xFF1F1F1F),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedButton(
            onClick = onOpenSharedLink,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Open a Shared Folder Link (No Login)")
        }

        Spacer(Modifier.height(22.dp))

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BenefitRow(Icons.Default.FolderShared, "Browse Shared with me & Shared Drives")
                BenefitRow(Icons.Default.Backup, "1-tap & automatic daily phone backups")
                BenefitRow(Icons.Default.Public, "Publish local folders online with QR codes")
            }
        }
    }
}

@Composable
private fun BenefitRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DeveloperOAuthDialog(
    initialClientId: String,
    initialClientSecret: String,
    initialApiKey: String,
    onDismiss: () -> Unit,
    onPkceSignIn: (String, String) -> Unit,
    onDeviceCodeSignIn: (String, String) -> Unit,
    onDirectToken: (String) -> Unit,
    onSaveApiKey: (String, String, String) -> Unit
) {
    var clientId by remember { mutableStateOf(initialClientId) }
    var clientSecret by remember { mutableStateOf(initialClientSecret) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var directToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Developer OAuth Settings") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Optional override for custom OAuth apps or devices without Google Play Services.\nRedirect URI: ${GoogleDriveAuthManager.REDIRECT_URI}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(value = clientId, onValueChange = { clientId = it }, label = { Text("Custom OAuth Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = clientSecret, onValueChange = { clientSecret = it }, label = { Text("Client Secret (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onPkceSignIn(clientId, clientSecret) }, enabled = clientId.isNotBlank(), modifier = Modifier.weight(1f)) {
                        Text("Browser Login")
                    }
                    OutlinedButton(onClick = { onDeviceCodeSignIn(clientId, clientSecret) }, enabled = clientId.isNotBlank(), modifier = Modifier.weight(1f)) {
                        Text("Device Code")
                    }
                }
                HorizontalDivider()
                OutlinedTextField(value = directToken, onValueChange = { directToken = it }, label = { Text("Direct OAuth Access Token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (directToken.isNotBlank()) {
                    FilledTonalButton(onClick = { onDirectToken(directToken) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Connect with Token")
                    }
                }
                OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("Optional Drive API Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { onSaveApiKey(clientId, clientSecret, apiKey) }) {
                    Text("Save Custom Settings")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
