package com.shiftandchangemedia.filemi.model

import java.util.UUID

enum class DriveSection(val label: String) {
    MY_DRIVE("My Drive"),
    SHARED_WITH_ME("Shared with me"),
    SHARED_DRIVES("Shared Drives"),
    STARRED("Starred"),
    RECENT("Recent"),
    TRASH("Trash"),
    PUBLIC_FOLDER("Public Link")
}

enum class DriveAuthMethod {
    GOOGLE_NATIVE,
    OAUTH_PKCE,
    DIRECT_TOKEN
}

data class DriveAccount(
    val id: String = UUID.randomUUID().toString(),
    val email: String,
    val displayName: String,
    val accessToken: String,
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val clientId: String = "",
    val clientSecret: String = "",
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 0L,
    val authMethod: DriveAuthMethod = DriveAuthMethod.GOOGLE_NATIVE
) {
    val isTokenExpired: Boolean
        get() = expiresAtMs > 0L && System.currentTimeMillis() >= (expiresAtMs - 60_000L)
}

data class DrivePermission(
    val id: String,
    val type: String, // user, group, domain, anyone
    val role: String, // owner, organizer, fileOrganizer, writer, commenter, reader
    val emailAddress: String? = null,
    val displayName: String? = null
)

data class PublishedFolder(
    val id: String = UUID.randomUUID().toString(),
    val localPath: String,
    val folderName: String,
    val driveAccountId: String,
    val driveAccountEmail: String,
    val driveFolderId: String,
    val publicUrl: String,
    val permissionId: String = "",
    val lastSyncedAtMs: Long = 0L,
    val fileCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val autoSyncEnabled: Boolean = true,
    val allowDownload: Boolean = true
)

data class DeviceCodeSession(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSec: Int,
    val intervalSec: Int
)
