package com.afiq.italeem

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Local notifications (port of NotificationManager.swift):
 *  1. To-dos due in 24 h and 2. assignments due in 24 h: scheduled ahead of time with WorkManager, so they fire
 *     even when the app is closed (Android may delay them a few minutes while the phone is dozing).
 *  3. New messages / alerts / announcements: found by polling, every 15 min in the background
 *     (WorkManager's minimum) and every 60 s while the app is open.
 */
object Notifier {
    const val CH_ALERTS = "alerts"
    const val CH_DUE = "due"
    private const val DAY = 24 * 3600L
    private const val MAX_PER_TYPE = 40

    private val plain get() = Prefs.plain

    // MARK: Setup

    fun setup(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val m = ctx.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(CH_ALERTS, "Messages and alerts", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "New messages, announcements and forum posts" })
        m.createNotificationChannel(NotificationChannel(CH_DUE, "Deadline reminders", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "To-dos and assignments due within 24 hours" })
    }

    /** Android 13+ asks for permission at runtime; older versions always allow */
    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    // MARK: Showing

    fun show(ctx: Context, id: String, channel: String, title: String, body: String) {
        if (!canPost(ctx)) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(body.take(160))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(160)))
            .setPriority(if (channel == CH_DUE) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id.hashCode(), n) } catch (e: SecurityException) { /* permission revoked */ }
    }

    /** A plain notification shown right away (used when offline changes have been sent) */
    fun notify(id: String, title: String, body: String, channel: String = CH_ALERTS) =
        show(Prefs.appContext, id, channel, title, body)

    // MARK: 1 + 2. Deadline reminders

    private class Entry(val key: String, val title: String, val body: String, val due: Long)

    fun scheduleTodos(items: List<TodoItem>) {
        schedule("due.todo.", items.filter { it.completedAt == null && it.deleted != true }.map {
            Entry(it.id, "To-do due within 24 hours", listOfNotNull(it.title, it.courseName).joinToString(" \u00B7 "), it.due)
        })
    }

    fun scheduleAssignments(items: List<AssignItem>) {
        // status == null: couldn't load, don't guess
        schedule("due.assign.", items.filter { it.status != null && !it.submitted && it.due > 0 }.map {
            Entry(it.id.toString(), "Assignment due within 24 hours",
                listOf(it.a.name, it.courseName).filter { s -> s.isNotEmpty() }.joinToString(" \u00B7 "), it.due)
        })
    }

    /** 1 hour before each upcoming Noticeboard entry (falls back to 8:00 AM if no start time is set). */
    fun scheduleNoticeboard(items: List<DailyEntry>) {
        val ctx = Prefs.appContext
        val wm = WorkManager.getInstance(ctx)
        val prefix = "notice.1h."
        val setKey = "sched.$prefix"
        stringSet(setKey).forEach { wm.cancelUniqueWork(prefix + it) }

        val now = System.currentTimeMillis() / 1000L
        val done = stringSet("notice.1h.done")
            .filter { (it.substringAfterLast('@').toLongOrNull() ?: 0L) > now }
            .toMutableSet()
        val scheduled = mutableSetOf<String>()
        val timeFmt = DateFormat.getTimeInstance(DateFormat.SHORT)

        val upcoming = items
            .asSequence()
            .filter { !it.hidden && it.relevantDateMillis != null }
            .mapNotNull { e ->
                val dayMs = e.relevantDateMillis ?: return@mapNotNull null
                val startMin = if (e.newDateMillis != null) (e.newStartMin ?: e.startMin) else e.startMin
                val eventSec = (dayMs + (startMin ?: (8 * 60)) * 60_000L) / 1000L
                if (eventSec <= now) return@mapNotNull null
                Triple(e, eventSec, startMin != null)
            }
            .sortedBy { it.second }
            .take(MAX_PER_TYPE)
            .toList()

        for ((e, eventSec, hasTime) in upcoming) {
            val doneKey = "$prefix${e.id}@$eventSec"
            val fireAt = eventSec - 3600L
            val delay: Long
            val title: String
            if (fireAt > now) {
                delay = fireAt - now
                title = "${e.kind.title} in 1 hour"
                done.add(doneKey)
            } else {
                if (doneKey in done) continue
                delay = 5L
                title = "${e.kind.title} soon"
                done.add(doneKey)
            }
            val parts = listOfNotNull(
                e.courseName?.takeIf { it.isNotBlank() }?.let { cleanSubject(it) },
                e.summary.takeIf { it.isNotBlank() },
                e.venue?.takeIf { it.isNotBlank() }
            ).distinct()
            val bodyBase = parts.joinToString(" \u00B7 ").ifEmpty { e.kind.title }
            val body = if (hasTime) "$bodyBase \u00B7 ${timeFmt.format(Date(eventSec * 1000L))}" else bodyBase
            val data = Data.Builder()
                .putString("id", prefix + e.id)
                .putString("channel", CH_DUE)
                .putString("title", title)
                .putString("body", body)
                .build()
            wm.enqueueUniqueWork(
                prefix + e.id,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<NotifyWorker>()
                    .setInitialDelay(delay, TimeUnit.SECONDS)
                    .setInputData(data)
                    .build()
            )
            scheduled.add(e.id)
        }
        plain.edit().putStringSet(setKey, scheduled).putStringSet("notice.1h.done", done).apply()
    }

    private fun stringSet(key: String): MutableSet<String> = (plain.getStringSet(key, emptySet()) ?: emptySet()).toMutableSet()

    private fun schedule(prefix: String, entries: List<Entry>) {
        val ctx = Prefs.appContext
        val wm = WorkManager.getInstance(ctx)
        val setKey = "sched.$prefix"
        // forget what was scheduled last time; whatever is still valid is scheduled again below
        stringSet(setKey).forEach { wm.cancelUniqueWork(prefix + it) }

        val now = System.currentTimeMillis() / 1000
        // "key@due": a changed due date counts as a new reminder. Entries whose due date has passed are dropped.
        val done = stringSet("due.done").filter { (it.substringAfterLast('@').toLongOrNull() ?: 0L) > now }.toMutableSet()
        val scheduled = mutableSetOf<String>()
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)

        for (e in entries.filter { it.due > now }.sortedBy { it.due }.take(MAX_PER_TYPE)) {
            val doneKey = "$prefix${e.key}@${e.due}"
            val fireAt = e.due - DAY
            val delay: Long
            if (fireAt > now) {
                delay = fireAt - now
                done.add(doneKey)
            } else {
                // Already inside the 24 h window: remind once, right away
                if (doneKey in done) continue
                done.add(doneKey)
                delay = 5
            }
            val data = Data.Builder()
                .putString("id", prefix + e.key)
                .putString("channel", CH_DUE)
                .putString("title", e.title)
                .putString("body", e.body + " \u00B7 due " + fmt.format(Date(e.due * 1000)))
                .build()
            wm.enqueueUniqueWork(prefix + e.key, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<NotifyWorker>().setInitialDelay(delay, TimeUnit.SECONDS).setInputData(data).build())
            scheduled.add(e.key)
        }
        plain.edit().putStringSet(setKey, scheduled).putStringSet("due.done", done).apply()
    }

    // MARK: 1b. Queued offline submission still waiting before its deadline

    /** 1 h before the due time: tells the user to open the app so the waiting change gets sent. Cancelled when the
     *  job is sent, discarded or refused by the site (see OfflineQueue). */
    private const val QUEUE_REMIND_BEFORE = 3600L

    fun scheduleQueueReminder(job: SubmissionJob) {
        cancelQueueReminder(job.id)
        val due = job.due ?: return
        if (due <= 0) return
        val now = System.currentTimeMillis() / 1000
        val fireAt = due - QUEUE_REMIND_BEFORE
        if (fireAt <= now) return
        val what = if (job.kind == JobKind.SAVE && job.submit) "Your submission is" else "Your changes are"
        val data = Data.Builder()
            .putString("id", "queue.remind.${job.id}")
            .putString("channel", CH_DUE)
            .putString("title", "Still waiting to be sent: ${job.name}")
            .putString("body", "$what saved on your phone but not sent yet. Open the app while online to send it. Due " +
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(due * 1000)) + ".")
            .build()
        WorkManager.getInstance(Prefs.appContext).enqueueUniqueWork("queue.remind.${job.id}", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<NotifyWorker>().setInitialDelay(fireAt - now, TimeUnit.SECONDS).setInputData(data).build())
    }

    fun cancelQueueReminder(jobId: String) {
        val ctx = Prefs.appContext
        WorkManager.getInstance(ctx).cancelUniqueWork("queue.remind.$jobId")
        NotificationManagerCompat.from(ctx).cancel("queue.remind.$jobId".hashCode())
    }

    // MARK: 3. New messages / alerts / announcements

    @Volatile private var checking = false

    suspend fun checkIncoming(uid: Int) {
        if (uid <= 0 || checking || MoodleAPI.token.isEmpty()) return
        checking = true
        try {
            checkAlerts(uid)
            checkMessages(uid)
        } finally { checking = false }
    }

    private fun norm(s: String) = s.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private suspend fun checkAlerts(uid: Int) {
        val r = tryOrNull { MoodleAPI.call<NotifResp>("message_popup_get_popup_notifications", mapOf("useridto" to uid)) } ?: return
        val hadLast = plain.contains("notif.lastId")
        val last = plain.getInt("notif.lastId", 0)
        plain.edit().putInt("notif.lastId", maxOf(r.notifications.maxOfOrNull { it.id } ?: 0, last)).apply()
        if (!hadLast) return   // very first run: remember what exists, don't notify for old items

        AppPreferences.loadIfNeeded()
        val muted = AppPreferences.mutedCourses.map { it.lowercase() }.filter { it.isNotBlank() }
        val groups = AlertsFilter.group(
            r.notifications,
            dedupe = AppPreferences.dedupeAlerts,
            stack = AppPreferences.stackAlertThreads
        )
        // Only notify when the newest item in a group is fresh & unread, and no older item from the same
        // duplicate/thread group was already seen (suppresses follow-up/duplicate pushes).
        val freshGroups = groups.filter { g ->
            g.primary.id > last &&
                g.primary.read != true &&
                g.extras.none { it.id <= last } &&
                muted.none { m ->
                    val hay = ((g.primary.subject ?: "") + " " + (g.primary.smallmessage ?: "")).lowercase()
                    hay.contains(m)
                }
        }.sortedBy { it.primary.id }

        for (g in freshGroups.takeLast(5)) {
            val n = g.primary
            val text = ((n.subject ?: "") + " " + (n.smallmessage ?: "")).lowercase()
            val title = if (n.component == "mod_forum") {
                if (text.contains("announcement") || text.contains("news")) "New announcement" else "New forum post"
            } else "New alert"
            // Moodle often sends the same sentence as both "subject" and "smallmessage":
            // only show the second line when it adds something new.
            val subject = (n.subject ?: "").plainText
            val detail = (n.smallmessage ?: "").plainText
            var body = subject
            if (detail.isNotEmpty()) {
                val a = norm(subject); val b = norm(detail)
                if (a.isEmpty()) body = detail
                else if (b == a || a.contains(b)) { /* same text: keep one copy */ }
                else if (b.contains(a)) body = detail   // detail already includes the subject
                else body += "\n" + detail
            }
            notify("alert.${n.id}", title, body)
        }
    }

    private suspend fun checkMessages(uid: Int) {
        val r = tryOrNull {
            MoodleAPI.call<ChatConvResp>("core_message_get_conversations", mapOf("userid" to uid, "limitfrom" to 0, "limitnum" to 50))
        } ?: return
        val savedRaw = plain.getString("msg.seen", null)
        val firstRun = savedRaw == null
        val seen = tryOrNull { JSONObject(savedRaw ?: "{}") } ?: JSONObject()

        for (c in r.conversations) {
            if (c.type == 3) continue   // notes to self
            val m = c.messages?.maxByOrNull { it.id } ?: continue
            val prev = seen.optInt(c.id.toString(), 0)
            seen.put(c.id.toString(), maxOf(prev, m.id))
            if (!firstRun && m.id > prev && c.unread > 0 && m.useridfrom != uid) {
                notify("msg.${m.id}", c.title, m.text?.plainText?.ifEmpty { null } ?: "New message")
            }
        }
        plain.edit().putString("msg.seen", seen.toString()).apply()
    }

    fun resetState() {
        val wm = WorkManager.getInstance(Prefs.appContext)
        for (prefix in listOf("due.todo.", "due.assign.", "notice.1h.")) stringSet("sched.$prefix").forEach { wm.cancelUniqueWork(prefix + it) }
        val e = plain.edit()
        plain.all.keys.filter { it.startsWith("sched.") || it == "due.done" || it == "notice.1h.done" || it == "notif.lastId" || it == "msg.seen" }
            .forEach { e.remove(it) }
        e.apply()
    }
}

/** Fires one scheduled reminder */
class NotifyWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val d = inputData
        val id = d.getString("id") ?: return Result.success()
        val ch = d.getString("channel") ?: Notifier.CH_DUE
        // Reflect the latest state: a to-do completed after scheduling should not nag
        if (id.startsWith("due.todo.")) {
            val tid = id.removePrefix("due.todo.")
            if (TodoStore.visible().none { it.id == tid && it.completedAt == null }) return Result.success()
        }
        val t = d.getString("title") ?: return Result.success()
        Notifier.notify(id, t, d.getString("body") ?: "", ch)
        return Result.success()
    }
}
