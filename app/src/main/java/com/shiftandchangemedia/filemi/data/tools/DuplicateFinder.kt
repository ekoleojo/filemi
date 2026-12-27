package com.shiftandchangemedia.filemi.data.tools

import com.shiftandchangemedia.filemi.data.local.LocalFileRepository.Companion.toFileItem
import com.shiftandchangemedia.filemi.model.DuplicateGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

class DuplicateFinder {

    suspend fun findDuplicates(
        rootPath: String,
        minSizeBytes: Long = 1024L,
        onProgress: ((Int) -> Unit)? = null
    ): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        if (!root.exists()) return@withContext emptyList()

        // Pass 1: Group files by exact byte length (eliminates unique-sized files immediately)
        val bySize = HashMap<Long, MutableList<File>>()
        val stack = ArrayDeque<File>()
        stack.add(root)
        var scanned = 0
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name.startsWith(".") || child.name == "Android") continue
                if (child.isDirectory) {
                    if (child.canRead()) stack.addLast(child)
                } else {
                    val len = child.length()
                    if (len >= minSizeBytes) {
                        bySize.getOrPut(len) { mutableListOf() }.add(child)
                    }
                    scanned++
                    if (scanned % 200 == 0) onProgress?.invoke(scanned)
                }
            }
        }

        // Pass 2: Compute SHA-256 only for size-collision candidates
        val groups = mutableListOf<DuplicateGroup>()
        bySize.forEach { (size, candidates) ->
            if (candidates.size < 2) return@forEach
            val byHash = HashMap<String, MutableList<File>>()
            candidates.forEach { file ->
                val hash = runCatching { sha256(file) }.getOrNull() ?: return@forEach
                byHash.getOrPut(hash) { mutableListOf() }.add(file)
            }
            byHash.forEach { (hash, matches) ->
                if (matches.size >= 2) {
                    groups += DuplicateGroup(
                        sha256 = hash,
                        sizeBytes = size,
                        files = matches.sortedBy { it.lastModified() }.map { it.toFileItem() }
                    )
                }
            }
        }
        groups.sortedByDescending { it.reclaimableBytes }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            var read: Int
            while (fis.read(buffer).also { read = it } > 0) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
