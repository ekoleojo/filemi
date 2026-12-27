package com.shiftandchangemedia.filemi.data.backup

import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveApiClient
import com.shiftandchangemedia.filemi.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class BackupEngine(
    private val prefs: PrefsStore,
    private val driveApi: GoogleDriveApiClient
) {
    private val _activeProgress = MutableStateFlow<BackupProgress?>(null)
    val activeProgress: StateFlow<BackupProgress?> = _activeProgress.asStateFlow()

    suspend fun runBackupJob(job: BackupJob): Result<BackupRunLog> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var bytesTransferred = 0L

        try {
            val localRoot = File(job.localFolderPath)
            require(localRoot.exists() && localRoot.isDirectory) {
                "Source folder does not exist: ${job.localFolderPath}"
            }

            // Ensure Filemi Backups/<targetName> exists on Google Drive
            val backupContainerId = driveApi.findOrCreateFolder(
                accountId = job.driveAccountId,
                parentId = "root",
                folderName = BACKUP_ROOT_FOLDER
            ).getOrThrow()

            val targetFolderId = job.driveTargetFolderId.ifBlank {
                driveApi.findOrCreateFolder(
                    accountId = job.driveAccountId,
                    parentId = backupContainerId,
                    folderName = job.driveTargetFolderName
                ).getOrThrow()
            }

            val allLocalFiles = collectLocalFiles(localRoot, job.includeSubfolders)
            val totalFiles = allLocalFiles.size
            var processed = 0

            val folderIdCache = mutableMapOf("" to targetFolderId)
            val remoteListCache = mutableMapOf<String, Map<String, FileItem>>()

            suspend fun getRemoteChildren(folderId: String): Map<String, FileItem> {
                return remoteListCache.getOrPut(folderId) {
                    driveApi.listSection(job.driveAccountId, DriveSection.MY_DRIVE, folderId)
                        .getOrDefault(emptyList())
                        .associateBy { it.name }
                }
            }

            suspend fun ensureRemoteSubdir(relDir: String): String {
                if (relDir.isEmpty()) return targetFolderId
                folderIdCache[relDir]?.let { return it }
                val parts = relDir.split('/').filter { it.isNotEmpty() }
                var currentRel = ""
                var currentId = targetFolderId
                for (part in parts) {
                    currentRel = if (currentRel.isEmpty()) part else "$currentRel/$part"
                    val cached = folderIdCache[currentRel]
                    if (cached != null) {
                        currentId = cached
                    } else {
                        val children = getRemoteChildren(currentId)
                        val nextId = children[part]?.takeIf { it.isDirectory }?.id
                            ?: driveApi.createFolder(job.driveAccountId, currentId, part).getOrThrow().id
                        folderIdCache[currentRel] = nextId
                        currentId = nextId
                    }
                }
                return currentId
            }

            for (file in allLocalFiles) {
                processed++
                _activeProgress.value = BackupProgress(
                    jobId = job.id,
                    jobName = job.name,
                    currentFile = file.name,
                    processedFiles = processed,
                    totalFiles = totalFiles,
                    bytesTransferred = bytesTransferred
                )

                val relParent = file.parentFile?.absolutePath
                    ?.removePrefix(localRoot.absolutePath)
                    ?.trim('/', '\\')
                    .orEmpty()
                val remoteParentId = ensureRemoteSubdir(relParent)
                val remoteChildren = getRemoteChildren(remoteParentId)
                val existing = remoteChildren[file.name]

                val shouldUpload: Boolean
                var targetRemoteName = file.name
                var overwriteId: String? = null

                if (existing == null) {
                    shouldUpload = true
                } else {
                    when (job.conflictPolicy) {
                        ConflictPolicy.SKIP_EXISTING -> {
                            shouldUpload = false
                        }
                        ConflictPolicy.OVERWRITE_IF_NEWER -> {
                            val sameSize = existing.sizeBytes == file.length()
                            val notNewer = file.lastModified() <= existing.lastModifiedMs + 2_000L
                            shouldUpload = !(sameSize && notNewer)
                            overwriteId = existing.id
                        }
                        ConflictPolicy.KEEP_BOTH -> {
                            val sameSize = existing.sizeBytes == file.length()
                            val notNewer = file.lastModified() <= existing.lastModifiedMs + 2_000L
                            if (sameSize && notNewer) {
                                shouldUpload = false
                            } else {
                                shouldUpload = true
                                val dot = file.name.lastIndexOf('.')
                                targetRemoteName = if (dot > 0) {
                                    "${file.name.substring(0, dot)}_${System.currentTimeMillis()}${file.name.substring(dot)}"
                                } else {
                                    "${file.name}_${System.currentTimeMillis()}"
                                }
                            }
                        }
                    }
                }

                if (!shouldUpload) {
                    skipped++
                    continue
                }

                val uploadResult = driveApi.uploadFile(
                    accountId = job.driveAccountId,
                    parentId = remoteParentId,
                    localFile = file,
                    remoteName = targetRemoteName,
                    existingFileId = overwriteId
                )
                if (uploadResult.isSuccess) {
                    uploaded++
                    bytesTransferred += file.length()
                } else {
                    failed++
                }
            }

            val finishedAt = System.currentTimeMillis()
            val statusMsg = if (failed == 0) {
                "Backed up $uploaded files ($skipped up-to-date)"
            } else {
                "Uploaded $uploaded, skipped $skipped, failed $failed"
            }

            val updatedJob = job.copy(
                driveTargetFolderId = targetFolderId,
                lastRunAtMs = finishedAt,
                lastRunStatus = statusMsg,
                lastUploadedCount = uploaded,
                lastSkippedCount = skipped,
                lastBytesUploaded = bytesTransferred
            )
            saveUpdatedJob(updatedJob)

            val log = BackupRunLog(
                jobId = job.id,
                jobName = job.name,
                startedAtMs = startedAt,
                finishedAtMs = finishedAt,
                success = failed == 0,
                uploadedCount = uploaded,
                skippedCount = skipped,
                failedCount = failed,
                bytesTransferred = bytesTransferred,
                message = statusMsg
            )
            prefs.appendBackupLog(log)
            Result.success(log)
        } catch (e: Exception) {
            val finishedAt = System.currentTimeMillis()
            val errMsg = e.message ?: "Backup failed"
            saveUpdatedJob(job.copy(lastRunAtMs = finishedAt, lastRunStatus = "Error: $errMsg"))
            val log = BackupRunLog(
                jobId = job.id,
                jobName = job.name,
                startedAtMs = startedAt,
                finishedAtMs = finishedAt,
                success = false,
                uploadedCount = uploaded,
                skippedCount = skipped,
                failedCount = failed + 1,
                bytesTransferred = bytesTransferred,
                message = errMsg
            )
            prefs.appendBackupLog(log)
            Result.failure(e)
        } finally {
            _activeProgress.value = null
        }
    }

    suspend fun restoreBackup(job: BackupJob, restoreTargetPath: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            require(job.driveTargetFolderId.isNotBlank()) { "This backup job hasn't been synced to Google Drive yet." }
            val destRoot = File(restoreTargetPath).apply { mkdirs() }
            var restoredCount = 0

            suspend fun downloadTree(remoteFolderId: String, localDir: File) {
                localDir.mkdirs()
                val items = driveApi.listSection(job.driveAccountId, DriveSection.MY_DRIVE, remoteFolderId)
                    .getOrThrow()
                for (item in items) {
                    if (item.isDirectory) {
                        downloadTree(item.id, File(localDir, item.name))
                    } else {
                        _activeProgress.value = BackupProgress(
                            jobId = job.id,
                            jobName = "Restoring ${job.name}",
                            currentFile = item.name,
                            processedFiles = restoredCount + 1,
                            totalFiles = (restoredCount + items.size).coerceAtLeast(1),
                            bytesTransferred = item.sizeBytes,
                            isRestore = true
                        )
                        val target = File(localDir, item.name)
                        driveApi.downloadFile(job.driveAccountId, item.id, target, item.mimeType).getOrThrow()
                        restoredCount++
                    }
                }
            }

            downloadTree(job.driveTargetFolderId, destRoot)
            Result.success(restoredCount)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _activeProgress.value = null
        }
    }

    private fun collectLocalFiles(root: File, includeSubfolders: Boolean): List<File> {
        val result = mutableListOf<File>()
        if (!includeSubfolders) {
            root.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }?.let { result.addAll(it) }
            return result
        }
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) stack.addLast(child) else result += child
            }
        }
        return result
    }

    private fun saveUpdatedJob(updated: BackupJob) {
        val jobs = prefs.loadBackupJobs().map { if (it.id == updated.id) updated else it }
        prefs.saveBackupJobs(jobs)
    }

    companion object {
        const val BACKUP_ROOT_FOLDER = "Filemi Backups"
    }
}
