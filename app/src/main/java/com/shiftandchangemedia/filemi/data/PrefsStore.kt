package com.shiftandchangemedia.filemi.data

import android.content.Context
import com.shiftandchangemedia.filemi.BuildConfig
import com.shiftandchangemedia.filemi.model.*
import org.json.JSONArray
import org.json.JSONObject

class PrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("filemi_store_v1", Context.MODE_PRIVATE)

    // --- Google Drive OAuth Config ---
    var driveClientId: String
        get() = prefs.getString(KEY_DRIVE_CLIENT_ID, BuildConfig.DEFAULT_GDRIVE_CLIENT_ID) ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVE_CLIENT_ID, value.trim()).apply()

    var driveClientSecret: String
        get() = prefs.getString(KEY_DRIVE_CLIENT_SECRET, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVE_CLIENT_SECRET, value.trim()).apply()

    var driveApiKey: String
        get() = prefs.getString(KEY_DRIVE_API_KEY, BuildConfig.DEFAULT_GDRIVE_API_KEY) ?: ""
        set(value) = prefs.edit().putString(KEY_DRIVE_API_KEY, value.trim()).apply()

    // --- App Settings ---
    var darkThemeEnabled: Boolean
        get() = prefs.getBoolean(KEY_DARK_THEME, false)
        set(value) = prefs.edit().putBoolean(KEY_DARK_THEME, value).apply()

    var sortFieldName: String
        get() = prefs.getString("sort_field", "NAME") ?: "NAME"
        set(value) = prefs.edit().putString("sort_field", value).apply()

    var sortDirectionName: String
        get() = prefs.getString("sort_direction", "ASC") ?: "ASC"
        set(value) = prefs.edit().putString("sort_direction", value).apply()

    var showHiddenByDefault: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HIDDEN, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_HIDDEN, value).apply()

    var useTrashOnDelete: Boolean
        get() = prefs.getBoolean(KEY_USE_TRASH, true)
        set(value) = prefs.edit().putBoolean(KEY_USE_TRASH, value).apply()

    var vaultPinHash: String
        get() = prefs.getString(KEY_VAULT_PIN_HASH, "") ?: ""
        set(value) = prefs.edit().putString(KEY_VAULT_PIN_HASH, value).apply()

    var vaultBiometricEnabled: Boolean
        get() = prefs.getBoolean(KEY_VAULT_BIO, true)
        set(value) = prefs.edit().putBoolean(KEY_VAULT_BIO, value).apply()

    // --- Google Drive Accounts ---
    fun loadDriveAccounts(): List<DriveAccount> {
        val raw = prefs.getString(KEY_DRIVE_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                DriveAccount(
                    id = o.getString("id"),
                    email = o.getString("email"),
                    displayName = o.optString("displayName", o.getString("email")),
                    accessToken = o.getString("accessToken"),
                    refreshToken = o.optString("refreshToken", ""),
                    expiresAtMs = o.optLong("expiresAtMs", 0L),
                    clientId = o.optString("clientId", ""),
                    clientSecret = o.optString("clientSecret", ""),
                    storageUsedBytes = o.optLong("storageUsedBytes", 0L),
                    storageLimitBytes = o.optLong("storageLimitBytes", 0L),
                    authMethod = runCatching { DriveAuthMethod.valueOf(o.optString("authMethod", "GOOGLE_NATIVE")) }
                        .getOrDefault(DriveAuthMethod.GOOGLE_NATIVE)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveDriveAccounts(accounts: List<DriveAccount>) {
        val arr = JSONArray()
        accounts.forEach { a ->
            arr.put(JSONObject().apply {
                put("id", a.id)
                put("email", a.email)
                put("displayName", a.displayName)
                put("accessToken", a.accessToken)
                put("refreshToken", a.refreshToken)
                put("expiresAtMs", a.expiresAtMs)
                put("clientId", a.clientId)
                put("clientSecret", a.clientSecret)
                put("storageUsedBytes", a.storageUsedBytes)
                put("storageLimitBytes", a.storageLimitBytes)
                put("authMethod", a.authMethod.name)
            })
        }
        prefs.edit().putString(KEY_DRIVE_ACCOUNTS, arr.toString()).apply()
    }

    // --- Backup Jobs ---
    fun loadBackupJobs(): List<BackupJob> {
        val raw = prefs.getString(KEY_BACKUP_JOBS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BackupJob(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    localFolderPath = o.getString("localFolderPath"),
                    driveAccountId = o.getString("driveAccountId"),
                    driveAccountEmail = o.optString("driveAccountEmail", ""),
                    driveTargetFolderName = o.getString("driveTargetFolderName"),
                    driveTargetFolderId = o.optString("driveTargetFolderId", ""),
                    schedule = runCatching { BackupSchedule.valueOf(o.optString("schedule", "DAILY")) }.getOrDefault(BackupSchedule.DAILY),
                    conflictPolicy = runCatching { ConflictPolicy.valueOf(o.optString("conflictPolicy", "OVERWRITE_IF_NEWER")) }.getOrDefault(ConflictPolicy.OVERWRITE_IF_NEWER),
                    wifiOnly = o.optBoolean("wifiOnly", true),
                    chargingOnly = o.optBoolean("chargingOnly", false),
                    includeSubfolders = o.optBoolean("includeSubfolders", true),
                    enabled = o.optBoolean("enabled", true),
                    lastRunAtMs = o.optLong("lastRunAtMs", 0L),
                    lastRunStatus = o.optString("lastRunStatus", "Never run"),
                    lastUploadedCount = o.optInt("lastUploadedCount", 0),
                    lastSkippedCount = o.optInt("lastSkippedCount", 0),
                    lastBytesUploaded = o.optLong("lastBytesUploaded", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveBackupJobs(jobs: List<BackupJob>) {
        val arr = JSONArray()
        jobs.forEach { j ->
            arr.put(JSONObject().apply {
                put("id", j.id)
                put("name", j.name)
                put("localFolderPath", j.localFolderPath)
                put("driveAccountId", j.driveAccountId)
                put("driveAccountEmail", j.driveAccountEmail)
                put("driveTargetFolderName", j.driveTargetFolderName)
                put("driveTargetFolderId", j.driveTargetFolderId)
                put("schedule", j.schedule.name)
                put("conflictPolicy", j.conflictPolicy.name)
                put("wifiOnly", j.wifiOnly)
                put("chargingOnly", j.chargingOnly)
                put("includeSubfolders", j.includeSubfolders)
                put("enabled", j.enabled)
                put("lastRunAtMs", j.lastRunAtMs)
                put("lastRunStatus", j.lastRunStatus)
                put("lastUploadedCount", j.lastUploadedCount)
                put("lastSkippedCount", j.lastSkippedCount)
                put("lastBytesUploaded", j.lastBytesUploaded)
            })
        }
        prefs.edit().putString(KEY_BACKUP_JOBS, arr.toString()).apply()
    }

    // --- Backup Logs ---
    fun loadBackupLogs(): List<BackupRunLog> {
        val raw = prefs.getString(KEY_BACKUP_LOGS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BackupRunLog(
                    id = o.getString("id"),
                    jobId = o.getString("jobId"),
                    jobName = o.getString("jobName"),
                    startedAtMs = o.getLong("startedAtMs"),
                    finishedAtMs = o.getLong("finishedAtMs"),
                    success = o.getBoolean("success"),
                    uploadedCount = o.getInt("uploadedCount"),
                    skippedCount = o.getInt("skippedCount"),
                    failedCount = o.getInt("failedCount"),
                    bytesTransferred = o.getLong("bytesTransferred"),
                    message = o.getString("message")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun appendBackupLog(log: BackupRunLog) {
        val updated = (listOf(log) + loadBackupLogs()).take(50)
        val arr = JSONArray()
        updated.forEach { l ->
            arr.put(JSONObject().apply {
                put("id", l.id)
                put("jobId", l.jobId)
                put("jobName", l.jobName)
                put("startedAtMs", l.startedAtMs)
                put("finishedAtMs", l.finishedAtMs)
                put("success", l.success)
                put("uploadedCount", l.uploadedCount)
                put("skippedCount", l.skippedCount)
                put("failedCount", l.failedCount)
                put("bytesTransferred", l.bytesTransferred)
                put("message", l.message)
            })
        }
        prefs.edit().putString(KEY_BACKUP_LOGS, arr.toString()).apply()
    }

    // --- Published Public Online Folders ---
    fun loadPublishedFolders(): List<PublishedFolder> {
        val raw = prefs.getString(KEY_PUBLISHED_FOLDERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PublishedFolder(
                    id = o.getString("id"),
                    localPath = o.getString("localPath"),
                    folderName = o.getString("folderName"),
                    driveAccountId = o.getString("driveAccountId"),
                    driveAccountEmail = o.optString("driveAccountEmail", ""),
                    driveFolderId = o.getString("driveFolderId"),
                    publicUrl = o.getString("publicUrl"),
                    permissionId = o.optString("permissionId", ""),
                    lastSyncedAtMs = o.optLong("lastSyncedAtMs", 0L),
                    fileCount = o.optInt("fileCount", 0),
                    totalSizeBytes = o.optLong("totalSizeBytes", 0L),
                    autoSyncEnabled = o.optBoolean("autoSyncEnabled", true),
                    allowDownload = o.optBoolean("allowDownload", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun savePublishedFolders(folders: List<PublishedFolder>) {
        val arr = JSONArray()
        folders.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("localPath", f.localPath)
                put("folderName", f.folderName)
                put("driveAccountId", f.driveAccountId)
                put("driveAccountEmail", f.driveAccountEmail)
                put("driveFolderId", f.driveFolderId)
                put("publicUrl", f.publicUrl)
                put("permissionId", f.permissionId)
                put("lastSyncedAtMs", f.lastSyncedAtMs)
                put("fileCount", f.fileCount)
                put("totalSizeBytes", f.totalSizeBytes)
                put("autoSyncEnabled", f.autoSyncEnabled)
                put("allowDownload", f.allowDownload)
            })
        }
        prefs.edit().putString(KEY_PUBLISHED_FOLDERS, arr.toString()).apply()
    }

    // --- Network Connections ---
    fun loadNetworkConnections(): List<NetworkConnection> {
        val raw = prefs.getString(KEY_NETWORK_CONNS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val proto = runCatching { NetworkProtocol.valueOf(o.getString("protocol")) }.getOrDefault(NetworkProtocol.SMB)
                NetworkConnection(
                    id = o.getString("id"),
                    label = o.getString("label"),
                    protocol = proto,
                    host = o.getString("host"),
                    port = o.optInt("port", proto.defaultPort),
                    shareOrBasePath = o.optString("shareOrBasePath", ""),
                    username = o.optString("username", ""),
                    password = o.optString("password", ""),
                    domain = o.optString("domain", ""),
                    useHttps = o.optBoolean("useHttps", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveNetworkConnections(connections: List<NetworkConnection>) {
        val arr = JSONArray()
        connections.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("label", c.label)
                put("protocol", c.protocol.name)
                put("host", c.host)
                put("port", c.port)
                put("shareOrBasePath", c.shareOrBasePath)
                put("username", c.username)
                put("password", c.password)
                put("domain", c.domain)
                put("useHttps", c.useHttps)
            })
        }
        prefs.edit().putString(KEY_NETWORK_CONNS, arr.toString()).apply()
    }

    // --- Bookmarks ---
    fun loadBookmarks(): List<Bookmark> {
        val raw = prefs.getString(KEY_BOOKMARKS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Bookmark(
                    id = o.getString("id"),
                    label = o.getString("label"),
                    path = o.getString("path"),
                    source = runCatching { FileSource.valueOf(o.optString("source", "LOCAL")) }.getOrDefault(FileSource.LOCAL),
                    accountId = o.optString("accountId").ifBlank { null },
                    driveFolderId = o.optString("driveFolderId").ifBlank { null }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveBookmarks(bookmarks: List<Bookmark>) {
        val arr = JSONArray()
        bookmarks.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("label", b.label)
                put("path", b.path)
                put("source", b.source.name)
                put("accountId", b.accountId ?: "")
                put("driveFolderId", b.driveFolderId ?: "")
            })
        }
        prefs.edit().putString(KEY_BOOKMARKS, arr.toString()).apply()
    }

    // --- SAF Persisted Tree URIs ---
    fun loadSafRoots(): List<Pair<String, String>> {
        val raw = prefs.getString(KEY_SAF_ROOTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                o.getString("label") to o.getString("uri")
            }
        }.getOrDefault(emptyList())
    }

    fun addSafRoot(label: String, uri: String) {
        val existing = loadSafRoots().filterNot { it.second == uri } + (label to uri)
        val arr = JSONArray()
        existing.forEach { (l, u) ->
            arr.put(JSONObject().apply {
                put("label", l)
                put("uri", u)
            })
        }
        prefs.edit().putString(KEY_SAF_ROOTS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_DRIVE_CLIENT_ID = "drive_client_id"
        private const val KEY_DRIVE_CLIENT_SECRET = "drive_client_secret"
        private const val KEY_DRIVE_API_KEY = "drive_api_key"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_SHOW_HIDDEN = "show_hidden"
        private const val KEY_USE_TRASH = "use_trash"
        private const val KEY_VAULT_PIN_HASH = "vault_pin_hash"
        private const val KEY_VAULT_BIO = "vault_bio"
        private const val KEY_DRIVE_ACCOUNTS = "drive_accounts"
        private const val KEY_BACKUP_JOBS = "backup_jobs"
        private const val KEY_BACKUP_LOGS = "backup_logs"
        private const val KEY_PUBLISHED_FOLDERS = "published_folders"
        private const val KEY_NETWORK_CONNS = "network_conns"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_SAF_ROOTS = "saf_roots"
    }
}
