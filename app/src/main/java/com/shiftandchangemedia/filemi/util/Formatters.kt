package com.shiftandchangemedia.filemi.util

import android.webkit.MimeTypeMap
import com.shiftandchangemedia.filemi.model.MediaCategory
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")
    private val dateTimeFormat = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US)
    private val shortDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.US)

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDateTime(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        return dateTimeFormat.format(Date(epochMs))
    }

    fun formatShortDate(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        return shortDateFormat.format(Date(epochMs))
    }

    fun formatRelativeTime(epochMs: Long): String {
        if (epochMs <= 0L) return "Never"
        val diff = System.currentTimeMillis() - epochMs
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d ago"
            else -> formatShortDate(epochMs)
        }
    }

    fun guessMimeType(fileName: String, isDirectory: Boolean = false): String {
        if (isDirectory) return "inode/directory"
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isEmpty()) return "application/octet-stream"
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "md", "markdown" -> "text/markdown"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "kt", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "rs", "go", "sh", "yaml", "yml", "toml", "ini", "gradle", "kts", "css", "html", "sql", "csv", "log", "txt" -> "text/plain"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz", "tgz" -> "application/gzip"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
                ?: "application/octet-stream"
        }
    }

    fun categorize(fileName: String, mimeType: String): MediaCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            mimeType.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "svg", "raw") -> MediaCategory.IMAGES
            mimeType.startsWith("video/") || ext in setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "3gp", "m4v") -> MediaCategory.VIDEOS
            mimeType.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma") -> MediaCategory.AUDIO
            ext == "apk" || ext == "apks" || ext == "xapk" -> MediaCategory.APKS
            ext in setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "iso") -> MediaCategory.ARCHIVES
            mimeType.startsWith("text/") || ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf", "csv", "json", "xml", "epub", "odt") -> MediaCategory.DOCUMENTS
            else -> MediaCategory.OTHER
        }
    }

    fun isArchive(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.US)
        return lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".gz") ||
            lower.endsWith(".7z")
    }

    fun isTextEditable(fileName: String, mimeType: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return mimeType.startsWith("text/") || ext in setOf(
            "txt", "md", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf", "properties",
            "kt", "java", "py", "js", "ts", "tsx", "jsx", "html", "css", "scss", "sql", "sh", "bash",
            "c", "cpp", "h", "hpp", "rs", "go", "rb", "php", "csv", "tsv", "log", "gradle", "kts", "env"
        )
    }

    fun getLocalIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<String>()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (iface.name.startsWith("wlan") || iface.name.startsWith("ap")) {
                            return ip
                        }
                        candidates += ip
                    }
                }
            }
            candidates.firstOrNull() ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }
}
