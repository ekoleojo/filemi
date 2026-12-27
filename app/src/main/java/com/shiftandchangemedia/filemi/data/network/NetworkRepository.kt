package com.shiftandchangemedia.filemi.data.network

import android.util.Base64
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.model.FileSource
import com.shiftandchangemedia.filemi.model.NetworkConnection
import com.shiftandchangemedia.filemi.model.NetworkProtocol
import com.shiftandchangemedia.filemi.util.Formatters
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.net.URLDecoder
import java.util.Properties

/**
 * Unified network storage repository supporting SMB2/SMB3 LAN shares, SFTP, FTP, FTPS, and WebDAV.
 */
class NetworkRepository(private val http: OkHttpClient) {

    suspend fun listDirectory(conn: NetworkConnection, remotePath: String): Result<List<FileItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (conn.protocol) {
                    NetworkProtocol.SMB -> listSmb(conn, remotePath)
                    NetworkProtocol.SFTP -> listSftp(conn, remotePath)
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> listFtp(conn, remotePath)
                    NetworkProtocol.WEBDAV -> listWebDav(conn, remotePath)
                }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            }
        }

    suspend fun downloadFile(conn: NetworkConnection, remotePath: String, targetFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                targetFile.parentFile?.mkdirs()
                when (conn.protocol) {
                    NetworkProtocol.SMB -> downloadSmb(conn, remotePath, targetFile)
                    NetworkProtocol.SFTP -> downloadSftp(conn, remotePath, targetFile)
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> downloadFtp(conn, remotePath, targetFile)
                    NetworkProtocol.WEBDAV -> downloadWebDav(conn, remotePath, targetFile)
                }
                targetFile
            }
        }

    suspend fun uploadFile(conn: NetworkConnection, remoteDirPath: String, localFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (conn.protocol) {
                    NetworkProtocol.SMB -> uploadSmb(conn, remoteDirPath, localFile)
                    NetworkProtocol.SFTP -> uploadSftp(conn, remoteDirPath, localFile)
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> uploadFtp(conn, remoteDirPath, localFile)
                    NetworkProtocol.WEBDAV -> uploadWebDav(conn, remoteDirPath, localFile)
                }
            }
        }

    suspend fun createFolder(conn: NetworkConnection, remoteDirPath: String, folderName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (conn.protocol) {
                    NetworkProtocol.SMB -> {
                        val url = buildSmbUrl(conn, joinPath(remoteDirPath, folderName), trailingSlash = true)
                        SmbFile(url, smbContext(conn)).mkdir()
                    }
                    NetworkProtocol.SFTP -> withSftp(conn) { ch ->
                        ch.mkdir(joinUnixPath(remoteDirPath, folderName))
                    }
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(conn) { client ->
                        if (!client.makeDirectory(joinUnixPath(remoteDirPath, folderName))) {
                            throw IllegalStateException("FTP mkdir failed")
                        }
                    }
                    NetworkProtocol.WEBDAV -> {
                        val url = buildWebDavUrl(conn, joinPath(remoteDirPath, folderName))
                        val req = Request.Builder()
                            .url(url)
                            .method("MKCOL", null)
                            .applyWebDavAuth(conn)
                            .build()
                        http.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("WebDAV MKCOL failed (${resp.code})")
                        }
                    }
                }
            }
        }

    suspend fun deleteItem(conn: NetworkConnection, remotePath: String, isDirectory: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (conn.protocol) {
                    NetworkProtocol.SMB -> {
                        val url = buildSmbUrl(conn, remotePath, trailingSlash = isDirectory)
                        SmbFile(url, smbContext(conn)).delete()
                    }
                    NetworkProtocol.SFTP -> withSftp(conn) { ch ->
                        if (isDirectory) ch.rmdir(remotePath) else ch.rm(remotePath)
                    }
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtp(conn) { client ->
                        val ok = if (isDirectory) client.removeDirectory(remotePath) else client.deleteFile(remotePath)
                        if (!ok) throw IllegalStateException("FTP delete failed")
                    }
                    NetworkProtocol.WEBDAV -> {
                        val url = buildWebDavUrl(conn, remotePath)
                        val req = Request.Builder().url(url).delete().applyWebDavAuth(conn).build()
                        http.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("WebDAV DELETE failed (${resp.code})")
                        }
                    }
                }
            }
        }

    // --- SMB2/3 (jcifs-ng) ---
    private fun smbContext(conn: NetworkConnection): CIFSContext {
        val props = Properties().apply {
            setProperty("jcifs.smb.client.minVersion", "SMB202")
            setProperty("jcifs.smb.client.maxVersion", "SMB311")
            setProperty("jcifs.smb.client.responseTimeout", "15000")
            setProperty("jcifs.smb.client.connTimeout", "10000")
        }
        val base = BaseContext(PropertyConfiguration(props))
        return if (conn.username.isBlank()) {
            base.withGuestCrendentials()
        } else {
            base.withCredentials(NtlmPasswordAuthenticator(conn.domain, conn.username, conn.password))
        }
    }

    private fun buildSmbUrl(conn: NetworkConnection, relPath: String, trailingSlash: Boolean): String {
        val share = conn.shareOrBasePath.trim('/')
        val cleanRel = relPath.trim('/')
        val pathPart = listOf(share, cleanRel).filter { it.isNotEmpty() }.joinToString("/")
        val portPart = if (conn.port != 445 && conn.port > 0) ":${conn.port}" else ""
        val suffix = if (trailingSlash && !pathPart.endsWith("/")) "/" else ""
        return "smb://${conn.host}$portPart/$pathPart$suffix".replace("//", "/").replace("smb:/", "smb://")
    }

    private fun listSmb(conn: NetworkConnection, remotePath: String): List<FileItem> {
        val url = buildSmbUrl(conn, remotePath, trailingSlash = true)
        val dir = SmbFile(url, smbContext(conn))
        val children = dir.listFiles().orEmpty()
        return children.mapNotNull { f ->
            val rawName = f.name.trimEnd('/')
            if (rawName.isBlank() || rawName == "." || rawName == "..") return@mapNotNull null
            val isDir = f.isDirectory
            val itemRel = joinPath(remotePath, rawName)
            FileItem(
                id = "${conn.id}:$itemRel",
                name = rawName,
                path = itemRel,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else f.length(),
                lastModifiedMs = f.lastModified(),
                mimeType = Formatters.guessMimeType(rawName, isDir),
                source = FileSource.SMB,
                networkConnectionId = conn.id
            )
        }
    }

    private fun downloadSmb(conn: NetworkConnection, remotePath: String, target: File) {
        val smb = SmbFile(buildSmbUrl(conn, remotePath, trailingSlash = false), smbContext(conn))
        smb.inputStream.use { input -> FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) } }
    }

    private fun uploadSmb(conn: NetworkConnection, remoteDir: String, localFile: File) {
        val smb = SmbFile(buildSmbUrl(conn, joinPath(remoteDir, localFile.name), trailingSlash = false), smbContext(conn))
        FileInputStream(localFile).use { input -> smb.outputStream.use { output -> input.copyTo(output, 64 * 1024) } }
    }

    // --- SFTP (JSch) ---
    private fun <T> withSftp(conn: NetworkConnection, block: (ChannelSftp) -> T): T {
        val jsch = JSch()
        val session = jsch.getSession(conn.username, conn.host, conn.port.takeIf { it > 0 } ?: 22)
        session.setPassword(conn.password)
        session.setConfig("StrictHostKeyChecking", "no")
        session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(12_000)
        return try {
            block(channel)
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listSftp(conn: NetworkConnection, remotePath: String): List<FileItem> = withSftp(conn) { ch ->
        val path = remotePath.ifBlank { conn.shareOrBasePath.ifBlank { "/" } }
        @Suppress("UNCHECKED_CAST")
        val entries = ch.ls(path) as java.util.Vector<ChannelSftp.LsEntry>
        entries.mapNotNull { entry ->
            val name = entry.filename
            if (name == "." || name == "..") return@mapNotNull null
            val isDir = entry.attrs.isDir
            val fullPath = joinUnixPath(path, name)
            FileItem(
                id = "${conn.id}:$fullPath",
                name = name,
                path = fullPath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else entry.attrs.size,
                lastModifiedMs = entry.attrs.mTime.toLong() * 1000L,
                mimeType = Formatters.guessMimeType(name, isDir),
                source = FileSource.SFTP,
                networkConnectionId = conn.id
            )
        }
    }

    private fun downloadSftp(conn: NetworkConnection, remotePath: String, target: File) = withSftp(conn) { ch ->
        FileOutputStream(target).use { fos -> ch.get(remotePath, fos) }
    }

    private fun uploadSftp(conn: NetworkConnection, remoteDir: String, localFile: File) = withSftp(conn) { ch ->
        FileInputStream(localFile).use { fis -> ch.put(fis, joinUnixPath(remoteDir, localFile.name)) }
    }

    // --- FTP / FTPS (Apache Commons Net) ---
    private fun <T> withFtp(conn: NetworkConnection, block: (FTPClient) -> T): T {
        val client = if (conn.protocol == NetworkProtocol.FTPS) FTPSClient(false) else FTPClient()
        client.connectTimeout = 12_000
        client.defaultTimeout = 15_000
        client.connect(conn.host, conn.port.takeIf { it > 0 } ?: conn.protocol.defaultPort)
        val user = conn.username.ifBlank { "anonymous" }
        val pass = conn.password.ifBlank { "filemi@local" }
        if (!client.login(user, pass)) {
            client.disconnect()
            throw IllegalStateException("FTP login failed for $user")
        }
        client.enterLocalPassiveMode()
        client.setFileType(FTP.BINARY_FILE_TYPE)
        return try {
            block(client)
        } finally {
            runCatching { client.logout() }
            runCatching { client.disconnect() }
        }
    }

    private fun listFtp(conn: NetworkConnection, remotePath: String): List<FileItem> = withFtp(conn) { client ->
        val path = remotePath.ifBlank { conn.shareOrBasePath.ifBlank { "/" } }
        client.listFiles(path).mapNotNull { f ->
            val name = f.name ?: return@mapNotNull null
            if (name == "." || name == "..") return@mapNotNull null
            val fullPath = joinUnixPath(path, name)
            FileItem(
                id = "${conn.id}:$fullPath",
                name = name,
                path = fullPath,
                isDirectory = f.isDirectory,
                sizeBytes = if (f.isDirectory) 0L else f.size,
                lastModifiedMs = f.timestamp?.timeInMillis ?: 0L,
                mimeType = Formatters.guessMimeType(name, f.isDirectory),
                source = FileSource.FTP,
                networkConnectionId = conn.id
            )
        }
    }

    private fun downloadFtp(conn: NetworkConnection, remotePath: String, target: File) = withFtp(conn) { client ->
        FileOutputStream(target).use { fos ->
            if (!client.retrieveFile(remotePath, fos)) throw IllegalStateException("FTP download failed")
        }
    }

    private fun uploadFtp(conn: NetworkConnection, remoteDir: String, localFile: File) = withFtp(conn) { client ->
        FileInputStream(localFile).use { fis ->
            if (!client.storeFile(joinUnixPath(remoteDir, localFile.name), fis)) {
                throw IllegalStateException("FTP upload failed")
            }
        }
    }

    // --- WebDAV (OkHttp PROPFIND / GET / PUT) ---
    private fun buildWebDavUrl(conn: NetworkConnection, relPath: String): String {
        val scheme = if (conn.useHttps) "https" else "http"
        val hostClean = conn.host.removePrefix("http://").removePrefix("https://").trimEnd('/')
        val portSuffix = if ((conn.useHttps && conn.port == 443) || (!conn.useHttps && conn.port == 80) || conn.port <= 0) {
            ""
        } else {
            ":${conn.port}"
        }
        val base = conn.shareOrBasePath.trim('/')
        val cleanRel = relPath.trim('/')
        val joined = listOf(base, cleanRel).filter { it.isNotEmpty() }.joinToString("/")
        return if (joined.isEmpty()) "$scheme://$hostClean$portSuffix/" else "$scheme://$hostClean$portSuffix/$joined"
    }

    private fun Request.Builder.applyWebDavAuth(conn: NetworkConnection): Request.Builder {
        if (conn.username.isNotBlank()) {
            val token = Base64.encodeToString("${conn.username}:${conn.password}".toByteArray(), Base64.NO_WRAP)
            header("Authorization", "Basic $token")
        }
        return this
    }

    private fun listWebDav(conn: NetworkConnection, remotePath: String): List<FileItem> {
        val url = buildWebDavUrl(conn, remotePath).let { if (it.endsWith("/")) it else "$it/" }
        val propfindBody = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:allprop/></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody)
            .header("Depth", "1")
            .applyWebDavAuth(conn)
            .build()
        val xml = http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful && resp.code != 207) {
                throw IllegalStateException("WebDAV PROPFIND failed (${resp.code})")
            }
            text
        }
        return parseWebDavPropfind(xml, conn, remotePath)
    }

    private fun parseWebDavPropfind(xml: String, conn: NetworkConnection, currentPath: String): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser().apply { setInput(StringReader(xml)) }

        var inResponse = false
        var href = ""
        var isDir = false
        var size = 0L
        var tag = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.lowercase()
                    if (tag == "response") {
                        inResponse = true; href = ""; isDir = false; size = 0L
                    } else if (inResponse && tag == "collection") {
                        isDir = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val txt = parser.text.trim()
                        if (txt.isNotEmpty()) {
                            when (tag) {
                                "href" -> href = txt
                                "getcontentlength" -> size = txt.toLongOrNull() ?: 0L
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("response", ignoreCase = true) && inResponse) {
                        inResponse = false
                        val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
                        val trimmed = decodedHref.trimEnd('/')
                        val name = trimmed.substringAfterLast('/')
                        val curTrim = currentPath.trim('/')
                        val baseTrim = conn.shareOrBasePath.trim('/')
                        val isSelf = trimmed.endsWith(curTrim) && (curTrim.isNotEmpty() || trimmed.endsWith(baseTrim) || name.isEmpty())
                        if (name.isNotEmpty() && !isSelf) {
                            val rel = joinPath(currentPath, name)
                            items += FileItem(
                                id = "${conn.id}:$rel",
                                name = name,
                                path = rel,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else size,
                                lastModifiedMs = 0L,
                                mimeType = Formatters.guessMimeType(name, isDir),
                                source = FileSource.WEBDAV,
                                networkConnectionId = conn.id
                            )
                        }
                    }
                    tag = ""
                }
            }
            event = parser.next()
        }
        return items
    }

    private fun downloadWebDav(conn: NetworkConnection, remotePath: String, target: File) {
        val req = Request.Builder().url(buildWebDavUrl(conn, remotePath)).applyWebDavAuth(conn).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("WebDAV download failed (${resp.code})")
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
            }
        }
    }

    private fun uploadWebDav(conn: NetworkConnection, remoteDir: String, localFile: File) {
        val url = buildWebDavUrl(conn, joinPath(remoteDir, localFile.name))
        val mime = Formatters.guessMimeType(localFile.name).toMediaType()
        val req = Request.Builder().url(url).put(localFile.asRequestBody(mime)).applyWebDavAuth(conn).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("WebDAV upload failed (${resp.code})")
        }
    }

    private fun joinPath(base: String, child: String): String {
        val cleanBase = base.trim('/')
        val cleanChild = child.trim('/')
        return if (cleanBase.isEmpty()) cleanChild else "$cleanBase/$cleanChild"
    }

    private fun joinUnixPath(base: String, child: String): String {
        val cleanBase = base.trimEnd('/')
        val cleanChild = child.trimStart('/')
        return if (cleanBase.isEmpty()) "/$cleanChild" else "$cleanBase/$cleanChild"
    }
}
