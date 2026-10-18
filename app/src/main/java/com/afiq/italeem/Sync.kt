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
            AttendanceSync.refresh(uid, force = true)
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
        tryOrNull { Notifier.checkIncoming(uid) }
        return Result.success()
    }
}

object SyncScheduler {
    private const val NAME = "attendance-sync"
    private const val INCOMING = "incoming-check"

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AttendanceSyncWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        val inc = PeriodicWorkRequestBuilder<IncomingCheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(INCOMING, ExistingPeriodicWorkPolicy.KEEP, inc)
    }

    fun cancel(ctx: Context) {
        WorkManager.getInstance(ctx).cancelUniqueWork(NAME)
        WorkManager.getInstance(ctx).cancelUniqueWork(INCOMING)
    }
}
