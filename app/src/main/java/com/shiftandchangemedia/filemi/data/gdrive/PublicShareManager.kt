package com.shiftandchangemedia.filemi.data.gdrive

import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.model.DriveSection
import com.shiftandchangemedia.filemi.model.PublishedFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 1-Tap "Publish Local Folder Online" engine.
 * Mirrors a local Android folder to Google Drive under `Filemi Public Shares/<folderName>`,
 * enables public viewer access ("Anyone with the link"), and supports instant re-sync or revoke.
 */
class PublicShareManager(
    private val prefs: PrefsStore,
    private val driveApi: GoogleDriveApiClient
) {
    suspend fun publishFolder(
        localFolderPath: String,
        accountId: String,
        accountEmail: String,
        customDisplayName: String = "",
        onStatus: ((String) -> Unit)? = null
    ): Result<PublishedFolder> = withContext(Dispatchers.IO) {
        runCatching {
            val localDir = File(localFolderPath)
            require(localDir.exists() && localDir.isDirectory) { "Folder not found: $localFolderPath" }
            val folderName = customDisplayName.trim().ifBlank { localDir.name }

            onStatus?.invoke("Creating public folder on Google Drive…")
            val containerId = driveApi.findOrCreateFolder(accountId, "root", PUBLIC_SHARES_ROOT).getOrThrow()
            val targetFolderId = driveApi.findOrCreateFolder(accountId, containerId, folderName).getOrThrow()

            val (fileCount, totalBytes) = syncDirectoryTree(
                localDir = localDir,
                accountId = accountId,
                driveFolderId = targetFolderId,
                onStatus = onStatus
            )

            onStatus?.invoke("Enabling public online link…")
            val (permissionId, publicUrl) = driveApi.setPublicAnyoneReader(accountId, targetFolderId).getOrThrow()

            val published = PublishedFolder(
                localPath = localDir.absolutePath,
                folderName = folderName,
                driveAccountId = accountId,
                driveAccountEmail = accountEmail,
                driveFolderId = targetFolderId,
                publicUrl = publicUrl,
                permissionId = permissionId,
                lastSyncedAtMs = System.currentTimeMillis(),
                fileCount = fileCount,
                totalSizeBytes = totalBytes,
                autoSyncEnabled = true
            )

            val list = prefs.loadPublishedFolders().filterNot {
                it.localPath == published.localPath && it.driveAccountId == accountId
            } + published
            prefs.savePublishedFolders(list)
            published
        }
    }

    suspend fun resyncPublishedFolder(
        published: PublishedFolder,
        onStatus: ((String) -> Unit)? = null
    ): Result<PublishedFolder> = withContext(Dispatchers.IO) {
        runCatching {
            val localDir = File(published.localPath)
            require(localDir.exists() && localDir.isDirectory) { "Local folder no longer exists" }
            val (fileCount, totalBytes) = syncDirectoryTree(
                localDir = localDir,
                accountId = published.driveAccountId,
                driveFolderId = published.driveFolderId,
                onStatus = onStatus
            )
            val updated = published.copy(
                lastSyncedAtMs = System.currentTimeMillis(),
                fileCount = fileCount,
                totalSizeBytes = totalBytes
            )
            val list = prefs.loadPublishedFolders().map { if (it.id == updated.id) updated else it }
            prefs.savePublishedFolders(list)
            updated
        }
    }

    suspend fun unpublishFolder(published: PublishedFolder, deleteRemoteCopy: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val perms = driveApi.listPermissions(published.driveAccountId, published.driveFolderId).getOrDefault(emptyList())
                perms.filter { it.type == "anyone" }.forEach { perm ->
                    driveApi.revokePermission(published.driveAccountId, published.driveFolderId, perm.id)
                }
                if (deleteRemoteCopy) {
                    driveApi.trashOrDeleteFile(published.driveAccountId, published.driveFolderId, permanent = false)
                }
                val remaining = prefs.loadPublishedFolders().filterNot { it.id == published.id }
                prefs.savePublishedFolders(remaining)
            }
        }

    private suspend fun syncDirectoryTree(
        localDir: File,
        accountId: String,
        driveFolderId: String,
        onStatus: ((String) -> Unit)?
    ): Pair<Int, Long> {
        val remoteChildren = driveApi.listSection(accountId, DriveSection.MY_DRIVE, driveFolderId)
            .getOrDefault(emptyList())
            .associateBy { it.name }

        var count = 0
        var bytes = 0L
        val localChildren = localDir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
        for (child in localChildren) {
            if (child.isDirectory) {
                val subDriveId = remoteChildren[child.name]?.takeIf { it.isDirectory }?.id
                    ?: driveApi.createFolder(accountId, driveFolderId, child.name).getOrThrow().id
                val (subCount, subBytes) = syncDirectoryTree(child, accountId, subDriveId, onStatus)
                count += subCount
                bytes += subBytes
            } else {
                val existing = remoteChildren[child.name]
                val unchanged = existing != null &&
                    existing.sizeBytes == child.length() &&
                    existing.lastModifiedMs >= child.lastModified() - 2_000L
                if (!unchanged) {
                    onStatus?.invoke("Publishing ${child.name}…")
                    driveApi.uploadFile(
                        accountId = accountId,
                        parentId = driveFolderId,
                        localFile = child,
                        existingFileId = existing?.id
                    ).getOrThrow()
                }
                count++
                bytes += child.length()
            }
        }
        return count to bytes
    }

    companion object {
        const val PUBLIC_SHARES_ROOT = "Filemi Public Shares"
    }
}
