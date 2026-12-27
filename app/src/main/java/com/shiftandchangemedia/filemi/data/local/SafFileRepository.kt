package com.shiftandchangemedia.filemi.data.local

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.model.FileSource
import com.shiftandchangemedia.filemi.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class SafFileRepository(private val context: Context) {

    suspend fun listTree(treeUriString: String): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(treeUriString)
            val root = DocumentFile.fromTreeUri(context, uri)
                ?: DocumentFile.fromSingleUri(context, uri)
                ?: throw IllegalStateException("Cannot access document tree")
            root.listFiles().map { doc ->
                val name = doc.name ?: "Unnamed"
                FileItem(
                    id = doc.uri.toString(),
                    name = name,
                    path = doc.uri.toString(),
                    isDirectory = doc.isDirectory,
                    sizeBytes = if (doc.isDirectory) 0L else doc.length(),
                    lastModifiedMs = doc.lastModified(),
                    mimeType = doc.type ?: Formatters.guessMimeType(name, doc.isDirectory),
                    source = FileSource.SAF,
                    childCount = if (doc.isDirectory) doc.listFiles().size else null
                )
            }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun createFolder(parentUriString: String, name: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val parent = DocumentFile.fromTreeUri(context, Uri.parse(parentUriString))
                ?: throw IllegalStateException("Parent SAF folder unavailable")
            parent.createDirectory(name) ?: throw IllegalStateException("Could not create folder $name")
            Unit
        }
    }

    suspend fun deleteDocument(docUriString: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, Uri.parse(docUriString))
                ?: DocumentFile.fromTreeUri(context, Uri.parse(docUriString))
                ?: throw IllegalStateException("Document not found")
            if (!doc.delete()) throw IllegalStateException("Delete failed")
        }
    }

    suspend fun copyToLocalCache(docUriString: String, fileName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "saf_cache").apply { mkdirs() }
            val target = File(cacheDir, fileName)
            context.contentResolver.openInputStream(Uri.parse(docUriString))?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Unable to open SAF stream")
            target
        }
    }
}
