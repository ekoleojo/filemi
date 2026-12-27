package com.shiftandchangemedia.filemi.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.shiftandchangemedia.filemi.ui.state.ActiveViewer
import com.shiftandchangemedia.filemi.util.Formatters
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerOverlay(
    viewer: ActiveViewer,
    onClose: () -> Unit,
    onSaveText: (File, String) -> Unit,
    onExtractArchive: (File, String) -> Unit,
    onOpenExternally: (File, String) -> Unit,
    onShare: (File, String) -> Unit
) {
    when (viewer) {
        is ActiveViewer.Image -> ImageViewerScreen(viewer, onClose, onOpenExternally, onShare)
        is ActiveViewer.Media -> MediaPlayerScreen(viewer, onClose, onShare)
        is ActiveViewer.Pdf -> PdfViewerScreen(viewer, onClose, onShare)
        is ActiveViewer.TextEditor -> TextEditorScreen(viewer, onClose, onSaveText)
        is ActiveViewer.Archive -> ArchiveViewerScreen(viewer, onClose, onExtractArchive)
        is ActiveViewer.Apk -> ApkInspectorScreen(viewer, onClose, onOpenExternally)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageViewerScreen(
    viewer: ActiveViewer.Image,
    onClose: () -> Unit,
    onOpenExternally: (File, String) -> Unit,
    onShare: (File, String) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(viewer.file.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "Reset zoom")
                    }
                    IconButton(onClick = { onShare(viewer.localFile, viewer.file.mimeType) }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = { onOpenExternally(viewer.localFile, viewer.file.mimeType) }) {
                        Icon(Icons.Default.OpenInNew, contentDescription = "Open externally")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        if (scale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = viewer.localFile,
                contentDescription = viewer.file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaPlayerScreen(
    viewer: ActiveViewer.Media,
    onClose: () -> Unit,
    onShare: (File, String) -> Unit
) {
    val context = LocalContext.current
    val player = remember(viewer.localFile) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(viewer.localFile)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(viewer.file.name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { onShare(viewer.localFile, viewer.file.mimeType) }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdfViewerScreen(
    viewer: ActiveViewer.Pdf,
    onClose: () -> Unit,
    onShare: (File, String) -> Unit
) {
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(viewer.localFile) {
        runCatching {
            val fd = ParcelFileDescriptor.open(viewer.localFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            val rendered = mutableListOf<Bitmap>()
            val maxPages = minOf(renderer.pageCount, 40)
            for (i in 0 until maxPages) {
                renderer.openPage(i).use { page ->
                    val width = 1080
                    val height = (width.toFloat() / page.width * page.height).toInt().coerceAtLeast(100)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    rendered += bmp
                }
            }
            renderer.close()
            fd.close()
            rendered
        }.onSuccess { pages = it }
            .onFailure { error = it.message ?: "Unable to render PDF" }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${viewer.file.name} (${pages.size}p)", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { onShare(viewer.localFile, "application/pdf") }) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                }
            )
        }
    ) { padding ->
        if (error != null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(pages) { bmp ->
                    Card(shape = RoundedCornerShape(8.dp)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextEditorScreen(
    viewer: ActiveViewer.TextEditor,
    onClose: () -> Unit,
    onSave: (File, String) -> Unit
) {
    var content by remember(viewer.localFile) { mutableStateOf(viewer.initialContent) }
    var savedContent by remember(viewer.localFile) { mutableStateOf(viewer.initialContent) }
    var showDiscard by remember { mutableStateOf(false) }
    val dirty = content != savedContent
    val requestClose = { if (dirty) showDiscard = true else onClose() }
    androidx.activity.compose.BackHandler { requestClose() }
    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text("Unsaved changes") },
            text = { Text("Save changes to ${viewer.file.name} before closing?") },
            confirmButton = {
                TextButton(onClick = { onSave(viewer.localFile, content); showDiscard = false; onClose() }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showDiscard = false }) { Text("Cancel") }
                    TextButton(onClick = { showDiscard = false; onClose() }) { Text("Discard") }
                }
            }
        )
    }
    val lineCount = remember(content) { content.count { it == '\n' } + 1 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(viewer.file.name + if (dirty) " *" else "", maxLines = 1)
                        Text("$lineCount lines • ${Formatters.formatBytes(content.toByteArray().size.toLong())}", style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { requestClose() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    Button(onClick = { onSave(viewer.localFile, content); savedContent = content }, enabled = dirty, modifier = Modifier.padding(end = 8.dp)) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            )
        }
    ) { padding ->
        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArchiveViewerScreen(
    viewer: ActiveViewer.Archive,
    onClose: () -> Unit,
    onExtract: (File, String) -> Unit
) {
    val extractTarget = remember(viewer.localFile) {
        File(viewer.localFile.parentFile, viewer.localFile.nameWithoutExtension).absolutePath
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(viewer.file.name, maxLines = 1)
                        Text("${viewer.entries.size} entries", style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    Button(onClick = { onExtract(viewer.localFile, extractTarget) }, modifier = Modifier.padding(end = 8.dp)) {
                        Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Extract All")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            items(viewer.entries) { entry ->
                ListItem(
                    headlineContent = { Text(entry.fullPath, maxLines = 1) },
                    supportingContent = {
                        Text(if (entry.isDirectory) "Folder" else Formatters.formatBytes(entry.sizeBytes))
                    },
                    leadingContent = {
                        Icon(
                            if (entry.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = null
                        )
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApkInspectorScreen(
    viewer: ActiveViewer.Apk,
    onClose: () -> Unit,
    onInstall: (File, String) -> Unit
) {
    val info = viewer.info
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("APK Inspector") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    Button(
                        onClick = { onInstall(File(info.filePath), "application/vnd.android.package-archive") },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Install APK")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(info.appName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(info.packageName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                        Text("Version: ${info.versionName} (${info.versionCode})")
                        Text("SDK: minSdk ${info.minSdk} • targetSdk ${info.targetSdk}")
                        Text("Size: ${Formatters.formatBytes(info.sizeBytes)}")
                    }
                }
            }
            item {
                Text("Requested Permissions (${info.permissions.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(info.permissions) { perm ->
                Text("• ${perm.substringAfterLast('.')}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
