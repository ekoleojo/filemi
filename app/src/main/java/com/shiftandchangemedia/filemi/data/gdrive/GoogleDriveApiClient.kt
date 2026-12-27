package com.shiftandchangemedia.filemi.data.gdrive

import android.content.Context
import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant

class GoogleDriveApiClient(
    private val context: Context,
    private val prefs: PrefsStore,
    private val auth: GoogleDriveAuthManager,
    private val http: OkHttpClient
) {
    private val offlineCacheDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "drive_offline_cache").apply { mkdirs() }

    suspend fun listSection(
        accountId: String,
        section: DriveSection,
        folderId: String = "root",
        searchQuery: String = ""
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val token = auth.getValidAccessToken(accountId).getOrThrow()
            if (section == DriveSection.SHARED_DRIVES && folderId == "root") {
                return@runCatching listSharedDrives(accountId, token)
            }

            val q = buildString {
                if (searchQuery.isNotBlank()) {
                    val escaped = searchQuery.replace("'", "\\'")
                    append("name contains '$escaped' and trashed = false")
                } else {
                    when (section) {
                        DriveSection.MY_DRIVE -> append("'$folderId' in parents and trashed = false")
                        DriveSection.SHARED_WITH_ME -> {
                            if (folderId == "root") append("sharedWithMe = true and trashed = false")
                            else append("'$folderId' in parents and trashed = false")
                        }
                        DriveSection.SHARED_DRIVES -> append("'$folderId' in parents and trashed = false")
                        DriveSection.STARRED -> {
                            if (folderId == "root") append("starred = true and trashed = false")
                            else append("'$folderId' in parents and trashed = false")
                        }
                        DriveSection.RECENT -> {
                            if (folderId == "root") append("trashed = false and mimeType != '$FOLDER_MIME'")
                            else append("'$folderId' in parents and trashed = false")
                        }
                        DriveSection.TRASH -> append("trashed = true")
                        DriveSection.PUBLIC_FOLDER -> append("'$folderId' in parents and trashed = false")
                    }
                }
            }

            val orderBy = when (section) {
                DriveSection.RECENT -> "viewedByMeTime desc,modifiedTime desc"
                else -> "folder,name_natural"
            }

            val url = "$BASE_URL/files".toHttpUrl().newBuilder()
                .addQueryParameter("q", q)
                .addQueryParameter("fields", FILE_LIST_FIELDS)
                .addQueryParameter("pageSize", "200")
                .addQueryParameter("orderBy", orderBy)
                .addQueryParameter("supportsAllDrives", "true")
                .addQueryParameter("includeItemsFromAllDrives", "true")
                .build()

            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            val json = executeJson(req)
            parseFileArray(json.optJSONArray("files"), accountId)
        }
    }

    /**
     * Lists a public Google Drive shared folder using a signed-in account, an API key,
     * or a zero-login fallback via Google Drive's public embeddedfolderview page.
     */
    suspend fun listPublicSharedFolder(
        folderIdOrUrl: String,
        accountId: String? = null
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val folderId = extractDriveFolderId(folderIdOrUrl)
                ?: throw IllegalArgumentException("Could not find a Google Drive folder ID in that link.")

            val token = accountId?.let { auth.getValidAccessToken(it).getOrNull() }
                ?: prefs.loadDriveAccounts().firstOrNull()?.let { auth.getValidAccessToken(it.id).getOrNull() }

            if (!token.isNullOrBlank() || prefs.driveApiKey.isNotBlank()) {
                val urlBuilder = "$BASE_URL/files".toHttpUrl().newBuilder()
                    .addQueryParameter("q", "'$folderId' in parents and trashed = false")
                    .addQueryParameter("fields", FILE_LIST_FIELDS)
                    .addQueryParameter("pageSize", "200")
                    .addQueryParameter("orderBy", "folder,name_natural")
                    .addQueryParameter("supportsAllDrives", "true")
                    .addQueryParameter("includeItemsFromAllDrives", "true")
                val reqBuilder = Request.Builder()
                if (!token.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $token")
                } else {
                    urlBuilder.addQueryParameter("key", prefs.driveApiKey)
                }
                val apiResult = runCatching { executeJson(reqBuilder.url(urlBuilder.build()).build()) }
                if (apiResult.isSuccess) {
                    return@runCatching parseFileArray(apiResult.getOrThrow().optJSONArray("files"), accountId)
                }
            }

            // Zero-login fallback: fetch public embedded folder page directly!
            val embedReq = Request.Builder()
                .url("https://drive.google.com/embeddedfolderview?id=$folderId#list")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .build()
            val html = http.newCall(embedReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("This folder isn't publicly accessible (HTTP ${resp.code}). Sign in with Google to view private shared folders.")
                }
                resp.body?.string().orEmpty()
            }
            parseEmbeddedPublicFolderHtml(html, folderId)
        }
    }

    private fun listSharedDrives(accountId: String, token: String): List<FileItem> {
        val url = "$BASE_URL/drives".toHttpUrl().newBuilder()
            .addQueryParameter("pageSize", "100")
            .addQueryParameter("fields", "drives(id,name,createdTime)")
            .build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        val json = executeJson(req)
        val arr = json.optJSONArray("drives") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            FileItem(
                id = o.getString("id"),
                name = o.optString("name", "Shared Drive"),
                path = "gdrive://$accountId/${o.getString("id")}",
                isDirectory = true,
                sizeBytes = 0L,
                lastModifiedMs = parseIsoTime(o.optString("createdTime")),
                mimeType = FOLDER_MIME,
                source = FileSource.GDRIVE,
                isShared = true,
                accountId = accountId
            )
        }
    }

    suspend fun createFolder(
        accountId: String,
        parentId: String,
        name: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val token = auth.getValidAccessToken(accountId).getOrThrow()
            val payload = JSONObject().apply {
                put("name", name)
                put("mimeType", FOLDER_MIME)
                if (parentId.isNotBlank()) {
                    put("parents", JSONArray().put(parentId))
                }
            }
            val url = "$BASE_URL/files?supportsAllDrives=true&fields=$SINGLE_FILE_FIELDS"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            parseSingleFile(executeJson(req), accountId)
        }
    }

    suspend fun findOrCreateFolder(
        accountId: String,
        parentId: String,
        folderName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = auth.getValidAccessToken(accountId).getOrThrow()
            val escaped = folderName.replace("'", "\\'")
            val q = "'$parentId' in parents and name = '$escaped' and mimeType = '$FOLDER_MIME' and trashed = false"
            val url = "$BASE_URL/files".toHttpUrl().newBuilder()
                .addQueryParameter("q", q)
                .addQueryParameter("fields", "files(id,name)")
                .addQueryParameter("supportsAllDrives", "true")
                .addQueryParameter("includeItemsFromAllDrives", "true")
                .build()
            val existing = executeJson(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
                .optJSONArray("files")
            if (existing != null && existing.length() > 0) {
                existing.getJSONObject(0).getString("id")
            } else {
                createFolder(accountId, parentId, folderName).getOrThrow().id
            }
        }
    }

    suspend fun uploadFile(
        accountId: String,
        parentId: String,
        localFile: File,
        remoteName: String = localFile.name,
        existingFileId: String? = null
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(localFile.exists() && localFile.isFile) { "Local file not found: ${localFile.path}" }
            val token = auth.getValidAccessToken(accountId).getOrThrow()
            val mime = Formatters.guessMimeType(remoteName)

            val metadata = JSONObject().apply {
                put("name", remoteName)
                if (existingFileId == null) {
                    put("parents", JSONArray().put(parentId))
                }
            }

            // Initiate resumable upload session (reliable for both small & huge files)
            val initUrl = if (existingFileId != null) {
                "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=resumable&supportsAllDrives=true&fields=$SINGLE_FILE_FIELDS"
            } else {
                "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&supportsAllDrives=true&fields=$SINGLE_FILE_FIELDS"
            }
            val initReqBuilder = Request.Builder()
                .url(initUrl)
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Content-Type", mime)
                .header("X-Upload-Content-Length", localFile.length().toString())
            val initReq = if (existingFileId != null) {
                initReqBuilder.patch(metadata.toString().toRequestBody(JSON_MEDIA)).build()
            } else {
                initReqBuilder.post(metadata.toString().toRequestBody(JSON_MEDIA)).build()
            }

            val uploadUrl = http.newCall(initReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Upload init failed (${resp.code}): ${resp.body?.string().orEmpty()}")
                }
                resp.header("Location") ?: throw IllegalStateException("Missing resumable upload Location")
            }

            val putReq = Request.Builder()
                .url(uploadUrl)
                .header("Content-Type", mime)
                .put(localFile.asRequestBody(mime.toMediaType()))
                .build()
            val uploaded = executeJson(putReq)
            parseSingleFile(uploaded, accountId)
        }
    }

    suspend fun downloadFile(
        accountId: String?,
        fileId: String,
        targetFile: File,
        mimeType: String = "application/octet-stream",
        saveToOfflineCache: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accountId?.let { auth.getValidAccessToken(it).getOrNull() }
                ?: prefs.loadDriveAccounts().firstOrNull()?.let { auth.getValidAccessToken(it.id).getOrNull() }

            val isGoogleDoc = mimeType.startsWith("application/vnd.google-apps.")
            val exportMime = when (mimeType) {
                "application/vnd.google-apps.document" -> "application/pdf"
                "application/vnd.google-apps.spreadsheet" -> "text/csv"
                "application/vnd.google-apps.presentation" -> "application/pdf"
                else -> "application/pdf"
            }

            val req = if (!token.isNullOrBlank() || prefs.driveApiKey.isNotBlank()) {
                val urlBuilder = if (isGoogleDoc) {
                    "$BASE_URL/files/$fileId/export".toHttpUrl().newBuilder()
                        .addQueryParameter("mimeType", exportMime)
                } else {
                    "$BASE_URL/files/$fileId".toHttpUrl().newBuilder()
                        .addQueryParameter("alt", "media")
                        .addQueryParameter("supportsAllDrives", "true")
                }
                val reqBuilder = Request.Builder()
                if (!token.isNullOrBlank()) {
                    reqBuilder.header("Authorization", "Bearer $token")
                } else {
                    urlBuilder.addQueryParameter("key", prefs.driveApiKey)
                }
                reqBuilder.url(urlBuilder.build()).build()
            } else {
                Request.Builder()
                    .url("https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                    .build()
            }

            targetFile.parentFile?.mkdirs()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (${resp.code}): ${resp.body?.string().orEmpty().take(180)}")
                }
                val body = resp.body ?: throw IllegalStateException("Empty download stream")
                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
            }
            if (saveToOfflineCache) {
                val cached = getOfflineCacheFile(fileId, targetFile.name)
                if (cached.absolutePath != targetFile.absolutePath) {
                    targetFile.copyTo(cached, overwrite = true)
                }
            }
            targetFile
        }
    }

    fun getOfflineCacheFile(fileId: String, fileName: String): File {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(offlineCacheDir, "${fileId}_$safeName")
    }

    fun findCachedFile(fileId: String): File? {
        return offlineCacheDir.listFiles()?.firstOrNull { it.name.startsWith("${fileId}_") }
    }

    suspend fun renameFile(accountId: String, fileId: String, newName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val body = JSONObject().put("name", newName).toString().toRequestBody(JSON_MEDIA)
                val req = Request.Builder()
                    .url("$BASE_URL/files/$fileId?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .patch(body)
                    .build()
                executeJson(req)
                Unit
            }
        }

    suspend fun trashOrDeleteFile(accountId: String, fileId: String, permanent: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val req = if (permanent) {
                    Request.Builder()
                        .url("$BASE_URL/files/$fileId?supportsAllDrives=true")
                        .header("Authorization", "Bearer $token")
                        .delete()
                        .build()
                } else {
                    val body = JSONObject().put("trashed", true).toString().toRequestBody(JSON_MEDIA)
                    Request.Builder()
                        .url("$BASE_URL/files/$fileId?supportsAllDrives=true")
                        .header("Authorization", "Bearer $token")
                        .patch(body)
                        .build()
                }
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Delete failed (${resp.code}): ${resp.body?.string().orEmpty()}")
                    }
                }
            }
        }

    suspend fun setStarred(accountId: String, fileId: String, starred: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val body = JSONObject().put("starred", starred).toString().toRequestBody(JSON_MEDIA)
                val req = Request.Builder()
                    .url("$BASE_URL/files/$fileId?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .patch(body)
                    .build()
                executeJson(req)
                Unit
            }
        }

    suspend fun listPermissions(accountId: String, fileId: String): Result<List<DrivePermission>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val url = "$BASE_URL/files/$fileId/permissions?supportsAllDrives=true&fields=permissions(id,type,role,emailAddress,displayName)"
                val json = executeJson(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
                val arr = json.optJSONArray("permissions") ?: return@runCatching emptyList()
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    DrivePermission(
                        id = o.getString("id"),
                        type = o.optString("type", "user"),
                        role = o.optString("role", "reader"),
                        emailAddress = o.optString("emailAddress").ifBlank { null },
                        displayName = o.optString("displayName").ifBlank { null }
                    )
                }
            }
        }

    suspend fun setPublicAnyoneReader(accountId: String, fileId: String): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val payload = JSONObject().apply {
                    put("role", "reader")
                    put("type", "anyone")
                }
                val permReq = Request.Builder()
                    .url("$BASE_URL/files/$fileId/permissions?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                val permJson = executeJson(permReq)
                val permissionId = permJson.optString("id", "anyoneWithLink")

                val metaReq = Request.Builder()
                    .url("$BASE_URL/files/$fileId?supportsAllDrives=true&fields=webViewLink")
                    .header("Authorization", "Bearer $token")
                    .build()
                val metaJson = executeJson(metaReq)
                val link = metaJson.optString("webViewLink").ifBlank {
                    "https://drive.google.com/drive/folders/$fileId?usp=sharing"
                }
                permissionId to link
            }
        }

    suspend fun revokePermission(accountId: String, fileId: String, permissionId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = auth.getValidAccessToken(accountId).getOrThrow()
                val req = Request.Builder()
                    .url("$BASE_URL/files/$fileId/permissions/$permissionId?supportsAllDrives=true")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 404) {
                        throw IllegalStateException("Revoke failed (${resp.code}): ${resp.body?.string().orEmpty()}")
                    }
                }
            }
        }

    private fun executeJson(request: Request): JSONObject {
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google Drive API error (${resp.code}): ${text.take(280)}")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    private fun parseFileArray(arr: JSONArray?, accountId: String?): List<FileItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i -> parseSingleFile(arr.getJSONObject(i), accountId) }
    }

    private fun parseSingleFile(o: JSONObject, accountId: String?): FileItem {
        val id = o.getString("id")
        val name = o.optString("name", "Untitled")
        val mime = o.optString("mimeType", "application/octet-stream")
        val isDir = mime == FOLDER_MIME
        val owners = o.optJSONArray("owners")
        val ownerName = owners?.optJSONObject(0)?.optString("displayName")?.ifBlank {
            owners.optJSONObject(0)?.optString("emailAddress")
        }
        val parents = o.optJSONArray("parents")
        return FileItem(
            id = id,
            name = name,
            path = "gdrive://${accountId ?: "public"}/$id",
            isDirectory = isDir,
            sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
            lastModifiedMs = parseIsoTime(o.optString("modifiedTime")),
            mimeType = mime,
            source = FileSource.GDRIVE,
            isShared = o.optBoolean("shared", false),
            isStarred = o.optBoolean("starred", false),
            webViewLink = o.optString("webViewLink").ifBlank { null },
            ownerName = ownerName,
            md5Checksum = o.optString("md5Checksum").ifBlank { null },
            thumbnailLink = o.optString("thumbnailLink").ifBlank { null },
            parentId = parents?.optString(0),
            accountId = accountId,
            isOfflineCached = findCachedFile(id) != null
        )
    }

    private fun parseIsoTime(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }

    companion object {
        const val BASE_URL = "https://www.googleapis.com/drive/v3"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val SINGLE_FILE_FIELDS =
            "id,name,mimeType,size,modifiedTime,shared,starred,webViewLink,md5Checksum,thumbnailLink,parents,owners(displayName,emailAddress)"
        private const val FILE_LIST_FIELDS = "nextPageToken,files($SINGLE_FILE_FIELDS)"

        fun extractDriveFolderId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            if (!trimmed.contains("/") && trimmed.length >= 10) return trimmed
            val patterns = listOf(
                Regex("/folders/([a-zA-Z0-9_-]+)"),
                Regex("[?&]id=([a-zA-Z0-9_-]+)"),
                Regex("/d/([a-zA-Z0-9_-]+)")
            )
            for (p in patterns) {
                val match = p.find(trimmed)?.groupValues?.getOrNull(1)
                if (!match.isNullOrBlank()) return match
            }
            return null
        }

        /**
         * Parses entries from Google Drive's public `embeddedfolderview?id=<id>#list` HTML page,
         * allowing non-technical users to open and browse any public shared folder link with zero setup.
         */
        fun parseEmbeddedPublicFolderHtml(html: String, parentFolderId: String): List<FileItem> {
            val results = mutableListOf<FileItem>()
            val seenIds = mutableSetOf<String>()
            val entryPattern = Regex(
                """id="entry-([a-zA-Z0-9_-]+)".*?href="(https://drive\.google\.com/[^"]+)".*?<div class="flip-entry-title">([^<]+)</div>""",
                setOf(RegexOption.DOT_MATCHES_ALL)
            )
            entryPattern.findAll(html).forEach { match ->
                val id = match.groupValues[1]
                val href = match.groupValues[2]
                val rawTitle = match.groupValues[3]
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&#39;", "'")
                    .trim()
                if (id.isNotBlank() && seenIds.add(id)) {
                    val isDir = href.contains("/folders/")
                    results += FileItem(
                        id = id,
                        name = rawTitle.ifBlank { id },
                        path = "gdrive://public/$id",
                        isDirectory = isDir,
                        sizeBytes = 0L,
                        lastModifiedMs = 0L,
                        mimeType = if (isDir) FOLDER_MIME else Formatters.guessMimeType(rawTitle),
                        source = FileSource.GDRIVE,
                        isShared = true,
                        webViewLink = href,
                        parentId = parentFolderId
                    )
                }
            }
            return results.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }
}
