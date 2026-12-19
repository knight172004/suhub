package com.suhub.app

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.suhub.app.browser.AdBlocker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * WorkManager jobs: the daily scheduled queue start and the daily cleanup of temp folders and
 * expired history. WorkManager survives reboots and Doze; it is not exact, so the scheduled
 * start can run a few minutes after the chosen time while the phone is idle.
 */
object ScheduleWork {
    private const val START = "suhub-scheduled-start"
    private const val CLEANUP = "suhub-cleanup"
    private const val ADLISTS = "suhub-adlists"

    /** Arms the next scheduled start, or cancels it when the schedule is off. */
    fun arm(context: Context) {
        val app = context.applicationContext
        try {
            val manager = WorkManager.getInstance(app)
            if (!Prefs.scheduleEnabled(app)) {
                manager.cancelUniqueWork(START)
                return
            }
            val now = System.currentTimeMillis()
            val at = ScheduleTime.nextTrigger(now, Prefs.scheduleMinutes(app))
            val delay = (at - now).coerceAtLeast(1000L)
            val request = OneTimeWorkRequestBuilder<ScheduledStartWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            manager.enqueueUniqueWork(START, ExistingWorkPolicy.REPLACE, request)
        } catch (_: Throwable) {
        }
    }

    /** Daily cleanup of temp folders older than a day and expired history; kept across restarts. */
    fun armCleanup(context: Context) {
        val app = context.applicationContext
        try {
            val request = PeriodicWorkRequestBuilder<CleanupWorker>(1L, TimeUnit.DAYS)
                .setInitialDelay(1L, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(app)
                .enqueueUniquePeriodicWork(CLEANUP, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (_: Throwable) {
        }
    }

    /** Weekly refresh of the enabled ad filter lists. */
    fun armAdLists(context: Context) {
        val app = context.applicationContext
        try {
            val request = PeriodicWorkRequestBuilder<AdListUpdateWorker>(7L, TimeUnit.DAYS)
                .setInitialDelay(2L, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(app)
                .enqueueUniquePeriodicWork(ADLISTS, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (_: Throwable) {
        }
    }
}

/** Starts the queue at the set time when something is waiting, then arms the next day. */
class ScheduledStartWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        try {
            Queues.initAll(app)
            val statuses = Queues.tasks().map { it.status }
            if (BootDecision.scheduledStart(Prefs.scheduleEnabled(app), statuses)) {
                if (Queue.isPaused()) Queue.setPaused(false)
                if (BrowserQueue.isPaused()) BrowserQueue.setPaused(false)
                try {
                    val notice = BootNotices.notification(app, "Scheduled downloads", "Starting the queue")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setForeground(ForegroundInfo(BootNotices.NOTIF_ID, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
                    } else {
                        setForeground(ForegroundInfo(BootNotices.NOTIF_ID, notice))
                    }
                } catch (_: Throwable) {
                }
                try {
                    DownloadService.start(app)
                } catch (t: Throwable) {
                    ErrorLog.record(app, "schedule", t)
                    BootNotices.waiting(app, BootDecision.unfinished(statuses))
                }
            }
            ScheduleWork.arm(app)
        } catch (t: Throwable) {
            ErrorLog.record(app, "schedule", t)
        }
        return Result.success()
    }
}

/** Downloads the enabled filter lists when they are missing or older than a week. */
class AdListUpdateWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        try {
            withContext(Dispatchers.IO) {
                AdBlocker.updateDue(app)
            }
        } catch (t: Throwable) {
            ErrorLog.record(app, "adlists", t)
        }
        return Result.success()
    }
}

/** Removes temp folders older than a day and history older than [HistoryStore.MAX_AGE_MS]. */
class CleanupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        try {
            Files.cleanOldTemp(app)
            HistoryStore.prune(app)
            if (Prefs.privacyAutoClean(app)) Privacy.wipe(app)
        } catch (t: Throwable) {
            ErrorLog.record(app, "cleanup", t)
        }
        return Result.success()
    }
}
