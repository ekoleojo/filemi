package com.shiftandchangemedia.filemi.data.tools

import com.shiftandchangemedia.filemi.model.ArchiveEntryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class ArchiveManager {

    suspend fun listEntries(archivePath: String): Result<List<ArchiveEntryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(archivePath)
            require(file.exists()) { "Archive not found" }
            val lower = file.name.lowercase(Locale.US)
            when {
                lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".apk") -> listZip(file)
                lower.endsWith(".7z") -> listSevenZ(file)
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> listTar(file, gzipped = true)
                lower.endsWith(".tar") -> listTar(file, gzipped = false)
                else -> throw UnsupportedOperationException("Unsupported archive format: ${file.name}")
            }
        }
    }

    suspend fun extractArchive(archivePath: String, destinationDirPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val archive = File(archivePath)
                val destDir = File(destinationDirPath).apply { mkdirs() }
                val lower = archive.name.lowercase(Locale.US)
                when {
                    lower.endsWith(".zip") || lower.endsWith(".jar") -> extractZip(archive, destDir)
                    lower.endsWith(".7z") -> extractSevenZ(archive, destDir)
                    lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> extractTar(archive, destDir, gzipped = true)
                    lower.endsWith(".tar") -> extractTar(archive, destDir, gzipped = false)
                    lower.endsWith(".gz") -> extractSingleGzip(archive, destDir)
                    else -> throw UnsupportedOperationException("Unsupported archive format: ${archive.name}")
                }
                destDir
            }
        }

    suspend fun compressToZip(sourcePaths: List<String>, outputZipPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourcePaths.isNotEmpty()) { "Select at least one file or folder" }
                val outFile = File(outputZipPath)
                outFile.parentFile?.mkdirs()
                ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
                    sourcePaths.forEach { path ->
                        val src = File(path)
                        if (src.exists()) {
                            addFileToZip(src, src.name, zos)
                        }
                    }
                }
                outFile
            }
        }

    suspend fun compressToTarGz(sourcePaths: List<String>, outputPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourcePaths.isNotEmpty()) { "Select at least one file or folder" }
                val outFile = File(outputPath)
                outFile.parentFile?.mkdirs()
                TarArchiveOutputStream(
                    GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(outFile)))
                ).use { tos ->
                    tos.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    sourcePaths.forEach { path ->
                        val src = File(path)
                        if (src.exists()) {
                            addFileToTar(src, src.name, tos)
                        }
                    }
                }
                outFile
            }
        }

    private fun listZip(file: File): List<ArchiveEntryItem> {
        val list = mutableListOf<ArchiveEntryItem>()
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                list += ArchiveEntryItem(
                    name = e.name.trimEnd('/').substringAfterLast('/'),
                    fullPath = e.name,
                    isDirectory = e.isDirectory,
                    sizeBytes = e.size.coerceAtLeast(0L),
                    compressedBytes = e.compressedSize.coerceAtLeast(0L),
                    lastModifiedMs = e.time
                )
            }
        }
        return list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.fullPath })
    }

    private fun listSevenZ(file: File): List<ArchiveEntryItem> {
        val list = mutableListOf<ArchiveEntryItem>()
        SevenZFile.Builder().setFile(file).get().use { sz ->
            var entry = sz.nextEntry
            while (entry != null) {
                list += ArchiveEntryItem(
                    name = entry.name.trimEnd('/').substringAfterLast('/'),
                    fullPath = entry.name,
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.size.coerceAtLeast(0L),
                    compressedBytes = 0L,
                    lastModifiedMs = if (entry.hasLastModifiedDate) entry.lastModifiedDate.time else 0L
                )
                entry = sz.nextEntry
            }
        }
        return list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.fullPath })
    }

    private fun listTar(file: File, gzipped: Boolean): List<ArchiveEntryItem> {
        val list = mutableListOf<ArchiveEntryItem>()
        val raw = BufferedInputStream(FileInputStream(file))
        val stream = if (gzipped) GzipCompressorInputStream(raw) else raw
        TarArchiveInputStream(stream).use { tis ->
            var entry = tis.nextEntry
            while (entry != null) {
                list += ArchiveEntryItem(
                    name = entry.name.trimEnd('/').substringAfterLast('/'),
                    fullPath = entry.name,
                    isDirectory = entry.isDirectory,
                    sizeBytes = entry.size.coerceAtLeast(0L),
                    compressedBytes = 0L,
                    lastModifiedMs = entry.lastModifiedDate?.time ?: 0L
                )
                entry = tis.nextEntry
            }
        }
        return list.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.fullPath })
    }

    private fun safeResolve(destDir: File, entryName: String): File {
        val canonicalDest = destDir.canonicalPath
        val outFile = File(destDir, entryName)
        val canonicalOut = outFile.canonicalPath
        if (!canonicalOut.startsWith(canonicalDest + File.separator) && canonicalOut != canonicalDest) {
            throw SecurityException("Blocked unsafe archive path (Zip-Slip): $entryName")
        }
        return outFile
    }

    private fun extractZip(archive: File, destDir: File) {
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val out = safeResolve(destDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    }
                }
            }
        }
    }

    private fun extractSevenZ(archive: File, destDir: File) {
        SevenZFile.Builder().setFile(archive).get().use { sz ->
            val buffer = ByteArray(64 * 1024)
            var entry = sz.nextEntry
            while (entry != null) {
                val out = safeResolve(destDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fos ->
                        var read: Int
                        while (sz.read(buffer).also { read = it } > 0) {
                            fos.write(buffer, 0, read)
                        }
                    }
                }
                entry = sz.nextEntry
            }
        }
    }

    private fun extractTar(archive: File, destDir: File, gzipped: Boolean) {
        val raw = BufferedInputStream(FileInputStream(archive))
        val stream = if (gzipped) GzipCompressorInputStream(raw) else raw
        TarArchiveInputStream(stream).use { tis ->
            var entry = tis.nextEntry
            while (entry != null) {
                val out = safeResolve(destDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { fos -> tis.copyTo(fos) }
                }
                entry = tis.nextEntry
            }
        }
    }

    private fun extractSingleGzip(archive: File, destDir: File) {
        val outName = archive.name.removeSuffix(".gz").ifBlank { "${archive.name}.out" }
        val out = safeResolve(destDir, outName)
        GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive))).use { gis ->
            FileOutputStream(out).use { fos -> gis.copyTo(fos) }
        }
    }

    private fun addFileToZip(file: File, entryName: String, zos: ZipOutputStream) {
        if (file.isDirectory) {
            val dirEntry = if (entryName.endsWith("/")) entryName else "$entryName/"
            zos.putNextEntry(ZipEntry(dirEntry))
            zos.closeEntry()
            file.listFiles()?.forEach { child ->
                addFileToZip(child, "$dirEntry${child.name}", zos)
            }
        } else {
            zos.putNextEntry(ZipEntry(entryName))
            FileInputStream(file).use { it.copyTo(zos, 64 * 1024) }
            zos.closeEntry()
        }
    }

    private fun addFileToTar(file: File, entryName: String, tos: TarArchiveOutputStream) {
        val entry = TarArchiveEntry(file, entryName)
        tos.putArchiveEntry(entry)
        if (file.isFile) {
            FileInputStream(file).use { it.copyTo(tos, 64 * 1024) }
        }
        tos.closeArchiveEntry()
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                addFileToTar(child, "$entryName/${child.name}", tos)
            }
        }
    }
}
