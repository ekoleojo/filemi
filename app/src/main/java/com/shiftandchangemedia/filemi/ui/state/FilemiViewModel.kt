package com.shiftandchangemedia.filemi.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shiftandchangemedia.filemi.FilemiApp
import com.shiftandchangemedia.filemi.data.backup.BackupWorker
import com.shiftandchangemedia.filemi.data.local.LocalFileRepository
import com.shiftandchangemedia.filemi.data.share.WifiShareService
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class MainDestination(val label: String) {
    HOME("Home"),
    EXPLORER("Files"),
    CLOUD("Drive"),
    BACKUP_SHARE("Backup & Share"),
    TOOLS("Tools & Vault")
}

sealed interface ActiveViewer {
    data class Image(val file: FileItem, val localFile: File) : ActiveViewer
    data class Media(val file: FileItem, val localFile: File) : ActiveViewer
    data class Pdf(val file: FileItem, val localFile: File) : ActiveViewer
    data class TextEditor(val file: FileItem, val localFile: File, val initialContent: String) : ActiveViewer
    data class Archive(val file: FileItem, val localFile: File, val entries: List<ArchiveEntryItem>) : ActiveViewer
    data class Apk(val file: FileItem, val info: ApkInfo) : ActiveViewer
}

data class FilemiUiState(
    val destination: MainDestination = MainDestination.HOME,
    val darkTheme: Boolean = true,
    val hasAllFilesPermission: Boolean = false,
    val storageRoots: List<StorageRoot> = emptyList(),
    val safRoots: List<Pair<String, String>> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),

    // Multi-Tab & Dual-Pane Explorer
    val tabs: List<ExplorerTab> = emptyList(),
    val activeTabIndex: Int = 0,
    val dualPaneEnabled: Boolean = false,
    val secondaryTabIndex: Int = 1,
    val recentFiles: List<FileItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val clipboard: ClipboardState = ClipboardState(),
    val isBusy: Boolean = false,
    val busyMessage: String = "",

    // Google Drive
    val driveAccounts: List<DriveAccount> = emptyList(),
    val activeDriveAccountId: String? = null,
    val activeDriveSection: DriveSection = DriveSection.MY_DRIVE,
    val driveFolderStack: List<BreadcrumbSegment> = listOf(BreadcrumbSegment("My Drive", "root", "root")),
    val driveItems: List<FileItem> = emptyList(),
    val driveLoading: Boolean = false,
    val driveError: String? = null,
    val driveSearchQuery: String = "",
    val deviceCodeSession: DeviceCodeSession? = null,

    // Backups & Public Online Sharing
    val backupJobs: List<BackupJob> = emptyList(),
    val backupLogs: List<BackupRunLog> = emptyList(),
    val publishedFolders: List<PublishedFolder> = emptyList(),
    val publishStatusMessage: String? = null,

    // Network Drives, Tools, Vault, Trash
    val networkConnections: List<NetworkConnection> = emptyList(),
    val storageAnalysis: StorageAnalysisResult? = null,
    val isAnalyzingStorage: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val isScanningDuplicates: Boolean = false,
    val duplicateScanCount: Int = 0,
    val trashEntries: List<TrashEntry> = emptyList(),
    val vaultUnlocked: Boolean = false,
    val vaultPinConfigured: Boolean = false,
    val vaultItems: List<VaultItem> = emptyList(),

    // Viewer & Settings
    val activeViewer: ActiveViewer? = null,
    val useTrashOnDelete: Boolean = true,
    val showHiddenByDefault: Boolean = false
) {
    val activeTab: ExplorerTab?
        get() = tabs.getOrNull(activeTabIndex)

    val secondaryTab: ExplorerTab?
        get() = tabs.getOrNull(secondaryTabIndex)

    val activeDriveAccount: DriveAccount?
        get() = driveAccounts.firstOrNull { it.id == activeDriveAccountId } ?: driveAccounts.firstOrNull()
}

class FilemiViewModel(application: Application) : AndroidViewModel(application) {
    val container = (application as FilemiApp).container
    private val prefs = container.prefs

    private val _uiState = MutableStateFlow(FilemiUiState())
    val uiState: StateFlow<FilemiUiState> = _uiState.asStateFlow()

