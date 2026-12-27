package com.shiftandchangemedia.filemi.data.share

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.shiftandchangemedia.filemi.FilemiApp
import com.shiftandchangemedia.filemi.MainActivity
import com.shiftandchangemedia.filemi.model.WifiShareConfig

class WifiShareService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as FilemiApp
        when (intent?.action) {
            ACTION_STOP -> {
                app.container.wifiShareServer.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val config = WifiShareConfig(
                    folderPath = intent.getStringExtra(EXTRA_FOLDER_PATH).orEmpty(),
                    folderName = intent.getStringExtra(EXTRA_FOLDER_NAME).orEmpty(),
                    port = intent.getIntExtra(EXTRA_PORT, 8089),
                    readOnly = intent.getBooleanExtra(EXTRA_READ_ONLY, true),
                    requirePassword = intent.getBooleanExtra(EXTRA_REQUIRE_PASS, false),
                    password = intent.getStringExtra(EXTRA_PASSWORD).orEmpty(),
                    allowZipDownload = intent.getBooleanExtra(EXTRA_ALLOW_ZIP, true)
                )
                val result = app.container.wifiShareServer.start(config)
                if (result.isSuccess) {
                    val state = result.getOrThrow()
                    val openIntent = PendingIntent.getActivity(
                        this, 0, Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    val stopIntent = PendingIntent.getService(
                        this, 1, Intent(this, WifiShareService::class.java).setAction(ACTION_STOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    val notification = NotificationCompat.Builder(this, FilemiApp.CHANNEL_SHARE)
                        .setSmallIcon(android.R.drawable.ic_menu_share)
                        .setContentTitle("Filemi Wi-Fi Share Active")
                        .setContentText("${state.folderName} • ${state.url}")
                        .setOngoing(true)
                        .setContentIntent(openIntent)
                        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
                        .build()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } else {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        (application as? FilemiApp)?.container?.wifiShareServer?.stop()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4101
        private const val ACTION_START = "com.shiftandchangemedia.filemi.WIFI_SHARE_START"
        private const val ACTION_STOP = "com.shiftandchangemedia.filemi.WIFI_SHARE_STOP"
        private const val EXTRA_FOLDER_PATH = "folder_path"
        private const val EXTRA_FOLDER_NAME = "folder_name"
        private const val EXTRA_PORT = "port"
        private const val EXTRA_READ_ONLY = "read_only"
        private const val EXTRA_REQUIRE_PASS = "require_pass"
        private const val EXTRA_PASSWORD = "password"
        private const val EXTRA_ALLOW_ZIP = "allow_zip"

        fun start(context: Context, config: WifiShareConfig) {
            val intent = Intent(context, WifiShareService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_FOLDER_PATH, config.folderPath)
                putExtra(EXTRA_FOLDER_NAME, config.folderName)
                putExtra(EXTRA_PORT, config.port)
                putExtra(EXTRA_READ_ONLY, config.readOnly)
                putExtra(EXTRA_REQUIRE_PASS, config.requirePassword)
                putExtra(EXTRA_PASSWORD, config.password)
                putExtra(EXTRA_ALLOW_ZIP, config.allowZipDownload)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WifiShareService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
