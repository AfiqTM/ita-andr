package com.afiq.italeem

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

// MARK: - Changes made with no internet
//
// Submitting / saving / removing an assignment submission while offline is kept on the phone and sent
// automatically once the connection is back: by WorkManager (even if the app is closed, it waits for a
// connection by itself, this is the Android counterpart of iOS's background upload), and also whenever the app is
// opened or the network returns while it is open. A notification tells the user when it went through, or why the
// site refused it. A job the site refuses is NOT thrown away: it stays on the assignment screen with the reason,
// with Retry and Discard buttons.

/** "No connection" as opposed to "the site said no" (OkHttp reports every network failure as an IOException) */
fun isOfflineError(e: Throwable): Boolean = e is IOException

@Serializable enum class JobKind { SAVE, REMOVE }

@Serializable data class KeptFile(val name: String, val url: String)

@Serializable
data class SubmissionJob(
    val id: String = UUID.randomUUID().toString(),
    val kind: JobKind,
    val assignId: Int,
    val name: String,                       // assignment name, for the notification
    val due: Long? = null,                  // assignment due time (unix seconds), for the "still waiting" reminder
    val created: Long = System.currentTimeMillis() / 1000,
    // save
    val text: String? = null,
    val submit: Boolean = false,
    val rebuildFiles: Boolean = false,      // the file area must be rebuilt (files added or removed)
    val keep: List<KeptFile> = emptyList(), // files already on the site that stay (downloaded again when sent)
    val newFiles: List<String> = emptyList(), // names of the new files kept in the queue folder
    // remove
    val userid: Int = 0,
    val hasText: Boolean = false,
    val hasFiles: Boolean = false,
    // set when the site refused it
    val error: String? = null
)

/** Does one job against the site. Used for a normal tap and for a queued job alike. */
suspend fun MoodleAPI.runJob(job: SubmissionJob, newFiles: List<File>) {
    when (job.kind) {
        JobKind.REMOVE -> removeSubmission(job.assignId, job.userid, job.hasText, job.hasFiles)
        JobKind.SAVE -> {
            var item: Int? = null
            if (job.rebuildFiles) {
                // Saving files replaces the whole file area, so rebuild it: files being kept + new files.
                val toUpload = mutableListOf<File>()
                for (f in job.keep) toUpload.add(downloadToTemp(FileRef(f.name, f.url)))
                toUpload.addAll(newFiles)
                for (f in toUpload) item = uploadDraft(f, item ?: 0)
                if (toUpload.isEmpty()) item = emptyDraftId()   // everything removed
            }
            saveSubmission(job.assignId, job.text, item)
            if (job.submit) submitForGrading(job.assignId)
        }
    }
}

object OfflineQueue {
    var jobs by mutableStateOf<List<SubmissionJob>>(emptyList())
        private set
    /** Bumped each time a queued change reached the site, so open screens can reload */
    var sentTick by mutableIntStateOf(0)
        private set

    private val lock = Any()
    private val flushLock = Mutex()
    private var loaded = false
    private var netRegistered = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val dir: File get() = File(Prefs.appContext.filesDir, "OfflineQueue").apply { mkdirs() }
    private val index: File get() = File(dir, "queue.json")
    private fun folder(j: SubmissionJob) = File(dir, j.id)
    private fun files(j: SubmissionJob) = j.newFiles.map { File(folder(j), it) }

