package com.shiftandchangemedia.filemi.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.shiftandchangemedia.filemi.model.FileItem
import com.shiftandchangemedia.filemi.model.FileSource
import com.shiftandchangemedia.filemi.ui.theme.*
import com.shiftandchangemedia.filemi.util.Formatters
import com.shiftandchangemedia.filemi.util.QrCodeGenerator
import java.io.File

fun fileIconAndTint(item: FileItem): Pair<ImageVector, Color> {
    if (item.isDirectory) {
        return when {
            item.source == FileSource.GDRIVE && item.isShared -> Icons.Default.FolderShared to EmeraldCloud
            item.source == FileSource.GDRIVE -> Icons.Default.Folder to CyanAccent
            else -> Icons.Default.Folder to AmberFolder
        }
    }
    return when {
        item.mimeType.startsWith("image/") -> Icons.Default.Image to Color(0xFFF472B6)
        item.mimeType.startsWith("video/") -> Icons.Default.Movie to Color(0xFFFB923C)
        item.mimeType.startsWith("audio/") -> Icons.Default.AudioFile to Color(0xFFA78BFA)
        item.mimeType == "application/pdf" || item.extension == "pdf" -> Icons.Default.PictureAsPdf to RoseDanger
        item.extension == "apk" -> Icons.Default.Android to EmeraldCloud
        Formatters.isArchive(item.name) -> Icons.Default.FolderZip to Color(0xFFFBBF24)
        Formatters.isTextEditable(item.name, item.mimeType) -> Icons.Default.Description to CyanAccent
        else -> Icons.Default.InsertDriveFile to IndigoBright
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListRow(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, tint) = remember(item.id, item.isDirectory, item.mimeType) { fileIconAndTint(item) }
    val bgColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            if (!item.isDirectory && item.source == FileSource.LOCAL && item.mimeType.startsWith("image/")) {
                AsyncImage(
                    model = File(item.path),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isShared) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Public, contentDescription = "Shared", tint = EmeraldCloud, modifier = Modifier.size(14.dp))
                }
                if (item.isOfflineCached) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.OfflinePin, contentDescription = "Offline", tint = CyanAccent, modifier = Modifier.size(14.dp))
                }
                if (item.isStarred) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.Star, contentDescription = "Starred", tint = AmberFolder, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(2.dp))
            val subtitle = buildString {
                if (item.isDirectory) {
                    append(item.childCount?.let { "$it items" } ?: "Folder")
                } else {
                    append(Formatters.formatBytes(item.sizeBytes))
                }
                if (item.lastModifiedMs > 0L) {
                    append(" • ")
                    append(Formatters.formatShortDate(item.lastModifiedMs))
                }
                if (!item.ownerName.isNullOrBlank()) {
                    append(" • ")
                    append(item.ownerName)
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onMoreClick) {
            Icon(Icons.Default.MoreVert, contentDescription = "Actions", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridCard(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, tint) = remember(item.id, item.isDirectory, item.mimeType) { fileIconAndTint(item) }
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (!item.isDirectory && item.source == FileSource.LOCAL && item.mimeType.startsWith("image/")) {
                    AsyncImage(
                        model = File(item.path),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(34.dp))
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.isDirectory) (item.childCount?.let { "$it items" } ?: "Folder") else Formatters.formatBytes(item.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun QrShareDialog(
    title: String,
    subtitle: String,
    url: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit
) {
    val qrBitmap = remember(url) { QrCodeGenerator.generate(url, 512) }
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                if (qrBitmap != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        modifier = Modifier.size(220.dp)
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR Code",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(10.dp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                clipboard.setText(AnnotatedString(url))
                onCopy()
            }) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy Link")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
