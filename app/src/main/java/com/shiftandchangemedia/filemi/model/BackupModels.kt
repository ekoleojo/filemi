package com.shiftandchangemedia.filemi.model

import java.util.UUID

enum class BackupSchedule(val label: String, val intervalHours: Long) {
    MANUAL("Manual (1-Tap)", 0L),
    EVERY_6_HOURS("Every 6 hours", 6L),
    EVERY_12_HOURS("Every 12 hours", 12L),
    DAILY("Daily", 24L),
    WEEKLY("Weekly", 168L)
}

enum class ConflictPolicy(val label: String) {
    OVERWRITE_IF_NEWER("Overwrite if newer"),
    SKIP_EXISTING("Skip existing"),
    KEEP_BOTH("Keep both copies")
}

data class BackupJob(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val localFolderPath: String,
    val driveAccountId: String,
    val driveAccountEmail: String,
    val driveTargetFolderName: String,
    val driveTargetFolderId: String = "",
    val schedule: BackupSchedule = BackupSchedule.DAILY,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.OVERWRITE_IF_NEWER,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val includeSubfolders: Boolean = true,
    val enabled: Boolean = true,
    val lastRunAtMs: Long = 0L,
    val lastRunStatus: String = "Never run",
    val lastUploadedCount: Int = 0,
    val lastSkippedCount: Int = 0,
    val lastBytesUploaded: Long = 0L
)

data class BackupRunLog(
    val id: String = UUID.randomUUID().toString(),
    val jobId: String,
    val jobName: String,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val success: Boolean,
    val uploadedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val bytesTransferred: Long,
    val message: String
)

data class BackupProgress(
    val jobId: String,
    val jobName: String,
    val currentFile: String,
    val processedFiles: Int,
    val totalFiles: Int,
    val bytesTransferred: Long,
    val isRestore: Boolean = false
) {
    val fraction: Float
        get() = if (totalFiles > 0) (processedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f) else 0f
}