    private fun ensure() {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            jobs = tryOrNull {
                if (index.exists()) AppJson.decodeFromString(ListSerializer(SubmissionJob.serializer()), index.readText()) else null
            } ?: emptyList()
        }
    }

    private fun persist() {
        tryOrNull {
            val tmp = File(dir, "queue.json.tmp")
            tmp.writeText(AppJson.encodeToString(ListSerializer(SubmissionJob.serializer()), jobs))
            tmp.renameTo(index)
        }
    }

    private fun update(id: String, f: (SubmissionJob) -> SubmissionJob) {
        synchronized(lock) { jobs = jobs.map { if (it.id == id) f(it) else it }; persist() }
    }

    /** True while something is still waiting for a connection (the worker asks WorkManager to try again) */
    val waiting: Boolean get() { ensure(); return jobs.any { it.error == null } }

    fun job(assignId: Int): SubmissionJob? { ensure(); return jobs.firstOrNull { it.assignId == assignId } }

    /** Only when offline support is on and the failure really was "no connection" */
    fun shouldQueue(e: Throwable) = OfflineCache.enabled && isOfflineError(e)

    /** Call once from App.onCreate: loads the queue and sends it whenever the network comes back while the app is alive */
    fun start(ctx: Context) {
        ensure()
        if (waiting) scheduleWork(ctx)
        if (netRegistered) return
        netRegistered = true
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        tryOrNull {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { delay(2000); flush() }   // let the connection settle
                }
            })
        }
    }

    /** Keeps the job (and copies of its files) on the phone. A newer change to the same assignment replaces the older one. */
    fun enqueue(job: SubmissionJob, picked: List<File>) {
        ensure()
        val ctx = Prefs.appContext
        var j = job
        synchronized(lock) {
            for (old in jobs.filter { it.assignId == j.assignId }) {
                tryOrNull { folder(old).deleteRecursively() }
                Notifier.cancelQueueReminder(old.id)   // its reminder goes with it
            }
            jobs = jobs.filter { it.assignId != j.assignId }
            val f = folder(j).apply { mkdirs() }
            val names = mutableListOf<String>()
            for (u in picked) {
                val dest = File(f, u.name)
                if (tryOrNull { u.copyTo(dest, overwrite = true) } != null) names.add(u.name)
            }
            j = j.copy(newFiles = names)
            jobs = jobs + j
            persist()
        }
        Notifier.scheduleQueueReminder(j)
        scheduleWork(ctx)
    }

    fun discard(id: String) {
        ensure()
        synchronized(lock) {
            jobs.firstOrNull { it.id == id }?.let { tryOrNull { folder(it).deleteRecursively() } }
            jobs = jobs.filter { it.id != id }
            persist()
        }
        Notifier.cancelQueueReminder(id)
    }

    /** Used on sign out */
    fun clear() {
        ensure()
        synchronized(lock) {
            jobs.forEach { Notifier.cancelQueueReminder(it.id) }
            jobs = emptyList()
            tryOrNull { dir.deleteRecursively() }
        }
        WorkManager.getInstance(Prefs.appContext).cancelUniqueWork(WORK)
    }

    /** Retry a job the site refused earlier */
    fun retryNow(id: String) {
        ensure()
        update(id) { it.copy(error = null) }
        jobs.firstOrNull { it.id == id }?.let { Notifier.scheduleQueueReminder(it) }   // waiting again
        scope.launch { flush() }
    }

    /** Sends everything waiting. Safe to call any time (app opened, connection back, WorkManager). */
    suspend fun flush() {
        ensure()
        if (MoodleAPI.token.isEmpty() || jobs.none { it.error == null }) return
        if (!flushLock.tryLock()) return
        try {
            var sentAny = false
            for (j in jobs.filter { it.error == null }) {
                try {
                    MoodleAPI.runJob(j, files(j))
                    synchronized(lock) {
                        tryOrNull { folder(j).deleteRecursively() }
                        jobs = jobs.filter { it.id != j.id }
                        persist()
                    }
                    Notifier.cancelQueueReminder(j.id)
                    sentAny = true
                    val title = when {
                        j.kind == JobKind.REMOVE -> "Submission removed: ${j.name}"
                        j.submit -> "Submitted: ${j.name}"
                        else -> "Saved: ${j.name}"
                    }
                    Notifier.notify("queue.${j.id}", title, "Sent now that you're back online.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isOfflineError(e)) break   // still no connection: WorkManager / the network callback will try again
                    // the site said no: keep it, with the reason
                    update(j.id) { it.copy(error = e.message ?: "Couldn't send") }
                    Notifier.cancelQueueReminder(j.id)   // refused: no point nagging
                    Notifier.notify("queue.${j.id}", "Couldn't send: ${j.name}",
                        (e.message ?: "") + " Open the assignment to retry or discard it.")
                }
            }
            if (sentAny) sentTick++
        } finally { flushLock.unlock() }
    }

    // MARK: WorkManager (runs when a connection exists, even if the app was closed)

    private const val WORK = "offline-queue"

    fun scheduleWork(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<QueueFlushWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, req)
    }
}

class QueueFlushWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        OfflineQueue.flush()
        // something still waiting (the connection dropped again mid-send): try again later
        return if (OfflineQueue.waiting && runAttemptCount < 20) Result.retry() else Result.success()
    }
}

// MARK: - Note on the assignment screen

@Composable
fun QueuedNote(assignId: Int) {
    val j = OfflineQueue.jobs.firstOrNull { it.assignId == assignId } ?: return
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Theme.surface2).border(1.dp, Theme.line, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Icon(if (j.error == null) Icons.Filled.Schedule else Icons.Filled.Warning, null, tint = Theme.muted,
                modifier = Modifier.size(18.dp))
            T(if (j.error == null)
                "Waiting for internet \u00B7 your ${if (j.kind == JobKind.REMOVE) "removal" else if (j.submit) "submission" else "changes"} will be sent automatically"
              else "Couldn't send: ${j.error}", Theme.muted, 12, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (j.error != null) {
                T("Retry", Theme.accent, 12, FontWeight.SemiBold, Modifier.clickable { OfflineQueue.retryNow(j.id) }.padding(vertical = 4.dp))
                T("Discard", Tone.red, 12, FontWeight.SemiBold, Modifier.clickable { OfflineQueue.discard(j.id) }.padding(vertical = 4.dp))
            } else {
                T("Cancel", Tone.red, 12, FontWeight.SemiBold, Modifier.clickable { OfflineQueue.discard(j.id) }.padding(vertical = 4.dp))
            }
        }
    }
}