    val wifiShareState: StateFlow<WifiShareState> = container.wifiShareServer.state
    val backupProgress: StateFlow<BackupProgress?> = container.backupEngine.activeProgress

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refreshAllState()
    }

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    fun refreshAllState() {
        val hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true
        val roots = container.localFiles.getStorageRoots()
        val accounts = prefs.loadDriveAccounts()
        val startPath = if (hasAllFiles) {
            container.localFiles.primaryStoragePath()
        } else {
            roots.lastOrNull()?.path ?: container.localFiles.primaryStoragePath()
        }
        val showHidden = prefs.showHiddenByDefault
        val initialTabs = if (_uiState.value.tabs.isEmpty()) {
            listOf(
                ExplorerTab(
                    title = "Internal",
                    source = FileSource.LOCAL,
                    currentPath = startPath,
                    breadcrumbs = container.localFiles.buildBreadcrumbs(startPath),
                    showHidden = showHidden,
                    sortField = savedSortField(),
                    sortDirection = savedSortDirection()
                ),
                ExplorerTab(
                    title = "Downloads",
                    source = FileSource.LOCAL,
                    currentPath = File(container.localFiles.primaryStoragePath(), "Download").let {
                        if (it.exists() && hasAllFiles) it.absolutePath else startPath
                    },
                    showHidden = showHidden,
                    sortField = savedSortField(),
                    sortDirection = savedSortDirection()
                )
            )
        } else {
            _uiState.value.tabs
        }

        _uiState.update {
            it.copy(
                darkTheme = prefs.darkThemeEnabled,
                hasAllFilesPermission = hasAllFiles,
                storageRoots = roots,
                safRoots = prefs.loadSafRoots(),
                bookmarks = prefs.loadBookmarks(),
                tabs = initialTabs,
                driveAccounts = accounts,
                activeDriveAccountId = it.activeDriveAccountId ?: accounts.firstOrNull()?.id,
                backupJobs = prefs.loadBackupJobs(),
                backupLogs = prefs.loadBackupLogs(),
                publishedFolders = prefs.loadPublishedFolders(),
                networkConnections = prefs.loadNetworkConnections(),
                vaultPinConfigured = container.vaultManager.isPinConfigured(),
                useTrashOnDelete = prefs.useTrashOnDelete,
                showHiddenByDefault = showHidden
            )
        }
        loadTab(0)
        loadRecentFiles()
        loadTrash()
        loadVaultItems()
        if (accounts.isNotEmpty() && _uiState.value.driveItems.isEmpty()) {
            loadDriveCurrentFolder()
        }
    }

    fun loadRecentFiles() {
        viewModelScope.launch {
            val items = runCatching { container.localFiles.recentFiles(container.localFiles.primaryStoragePath()) }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(recentFiles = items) }
        }
    }

    fun refreshPermissionState() {
        val hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else true
        val roots = container.localFiles.getStorageRoots()
        _uiState.update { it.copy(hasAllFilesPermission = hasAllFiles, storageRoots = roots) }
        if (hasAllFiles) {
            loadRecentFiles()
            navigateLocal(container.localFiles.primaryStoragePath())
        }
    }

    fun selectDestination(dest: MainDestination) {
        _uiState.update { it.copy(destination = dest) }
        if (dest == MainDestination.CLOUD && _uiState.value.driveAccounts.isNotEmpty() && _uiState.value.driveItems.isEmpty()) {
            loadDriveCurrentFolder()
        }
    }

    fun toggleDarkTheme(enabled: Boolean) {
        prefs.darkThemeEnabled = enabled
        _uiState.update { it.copy(darkTheme = enabled) }
    }

    fun toggleUseTrash(enabled: Boolean) {
        prefs.useTrashOnDelete = enabled
        _uiState.update { it.copy(useTrashOnDelete = enabled) }
    }

    fun toggleShowHiddenDefault(enabled: Boolean) {
        prefs.showHiddenByDefault = enabled
        _uiState.update { state ->
            state.copy(
                showHiddenByDefault = enabled,
                tabs = state.tabs.map { it.copy(showHidden = enabled) }
            )
        }
        loadTab(_uiState.value.activeTabIndex)
    }

    // ==================== MULTI-TAB & DUAL-PANE EXPLORER ====================

    fun setActiveTab(index: Int) {
        if (index !in _uiState.value.tabs.indices) return
        _uiState.update { it.copy(activeTabIndex = index, selectedIds = emptySet()) }
        val tab = _uiState.value.tabs[index]
        if (tab.items.isEmpty() && !tab.isLoading) {
            loadTab(index)
        }
    }

    fun addNewTab(path: String = container.localFiles.primaryStoragePath()) {
        val newTab = ExplorerTab(
            title = File(path).name.ifBlank { "Storage" },
            source = FileSource.LOCAL,
            currentPath = path,
            breadcrumbs = container.localFiles.buildBreadcrumbs(path),
            showHidden = _uiState.value.showHiddenByDefault,
            sortField = savedSortField(),
            sortDirection = savedSortDirection()
        )
        _uiState.update {
            val updated = it.tabs + newTab
            it.copy(tabs = updated, activeTabIndex = updated.lastIndex, selectedIds = emptySet())
        }
        loadTab(_uiState.value.tabs.lastIndex)
    }

    fun closeTab(index: Int) {
        val current = _uiState.value.tabs
        if (current.size <= 1 || index !in current.indices) return
        val updated = current.filterIndexed { i, _ -> i != index }
        val newActive = _uiState.value.activeTabIndex.coerceAtMost(updated.lastIndex)
        val newSecondary = if (updated.size > 1) (newActive + 1) % updated.size else 0
        _uiState.update {
            it.copy(
                tabs = updated,
                activeTabIndex = newActive,
                secondaryTabIndex = newSecondary,
                dualPaneEnabled = it.dualPaneEnabled && updated.size > 1,
                selectedIds = emptySet()
            )
        }
    }

    fun toggleDualPane() {
        val state = _uiState.value
        if (!state.dualPaneEnabled && state.tabs.size < 2) {
            addNewTab()
        }
        _uiState.update { s ->
            val secIdx = if (s.activeTabIndex == 0 && s.tabs.size > 1) 1 else 0
            s.copy(dualPaneEnabled = !s.dualPaneEnabled, secondaryTabIndex = secIdx)
        }
        if (_uiState.value.dualPaneEnabled) {
            loadTab(_uiState.value.secondaryTabIndex)
        }
    }

    fun navigateLocal(path: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        val dir = File(path)
        updateTab(tabIndex) {
            it.copy(
                title = dir.name.ifBlank { "Storage" },
                source = FileSource.LOCAL,
                currentPath = path,
                breadcrumbs = container.localFiles.buildBreadcrumbs(path),
                searchQuery = "",
                error = null
            )
        }
        _uiState.update { it.copy(destination = MainDestination.EXPLORER, selectedIds = emptySet()) }
        loadTab(tabIndex)
    }

    fun openSafRoot(label: String, uri: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        prefs.addSafRoot(label, uri)
        _uiState.update { it.copy(safRoots = prefs.loadSafRoots(), destination = MainDestination.EXPLORER) }
        updateTab(tabIndex) {
            it.copy(
                title = label,
                source = FileSource.SAF,
                currentPath = uri,
                breadcrumbs = listOf(BreadcrumbSegment(label, uri)),
                error = null
            )
        }
        loadTab(tabIndex)
    }

    fun openNetworkConnection(conn: NetworkConnection, remotePath: String = "", tabIndex: Int = _uiState.value.activeTabIndex) {
        val src = when (conn.protocol) {
            NetworkProtocol.SMB -> FileSource.SMB
            NetworkProtocol.SFTP -> FileSource.SFTP
            NetworkProtocol.FTP, NetworkProtocol.FTPS -> FileSource.FTP
            NetworkProtocol.WEBDAV -> FileSource.WEBDAV
        }
        val cleanPath = remotePath.ifBlank { if (conn.protocol == NetworkProtocol.SFTP || conn.protocol == NetworkProtocol.FTP || conn.protocol == NetworkProtocol.FTPS) conn.shareOrBasePath.ifBlank { "/" } else "" }
        updateTab(tabIndex) {
            it.copy(
                title = conn.label,
                source = src,
                currentPath = cleanPath,
                networkConnectionId = conn.id,
                breadcrumbs = listOf(BreadcrumbSegment(conn.label, cleanPath)),
                error = null
            )
        }
        _uiState.update { it.copy(destination = MainDestination.EXPLORER, selectedIds = emptySet()) }
        loadTab(tabIndex)
    }

    fun openCategoryInExplorer(category: MediaCategory) {
        _uiState.update { it.copy(destination = MainDestination.EXPLORER) }
        val idx = _uiState.value.activeTabIndex
        updateTab(idx) { it.copy(title = category.label, isLoading = true, error = null) }
        viewModelScope.launch {
            val items = container.localFiles.listByCategory(container.localFiles.primaryStoragePath(), category)
            updateTab(idx) { it.copy(items = items, isLoading = false) }
        }
    }

    fun loadTab(tabIndex: Int = _uiState.value.activeTabIndex) {
        val tab = _uiState.value.tabs.getOrNull(tabIndex) ?: return
        updateTab(tabIndex) { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val result: Result<List<FileItem>> = when (tab.source) {
                FileSource.LOCAL -> container.localFiles.listDirectory(
                    path = tab.currentPath,
                    showHidden = tab.showHidden,
                    sortField = tab.sortField,
                    sortDirection = tab.sortDirection,
                    query = tab.searchQuery
                )
                FileSource.SAF -> container.safFiles.listTree(tab.currentPath)
                FileSource.GDRIVE -> {
                    if (tab.driveSection == DriveSection.PUBLIC_FOLDER && !tab.publicDriveFolderId.isNullOrBlank()) {
                        container.driveApi.listPublicSharedFolder(tab.publicDriveFolderId, tab.driveAccountId)
                    } else {
                        val accId = tab.driveAccountId ?: _uiState.value.activeDriveAccount?.id
                        if (accId == null) Result.failure(IllegalStateException("Connect Google Drive first"))
                        else container.driveApi.listSection(accId, tab.driveSection, tab.driveFolderId, tab.searchQuery)
                    }
                }
                FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                    val conn = _uiState.value.networkConnections.firstOrNull { it.id == tab.networkConnectionId }
                    if (conn == null) Result.failure(IllegalStateException("Network connection not found"))
                    else container.networkRepository.listDirectory(conn, tab.currentPath)
                }
                else -> Result.success(emptyList())
            }
            result.onSuccess { list ->
                val sorted = LocalFileRepository.sortItems(list, tab.sortField, tab.sortDirection)
                updateTab(tabIndex) { it.copy(items = sorted, isLoading = false, error = null) }
            }.onFailure { err ->
                updateTab(tabIndex) { it.copy(isLoading = false, error = err.message ?: "Failed to load folder") }
            }
        }
    }

    fun navigateUp(tabIndex: Int = _uiState.value.activeTabIndex): Boolean {
        val tab = _uiState.value.tabs.getOrNull(tabIndex) ?: return false
        return when (tab.source) {
            FileSource.LOCAL -> {
                val parent = File(tab.currentPath).parentFile ?: return false
                if (!parent.canRead()) return false
                navigateLocal(parent.absolutePath, tabIndex)
                true
            }
            FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                val conn = _uiState.value.networkConnections.firstOrNull { it.id == tab.networkConnectionId } ?: return false
                val trimmed = tab.currentPath.trimEnd('/')
                if (trimmed.isEmpty() || trimmed == "/") return false
                val parent = trimmed.substringBeforeLast('/', "")
                openNetworkConnection(conn, parent, tabIndex)
                true
            }
            else -> false
        }
    }

    fun updateSearch(query: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        updateTab(tabIndex) { it.copy(searchQuery = query) }
        loadTab(tabIndex)
    }

    fun runDeepSearch(query: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        val tab = _uiState.value.tabs.getOrNull(tabIndex) ?: return
        if (tab.source != FileSource.LOCAL || query.isBlank()) return
        updateTab(tabIndex) { it.copy(isLoading = true, searchQuery = query) }
        viewModelScope.launch {
            val hits = container.localFiles.searchRecursive(tab.currentPath, query, tab.showHidden)
            updateTab(tabIndex) { it.copy(items = hits, isLoading = false) }
        }
    }

    private fun savedSortField(): SortField =
        runCatching { SortField.valueOf(prefs.sortFieldName) }.getOrDefault(SortField.NAME)

    private fun savedSortDirection(): SortDirection =
        runCatching { SortDirection.valueOf(prefs.sortDirectionName) }.getOrDefault(SortDirection.ASC)

    fun updateSort(field: SortField, direction: SortDirection, tabIndex: Int = _uiState.value.activeTabIndex) {
        prefs.sortFieldName = field.name
        prefs.sortDirectionName = direction.name
        updateTab(tabIndex) {
            it.copy(
                sortField = field,
                sortDirection = direction,
                items = LocalFileRepository.sortItems(it.items, field, direction)
            )
        }
    }

    fun toggleViewMode(tabIndex: Int = _uiState.value.activeTabIndex) {
        updateTab(tabIndex) {
            it.copy(viewMode = if (it.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST)
        }
    }

    fun toggleShowHiddenInTab(tabIndex: Int = _uiState.value.activeTabIndex) {
        updateTab(tabIndex) { it.copy(showHidden = !it.showHidden) }
        loadTab(tabIndex)
    }

    fun toggleBookmarkForCurrentFolder() {
        val tab = _uiState.value.activeTab ?: return
        val existing = _uiState.value.bookmarks.firstOrNull { it.path == tab.currentPath && it.source == tab.source }
        val updated = if (existing != null) {
            _uiState.value.bookmarks.filterNot { it.id == existing.id }
        } else {
            _uiState.value.bookmarks + Bookmark(
                label = tab.title,
                path = tab.currentPath,
                source = tab.source,
                accountId = tab.driveAccountId,
                driveFolderId = tab.driveFolderId
            )
        }
        prefs.saveBookmarks(updated)
        _uiState.update { it.copy(bookmarks = updated) }
        emitMessage(if (existing != null) "Removed bookmark" else "Bookmarked ${tab.title}")
    }

    // ==================== SELECTION & FILE OPERATIONS ====================

    fun toggleSelection(item: FileItem) {
        _uiState.update { state ->
            val next = if (item.id in state.selectedIds) state.selectedIds - item.id else state.selectedIds + item.id
            state.copy(selectedIds = next)
        }
    }

    fun selectAllInActiveTab() {
        val items = _uiState.value.activeTab?.items.orEmpty()
        _uiState.update { it.copy(selectedIds = items.map { f -> f.id }.toSet()) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun copySelected(items: List<FileItem>, mode: ClipboardMode) {
        _uiState.update { it.copy(clipboard = ClipboardState(items, mode), selectedIds = emptySet()) }
        emitMessage("${items.size} item(s) ready to ${if (mode == ClipboardMode.COPY) "copy" else "move"}")
    }

    fun pasteClipboard(targetTabIndex: Int = _uiState.value.activeTabIndex) {
        val clip = _uiState.value.clipboard
        val tab = _uiState.value.tabs.getOrNull(targetTabIndex) ?: return
        if (clip.isEmpty) return

        viewModelScope.launch {
            setBusy(true, if (clip.mode == ClipboardMode.COPY) "Copying files…" else "Moving files…")
            var successCount = 0
            for (item in clip.items) {
                val res = when {
                    item.source == FileSource.LOCAL && tab.source == FileSource.LOCAL -> {
                        if (clip.mode == ClipboardMode.COPY) container.localFiles.copyItem(item.path, tab.currentPath)
                        else container.localFiles.moveItem(item.path, tab.currentPath)
                    }
                    item.source == FileSource.GDRIVE && tab.source == FileSource.LOCAL && !item.isDirectory -> {
                        val dest = File(tab.currentPath, item.name)
                        container.driveApi.downloadFile(item.accountId, item.id, dest, item.mimeType)
                    }
                    item.source == FileSource.LOCAL && tab.source == FileSource.GDRIVE && !item.isDirectory -> {
                        val accId = tab.driveAccountId ?: _uiState.value.activeDriveAccount?.id
                        if (accId != null) container.driveApi.uploadFile(accId, tab.driveFolderId, File(item.path))
                        else Result.failure(IllegalStateException("No Drive account"))
                    }
                    item.source in setOf(FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV) && tab.source == FileSource.LOCAL && !item.isDirectory -> {
                        val conn = _uiState.value.networkConnections.firstOrNull { it.id == item.networkConnectionId }
                        if (conn != null) container.networkRepository.downloadFile(conn, item.path, File(tab.currentPath, item.name))
                        else Result.failure(IllegalStateException("Connection missing"))
                    }
                    item.source == FileSource.LOCAL && tab.source in setOf(FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV) && !item.isDirectory -> {
                        val conn = _uiState.value.networkConnections.firstOrNull { it.id == tab.networkConnectionId }
                        if (conn != null) container.networkRepository.uploadFile(conn, tab.currentPath, File(item.path))
                        else Result.failure(IllegalStateException("Connection missing"))
                    }
                    else -> Result.failure(UnsupportedOperationException("Cross-source folder transfer not supported"))
                }
                if (res.isSuccess) successCount++
            }
            setBusy(false)
            _uiState.update { it.copy(clipboard = ClipboardState()) }
            loadTab(targetTabIndex)
            if (_uiState.value.dualPaneEnabled) {
                loadTab(if (targetTabIndex == _uiState.value.activeTabIndex) _uiState.value.secondaryTabIndex else _uiState.value.activeTabIndex)
            }
            emitMessage("Completed $successCount of ${clip.items.size} item(s)")
        }
    }

    fun createNewFolder(name: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        val tab = _uiState.value.tabs.getOrNull(tabIndex) ?: return
        viewModelScope.launch {
            val res = when (tab.source) {
                FileSource.LOCAL -> container.localFiles.createFolder(tab.currentPath, name).map { }
                FileSource.SAF -> container.safFiles.createFolder(tab.currentPath, name)
                FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                    val conn = _uiState.value.networkConnections.firstOrNull { it.id == tab.networkConnectionId }
                    if (conn != null) container.networkRepository.createFolder(conn, tab.currentPath, name)
                    else Result.failure(IllegalStateException("Connection missing"))
                }
                else -> Result.failure(UnsupportedOperationException("Cannot create folder here"))
            }
            res.onSuccess {
                loadTab(tabIndex)
                emitMessage("Created folder $name")
            }.onFailure { emitMessage(it.message ?: "Failed to create folder") }
        }
    }

    fun createNewFile(name: String, tabIndex: Int = _uiState.value.activeTabIndex) {
        val tab = _uiState.value.tabs.getOrNull(tabIndex) ?: return
        if (tab.source != FileSource.LOCAL) return
        viewModelScope.launch {
            container.localFiles.createFile(tab.currentPath, name).onSuccess {
                loadTab(tabIndex)
                emitMessage("Created $name")
            }.onFailure { emitMessage(it.message ?: "Failed to create file") }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            val res = when (item.source) {
                FileSource.LOCAL -> container.localFiles.rename(item.path, newName).map { }
                FileSource.GDRIVE -> {
                    val accId = item.accountId ?: _uiState.value.activeDriveAccount?.id ?: return@launch
                    container.driveApi.renameFile(accId, item.id, newName)
                }
                else -> Result.failure(UnsupportedOperationException("Rename not supported for this source"))
            }
            res.onSuccess {
                if (item.source == FileSource.GDRIVE) loadDriveCurrentFolder() else loadTab(_uiState.value.activeTabIndex)
                emitMessage("Renamed to $newName")
            }.onFailure { emitMessage(it.message ?: "Rename failed") }
        }
    }

    fun deleteItems(items: List<FileItem>, permanent: Boolean = !_uiState.value.useTrashOnDelete) {
        viewModelScope.launch {
            setBusy(true, "Deleting ${items.size} item(s)…")
            var ok = 0
            for (item in items) {
                val res = when (item.source) {
                    FileSource.LOCAL -> {
                        if (permanent) container.localFiles.deletePermanently(item.path)
                        else container.trashManager.moveToTrash(item.path).map { }
                    }
                    FileSource.SAF -> container.safFiles.deleteDocument(item.path)
                    FileSource.GDRIVE -> {
                        val accId = item.accountId ?: _uiState.value.activeDriveAccount?.id
                        if (accId != null) container.driveApi.trashOrDeleteFile(accId, item.id, permanent)
                        else Result.failure(IllegalStateException("Missing Drive account"))
                    }
                    FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                        val conn = _uiState.value.networkConnections.firstOrNull { it.id == item.networkConnectionId }
                        if (conn != null) container.networkRepository.deleteItem(conn, item.path, item.isDirectory)
                        else Result.failure(IllegalStateException("Connection missing"))
                    }
                    else -> Result.failure(UnsupportedOperationException())
                }
                if (res.isSuccess) ok++
            }
            setBusy(false)
            clearSelection()
            loadTab(_uiState.value.activeTabIndex)
            loadTrash()
            if (items.any { it.source == FileSource.GDRIVE }) loadDriveCurrentFolder()
            emitMessage(if (permanent) "Deleted $ok item(s)" else "Moved $ok item(s) to Recycle Bin")
        }
    }

    fun compressItems(items: List<FileItem>, archiveName: String, asTarGz: Boolean) {
        val tab = _uiState.value.activeTab ?: return
        if (tab.source != FileSource.LOCAL) return
        viewModelScope.launch {
            setBusy(true, "Compressing ${items.size} item(s)…")
            val ext = if (asTarGz) ".tar.gz" else ".zip"
            val finalName = if (archiveName.endsWith(ext, true)) archiveName else "$archiveName$ext"
            val outPath = File(tab.currentPath, finalName).absolutePath
            val paths = items.map { it.path }
            val res = if (asTarGz) {
                container.archiveManager.compressToTarGz(paths, outPath)
            } else {
                container.archiveManager.compressToZip(paths, outPath)
            }
            setBusy(false)
            clearSelection()
            res.onSuccess {
                loadTab(_uiState.value.activeTabIndex)
                emitMessage("Created archive ${it.name}")
            }.onFailure { emitMessage(it.message ?: "Compression failed") }
        }
    }

    fun extractArchive(archiveFile: File, targetDirPath: String) {
        viewModelScope.launch {
            setBusy(true, "Extracting ${archiveFile.name}…")
            val res = container.archiveManager.extractArchive(archiveFile.absolutePath, targetDirPath)
            setBusy(false)
            res.onSuccess {
                closeViewer()
                loadTab(_uiState.value.activeTabIndex)
                emitMessage("Extracted to ${it.name}")
            }.onFailure { emitMessage(it.message ?: "Extraction failed") }
        }
    }

    fun applyBatchRename(previews: List<RenamePreview>) {
        viewModelScope.launch {
            container.batchRenamer.apply(previews).onSuccess { count ->
                clearSelection()
                loadTab(_uiState.value.activeTabIndex)
                emitMessage("Renamed $count file(s)")
            }.onFailure { emitMessage(it.message ?: "Batch rename failed") }
        }
    }

    // ==================== OPEN & BUILT-IN VIEWERS ====================

    fun openFileItem(item: FileItem, tabIndex: Int = _uiState.value.activeTabIndex) {
        if (item.isDirectory) {
            when (item.source) {
                FileSource.LOCAL -> navigateLocal(item.path, tabIndex)
                FileSource.SAF -> openSafRoot(item.name, item.path, tabIndex)
                FileSource.GDRIVE -> openDriveFolder(item.id, item.name)
                FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                    val conn = _uiState.value.networkConnections.firstOrNull { it.id == item.networkConnectionId } ?: return
                    openNetworkConnection(conn, item.path, tabIndex)
                }
                else -> Unit
            }
            return
        }

        viewModelScope.launch {
            val localFile = resolveToLocalFile(item)
            if (localFile == null) {
                emitMessage("Unable to fetch ${item.name}")
                return@launch
            }
            val mime = item.mimeType
            when {
                mime.startsWith("image/") -> {
                    _uiState.update { it.copy(activeViewer = ActiveViewer.Image(item, localFile)) }
                }
                mime.startsWith("video/") || mime.startsWith("audio/") -> {
                    _uiState.update { it.copy(activeViewer = ActiveViewer.Media(item, localFile)) }
                }
                mime == "application/pdf" || item.name.endsWith(".pdf", true) -> {
                    _uiState.update { it.copy(activeViewer = ActiveViewer.Pdf(item, localFile)) }
                }
                item.name.endsWith(".apk", true) -> {
                    container.apkInspector.inspect(localFile.absolutePath).onSuccess { info ->
                        _uiState.update { it.copy(activeViewer = ActiveViewer.Apk(item, info)) }
                    }.onFailure { emitMessage(it.message ?: "Invalid APK") }
                }
                Formatters.isArchive(item.name) -> {
                    container.archiveManager.listEntries(localFile.absolutePath).onSuccess { entries ->
                        _uiState.update { it.copy(activeViewer = ActiveViewer.Archive(item, localFile, entries)) }
                    }.onFailure { emitMessage(it.message ?: "Unable to read archive") }
                }
                Formatters.isTextEditable(item.name, mime) -> {
                    container.localFiles.readText(localFile.absolutePath).onSuccess { content ->
                        _uiState.update { it.copy(activeViewer = ActiveViewer.TextEditor(item, localFile, content)) }
                    }.onFailure { emitMessage(it.message ?: "Unable to open text file") }
                }
                else -> {
                    openExternally(localFile, mime)
                }
            }
        }
    }

    private suspend fun resolveToLocalFile(item: FileItem): File? {
        return when (item.source) {
            FileSource.LOCAL -> File(item.path).takeIf { it.exists() }
            FileSource.SAF -> container.safFiles.copyToLocalCache(item.path, item.name).getOrNull()
            FileSource.GDRIVE -> {
                container.driveApi.findCachedFile(item.id)?.let { return it }
                setBusy(true, "Downloading ${item.name} from Google Drive…")
                val target = File(getApplication<Application>().cacheDir, "drive_view/${item.id}_${item.name}")
                val res = container.driveApi.downloadFile(item.accountId, item.id, target, item.mimeType)
                setBusy(false)
                res.getOrNull()
            }
            FileSource.SMB, FileSource.SFTP, FileSource.FTP, FileSource.WEBDAV -> {
                val conn = _uiState.value.networkConnections.firstOrNull { it.id == item.networkConnectionId } ?: return null
                setBusy(true, "Downloading ${item.name} from ${conn.label}…")
                val target = File(getApplication<Application>().cacheDir, "net_view/${item.name}")
                val res = container.networkRepository.downloadFile(conn, item.path, target)
                setBusy(false)
                res.getOrNull()
            }
            else -> null
        }
    }

    fun saveTextEditorContent(file: File, newContent: String) {
        viewModelScope.launch {
            container.localFiles.writeText(file.absolutePath, newContent).onSuccess {
                emitMessage("Saved ${file.name}")
            }.onFailure { emitMessage(it.message ?: "Save failed") }
        }
    }

    fun openAllFilesSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(
            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            android.net.Uri.parse("package:${ctx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    /** Handles the system back button. Returns true if consumed. */
    fun handleBack(): Boolean {
        val s = _uiState.value
        if (s.activeViewer != null) { closeViewer(); return true }
        if (s.selectedIds.isNotEmpty()) { clearSelection(); return true }
        when (s.destination) {
            MainDestination.HOME -> return false
            MainDestination.EXPLORER -> {
                val tab = s.tabs.getOrNull(s.activeTabIndex)
                val atRoot = tab != null && tab.source == FileSource.LOCAL &&
                    tab.currentPath == container.localFiles.primaryStoragePath()
                if (tab == null || atRoot || !navigateUp()) {
                    _uiState.update { it.copy(destination = MainDestination.HOME) }
                }
            }
            MainDestination.CLOUD -> {
                val stack = s.driveFolderStack
                if (stack.size > 1) navigateDriveBreadcrumb(stack.size - 2)
                else _uiState.update { it.copy(destination = MainDestination.HOME) }
            }
            else -> _uiState.update { it.copy(destination = MainDestination.HOME) }
        }
        return true
    }

    fun closeViewer() {
        _uiState.update { it.copy(activeViewer = null) }
    }

    fun openExternally(file: File, mimeType: String) {
        runCatching {
            val ctx = getApplication<Application>()
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "Open ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { emitMessage("No external app found to open ${file.name}") }
    }

    fun shareFileExternally(file: File, mimeType: String) {
        runCatching {
            val ctx = getApplication<Application>()
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(intent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { emitMessage("Unable to share ${file.name}") }
    }

    // ==================== GOOGLE DRIVE ====================

    fun saveDriveOAuthConfig(clientId: String, clientSecret: String, apiKey: String) {
        prefs.driveClientId = clientId
        prefs.driveClientSecret = clientSecret
        prefs.driveApiKey = apiKey
        emitMessage("Saved Google Drive API configuration")
    }

    fun completeNativeGoogleSignIn(accessToken: String) {
        viewModelScope.launch {
            setBusy(true, "Signing in to Google Drive…")
            container.driveAuth.completeNativeGoogleSignIn(accessToken).onSuccess { account ->
                refreshDriveAccounts(selectId = account.id)
                _uiState.update { it.copy(destination = MainDestination.CLOUD) }
                emitMessage("Signed in as ${account.email}")
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not finish Google sign-in")
            }
            setBusy(false)
        }
    }

    fun startGoogleDriveSignIn(clientId: String, clientSecret: String) {
        prefs.driveClientId = clientId
        prefs.driveClientSecret = clientSecret
        container.driveAuth.startPkceSignIn(clientId, clientSecret).onFailure {
            emitMessage(it.message ?: "Unable to launch Google Sign-In")
        }
    }

    fun handleOAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            setBusy(true, "Completing Google Drive sign-in…")
            container.driveAuth.handleAuthRedirect(uri).onSuccess { account ->
                refreshDriveAccounts(selectId = account.id)
                emitMessage("Connected Google Drive: ${account.email}")
            }.onFailure {
                emitMessage(it.message ?: "Google Drive sign-in failed")
            }
            setBusy(false)
        }
    }

    fun startDeviceCodeSignIn(clientId: String, clientSecret: String) {
        prefs.driveClientId = clientId
        prefs.driveClientSecret = clientSecret
        viewModelScope.launch {
            container.driveAuth.requestDeviceCode(clientId).onSuccess { session ->
                _uiState.update { it.copy(deviceCodeSession = session) }
                // Poll in background until approved or expired
                val deadline = System.currentTimeMillis() + session.expiresInSec * 1000L
                while (System.currentTimeMillis() < deadline && _uiState.value.deviceCodeSession != null) {
                    delay(session.intervalSec.coerceAtLeast(5) * 1000L)
                    val res = container.driveAuth.pollDeviceCodeToken(session, clientId, clientSecret)
                    if (res.isSuccess) {
                        val acc = res.getOrThrow()
                        _uiState.update { it.copy(deviceCodeSession = null) }
                        refreshDriveAccounts(selectId = acc.id)
                        emitMessage("Connected ${acc.email}")
                        break
                    } else {
                        val err = res.exceptionOrNull()?.message.orEmpty()
                        if (err != "authorization_pending" && err != "slow_down") {
                            _uiState.update { it.copy(deviceCodeSession = null) }
                            emitMessage("Device sign-in stopped: $err")
                            break
                        }
                    }
                }
            }.onFailure { emitMessage(it.message ?: "Device Code error") }
        }
    }

    fun cancelDeviceCodeSignIn() {
        _uiState.update { it.copy(deviceCodeSession = null) }
    }

    fun connectWithAccessToken(token: String) {
        viewModelScope.launch {
            setBusy(true, "Connecting Google Drive token…")
            container.driveAuth.addAccountWithDirectToken(token).onSuccess { acc ->
                refreshDriveAccounts(selectId = acc.id)
                emitMessage("Connected ${acc.email}")
            }.onFailure { emitMessage(it.message ?: "Invalid access token") }
            setBusy(false)
        }
    }

    fun selectDriveAccount(accountId: String) {
        _uiState.update {
            it.copy(
                activeDriveAccountId = accountId,
                activeDriveSection = DriveSection.MY_DRIVE,
                driveFolderStack = listOf(BreadcrumbSegment("My Drive", "root", "root"))
            )
        }
        loadDriveCurrentFolder()
    }

    fun removeDriveAccount(accountId: String) {
        container.driveAuth.removeAccount(accountId)
        refreshDriveAccounts()
        emitMessage("Disconnected Google Drive account")
    }

    private fun refreshDriveAccounts(selectId: String? = null) {
        val accounts = prefs.loadDriveAccounts()
        _uiState.update {
            it.copy(
                driveAccounts = accounts,
                activeDriveAccountId = selectId ?: it.activeDriveAccountId?.takeIf { id -> accounts.any { a -> a.id == id } } ?: accounts.firstOrNull()?.id
            )
        }
        if (accounts.isNotEmpty()) loadDriveCurrentFolder()
    }

    fun selectDriveSection(section: DriveSection) {
        _uiState.update {
            it.copy(
                activeDriveSection = section,
                driveFolderStack = listOf(BreadcrumbSegment(section.label, "root", "root")),
                driveSearchQuery = ""
            )
        }
        loadDriveCurrentFolder()
    }

    fun openDriveFolder(folderId: String, folderName: String) {
        _uiState.update { state ->
            state.copy(
                driveFolderStack = state.driveFolderStack + BreadcrumbSegment(folderName, folderId, folderId),
                driveSearchQuery = ""
            )
        }
        loadDriveCurrentFolder()
    }

    fun navigateDriveBreadcrumb(index: Int) {
        val stack = _uiState.value.driveFolderStack
        if (index !in stack.indices) return
        _uiState.update { it.copy(driveFolderStack = stack.take(index + 1)) }
        loadDriveCurrentFolder()
    }

    fun searchDrive(query: String) {
        _uiState.update { it.copy(driveSearchQuery = query) }
        loadDriveCurrentFolder()
    }

    fun openPublicDriveUrl(urlOrId: String) {
        val id = com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveApiClient.extractDriveFolderId(urlOrId)
        if (id == null) {
            emitMessage("Invalid Google Drive folder link or ID")
            return
        }
        _uiState.update {
            it.copy(
                destination = MainDestination.CLOUD,
                activeDriveSection = DriveSection.PUBLIC_FOLDER,
                driveFolderStack = listOf(BreadcrumbSegment("Public Folder", id, id)),
                driveLoading = true,
                driveError = null
            )
        }
        viewModelScope.launch {
            container.driveApi.listPublicSharedFolder(id, _uiState.value.activeDriveAccount?.id)
                .onSuccess { items -> _uiState.update { it.copy(driveItems = items, driveLoading = false) } }
                .onFailure { err -> _uiState.update { it.copy(driveLoading = false, driveError = err.message) } }
        }
    }

    fun loadDriveCurrentFolder() {
        val state = _uiState.value
        val currentFolderId = state.driveFolderStack.lastOrNull()?.driveFolderId ?: "root"
        if (state.activeDriveSection == DriveSection.PUBLIC_FOLDER) {
            openPublicDriveUrl(currentFolderId)
            return
        }
        val accId = state.activeDriveAccount?.id ?: return
        _uiState.update { it.copy(driveLoading = true, driveError = null) }
        viewModelScope.launch {
            container.driveApi.listSection(accId, state.activeDriveSection, currentFolderId, state.driveSearchQuery)
                .onSuccess { items -> _uiState.update { it.copy(driveItems = items, driveLoading = false) } }
                .onFailure { err -> _uiState.update { it.copy(driveLoading = false, driveError = err.message) } }
        }
    }

    fun createDriveFolder(name: String) {
        val accId = _uiState.value.activeDriveAccount?.id ?: return
        val parentId = _uiState.value.driveFolderStack.lastOrNull()?.driveFolderId ?: "root"
        viewModelScope.launch {
            container.driveApi.createFolder(accId, parentId, name).onSuccess {
                loadDriveCurrentFolder()
                emitMessage("Created Drive folder $name")
            }.onFailure { emitMessage(it.message ?: "Failed to create Drive folder") }
        }
    }

    fun uploadLocalFilesToDrive(items: List<FileItem>, driveParentId: String = "root") {
        val accId = _uiState.value.activeDriveAccount?.id
        if (accId == null) {
            emitMessage("Connect a Google Drive account first")
            return
        }
        viewModelScope.launch {
            setBusy(true, "Uploading to Google Drive…")
            var ok = 0
            for (item in items) {
                val f = File(item.path)
                if (f.isFile) {
                    if (container.driveApi.uploadFile(accId, driveParentId, f).isSuccess) ok++
                }
            }
            setBusy(false)
            clearSelection()
            loadDriveCurrentFolder()
            emitMessage("Uploaded $ok file(s) to Google Drive")
        }
    }

    fun cacheDriveFileOffline(item: FileItem) {
        viewModelScope.launch {
            setBusy(true, "Saving ${item.name} for offline access…")
            val target = container.driveApi.getOfflineCacheFile(item.id, item.name)
            container.driveApi.downloadFile(item.accountId, item.id, target, item.mimeType, saveToOfflineCache = true)
                .onSuccess {
                    loadDriveCurrentFolder()
                    emitMessage("Saved ${item.name} offline")
                }.onFailure { emitMessage(it.message ?: "Offline download failed") }
            setBusy(false)
        }
    }

    fun downloadDriveFileToDownloads(item: FileItem) {
        viewModelScope.launch {
            setBusy(true, "Downloading ${item.name}…")
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                .takeIf { it.canWrite() }
                ?: (getApplication<Application>().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: getApplication<Application>().filesDir)
            val target = File(dlDir, item.name)
            container.driveApi.downloadFile(item.accountId, item.id, target, item.mimeType).onSuccess {
                emitMessage("Downloaded to ${it.absolutePath}")
            }.onFailure { emitMessage(it.message ?: "Download failed") }
            setBusy(false)
        }
    }

    fun toggleDriveStar(item: FileItem) {
        val accId = item.accountId ?: _uiState.value.activeDriveAccount?.id ?: return
        viewModelScope.launch {
            container.driveApi.setStarred(accId, item.id, !item.isStarred).onSuccess {
                loadDriveCurrentFolder()
            }
        }
    }

    fun makeDriveItemPublic(item: FileItem, onLinkReady: (String) -> Unit) {
        val accId = item.accountId ?: _uiState.value.activeDriveAccount?.id ?: return
        viewModelScope.launch {
            setBusy(true, "Creating public link…")
            container.driveApi.setPublicAnyoneReader(accId, item.id).onSuccess { (_, link) ->
                loadDriveCurrentFolder()
                onLinkReady(link)
            }.onFailure { emitMessage(it.message ?: "Could not share item publicly") }
            setBusy(false)
        }
    }

    // ==================== BACKUP ENGINE ====================

    fun createOrUpdateBackupJob(job: BackupJob) {
        val existing = prefs.loadBackupJobs().filterNot { it.id == job.id } + job
        prefs.saveBackupJobs(existing)
        BackupWorker.scheduleJob(getApplication(), job)
        _uiState.update { it.copy(backupJobs = existing) }
        emitMessage("Saved backup job: ${job.name}")
    }

    fun quickCreatePresetBackup(label: String, relativePath: String) {
        val acc = _uiState.value.activeDriveAccount
        if (acc == null) {
            emitMessage("Sign in to Google Drive first to set up 1-Tap Backup")
            selectDestination(MainDestination.CLOUD)
            return
        }
        val dir = File(container.localFiles.primaryStoragePath(), relativePath)
        val path = if (dir.exists()) dir.absolutePath else container.localFiles.primaryStoragePath()
        val job = BackupJob(
            name = "$label Backup",
            localFolderPath = path,
            driveAccountId = acc.id,
            driveAccountEmail = acc.email,
            driveTargetFolderName = label,
            schedule = BackupSchedule.DAILY,
            wifiOnly = true
        )
        createOrUpdateBackupJob(job)
        runBackupNow(job)
    }

    fun runBackupNow(job: BackupJob) {
        viewModelScope.launch {
            val result = container.backupEngine.runBackupJob(job)
            _uiState.update {
                it.copy(
                    backupJobs = prefs.loadBackupJobs(),
                    backupLogs = prefs.loadBackupLogs()
                )
            }
            result.onSuccess { log -> emitMessage(log.message) }
                .onFailure { emitMessage(it.message ?: "Backup failed") }
        }
    }

    fun deleteBackupJob(job: BackupJob) {
        BackupWorker.cancelJob(getApplication(), job.id)
        val remaining = prefs.loadBackupJobs().filterNot { it.id == job.id }
        prefs.saveBackupJobs(remaining)
        _uiState.update { it.copy(backupJobs = remaining) }
        emitMessage("Removed backup job ${job.name}")
    }

    fun restoreBackupJob(job: BackupJob, destinationPath: String) {
        viewModelScope.launch {
            container.backupEngine.restoreBackup(job, destinationPath).onSuccess { count ->
                emitMessage("Restored $count file(s) to $destinationPath")
            }.onFailure { emitMessage(it.message ?: "Restore failed") }
        }
    }

    // ==================== PUBLIC ONLINE SHARING (DRIVE + WI-FI SERVER) ====================

    fun publishLocalFolderOnline(localPath: String, customName: String = "", onPublished: ((PublishedFolder) -> Unit)? = null) {
        val acc = _uiState.value.activeDriveAccount
        if (acc == null) {
            emitMessage("Connect Google Drive first to publish folders online 24/7")
            selectDestination(MainDestination.CLOUD)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(publishStatusMessage = "Preparing public online mirror…") }
            val result = container.publicShareManager.publishFolder(
                localFolderPath = localPath,
                accountId = acc.id,
                accountEmail = acc.email,
                customDisplayName = customName
            ) { status ->
                _uiState.update { it.copy(publishStatusMessage = status) }
            }
            _uiState.update {
                it.copy(
                    publishStatusMessage = null,
                    publishedFolders = prefs.loadPublishedFolders()
                )
            }
            result.onSuccess { pub ->
                emitMessage("Published '${pub.folderName}' online!")
                onPublished?.invoke(pub)
            }.onFailure { emitMessage(it.message ?: "Publish failed") }
        }
    }

    fun resyncPublishedFolder(folder: PublishedFolder) {
        viewModelScope.launch {
            _uiState.update { it.copy(publishStatusMessage = "Re-syncing ${folder.folderName}…") }
            val res = container.publicShareManager.resyncPublishedFolder(folder) { status ->
                _uiState.update { it.copy(publishStatusMessage = status) }
            }
            _uiState.update {
                it.copy(
                    publishStatusMessage = null,
                    publishedFolders = prefs.loadPublishedFolders()
                )
            }
            res.onSuccess { emitMessage("Updated public folder ${it.folderName} (${it.fileCount} files)") }
                .onFailure { emitMessage(it.message ?: "Sync failed") }
        }
    }

    fun unpublishFolder(folder: PublishedFolder, deleteRemote: Boolean = false) {
        viewModelScope.launch {
            setBusy(true, "Revoking public link…")
            container.publicShareManager.unpublishFolder(folder, deleteRemote).onSuccess {
                _uiState.update { it.copy(publishedFolders = prefs.loadPublishedFolders()) }
                emitMessage("Unpublished ${folder.folderName}")
            }.onFailure { emitMessage(it.message ?: "Failed to unpublish") }
            setBusy(false)
        }
    }

    fun startWifiShare(config: WifiShareConfig) {
        WifiShareService.start(getApplication(), config)
        emitMessage("Starting Wi-Fi Web Server for ${config.folderName}…")
    }

    fun stopWifiShare() {
        WifiShareService.stop(getApplication())
        emitMessage("Stopped Wi-Fi Web Server")
    }

    // ==================== NETWORK DRIVES, ANALYZER, DUPLICATES, TRASH, VAULT ====================

    fun saveNetworkConnection(conn: NetworkConnection) {
        val updated = prefs.loadNetworkConnections().filterNot { it.id == conn.id } + conn
        prefs.saveNetworkConnections(updated)
        _uiState.update { it.copy(networkConnections = updated) }
        emitMessage("Saved ${conn.label}")
    }

    fun deleteNetworkConnection(conn: NetworkConnection) {
        val updated = prefs.loadNetworkConnections().filterNot { it.id == conn.id }
        prefs.saveNetworkConnections(updated)
        _uiState.update { it.copy(networkConnections = updated) }
        emitMessage("Removed ${conn.label}")
    }

    fun runStorageAnalysis() {
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingStorage = true) }
            val result = container.storageAnalyzer.analyze(container.localFiles.primaryStoragePath())
            _uiState.update { it.copy(storageAnalysis = result, isAnalyzingStorage = false) }
        }
    }

    fun runDuplicateScan() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningDuplicates = true, duplicateScanCount = 0) }
            val groups = container.duplicateFinder.findDuplicates(container.localFiles.primaryStoragePath()) { count ->
                _uiState.update { it.copy(duplicateScanCount = count) }
            }
            _uiState.update { it.copy(duplicateGroups = groups, isScanningDuplicates = false) }
            emitMessage("Found ${groups.size} duplicate group(s)")
        }
    }

    fun cleanDuplicateCopies(group: DuplicateGroup) {
        val toDelete = group.files.drop(1) // Keep oldest original
        viewModelScope.launch {
            toDelete.forEach { container.trashManager.moveToTrash(it.path) }
            _uiState.update { state ->
                state.copy(duplicateGroups = state.duplicateGroups.filterNot { it.sha256 == group.sha256 })
            }
            loadTrash()
            emitMessage("Moved ${toDelete.size} duplicate(s) to Recycle Bin")
        }
    }

    fun loadTrash() {
        viewModelScope.launch {
            val entries = container.trashManager.listEntries()
            _uiState.update { it.copy(trashEntries = entries) }
        }
    }

    fun restoreTrashEntry(entry: TrashEntry) {
        viewModelScope.launch {
            container.trashManager.restore(entry).onSuccess {
                loadTrash()
                loadTab(_uiState.value.activeTabIndex)
                emitMessage("Restored ${entry.originalName}")
            }.onFailure { emitMessage(it.message ?: "Restore failed") }
        }
    }

    fun deleteTrashEntryForever(entry: TrashEntry) {
        viewModelScope.launch {
            container.trashManager.deleteForever(entry)
            loadTrash()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            container.trashManager.emptyTrash().onSuccess { count ->
                loadTrash()
                emitMessage("Permanently removed $count item(s)")
            }
        }
    }

    fun loadVaultItems() {
        viewModelScope.launch {
            val items = container.vaultManager.listItems()
            _uiState.update { it.copy(vaultItems = items, vaultPinConfigured = container.vaultManager.isPinConfigured()) }
        }
    }

    fun setupVaultPin(pin: String) {
        runCatching { container.vaultManager.setPin(pin) }.onSuccess {
            _uiState.update { it.copy(vaultPinConfigured = true, vaultUnlocked = true) }
            loadVaultItems()
            emitMessage("Encrypted Vault PIN configured")
        }.onFailure { emitMessage(it.message ?: "Invalid PIN") }
    }

    fun unlockVaultWithPin(pin: String): Boolean {
        val ok = container.vaultManager.verifyPin(pin)
        if (ok) {
            _uiState.update { it.copy(vaultUnlocked = true) }
            loadVaultItems()
        }
        return ok
    }

    fun unlockVaultFromBiometric() {
        _uiState.update { it.copy(vaultUnlocked = true) }
        loadVaultItems()
    }

    fun lockVault() {
        _uiState.update { it.copy(vaultUnlocked = false) }
    }

    fun encryptItemsIntoVault(items: List<FileItem>) {
        viewModelScope.launch {
            setBusy(true, "Encrypting with AES-256-GCM…")
            var ok = 0
            for (item in items) {
                if (item.source == FileSource.LOCAL && !item.isDirectory) {
                    if (container.vaultManager.lockFile(item.path, removeOriginal = true).isSuccess) ok++
                }
            }
            setBusy(false)
            clearSelection()
            loadTab(_uiState.value.activeTabIndex)
            loadVaultItems()
            emitMessage("Encrypted $ok file(s) into Vault")
        }
    }

    fun decryptVaultItem(item: VaultItem, restore: Boolean = true) {
        viewModelScope.launch {
            setBusy(true, if (restore) "Decrypting & restoring…" else "Decrypting preview…")
            container.vaultManager.unlockFile(item, restoreToOriginal = restore).onSuccess { file ->
                loadVaultItems()
                if (restore) {
                    emitMessage("Restored ${file.name}")
                } else {
                    openFileItem(
                        FileItem(
                            id = file.absolutePath,
                            name = item.originalName,
                            path = file.absolutePath,
                            isDirectory = false,
                            sizeBytes = file.length(),
                            lastModifiedMs = file.lastModified(),
                            mimeType = item.mimeType,
                            source = FileSource.LOCAL
                        )
                    )
                }
            }.onFailure { emitMessage(it.message ?: "Decryption failed") }
            setBusy(false)
        }
    }

    fun deleteVaultItem(item: VaultItem) {
        viewModelScope.launch {
            container.vaultManager.deleteVaultItem(item)
            loadVaultItems()
            emitMessage("Shredded ${item.originalName}")
        }
    }

    private fun updateTab(index: Int, transform: (ExplorerTab) -> ExplorerTab) {
        _uiState.update { state ->
            if (index !in state.tabs.indices) state
            else state.copy(tabs = state.tabs.mapIndexed { i, tab -> if (i == index) transform(tab) else tab })
        }
    }

    private fun setBusy(busy: Boolean, message: String = "") {
        _uiState.update { it.copy(isBusy = busy, busyMessage = message) }
    }
}
