package com.shiftandchangemedia.filemi.data.tools

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.shiftandchangemedia.filemi.model.ApkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ApkInspector(private val context: Context) {

    suspend fun inspect(apkPath: String): Result<ApkInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(apkPath)
            require(file.exists()) { "APK not found" }
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkPath, flags)
            } ?: throw IllegalStateException("Invalid or corrupted APK file")

            val appInfo = pkgInfo.applicationInfo?.apply {
                sourceDir = apkPath
                publicSourceDir = apkPath
            }
            val label = appInfo?.loadLabel(pm)?.toString() ?: file.nameWithoutExtension
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            ApkInfo(
                filePath = apkPath,
                appName = label,
                packageName = pkgInfo.packageName ?: "unknown",
                versionName = pkgInfo.versionName ?: "—",
                versionCode = versionCode,
                minSdk = appInfo?.minSdkVersion ?: 0,
                targetSdk = appInfo?.targetSdkVersion ?: 0,
                sizeBytes = file.length(),
                permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
            )
        }
    }
}
