package com.shiftandchangemedia.filemi.data.local

import android.content.Context
import com.shiftandchangemedia.filemi.model.TrashEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class TrashManager(private val context: Context) {

    private val trashDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, ".filemi_trash").apply { mkdirs() }

    private val manifestFile: File
        get() = File(trashDir, "manifest.json")

    suspend fun listEntries(): List<TrashEntry> = withContext(Dispatchers.IO) {
        loadManifest().filter { File(it.trashedPath).exists() }
            .sortedByDescending { it.deletedAtMs }
    }

    suspend fun moveToTrash(sourcePath: String): Result<TrashEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(sourcePath)
            require(src.exists()) { "File not found" }
            val id = UUID.randomUUID().toString()
            val size = computeSize(src)
            val trashedTarget = File(trashDir, "${id}_${src.name}")
            val moved = src.renameTo(trashedTarget)
            if (!moved) {
                src.copyRecursively(trashedTarget, overwrite = true)
                src.deleteRecursively()
            }
            val entry = TrashEntry(
                id = id,
                originalPath = src.absolutePath,
                originalName = src.name,
                trashedPath = trashedTarget.absolutePath,
                isDirectory = trashedTarget.isDirectory,
                sizeBytes = size,
                deletedAtMs = System.currentTimeMillis()
            )
            val updated = loadManifest() + entry
            saveManifest(updated)
            entry
        }
    }

    suspend fun restore(entry: TrashEntry): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val trashed = File(entry.trashedPath)
            require(trashed.exists()) { "Trashed item no longer exists" }
            val original = File(entry.originalPath)
            original.parentFile?.mkdirs()
            val target = if (!original.exists()) original else File(
                original.parentFile,
                "restored_${System.currentTimeMillis()}_${original.name}"
            )
            if (!trashed.renameTo(target)) {
                trashed.copyRecursively(target, overwrite = true)
                trashed.deleteRecursively()
            }
            saveManifest(loadManifest().filterNot { it.id == entry.id })
            target
        }
    }

    suspend fun deleteForever(entry: TrashEntry): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(entry.trashedPath).deleteRecursively()
            saveManifest(loadManifest().filterNot { it.id == entry.id })
        }
    }

    suspend fun emptyTrash(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val items = loadManifest()
            items.forEach { File(it.trashedPath).deleteRecursively() }
            saveManifest(emptyList())
            items.size
        }
    }

    private fun computeSize(file: File): Long {
        if (!file.isDirectory) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun loadManifest(): List<TrashEntry> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                TrashEntry(
                    id = o.getString("id"),
                    originalPath = o.getString("originalPath"),
                    originalName = o.getString("originalName"),
                    trashedPath = o.getString("trashedPath"),
                    isDirectory = o.getBoolean("isDirectory"),
                    sizeBytes = o.getLong("sizeBytes"),
                    deletedAtMs = o.getLong("deletedAtMs")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(entries: List<TrashEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("originalPath", e.originalPath)
                put("originalName", e.originalName)
                put("trashedPath", e.trashedPath)
                put("isDirectory", e.isDirectory)
                put("sizeBytes", e.sizeBytes)
                put("deletedAtMs", e.deletedAtMs)
            })
        }
        manifestFile.writeText(arr.toString())
    }
}
