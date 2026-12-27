package com.shiftandchangemedia.filemi.data.share

import android.util.Base64
import com.shiftandchangemedia.filemi.model.WifiShareConfig
import com.shiftandchangemedia.filemi.model.WifiShareState
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Built-in multi-threaded HTTP/1.1 Wi-Fi Web Server for instant LAN folder sharing.
 * Provides a responsive web file browser, HTTP Range media streaming, on-the-fly folder ZIP
 * downloads, optional Basic Auth password protection, and optional browser file uploads.
 */
class WifiShareServer {
    private val running = AtomicBoolean(false)
    private val requestCounter = AtomicInteger(0)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val executor = Executors.newCachedThreadPool()
    private var activeConfig = WifiShareConfig()

    private val _state = MutableStateFlow(WifiShareState())
    val state: StateFlow<WifiShareState> = _state.asStateFlow()

    fun start(config: WifiShareConfig): Result<WifiShareState> = runCatching {
        stop()
        val rootDir = File(config.folderPath)
        require(rootDir.exists() && rootDir.isDirectory) { "Shared folder does not exist: ${config.folderPath}" }

        activeConfig = config
        requestCounter.set(0)
        val socket = ServerSocket(config.port)
        serverSocket = socket
        running.set(true)

        val ip = Formatters.getLocalIpAddress()
        val url = "http://$ip:${config.port}/"
        val newState = WifiShareState(
            isRunning = true,
            url = url,
            folderPath = rootDir.absolutePath,
            folderName = config.folderName.ifBlank { rootDir.name },
            port = config.port,
            readOnly = config.readOnly,
            passwordProtected = config.requirePassword && config.password.isNotBlank(),
            requestsServed = 0,
            error = null
        )
        _state.value = newState

        acceptThread = Thread {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    executor.execute { handleClient(client, rootDir, config) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }.apply {
            name = "FilemiWifiShareAccept"
            isDaemon = true
            start()
        }
        newState
    }.onFailure { err ->
        _state.value = _state.value.copy(isRunning = false, error = err.message)
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        _state.value = _state.value.copy(isRunning = false, url = "")
    }

    private fun handleClient(socket: Socket, rootDir: File, config: WifiShareConfig) {
        socket.use { client ->
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))

            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            // Optional HTTP Basic Auth
            if (config.requirePassword && config.password.isNotBlank()) {
                if (!checkBasicAuth(headers["authorization"], config.password)) {
                    sendAuthRequired(output)
                    return
                }
            }

            val count = requestCounter.incrementAndGet()
            _state.value = _state.value.copy(requestsServed = count)

            val queryIndex = rawTarget.indexOf('?')
            val encodedPath = if (queryIndex >= 0) rawTarget.substring(0, queryIndex) else rawTarget
            val queryString = if (queryIndex >= 0) rawTarget.substring(queryIndex + 1) else ""
            val decodedPath = URLDecoder.decode(encodedPath, "UTF-8").trimStart('/')

            // Resolve safely inside rootDir (prevent path traversal)
            val target = resolveSafely(rootDir, decodedPath)
            if (target == null) {
                sendText(output, 403, "Forbidden", "Access denied")
                return
            }

            when {
                method == "POST" && !config.readOnly && queryString.contains("upload=1") -> {
                    handleRawUpload(target, queryString, headers, input, output)
                }
                method == "GET" && queryString.contains("zip=1") && config.allowZipDownload && target.isDirectory -> {
                    streamFolderAsZip(target, output)
                }
                method == "GET" && target.isDirectory -> {
                    val html = renderDirectoryHtml(rootDir, target, decodedPath, config)
                    sendHtml(output, html)
                }
                method == "GET" && target.isFile -> {
                    val download = queryString.contains("dl=1")
                    serveFile(target, headers["range"], download, output)
                }
                else -> {
                    sendText(output, 404, "Not Found", "Item not found")
                }
            }
        }
    }

    private fun resolveSafely(rootDir: File, relativePath: String): File? {
        val canonicalRoot = rootDir.canonicalPath
        val resolved = if (relativePath.isBlank()) rootDir else File(rootDir, relativePath)
        val canonicalTarget = resolved.canonicalPath
        return if (canonicalTarget == canonicalRoot || canonicalTarget.startsWith(canonicalRoot + File.separator)) {
            resolved
        } else {
            null
        }
    }

    private fun checkBasicAuth(authHeader: String?, expectedPassword: String): Boolean {
        if (authHeader == null || !authHeader.startsWith("Basic ", ignoreCase = true)) return false
        return runCatching {
            val decoded = String(Base64.decode(authHeader.substring(6).trim(), Base64.DEFAULT), Charsets.UTF_8)
            val pass = decoded.substringAfter(':', "")
            pass == expectedPassword
        }.getOrDefault(false)
    }

    private fun handleRawUpload(
        dir: File,
        queryString: String,
        headers: Map<String, String>,
        input: BufferedInputStream,
        output: OutputStream
    ) {
        if (!dir.isDirectory) {
            sendText(output, 400, "Bad Request", "Target is not a folder")
            return
        }
        val fileName = queryString.split("&")
            .firstOrNull { it.startsWith("name=") }
            ?.substringAfter("name=")
            ?.let { URLDecoder.decode(it, "UTF-8") }
            ?.replace("/", "_")
            ?.replace("..", "_")
            .orEmpty()
            .ifBlank { "upload_${System.currentTimeMillis()}.bin" }

        val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
        if (contentLength <= 0L || contentLength > 500L * 1024 * 1024) {
            sendText(output, 413, "Payload Too Large", "Invalid upload size")
            return
        }
        val dest = File(dir, fileName)
        FileOutputStream(dest).use { fos ->
            val buf = ByteArray(32 * 1024)
            var remaining = contentLength
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (read <= 0) break
                fos.write(buf, 0, read)
                remaining -= read
            }
        }
        sendText(output, 200, "OK", "Uploaded $fileName")
    }

    private fun streamFolderAsZip(dir: File, output: OutputStream) {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(file: File, entryName: String) {
                if (file.name.startsWith(".")) return
                if (file.isDirectory) {
                    file.listFiles()?.forEach { add(it, "$entryName/${it.name}") }
                } else if (file.length() <= 100L * 1024 * 1024) {
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(file).use { it.copyTo(zos, 32 * 1024) }
                    zos.closeEntry()
                }
            }
            dir.listFiles()?.forEach { add(it, it.name) }
        }
        val bytes = baos.toByteArray()
        val zipName = "${dir.name.ifBlank { "folder" }}.zip"
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/zip\r\n")
            append("Content-Disposition: attachment; filename=\"$zipName\"\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun serveFile(file: File, rangeHeader: String?, forceDownload: Boolean, output: OutputStream) {
        val totalLen = file.length()
        val mime = Formatters.guessMimeType(file.name)
        var start = 0L
        var end = (totalLen - 1L).coerceAtLeast(0L)
        var partial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val rangeVal = rangeHeader.removePrefix("bytes=").substringBefore(",")
            val bounds = rangeVal.split("-")
            start = bounds.getOrNull(0)?.toLongOrNull() ?: 0L
            end = bounds.getOrNull(1)?.toLongOrNull() ?: (totalLen - 1L)
            if (start < 0L) start = 0L
            if (end >= totalLen) end = (totalLen - 1L).coerceAtLeast(0L)
            if (start <= end && totalLen > 0L) partial = true
        }

        val contentLength = if (totalLen == 0L) 0L else (end - start + 1L)
        val status = if (partial) "206 Partial Content" else "200 OK"
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            if (partial) append("Content-Range: bytes $start-$end/$totalLen\r\n")
            if (forceDownload) {
                val safeName = file.name.replace("\"", "_")
                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.UTF_8))

        if (contentLength > 0L) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(64 * 1024)
                var remaining = contentLength
                while (remaining > 0L) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val read = raf.read(buf, 0, toRead)
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    remaining -= read
                }
            }
        }
        output.flush()
    }

    private fun renderDirectoryHtml(
        rootDir: File,
        currentDir: File,
        relPath: String,
        config: WifiShareConfig
    ): String {
        val children = currentDir.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .orEmpty()

        val title = config.folderName.ifBlank { rootDir.name }
        val encodedRel = relPath.split("/").filter { it.isNotEmpty() }.joinToString("/") { encodeSeg(it) }
        val zipHref = if (encodedRel.isEmpty()) "/?zip=1" else "/$encodedRel?zip=1"
        val parentHref = if (relPath.isBlank()) null else {
            val parent = relPath.substringBeforeLast('/', "")
            if (parent.isEmpty()) "/" else "/" + parent.split("/").joinToString("/") { encodeSeg(it) }
        }

        val rows = buildString {
            if (parentHref != null) {
                append("""<a class="row" href="$parentHref"><span class="ico">⬆️</span><span class="name">.. (Parent Folder)</span><span class="meta">Folder</span></a>""")
            }
            for (child in children) {
                val childRel = if (encodedRel.isEmpty()) encodeSeg(child.name) else "$encodedRel/${encodeSeg(child.name)}"
                val escName = escapeHtml(child.name)
                if (child.isDirectory) {
                    val count = child.list()?.size ?: 0
                    append("""<a class="row" href="/$childRel"><span class="ico">📁</span><span class="name">$escName</span><span class="meta">$count items</span></a>""")
                } else {
                    val ico = when {
                        Formatters.guessMimeType(child.name).startsWith("image/") -> "🖼️"
                        Formatters.guessMimeType(child.name).startsWith("video/") -> "🎬"
                        Formatters.guessMimeType(child.name).startsWith("audio/") -> "🎵"
                        child.name.endsWith(".pdf", true) -> "📕"
                        Formatters.isArchive(child.name) -> "📦"
                        else -> "📄"
                    }
                    val size = Formatters.formatBytes(child.length())
                    append(
                        """<div class="row"><a class="main" href="/$childRel" target="_blank"><span class="ico">$ico</span><span class="name">$escName</span></a><span class="meta">$size</span><a class="dl" href="/$childRel?dl=1">Download</a></div>"""
                    )
                }
            }
            if (children.isEmpty()) {
                append("""<div class="empty">This folder is empty.</div>""")
            }
        }

        val uploadBlock = if (!config.readOnly) {
            val uploadEndpoint = if (encodedRel.isEmpty()) "/?upload=1" else "/$encodedRel?upload=1"
            """
            <div class="upload">
              <input type="file" id="upFile" />
              <button onclick="uploadFile('$uploadEndpoint')">Upload File</button>
              <span id="upStatus"></span>
            </div>
            <script>
            async function uploadFile(baseUrl){
              const input=document.getElementById('upFile');
              if(!input.files.length) return;
              const f=input.files[0];
              document.getElementById('upStatus').textContent='Uploading '+f.name+'...';
              const r=await fetch(baseUrl+'&name='+encodeURIComponent(f.name),{method:'POST',body:f});
              if(r.ok){location.reload();}else{document.getElementById('upStatus').textContent='Upload failed';}
            }
            </script>
            """.trimIndent()
        } else ""

        return """
            <!doctype html>
            <html lang="en">
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width,initial-scale=1"/>
            <title>Filemi Share — ${escapeHtml(title)}</title>
            <style>
              body{margin:0;font-family:system-ui,-apple-system,sans-serif;background:#0b1020;color:#e2e8f0}
              header{padding:20px 24px;background:#111936;border-bottom:1px solid #1e293b;display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px}
              h1{margin:0;font-size:20px;color:#fff} .sub{color:#94a3b8;font-size:13px;margin-top:4px}
              .btn{background:#4f46e5;color:#fff;text-decoration:none;padding:9px 14px;border-radius:10px;font-weight:600;font-size:13px}
              main{max-width:960px;margin:20px auto;padding:0 16px}
              .search{width:100%;box-sizing:border-box;padding:12px 14px;border-radius:12px;border:1px solid #334155;background:#111936;color:#fff;margin-bottom:14px;font-size:14px}
              .list{background:#111936;border:1px solid #1e293b;border-radius:14px;overflow:hidden}
              .row{display:flex;align-items:center;gap:12px;padding:12px 16px;border-bottom:1px solid #1e293b;color:inherit;text-decoration:none}
              .row:last-child{border-bottom:none} .row:hover{background:#182347}
              .main{display:flex;align-items:center;gap:12px;flex:1;color:inherit;text-decoration:none;min-width:0}
              .ico{font-size:20px} .name{flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:500}
              .meta{color:#94a3b8;font-size:12px;white-space:nowrap}
              .dl{color:#34d399;text-decoration:none;font-size:12px;font-weight:600;padding:5px 10px;border:1px solid #065f46;border-radius:8px}
              .empty{padding:36px;text-align:center;color:#94a3b8}
              .upload{margin-top:16px;padding:14px;background:#111936;border:1px solid #1e293b;border-radius:12px;display:flex;gap:10px;align-items:center;flex-wrap:wrap}
              .upload button{background:#10b981;border:none;color:#052e16;font-weight:700;padding:8px 14px;border-radius:8px;cursor:pointer}
            </style>
            </head>
            <body>
            <header>
              <div><h1>📂 Filemi Live Share — ${escapeHtml(title)}</h1><div class="sub">/${escapeHtml(relPath)}</div></div>
              ${if (config.allowZipDownload) """<a class="btn" href="$zipHref">⬇ Download Folder (.zip)</a>""" else ""}
            </header>
            <main>
              <input class="search" id="q" placeholder="Filter files in this folder…" oninput="filterRows()"/>
              <div class="list" id="rows">$rows</div>
              $uploadBlock
            </main>
            <script>
            function filterRows(){
              const q=document.getElementById('q').value.toLowerCase();
              document.querySelectorAll('#rows .row').forEach(r=>{
                r.style.display=r.textContent.toLowerCase().includes(q)?'flex':'none';
              });
            }
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun sendHtml(output: OutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun sendText(output: OutputStream, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $reason\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun sendAuthRequired(output: OutputStream) {
        val body = "Password required to access this Filemi shared folder.".toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Filemi Shared Folder\"\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
    }

    private fun encodeSeg(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
