package com.shiftandchangemedia.filemi.model

import java.util.UUID

enum class MediaCategory(val label: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    OTHER("Other")
}

data class StorageCategoryStat(
    val category: MediaCategory,
    val fileCount: Int,
    val totalBytes: Long
)

data class StorageAnalysisResult(
    val scannedAtMs: Long,
    val totalScannedBytes: Long,
    val totalFileCount: Int,
    val categories: List<StorageCategoryStat>,
    val largestFiles: List<FileItem>,
    val emptyFolders: List<FileItem>
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<FileItem>
) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

enum class RenameCaseMode(val label: String) {
    KEEP("Keep original"),
    LOWERCASE("lowercase"),
    UPPERCASE("UPPERCASE"),
    TITLE_CASE("Title Case")
}

data class BatchRenameRule(
    val prefix: String = "",
    val suffix: String = "",
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val addNumbering: Boolean = false,
    val startNumber: Int = 1,
    val numberPadding: Int = 2,
    val caseMode: RenameCaseMode = RenameCaseMode.KEEP
)

data class RenamePreview(
    val original: FileItem,
    val newName: String,
    val hasConflict: Boolean = false
)

data class ApkInfo(
    val filePath: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val sizeBytes: Long,
    val permissions: List<String>
)

data class TrashEntry(
    val id: String = UUID.randomUUID().toString(),
    val originalPath: String,
    val originalName: String,
    val trashedPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAtMs: Long
)

data class VaultItem(
    val id: String = UUID.randomUUID().toString(),
    val originalName: String,
    val originalPath: String,
    val encryptedFileName: String,
    val mimeType: String,
    val originalSizeBytes: Long,
    val lockedAtMs: Long,
    val ivBase64: String
)

data class ArchiveEntryItem(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val lastModifiedMs: Long
)
