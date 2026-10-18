package com.afiq.italeem

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Background refresh of the widget data (replaces iOS's "refresh when the app opens" with a periodic job too). */
class AttendanceSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val uid = Prefs.loadSite()?.userid ?: return Result.success()
        if (MoodleAPI.token.isEmpty()) return Result.success()
        return try {
            kotlinx.coroutines.withContext(OfflineModes.Background) { AttendanceSync.refresh(uid, force = true) }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

/** Every ~15 min (WorkManager's minimum): sends queued offline changes, then looks for new messages / alerts */
class IncomingCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val uid = Prefs.loadSite()?.userid ?: return Result.success()
        if (MoodleAPI.token.isEmpty()) return Result.success()
        tryOrNull { OfflineQueue.flush() }
        tryOrNull { kotlinx.coroutines.withContext(OfflineModes.Background) { Notifier.checkIncoming(uid) } }
        return Result.success()
    }
}

/** Every ~12 h: the full offline download (courses, assignments, quizzes, forums, grades ...). See OfflinePrefetch. */
class OfflineDataWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val uid = Prefs.loadSite()?.userid ?: return Result.success()
        if (MoodleAPI.token.isEmpty() || !OfflineCache.enabled) return Result.success()
        return try {
            OfflinePrefetch.run(uid, force = true)
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

object SyncScheduler {
    private const val NAME = "attendance-sync"
    private const val INCOMING = "incoming-check"
    private const val DATA = "offline-data"

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AttendanceSyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        val inc = PeriodicWorkRequestBuilder<IncomingCheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(INCOMING, ExistingPeriodicWorkPolicy.KEEP, inc)
        scheduleData(ctx)
    }

    /** The 12-hour offline download: any connection when "Download on mobile data" is on, otherwise Wi-Fi only.
     *  Call again after the setting changes. */
    fun scheduleData(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        if (!OfflineCache.enabled) { wm.cancelUniqueWork(DATA); return }
        val net = if (OfflineCache.mobileData) NetworkType.CONNECTED else NetworkType.UNMETERED
        val req = PeriodicWorkRequestBuilder<OfflineDataWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(net).build())
            .build()
        wm.enqueueUniquePeriodicWork(DATA, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancelData(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork(DATA) }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(NAME)
        WorkManager.getInstance(ctx).cancelUniqueWork(INCOMING)
        cancelData(ctx)
    }
}
