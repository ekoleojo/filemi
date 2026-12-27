package com.shiftandchangemedia.filemi.data.tools

import com.shiftandchangemedia.filemi.data.local.LocalFileRepository.Companion.toFileItem
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.PriorityQueue

class StorageAnalyzer {

    suspend fun analyze(rootPath: String): StorageAnalysisResult = withContext(Dispatchers.IO) {
        val root = File(rootPath)
        val counts = MediaCategory.entries.associateWith { 0 }.toMutableMap()
        val sizes = MediaCategory.entries.associateWith { 0L }.toMutableMap()
        val largestHeap = PriorityQueue<FileItem>(compareBy { it.sizeBytes })
        val emptyFolders = mutableListOf<FileItem>()

        var totalBytes = 0L
        var totalFiles = 0

        if (root.exists()) {
            val stack = ArrayDeque<File>()
            stack.add(root)
            while (stack.isNotEmpty()) {
                val dir = stack.removeLast()
                val children = dir.listFiles() ?: continue
                if (children.isEmpty() && dir.absolutePath != root.absolutePath && !dir.name.startsWith(".")) {
                    if (emptyFolders.size < 100) {
                        emptyFolders += dir.toFileItem()
                    }
                    continue
                }
                for (child in children) {
                    if (child.name == ".filemi_trash") continue
                    if (child.isDirectory) {
                        if (child.canRead() && child.name != "Android") {
                            stack.addLast(child)
                        }
                    } else {
                        val len = child.length()
                        val mime = Formatters.guessMimeType(child.name)
                        val cat = Formatters.categorize(child.name, mime)
                        counts[cat] = (counts[cat] ?: 0) + 1
                        sizes[cat] = (sizes[cat] ?: 0L) + len
                        totalBytes += len
                        totalFiles++

                        if (len > 0L) {
                            if (largestHeap.size < 30) {
                                largestHeap.add(child.toFileItem())
                            } else if (len > (largestHeap.peek()?.sizeBytes ?: 0L)) {
                                largestHeap.poll()
                                largestHeap.add(child.toFileItem())
                            }
                        }
                    }
                }
            }
        }

        val categories = MediaCategory.entries.map { cat ->
            StorageCategoryStat(
                category = cat,
                fileCount = counts[cat] ?: 0,
                totalBytes = sizes[cat] ?: 0L
            )
        }.sortedByDescending { it.totalBytes }

        StorageAnalysisResult(
            scannedAtMs = System.currentTimeMillis(),
            totalScannedBytes = totalBytes,
            totalFileCount = totalFiles,
            categories = categories,
            largestFiles = largestHeap.toList().sortedByDescending { it.sizeBytes },
            emptyFolders = emptyFolders
        )
    }
}
