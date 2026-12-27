package com.shiftandchangemedia.filemi.data.local

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class LocalFileRepository(private val context: Context) {

    fun primaryStoragePath(): String = Environment.getExternalStorageDirectory().absolutePath

    /** Most recently modified files under [rootPath] (bounded breadth-first scan). */
    suspend fun recentFiles(rootPath: String, limit: Int = 20, maxVisited: Int = 6000): List<FileItem> =
        withContext(Dispatchers.IO) {
            val queue = ArrayDeque<File>()
            queue.add(File(rootPath))
            val found = ArrayList<File>()
            var visited = 0
            while (queue.isNotEmpty() && visited < maxVisited) {
                val dir = queue.removeFirst()
                val children = dir.listFiles() ?: continue
                for (c in children) {
                    visited++
                    if (c.name.startsWith(".")) continue
                    if (c.isDirectory) {
                        if (c.name != "Android") queue.add(c)
                    } else found.add(c)
                }
            }
            found.sortedByDescending { it.lastModified() }.take(limit).map { it.toFileItem() }
        }

    fun getStorageRoots(): List<StorageRoot> {
        val roots = mutableListOf<StorageRoot>()
        val primary = Environment.getExternalStorageDirectory()
        roots += buildRoot("primary", "Internal Storage", primary, isRemovable = false)

        // Detect external SD cards and USB OTG drives via StorageManager / externalFilesDirs
        val seenPaths = mutableSetOf(primary.absolutePath)
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && storageManager != null) {
            storageManager.storageVolumes.forEach { volume ->
                val dir = volume.directory
                if (dir != null && dir.exists() && seenPaths.add(dir.absolutePath)) {
                    val label = volume.getDescription(context).ifBlank {
                        if (volume.isRemovable) "External Storage / USB" else "Storage"
                    }
                    roots += buildRoot(
                        id = "vol_${dir.name}",
                        label = label,
                        dir = dir,
                        isRemovable = volume.isRemovable
                    )
                }
            }
        } else {
            context.getExternalFilesDirs(null).forEach { extDir ->
                if (extDir != null) {
                    val rootPath = extDir.absolutePath.substringBefore("/Android/")
                    val dir = File(rootPath)
                    if (dir.exists() && seenPaths.add(dir.absolutePath)) {
                        roots += buildRoot("ext_${dir.name}", "SD / USB (${dir.name})", dir, isRemovable = true)
                    }
                }
            }
        }

        // App-private sandbox root always available even before All-Files permission is granted
        val appDir = context.getExternalFilesDir(null) ?: context.filesDir
        if (seenPaths.add(appDir.absolutePath)) {
            roots += buildRoot("app_sandbox", "Filemi Workspace", appDir, isRemovable = false)
        }
        return roots
    }

    private fun buildRoot(id: String, label: String, dir: File, isRemovable: Boolean): StorageRoot {
        return try {
            val stat = StatFs(dir.absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            StorageRoot(
                id = id,
                label = label,
                path = dir.absolutePath,
                source = FileSource.LOCAL,
                totalBytes = total,
                usedBytes = (total - free).coerceAtLeast(0L),
                isRemovable = isRemovable
            )
        } catch (_: Exception) {
            StorageRoot(id = id, label = label, path = dir.absolutePath, source = FileSource.LOCAL, isRemovable = isRemovable)
        }
    }

    suspend fun listDirectory(
        path: String,
        showHidden: Boolean = false,
        sortField: SortField = SortField.NAME,
        sortDirection: SortDirection = SortDirection.ASC,
        query: String = ""
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(path)
            if (!dir.exists()) throw IllegalStateException("Folder does not exist: $path")
            if (!dir.canRead()) throw SecurityException("Permission required to read $path. Grant All Files Access in Settings.")
            val children = dir.listFiles()?.toList().orEmpty()
            val filtered = children.filter { file ->
                (showHidden || !file.name.startsWith(".")) &&
                    (query.isBlank() || file.name.contains(query, ignoreCase = true))
            }.map { it.toFileItem() }
            sortItems(filtered, sortField, sortDirection)
        }
    }

    suspend fun searchRecursive(
        rootPath: String,
        query: String,
        showHidden: Boolean = false,
        maxResults: Int = 250
    ): List<FileItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val results = mutableListOf<FileItem>()
        val root = File(rootPath)
        if (!root.exists()) return@withContext emptyList()

        val queue = ArrayDeque<File>()
        queue.add(root)
        while (queue.isNotEmpty() && results.size < maxResults) {
            val current = queue.removeFirst()
            val list = current.listFiles() ?: continue
            for (child in list) {
                if (!showHidden && child.name.startsWith(".")) continue
                if (child.name.contains(query, ignoreCase = true)) {
                    results += child.toFileItem()
                    if (results.size >= maxResults) break
                }
                if (child.isDirectory && child.canRead()) {
                    queue.addLast(child)
                }
            }
        }
        results
    }

    suspend fun listByCategory(rootPath: String, category: MediaCategory, maxResults: Int = 500): List<FileItem> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<FileItem>()
            val root = File(rootPath)
            if (!root.exists()) return@withContext emptyList()
            val queue = ArrayDeque<File>()
            queue.add(root)
            while (queue.isNotEmpty() && results.size < maxResults) {
                val current = queue.removeFirst()
                val children = current.listFiles() ?: continue
                for (child in children) {
                    if (child.name.startsWith(".") || child.name == "Android") continue
                    if (child.isDirectory) {
                        if (child.canRead()) queue.addLast(child)
                    } else {
                        val mime = Formatters.guessMimeType(child.name)
                        if (Formatters.categorize(child.name, mime) == category) {
                            results += child.toFileItem()
                            if (results.size >= maxResults) break
                        }
                    }
                }
            }
            results.sortedByDescending { it.lastModifiedMs }
        }

    suspend fun createFolder(parentPath: String, folderName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = folderName.trim()
            require(clean.isNotEmpty() && !clean.contains("/")) { "Invalid folder name" }
            val target = File(parentPath, clean)
            if (target.exists()) throw IllegalStateException("Already exists: $clean")
            if (!target.mkdirs()) throw IllegalStateException("Failed to create folder $clean")
            target
        }
    }

    suspend fun createFile(parentPath: String, fileName: String, initialContent: String = ""): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = fileName.trim()
                require(clean.isNotEmpty() && !clean.contains("/")) { "Invalid file name" }
                val target = File(parentPath, clean)
                if (target.exists()) throw IllegalStateException("Already exists: $clean")
                target.writeText(initialContent)
                target
            }
        }

    suspend fun rename(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = newName.trim()
            require(clean.isNotEmpty() && !clean.contains("/")) { "Invalid name" }
            val source = File(path)
            val target = File(source.parentFile, clean)
            if (target.exists()) throw IllegalStateException("Target already exists: $clean")
            if (!source.renameTo(target)) throw IllegalStateException("Rename failed")
            target
        }
    }

    suspend fun copyItem(sourcePath: String, targetDirPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(sourcePath)
            val targetDir = File(targetDirPath)
            require(src.exists()) { "Source not found" }
            require(targetDir.isDirectory) { "Destination must be a folder" }
            if (src.isDirectory && targetDir.canonicalPath.startsWith(src.canonicalPath)) {
                throw IllegalArgumentException("Cannot copy a folder into itself")
            }
            val dest = uniqueTarget(targetDir, src.name)
            copyRecursive(src, dest)
            dest
        }
    }

    suspend fun moveItem(sourcePath: String, targetDirPath: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(sourcePath)
            val targetDir = File(targetDirPath)
            require(src.exists()) { "Source not found" }
            require(targetDir.isDirectory) { "Destination must be a folder" }
            if (src.isDirectory && targetDir.canonicalPath.startsWith(src.canonicalPath)) {
                throw IllegalArgumentException("Cannot move a folder into itself")
            }
            val dest = uniqueTarget(targetDir, src.name)
            if (src.renameTo(dest)) {
                dest
            } else {
                copyRecursive(src, dest)
                src.deleteRecursively()
                dest
            }
        }
    }

    suspend fun deletePermanently(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (file.exists() && !file.deleteRecursively()) {
                throw IllegalStateException("Failed to delete ${file.name}")
            }
        }
    }

    suspend fun readText(path: String, maxBytes: Long = 2L * 1024 * 1024): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            require(file.exists() && file.isFile) { "File not found" }
            if (file.length() > maxBytes) {
                throw IllegalStateException("File exceeds ${Formatters.formatBytes(maxBytes)} editor limit")
            }
            file.readText(Charsets.UTF_8)
        }
    }

    suspend fun writeText(path: String, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(path).writeText(content, Charsets.UTF_8)
        }
    }

    private fun copyRecursive(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name))
            }
        } else {
            dst.parentFile?.mkdirs()
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            dst.setLastModified(src.lastModified())
        }
    }

    private fun uniqueTarget(dir: File, originalName: String): File {
        var candidate = File(dir, originalName)
        if (!candidate.exists()) return candidate
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun buildBreadcrumbs(path: String): List<BreadcrumbSegment> {
        val primary = primaryStoragePath()
        if (path == primary || path.startsWith("$primary/")) {
            val segments = mutableListOf(BreadcrumbSegment("Internal", primary))
            val relative = path.removePrefix(primary).trim('/')
            if (relative.isNotEmpty()) {
                var acc = primary
                relative.split('/').forEach { part ->
                    acc = "$acc/$part"
                    segments += BreadcrumbSegment(part, acc)
                }
            }
            return segments
        }
        val segments = mutableListOf(BreadcrumbSegment("/", "/"))
        var acc = ""
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { part ->
            acc = "$acc/$part"
            segments += BreadcrumbSegment(part, acc)
        }
        return segments
    }

    companion object {
        fun File.toFileItem(): FileItem {
            val isDir = isDirectory
            val count = if (isDir) list()?.size else null
            return FileItem(
                id = absolutePath,
                name = name.ifBlank { absolutePath },
                path = absolutePath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else length(),
                lastModifiedMs = lastModified(),
                mimeType = Formatters.guessMimeType(name, isDir),
                source = FileSource.LOCAL,
                childCount = count,
                isHidden = name.startsWith(".")
            )
        }

        fun sortItems(items: List<FileItem>, field: SortField, direction: SortDirection): List<FileItem> {
            val comparator = when (field) {
                SortField.NAME -> compareBy<FileItem> { it.name.lowercase() }
                SortField.SIZE -> compareBy<FileItem> { it.sizeBytes }.thenBy { it.name.lowercase() }
                SortField.DATE -> compareBy<FileItem> { it.lastModifiedMs }.thenBy { it.name.lowercase() }
                SortField.TYPE -> compareBy<FileItem> { it.extension }.thenBy { it.name.lowercase() }
            }
            val directed = if (direction == SortDirection.ASC) comparator else comparator.reversed()
            return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(directed))
        }
    }
}
