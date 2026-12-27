package com.shiftandchangemedia.filemi.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.ui.components.*
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.FilemiViewModel
import com.shiftandchangemedia.filemi.ui.theme.EmeraldCloud
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExplorerScreen(
    state: FilemiUiState,
    viewModel: FilemiViewModel,
    onShowQr: (String, String, String) -> Unit
) {
    val activeTab = state.activeTab ?: return
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var propertiesTarget by remember { mutableStateOf<FileItem?>(null) }
    var contextItem by remember { mutableStateOf<FileItem?>(null) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var wifiShareTargetPath by remember { mutableStateOf<String?>(null) }

    val selectedItems = remember(activeTab.items, state.selectedIds) {
        activeTab.items.filter { it.id in state.selectedIds }
    }

    Scaffold(
        topBar = {
            if (state.selectedIds.isNotEmpty()) {
                TopAppBar(
                    title = { Text("${state.selectedIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.selectAllInActiveTab() }) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { viewModel.copySelected(selectedItems, ClipboardMode.COPY) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy")
                        }
                        IconButton(onClick = { viewModel.copySelected(selectedItems, ClipboardMode.MOVE) }) {
                            Icon(Icons.Default.ContentCut, contentDescription = "Move")
                        }
                        IconButton(onClick = { showCompressDialog = true }) {
                            Icon(Icons.Default.FolderZip, contentDescription = "Compress")
                        }
                        IconButton(onClick = { showBatchRenameDialog = true }) {
                            Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Batch rename")
                        }
                        IconButton(onClick = { viewModel.uploadLocalFilesToDrive(selectedItems) }) {
                            Icon(Icons.Default.CloudUpload, contentDescription = "Upload to Drive")
                        }
                        IconButton(onClick = { viewModel.encryptItemsIntoVault(selectedItems) }) {
                            Icon(Icons.Default.Lock, contentDescription = "Encrypt to Vault")
                        }
                        IconButton(onClick = { viewModel.deleteItems(selectedItems) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(activeTab.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.navigateUp() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearch = !showSearch }) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { viewModel.toggleDualPane() }) {
                            Icon(
                                Icons.Default.ViewAgenda,
                                contentDescription = "Dual Pane",
                                tint = if (state.dualPaneEnabled) EmeraldCloud else LocalContentColor.current
                            )
                        }
                        IconButton(onClick = { viewModel.toggleViewMode() }) {
                            Icon(
                                if (activeTab.viewMode == ViewMode.LIST) Icons.Default.GridView else Icons.Default.ViewList,
                                contentDescription = "Toggle layout"
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = "Sort & options")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortField.entries.forEach { field ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "Sort by ${field.name.lowercase().replaceFirstChar { it.uppercase() }}" +
                                                    if (activeTab.sortField == field) " (${activeTab.sortDirection.name})" else ""
                                            )
                                        },
                                        onClick = {
                                            val nextDir = if (activeTab.sortField == field && activeTab.sortDirection == SortDirection.ASC) {
                                                SortDirection.DESC
                                            } else SortDirection.ASC
                                            viewModel.updateSort(field, nextDir)
                                            showSortMenu = false
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (activeTab.showHidden) "Hide dotfiles" else "Show hidden files") },
                                    onClick = { viewModel.toggleShowHiddenInTab(); showSortMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bookmark current folder") },
                                    onClick = { viewModel.toggleBookmarkForCurrentFolder(); showSortMenu = false }
                                )
                                if (activeTab.source == FileSource.LOCAL) {
                                    DropdownMenuItem(
                                        text = { Text("Publish this folder online (24/7)") },
                                        leadingIcon = { Icon(Icons.Default.Public, contentDescription = null) },
                                        onClick = {
                                            showSortMenu = false
                                            viewModel.publishLocalFolderOnline(activeTab.currentPath) { pub ->
                                                onShowQr("Published Online!", "Anyone with this link can browse '${pub.folderName}' 24/7 via Google Drive.", pub.publicUrl)
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share this folder via Wi-Fi Server") },
                                        leadingIcon = { Icon(Icons.Default.WifiTethering, contentDescription = null) },
                                        onClick = {
                                            showSortMenu = false
                                            wifiShareTargetPath = activeTab.currentPath
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!state.clipboard.isEmpty) {
                    ExtendedFloatingActionButton(
                        onClick = { viewModel.pasteClipboard() },
                        containerColor = EmeraldCloud,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        icon = { Icon(Icons.Default.ContentPaste, contentDescription = null) },
                        text = { Text("Paste (${state.clipboard.items.size})") }
                    )
                }
                Box {
                    FloatingActionButton(onClick = { showNewMenu = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Create")
                    }
                    DropdownMenu(expanded = showNewMenu, onDismissRequest = { showNewMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                            onClick = { showNewMenu = false; showNewFolderDialog = true }
                        )
                        if (activeTab.source == FileSource.LOCAL) {
                            DropdownMenuItem(
                                text = { Text("New Text File") },
                                leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                                onClick = { showNewMenu = false; showNewFileDialog = true }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Open New Tab") },
                            leadingIcon = { Icon(Icons.Default.Tab, contentDescription = null) },
                            onClick = { showNewMenu = false; viewModel.addNewTab() }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Multi-Tab Strip
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(state.tabs) { idx, tab ->
                    InputChip(
                        selected = idx == state.activeTabIndex,
                        onClick = { viewModel.setActiveTab(idx) },
                        label = { Text(tab.title, maxLines = 1) },
                        trailingIcon = if (state.tabs.size > 1) {
                            {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close tab",
                                    modifier = Modifier.size(16.dp).clickable { viewModel.closeTab(idx) }
                                )
                            }
                        } else null
                    )
                }
                item {
                    IconButton(onClick = { viewModel.addNewTab() }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Add, contentDescription = "New tab")
                    }
                }
            }

            if (showSearch) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = activeTab.searchQuery,
                        onValueChange = { viewModel.updateSearch(it) },
                        placeholder = { Text("Filter or deep search…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (activeTab.source == FileSource.LOCAL && activeTab.searchQuery.isNotBlank()) {
                        FilledTonalButton(onClick = { viewModel.runDeepSearch(activeTab.searchQuery) }) {
                            Text("Deep")
                        }
                    }
                }
            }

            // Main Single or Dual-Pane Container
            if (state.dualPaneEnabled && state.secondaryTab != null) {
                if (isLandscape) {
                    Row(Modifier.fillMaxSize()) {
                        ExplorerPane(
                            tab = activeTab,
                            tabIndex = state.activeTabIndex,
                            isActivePane = true,
                            selectedIds = state.selectedIds,
                            viewModel = viewModel,
                            onContextItem = { contextItem = it },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        VerticalDivider()
                        ExplorerPane(
                            tab = state.secondaryTab!!,
                            tabIndex = state.secondaryTabIndex,
                            isActivePane = false,
                            selectedIds = emptySet(),
                            viewModel = viewModel,
                            onContextItem = { contextItem = it },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        ExplorerPane(
                            tab = activeTab,
                            tabIndex = state.activeTabIndex,
                            isActivePane = true,
                            selectedIds = state.selectedIds,
                            viewModel = viewModel,
                            onContextItem = { contextItem = it },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
                        ExplorerPane(
                            tab = state.secondaryTab!!,
                            tabIndex = state.secondaryTabIndex,
                            isActivePane = false,
                            selectedIds = emptySet(),
                            viewModel = viewModel,
                            onContextItem = { contextItem = it },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            } else {
                ExplorerPane(
                    tab = activeTab,
                    tabIndex = state.activeTabIndex,
                    isActivePane = true,
                    selectedIds = state.selectedIds,
                    viewModel = viewModel,
                    onContextItem = { contextItem = it },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    // Context Bottom Sheet / Action Dialog for individual item
    contextItem?.let { item ->
        AlertDialog(
            onDismissRequest = { contextItem = null },
            title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ContextActionRow("Open", Icons.Default.OpenInNew) {
                        contextItem = null; viewModel.openFileItem(item)
                    }
                    if (item.source == FileSource.LOCAL && item.isDirectory) {
                        ContextActionRow("Publish Folder Online (24/7 Drive Link)", Icons.Default.Public) {
                            contextItem = null
                            viewModel.publishLocalFolderOnline(item.path) { pub ->
                                onShowQr("Published Online!", "Anyone can view '${pub.folderName}' online 24/7.", pub.publicUrl)
                            }
                        }
                        ContextActionRow("Share on Wi-Fi Web Server (Instant LAN)", Icons.Default.WifiTethering) {
                            contextItem = null
                            wifiShareTargetPath = item.path
                        }
                        ContextActionRow("Back Up Folder to Google Drive", Icons.Default.CloudUpload) {
                            contextItem = null
                            viewModel.quickCreatePresetBackup(item.name, item.path.removePrefix(viewModel.container.localFiles.primaryStoragePath()).trimStart('/'))
                        }
                    }
                    if (item.source == FileSource.LOCAL && !item.isDirectory) {
                        ContextActionRow("Upload to Google Drive", Icons.Default.CloudUpload) {
                            contextItem = null; viewModel.uploadLocalFilesToDrive(listOf(item))
                        }
                        ContextActionRow("Encrypt into Private Vault", Icons.Default.Lock) {
                            contextItem = null; viewModel.encryptItemsIntoVault(listOf(item))
                        }
                        ContextActionRow("Share via Android", Icons.Default.Share) {
                            contextItem = null; viewModel.shareFileExternally(File(item.path), item.mimeType)
                        }
                    }
                    val lowerName = item.name.lowercase()
                    if (item.source == FileSource.LOCAL && !item.isDirectory &&
                        listOf(".zip", ".7z", ".tar", ".tar.gz", ".tgz", ".gz", ".jar").any { lowerName.endsWith(it) }
                    ) {
                        ContextActionRow("Extract Here", Icons.Default.Unarchive) {
                            contextItem = null
                            val archive = File(item.path)
                            val folderName = archive.name.substringBeforeLast('.').removeSuffix(".tar")
                            viewModel.extractArchive(archive, File(archive.parentFile, folderName).absolutePath)
                        }
                    }
                    ContextActionRow("Copy", Icons.Default.ContentCopy) {
                        contextItem = null; viewModel.copySelected(listOf(item), ClipboardMode.COPY)
                    }
                    ContextActionRow("Move", Icons.Default.ContentCut) {
                        contextItem = null; viewModel.copySelected(listOf(item), ClipboardMode.MOVE)
                    }
                    ContextActionRow("Rename", Icons.Default.Edit) {
                        contextItem = null; renameTarget = item
                    }
                    ContextActionRow("Properties", Icons.Default.Info) {
                        contextItem = null; propertiesTarget = item
                    }
                    ContextActionRow("Delete", Icons.Default.Delete) {
                        contextItem = null; viewModel.deleteItems(listOf(item))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { contextItem = null }) { Text("Close") } }
        )
    }

    if (showNewFolderDialog) {
        SingleInputDialog(
            title = "New Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = { viewModel.createNewFolder(it); showNewFolderDialog = false }
        )
    }
    if (showNewFileDialog) {
        SingleInputDialog(
            title = "New Text File",
            label = "File name (e.g. notes.md)",
            confirmLabel = "Create",
            onDismiss = { showNewFileDialog = false },
            onConfirm = { viewModel.createNewFile(it); showNewFileDialog = false }
        )
    }
    renameTarget?.let { target ->
        SingleInputDialog(
            title = "Rename",
            label = "New name",
            initialValue = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { viewModel.renameItem(target, it); renameTarget = null }
        )
    }
    propertiesTarget?.let { target ->
        FilePropertiesDialog(item = target, onDismiss = { propertiesTarget = null })
    }
    if (showCompressDialog) {
        CompressDialog(
            defaultName = selectedItems.firstOrNull()?.name?.substringBeforeLast('.') ?: "archive",
            onDismiss = { showCompressDialog = false },
            onConfirm = { name, tarGz ->
                viewModel.compressItems(selectedItems, name, tarGz)
                showCompressDialog = false
            }
        )
    }
    if (showBatchRenameDialog) {
        BatchRenameDialog(
            items = selectedItems,
            renamer = viewModel.container.batchRenamer,
            onDismiss = { showBatchRenameDialog = false },
            onApply = { previews ->
                viewModel.applyBatchRename(previews)
                showBatchRenameDialog = false
            }
        )
    }
    wifiShareTargetPath?.let { path ->
        WifiShareConfigDialog(
            defaultPath = path,
            onDismiss = { wifiShareTargetPath = null },
            onStart = { cfg ->
                viewModel.startWifiShare(cfg)
                wifiShareTargetPath = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExplorerPane(
    tab: ExplorerTab,
    tabIndex: Int,
    isActivePane: Boolean,
    selectedIds: Set<String>,
    viewModel: FilemiViewModel,
    onContextItem: (FileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Breadcrumbs
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isActivePane) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surface
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(tab.breadcrumbs) { idx, seg ->
                if (idx > 0) {
                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = seg.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (idx == tab.breadcrumbs.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    color = if (idx == tab.breadcrumbs.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clickable {
                            viewModel.setActiveTab(tabIndex)
                            if (tab.source == FileSource.LOCAL) viewModel.navigateLocal(seg.path, tabIndex)
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }

        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = tab.isLoading && tab.items.isNotEmpty(),
            onRefresh = { viewModel.loadTab(tabIndex) },
            modifier = Modifier.fillMaxSize()
        ) {
        when {
            tab.isLoading && tab.items.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            tab.error != null -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                        Text(tab.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (tab.error.contains("permission", ignoreCase = true) || tab.error.contains("denied", ignoreCase = true)) {
                            Button(onClick = { viewModel.openAllFilesSettings() }) { Text("Grant file access") }
                        }
                        Button(onClick = { viewModel.loadTab(tabIndex) }) { Text("Retry") }
                    }
                }
            }
            tab.items.isEmpty() -> {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text("Folder is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            tab.viewMode == ViewMode.GRID -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    contentPadding = PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(tab.items, key = { it.id }) { item ->
                        val isSel = item.id in selectedIds
                        FileGridCard(
                            item = item,
                            selected = isSel,
                            onClick = {
                                viewModel.setActiveTab(tabIndex)
                                if (selectedIds.isNotEmpty()) viewModel.toggleSelection(item)
                                else viewModel.openFileItem(item, tabIndex)
                            },
                            onLongClick = {
                                viewModel.setActiveTab(tabIndex)
                                viewModel.toggleSelection(item)
                            }
                        )
                    }
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(tab.items, key = { it.id }) { item ->
                        val isSel = item.id in selectedIds
                        FileListRow(
                            item = item,
                            selected = isSel,
                            onClick = {
                                viewModel.setActiveTab(tabIndex)
                                if (selectedIds.isNotEmpty()) viewModel.toggleSelection(item)
                                else viewModel.openFileItem(item, tabIndex)
                            },
                            onLongClick = {
                                viewModel.setActiveTab(tabIndex)
                                viewModel.toggleSelection(item)
                            },
                            onMoreClick = {
                                viewModel.setActiveTab(tabIndex)
                                onContextItem(item)
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ContextActionRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
