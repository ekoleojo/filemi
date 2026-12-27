package com.shiftandchangemedia.filemi.model

import java.util.UUID

enum class FileSource {
    LOCAL,
    SAF,
    GDRIVE,
    SMB,
    SFTP,
    FTP,
    WEBDAV,
    ARCHIVE,
    VAULT
}

enum class SortField {
    NAME,
    SIZE,
    DATE,
    TYPE
}

enum class SortDirection {
    ASC,
    DESC
}

enum class ViewMode {
    LIST,
    GRID
}

enum class ClipboardMode {
    COPY,
    MOVE
}

data class FileItem(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val source: FileSource,
    val childCount: Int? = null,
    val isHidden: Boolean = name.startsWith("."),
    val isShared: Boolean = false,
    val isStarred: Boolean = false,
    val webViewLink: String? = null,
    val ownerName: String? = null,
    val md5Checksum: String? = null,
    val thumbnailLink: String? = null,
    val parentId: String? = null,
    val accountId: String? = null,
    val networkConnectionId: String? = null,
    val isOfflineCached: Boolean = false
) {
    val extension: String
        get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
}

data class StorageRoot(
    val id: String,
    val label: String,
    val path: String,
    val source: FileSource,
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val isRemovable: Boolean = false
) {
    val freeBytes: Long get() = (totalBytes - usedBytes).coerceAtLeast(0L)
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class BreadcrumbSegment(
    val label: String,
    val path: String,
    val driveFolderId: String? = null
)

data class ExplorerTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Internal Storage",
    val source: FileSource = FileSource.LOCAL,
    val currentPath: String = "",
    val driveAccountId: String? = null,
    val driveSection: DriveSection = DriveSection.MY_DRIVE,
    val driveFolderId: String = "root",
    val networkConnectionId: String? = null,
    val publicDriveFolderId: String? = null,
    val breadcrumbs: List<BreadcrumbSegment> = emptyList(),
    val items: List<FileItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val searchQuery: String = "",
    val sortField: SortField = SortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val viewMode: ViewMode = ViewMode.LIST,
    val showHidden: Boolean = false
)

data class ClipboardState(
    val items: List<FileItem> = emptyList(),
    val mode: ClipboardMode = ClipboardMode.COPY
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

data class Bookmark(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val path: String,
    val source: FileSource = FileSource.LOCAL,
    val accountId: String? = null,
    val driveFolderId: String? = null
)
