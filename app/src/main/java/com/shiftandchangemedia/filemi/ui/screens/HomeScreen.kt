package com.shiftandchangemedia.filemi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.ui.state.FilemiUiState
import com.shiftandchangemedia.filemi.ui.state.MainDestination
import com.shiftandchangemedia.filemi.ui.theme.*
import com.shiftandchangemedia.filemi.util.Formatters

@Composable
fun HomeScreen(
    state: FilemiUiState,
    wifiState: WifiShareState,
    onRequestAllFilesPermission: () -> Unit,
    onMountSafFolder: () -> Unit,
    onOpenStorageRoot: (StorageRoot) -> Unit,
    onOpenSafRoot: (String, String) -> Unit,
    onOpenCategory: (MediaCategory) -> Unit,
    onOpenBookmark: (Bookmark) -> Unit,
    onNavigateDestination: (MainDestination) -> Unit,
    onOpenDriveShared: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onOpenRecent: (FileItem) -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Brand Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF312E81), Color(0xFF1E1B4B), Color(0xFF064E3B))
                        )
                    )
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FolderCopy, contentDescription = null, tint = EmeraldCloud, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Filemi", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Spacer(Modifier.weight(1f))
                        AssistChip(
                            onClick = { onNavigateDestination(MainDestination.BACKUP_SHARE) },
                            label = {
                                Text(
                                    if (wifiState.isRunning) "Wi-Fi Live" else "${state.publishedFolders.size} Online",
                                    color = Color.White
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Public,
                                    contentDescription = null,
                                    tint = EmeraldCloud,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Local Storage • Google Drive Shared Folders • Auto Backup • Public Online Sharing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }
        }

        // All-Files Access Banner (Android 11+)
        if (!state.hasAllFilesPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = AmberFolder)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Enable Full Storage Access", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Grant All Files Access to browse, manage, back up, and share every folder on your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = onRequestAllFilesPermission) { Text("Grant") }
                    }
                }
            }
        }

        // Active Wi-Fi Server Banner
        if (wifiState.isRunning) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF064E3B).copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onNavigateDestination(MainDestination.BACKUP_SHARE) }
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WifiTethering, contentDescription = null, tint = EmeraldCloud)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Wi-Fi Web Share Running", fontWeight = FontWeight.Bold, color = Color.White)
                            Text("${wifiState.folderName} • ${wifiState.url}", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFD1FAE5))
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.White)
                    }
                }
            }
        }

        // Quick Actions
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Backup", Icons.Default.CloudUpload, MainDestination.BACKUP_SHARE),
                    Triple("Share", Icons.Default.Share, MainDestination.BACKUP_SHARE),
                    Triple("Clean up", Icons.Default.CleaningServices, MainDestination.TOOLS),
                    Triple("Vault", Icons.Default.Lock, MainDestination.TOOLS)
                ).forEach { (label, icon, dest) ->
                    OutlinedCard(
                        onClick = { onNavigateDestination(dest) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Recent Files
        if (state.recentFiles.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Recent Files", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.recentFiles, key = { it.id }) { f ->
                            val (icon, tint) = com.shiftandchangemedia.filemi.ui.components.fileIconAndTint(f)
                            Card(onClick = { onOpenRecent(f) }, modifier = Modifier.width(110.dp)) {
                                Column(
                                    Modifier.padding(10.dp).fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
                                    Spacer(Modifier.height(6.dp))
                                    Text(f.name, maxLines = 2, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Storage Volumes
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Device Storage", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onMountSafFolder) {
                    Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mount SD / USB")
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.storageRoots.forEach { root ->
                    StorageVolumeCard(root = root, onClick = { onOpenStorageRoot(root) })
                }
                state.safRoots.forEach { (label, uri) ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSafRoot(label, uri) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SdStorage, contentDescription = null, tint = CyanAccent)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label, fontWeight = FontWeight.Medium)
                                Text("Mounted SAF External Volume", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                        }
                    }
                }
            }
        }

        // Google Drive Quick Hub
        item {
            Text("Google Drive & Cloud", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val acc = state.activeDriveAccount
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CloudQueue, contentDescription = null, tint = EmeraldCloud, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                acc?.displayName ?: "Connect Google Drive",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                acc?.let {
                                    "${it.email} • ${Formatters.formatBytes(it.storageUsedBytes)} used" +
                                        if (it.storageLimitBytes > 0) " / ${Formatters.formatBytes(it.storageLimitBytes)}" else ""
                                } ?: "View shared folders, automate backups, and publish device folders online 24/7.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (acc != null) onNavigateDestination(MainDestination.CLOUD)
                                else onSignInWithGoogle()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (acc != null) "Open Drive" else "Sign in with Google")
                        }
                        OutlinedButton(
                            onClick = onOpenDriveShared,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Shared Folders")
                        }
                    }
                }
            }
        }

        // Categories
        item {
            Text("Quick Categories", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val categories = listOf(
                Triple(MediaCategory.IMAGES, Icons.Default.Image, Color(0xFFF472B6)),
                Triple(MediaCategory.VIDEOS, Icons.Default.Movie, Color(0xFFFB923C)),
                Triple(MediaCategory.AUDIO, Icons.Default.AudioFile, Color(0xFFA78BFA)),
                Triple(MediaCategory.DOCUMENTS, Icons.Default.Description, CyanAccent),
                Triple(MediaCategory.ARCHIVES, Icons.Default.FolderZip, AmberFolder),
                Triple(MediaCategory.APKS, Icons.Default.Android, EmeraldCloud)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        rowItems.forEach { (cat, icon, tint) ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).clickable { onOpenCategory(cat) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
                                    Spacer(Modifier.height(6.dp))
                                    Text(cat.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Power Shortcuts
        item {
            Text("Power Tools & Security", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PowerShortcutCard(
                    title = "Auto Backup",
                    subtitle = "${state.backupJobs.size} job(s)",
                    icon = Icons.Default.CloudUpload,
                    tint = EmeraldCloud,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateDestination(MainDestination.BACKUP_SHARE) }
                )
                PowerShortcutCard(
                    title = "Vault",
                    subtitle = "${state.vaultItems.size} locked",
                    icon = Icons.Default.Lock,
                    tint = IndigoBright,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateDestination(MainDestination.TOOLS) }
                )
                PowerShortcutCard(
                    title = "LAN Drives",
                    subtitle = "${state.networkConnections.size} saved",
                    icon = Icons.Default.Lan,
                    tint = CyanAccent,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigateDestination(MainDestination.TOOLS) }
                )
            }
        }

        // Bookmarks
        if (state.bookmarks.isNotEmpty()) {
            item {
                Text("Pinned Bookmarks", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.bookmarks) { bm ->
                        AssistChip(
                            onClick = { onOpenBookmark(bm) },
                            label = { Text(bm.label) },
                            leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageVolumeCard(root: StorageRoot, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (root.isRemovable) Icons.Default.SdStorage else Icons.Default.Smartphone,
                    contentDescription = null,
                    tint = if (root.isRemovable) CyanAccent else IndigoBright
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(root.label, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (root.totalBytes > 0L) {
                            "${Formatters.formatBytes(root.freeBytes)} free of ${Formatters.formatBytes(root.totalBytes)}"
                        } else root.path,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Default.ChevronRight, contentDescription = null)
            }
            if (root.totalBytes > 0L) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { root.usedFraction },
                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp))
                )
            }
        }
    }
}

@Composable
private fun PowerShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(12.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
