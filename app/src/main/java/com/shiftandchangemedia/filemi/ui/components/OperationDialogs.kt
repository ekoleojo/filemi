package com.shiftandchangemedia.filemi.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.shiftandchangemedia.filemi.data.tools.BatchRenamer
import com.shiftandchangemedia.filemi.model.*
import com.shiftandchangemedia.filemi.util.Formatters

@Composable
fun SingleInputDialog(
    title: String,
    label: String,
    initialValue: String = "",
    confirmLabel: String = "Confirm",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank()
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CompressDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var asTarGz by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Archive") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !asTarGz,
                        onClick = { asTarGz = false },
                        label = { Text("ZIP (.zip)") }
                    )
                    FilterChip(
                        selected = asTarGz,
                        onClick = { asTarGz = true },
                        label = { Text("TAR.GZ (.tar.gz)") }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name.trim(), asTarGz) }, enabled = name.isNotBlank()) {
                Text("Compress")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun BatchRenameDialog(
    items: List<FileItem>,
    renamer: BatchRenamer,
    onDismiss: () -> Unit,
    onApply: (List<RenamePreview>) -> Unit
) {
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var addNumbering by remember { mutableStateOf(true) }
    var caseMode by remember { mutableStateOf(RenameCaseMode.KEEP) }

    val rule = BatchRenameRule(
        prefix = prefix,
        suffix = suffix,
        findText = findText,
        replaceText = replaceText,
        useRegex = useRegex,
        addNumbering = addNumbering,
        caseMode = caseMode
    )
    val previews = remember(items, rule) { renamer.preview(items, rule) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Batch Rename (${items.size} items)") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = prefix, onValueChange = { prefix = it },
                        label = { Text("Prefix") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = suffix, onValueChange = { suffix = it },
                        label = { Text("Suffix") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = findText, onValueChange = { findText = it },
                        label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceText, onValueChange = { replaceText = it },
                        label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = addNumbering, onCheckedChange = { addNumbering = it })
                        Text("Numbering", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                        Text("Regex", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RenameCaseMode.entries.forEach { mode ->
                        FilterChip(
                            selected = caseMode == mode,
                            onClick = { caseMode = mode },
                            label = { Text(mode.label, maxLines = 1) }
                        )
                    }
                }
                HorizontalDivider()
                Text("Live Preview", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                previews.take(10).forEach { p ->
                    Column(modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(p.original.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "→ ${p.newName}" + if (p.hasConflict) " (Conflict)" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (p.hasConflict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(previews) }) { Text("Apply Rename") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun FilePropertiesDialog(item: FileItem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Properties") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PropRow("Name", item.name)
                PropRow("Type", if (item.isDirectory) "Folder" else item.mimeType)
                PropRow("Size", if (item.isDirectory) (item.childCount?.let { "$it items" } ?: "Folder") else Formatters.formatBytes(item.sizeBytes))
                PropRow("Location", item.path)
                PropRow("Source", item.source.name)
                PropRow("Modified", Formatters.formatDateTime(item.lastModifiedMs))
                if (!item.ownerName.isNullOrBlank()) PropRow("Owner", item.ownerName)
                if (!item.md5Checksum.isNullOrBlank()) PropRow("MD5", item.md5Checksum)
                if (!item.webViewLink.isNullOrBlank()) PropRow("Cloud URL", item.webViewLink)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun PropRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AddNetworkDriveDialog(
    onDismiss: () -> Unit,
    onSave: (NetworkConnection) -> Unit
) {
    var protocol by remember { mutableStateOf(NetworkProtocol.SMB) }
    var label by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(NetworkProtocol.SMB.defaultPort.toString()) }
    var sharePath by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Network Drive") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    NetworkProtocol.entries.take(3).forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p; port = p.defaultPort.toString() },
                            label = { Text(p.name) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NetworkProtocol.entries.drop(3).forEach { p ->
                        FilterChip(
                            selected = protocol == p,
                            onClick = { protocol = p; port = p.defaultPort.toString() },
                            label = { Text(p.name) }
                        )
                    }
                }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP") }, singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = sharePath,
                    onValueChange = { sharePath = it },
                    label = { Text(if (protocol == NetworkProtocol.SMB) "Share Name (e.g. Media)" else "Base Path (e.g. /remote.php/dav)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username (optional for guest)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (protocol == NetworkProtocol.WEBDAV) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = useHttps, onCheckedChange = { useHttps = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Use HTTPS")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        NetworkConnection(
                            label = label.trim().ifBlank { "${protocol.name} (${host.trim()})" },
                            protocol = protocol,
                            host = host.trim(),
                            port = port.toIntOrNull() ?: protocol.defaultPort,
                            shareOrBasePath = sharePath.trim(),
                            username = username.trim(),
                            password = password,
                            useHttps = useHttps
                        )
                    )
                },
                enabled = host.isNotBlank()
            ) { Text("Connect & Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CreateBackupJobDialog(
    defaultLocalPath: String,
    accounts: List<DriveAccount>,
    onDismiss: () -> Unit,
    onCreate: (BackupJob) -> Unit
) {
    var name by remember { mutableStateOf("My Folder Backup") }
    var localPath by remember { mutableStateOf(defaultLocalPath) }
    var remoteFolderName by remember { mutableStateOf(defaultLocalPath.substringAfterLast('/').ifBlank { "DeviceBackup" }) }
    var selectedAccount by remember { mutableStateOf(accounts.firstOrNull()) }
    var schedule by remember { mutableStateOf(BackupSchedule.DAILY) }
    var conflictPolicy by remember { mutableStateOf(ConflictPolicy.OVERWRITE_IF_NEWER) }
    var wifiOnly by remember { mutableStateOf(true) }
    var chargingOnly by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Google Drive Backup Job") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (accounts.isEmpty()) {
                    Text("Connect a Google Drive account in the Drive tab first.", color = MaterialTheme.colorScheme.error)
                } else {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Job Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = localPath, onValueChange = { localPath = it }, label = { Text("Local Folder Path") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = remoteFolderName, onValueChange = { remoteFolderName = it }, label = { Text("Drive Subfolder (under Filemi Backups/)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    Text("Schedule", style = MaterialTheme.typography.labelMedium)
                    Column {
                        BackupSchedule.entries.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = schedule == s, onClick = { schedule = s })
                                Text(s.label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    Text("Conflict Handling", style = MaterialTheme.typography.labelMedium)
                    Column {
                        ConflictPolicy.entries.forEach { p ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = conflictPolicy == p, onClick = { conflictPolicy = p })
                                Text(p.label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Wi-Fi only")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = chargingOnly, onCheckedChange = { chargingOnly = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Only while charging")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val acc = selectedAccount ?: return@Button
                    onCreate(
                        BackupJob(
                            name = name.trim(),
                            localFolderPath = localPath.trim(),
                            driveAccountId = acc.id,
                            driveAccountEmail = acc.email,
                            driveTargetFolderName = remoteFolderName.trim().ifBlank { name.trim() },
                            schedule = schedule,
                            conflictPolicy = conflictPolicy,
                            wifiOnly = wifiOnly,
                            chargingOnly = chargingOnly
                        )
                    )
                },
                enabled = selectedAccount != null && localPath.isNotBlank()
            ) { Text("Create Job") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun WifiShareConfigDialog(
    defaultPath: String,
    onDismiss: () -> Unit,
    onStart: (WifiShareConfig) -> Unit
) {
    var folderPath by remember { mutableStateOf(defaultPath) }
    var port by remember { mutableStateOf("8089") }
    var readOnly by remember { mutableStateOf(true) }
    var requirePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var allowZip by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start Wi-Fi Live Web Server") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = folderPath, onValueChange = { folderPath = it }, label = { Text("Folder to Share") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("HTTP Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = readOnly, onCheckedChange = { readOnly = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Read-only (disable browser uploads)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = allowZip, onCheckedChange = { allowZip = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Allow 1-click Folder ZIP download")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = requirePassword, onCheckedChange = { requirePassword = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Require Password")
                }
                if (requirePassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Access Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanPath = folderPath.trim()
                    onStart(
                        WifiShareConfig(
                            folderPath = cleanPath,
                            folderName = cleanPath.substringAfterLast('/').ifBlank { "Shared Folder" },
                            port = port.toIntOrNull()?.coerceIn(1024, 65535) ?: 8089,
                            readOnly = readOnly,
                            requirePassword = requirePassword,
                            password = password,
                            allowZipDownload = allowZip
                        )
                    )
                },
                enabled = folderPath.isNotBlank() && (!requirePassword || password.isNotBlank())
            ) { Text("Start Server") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
