package com.shiftandchangemedia.filemi

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.shiftandchangemedia.filemi.data.PrefsStore
import com.shiftandchangemedia.filemi.data.backup.BackupEngine
import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveApiClient
import com.shiftandchangemedia.filemi.data.gdrive.GoogleDriveAuthManager
import com.shiftandchangemedia.filemi.data.gdrive.PublicShareManager
import com.shiftandchangemedia.filemi.data.local.LocalFileRepository
import com.shiftandchangemedia.filemi.data.local.SafFileRepository
import com.shiftandchangemedia.filemi.data.local.TrashManager
import com.shiftandchangemedia.filemi.data.network.NetworkRepository
import com.shiftandchangemedia.filemi.data.share.WifiShareServer
import com.shiftandchangemedia.filemi.data.tools.ApkInspector
import com.shiftandchangemedia.filemi.data.tools.ArchiveManager
import com.shiftandchangemedia.filemi.data.tools.BatchRenamer
import com.shiftandchangemedia.filemi.data.tools.DuplicateFinder
import com.shiftandchangemedia.filemi.data.tools.StorageAnalyzer
import com.shiftandchangemedia.filemi.data.vault.VaultManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(app: Application) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    val prefs = PrefsStore(app)
    val localFiles = LocalFileRepository(app)
    val safFiles = SafFileRepository(app)
    val trashManager = TrashManager(app)
    val archiveManager = ArchiveManager()
    val storageAnalyzer = StorageAnalyzer()
    val duplicateFinder = DuplicateFinder()
    val batchRenamer = BatchRenamer()
    val apkInspector = ApkInspector(app)
    val vaultManager = VaultManager(app, prefs)
    val networkRepository = NetworkRepository(httpClient)
    val driveAuth = GoogleDriveAuthManager(app, prefs, httpClient)
    val driveApi = GoogleDriveApiClient(app, prefs, driveAuth, httpClient)
    val publicShareManager = PublicShareManager(prefs, driveApi)
    val backupEngine = BackupEngine(prefs, driveApi)
    val wifiShareServer = WifiShareServer()
}

class FilemiApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_BACKUP, "Google Drive Backups", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SHARE, "Wi-Fi Live Folder Share", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    companion object {
        const val CHANNEL_BACKUP = "filemi_backup_channel"
        const val CHANNEL_SHARE = "filemi_wifi_share_channel"
    }
}
