package com.shiftandchangemedia.filemi.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.model.DriveSection
import com.shiftandchangemedia.filemi.model.FileSource
import com.shiftandchangemedia.filemi.ui.components.QrShareDialog
import com.shiftandchangemedia.filemi.ui.screens.*
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.state.MainDestination
import com.shiftandchangemedia.filemi.ui.theme.FilemiTheme

@Composable
fun FilemiRoot(
    viewModel: FilemiViewModel,
    onRequestAllFilesPermission: () -> Unit,
    onMountSafFolder: () -> Unit,
    onRequestBiometricUnlock: () -> Unit,
    onSignInWithGoogle: (chooseAccountFirst: Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val wifiState by viewModel.wifiShareState.collectAsState()
    val backupProgress by viewModel.backupProgress.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val config = LocalConfiguration.current
    val useNavRail = config.orientation == Configuration.ORIENTATION_LANDSCAPE || config.screenWidthDp >= 640

    var qrModal by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    FilemiTheme(darkTheme = state.darkTheme) {
        val activeViewer = state.activeViewer
        androidx.activity.compose.BackHandler(
            enabled = (state.destination != MainDestination.HOME || activeViewer != null || state.selectedIds.isNotEmpty()) &&
                activeViewer !is com.shiftandchangemedia.filemi.ui.state.ActiveViewer.TextEditor
        ) { viewModel.handleBack() }
        if (activeViewer != null) {
            ViewerOverlay(
                viewer = activeViewer,
                onClose = { viewModel.closeViewer() },
                onSaveText = { file, content -> viewModel.saveTextEditorContent(file, content) },
                onExtractArchive = { file, dest -> viewModel.extractArchive(file, dest) },
                onOpenExternally = { file, mime -> viewModel.openExternally(file, mime) },
                onShare = { file, mime -> viewModel.shareFileExternally(file, mime) }
            )
            return@FilemiTheme
        }

        val navItems = listOf(
            MainDestination.HOME to Icons.Default.Home,
            MainDestination.EXPLORER to Icons.Default.Folder,
            MainDestination.CLOUD to Icons.Default.Cloud,
            MainDestination.BACKUP_SHARE to Icons.Default.Public,
            MainDestination.TOOLS to Icons.Default.Security
        )

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        navItems.forEach { (dest, icon) ->
                            NavigationBarItem(
                                selected = state.destination == dest,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = { Icon(icon, contentDescription = dest.label) },
                                label = { Text(dest.label, maxLines = 1) },
                                alwaysShowLabel = false
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (useNavRail) {
                    NavigationRail {
                        navItems.forEach { (dest, icon) ->
                            NavigationRailItem(
                                selected = state.destination == dest,
                                onClick = { viewModel.selectDestination(dest) },
                                icon = { Icon(icon, contentDescription = dest.label) },
                                label = { Text(dest.label, maxLines = 1) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.destination) {
                        MainDestination.HOME -> HomeScreen(
                            state = state,
                            wifiState = wifiState,
                            onRequestAllFilesPermission = onRequestAllFilesPermission,
                            onMountSafFolder = onMountSafFolder,
                            onOpenStorageRoot = { root -> viewModel.navigateLocal(root.path) },
                            onOpenSafRoot = { label, uri -> viewModel.openSafRoot(label, uri) },
                            onOpenCategory = { cat -> viewModel.openCategoryInExplorer(cat) },
                            onOpenBookmark = { bm ->
                                if (bm.source == FileSource.LOCAL) viewModel.navigateLocal(bm.path)
                                else viewModel.selectDestination(MainDestination.CLOUD)
                            },
                            onOpenRecent = { viewModel.openFileItem(it) },
                            onNavigateDestination = { viewModel.selectDestination(it) },
                            onOpenDriveShared = {
                                viewModel.selectDestination(MainDestination.CLOUD)
                                viewModel.selectDriveSection(DriveSection.SHARED_WITH_ME)
                            },
                            onSignInWithGoogle = { onSignInWithGoogle(true) }
                        )
                        MainDestination.EXPLORER -> ExplorerScreen(
                            state = state,
                            viewModel = viewModel,
                            onShowQr = { t, s, u -> qrModal = Triple(t, s, u) }
                        )
                        MainDestination.CLOUD -> CloudDriveScreen(
                            state = state,
                            viewModel = viewModel,
                            onSignInWithGoogle = onSignInWithGoogle,
                            onShowQr = { t, s, u -> qrModal = Triple(t, s, u) }
                        )
                        MainDestination.BACKUP_SHARE -> BackupAndShareScreen(
                            state = state,
                            wifiState = wifiState,
                            backupProgress = backupProgress,
                            viewModel = viewModel,
                            onShowQr = { t, s, u -> qrModal = Triple(t, s, u) }
                        )
                        MainDestination.TOOLS -> ToolsAndVaultScreen(
                            state = state,
                            viewModel = viewModel,
                            onRequestBiometricUnlock = onRequestBiometricUnlock,
                            onRequestAllFilesPermission = onRequestAllFilesPermission
                        )
                    }

                    if (state.isBusy) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Card {
                                    Row(
                                        modifier = Modifier.padding(20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                                        Text(state.busyMessage.ifBlank { "Working…" })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        qrModal?.let { (title, subtitle, url) ->
            QrShareDialog(
                title = title,
                subtitle = subtitle,
                url = url,
                onDismiss = { qrModal = null },
                onCopy = { viewModel.emitMessage("Link copied to clipboard!") }
            )
        }
    }
}
