package com.shiftandchangemedia.filemi.data.backup

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.shiftandchangemedia.filemi.FilemiApp
import com.shiftandchangemedia.filemi.model.BackupJob
import com.shiftandchangemedia.filemi.model.BackupSchedule
import java.util.concurrent.TimeUnit

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FilemiApp ?: return Result.failure()
        val jobId = inputData.getString(KEY_JOB_ID)
        val jobs = app.container.prefs.loadBackupJobs()
        val targets = if (jobId != null) jobs.filter { it.id == jobId } else jobs.filter { it.enabled }
        if (targets.isEmpty()) return Result.success()

        setForeground(createForegroundInfo("Starting Google Drive backup…"))
        var allSucceeded = true
        for (job in targets) {
            setForeground(createForegroundInfo("Backing up ${job.name} to Google Drive…"))
            val outcome = app.container.backupEngine.runBackupJob(job)
            if (outcome.isFailure) allSucceeded = false
        }
        return if (allSucceeded) Result.success() else Result.retry()
    }

    private fun createForegroundInfo(text: String): ForegroundInfo {
        val notification: Notification = NotificationCompat.Builder(applicationContext, FilemiApp.CHANNEL_BACKUP)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Filemi Cloud Backup")
            .setContentText(text)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_JOB_ID = "backup_job_id"
        private const val NOTIFICATION_ID = 4102

        fun scheduleJob(context: Context, job: BackupJob) {
            val wm = WorkManager.getInstance(context)
            val uniqueName = "filemi_backup_${job.id}"
            if (!job.enabled || job.schedule == BackupSchedule.MANUAL) {
                wm.cancelUniqueWork(uniqueName)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (job.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(job.chargingOnly)
                .build()
            val req = PeriodicWorkRequestBuilder<BackupWorker>(job.schedule.intervalHours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_JOB_ID to job.id))
                .build()
            wm.enqueueUniquePeriodicWork(uniqueName, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun runNow(context: Context, jobId: String) {
            val req = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInputData(workDataOf(KEY_JOB_ID to jobId))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }

        fun cancelJob(context: Context, jobId: String) {
            WorkManager.getInstance(context).cancelUniqueWork("filemi_backup_$jobId")
        }
    }
}
