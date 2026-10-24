package com.afiq.italeem

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import java.util.Calendar
import java.util.concurrent.TimeUnit

// MARK: - Auto attendance in the background (replaces the iOS server, Server/worker.js)
//
// Battery: nothing polls. WorkManager holds ONE one-time request for the earliest pending job (initial delay = time left,
// network required). When it fires it submits every due job, then queues the next one. A light periodic request
// ("autoatt-plan", once a day, network required, only while the feature is on) re-reads the attendance pages for new
// sessions; the app also does that whenever it is opened.
//   * Nothing is scheduled when the master switch is off or no subject is ticked (the requests are cancelled).
//   * Android (Doze) may run a job a few minutes late; jobs are retried every 2 minutes until 10 minutes after the window.

class AutoSubmitResult(val ok: Boolean, val msg: String, val fatal: Boolean = false)

object AutoAttScheduler {
    private const val NEXT = "autoatt-next"
    private const val PLAN = "autoatt-plan"
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** (Re)arms WorkManager for the earliest pending job. Safe to call any time; it only enqueues or cancels. */
    fun schedule(ctx: Context, fromWorker: Boolean = false) {
        val wm = WorkManager.getInstance(ctx)
        val on = AutoAttendance.current().master && AutoAttendance.enabledCount > 0
        val pending = if (on) AutoAttendance.currentJobs().filter { it.state == "pending" } else emptyList()

        if (pending.isEmpty()) {
            if (!fromWorker) wm.cancelUniqueWork(NEXT)
        } else {
            val at = pending.minOf { it.runAt }
            val delay = (at - System.currentTimeMillis()).coerceAtLeast(0L)
            val req = OneTimeWorkRequestBuilder<AutoAttendanceWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(online)
                .build()
            // From inside the worker the new request is queued after the running one instead of cancelling it
            wm.enqueueUniqueWork(NEXT, if (fromWorker) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, req)
        }

        if (on) {
            val plan = PeriodicWorkRequestBuilder<AutoAttendancePlanWorker>(24, TimeUnit.HOURS).setConstraints(online).build()
            wm.enqueueUniquePeriodicWork(PLAN, ExistingPeriodicWorkPolicy.KEEP, plan)
        } else wm.cancelUniqueWork(PLAN)
    }

    fun cancelAll(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.cancelUniqueWork(NEXT)
        wm.cancelUniqueWork(PLAN)
    }
}

/** Runs at the moment a job is due: submits every job that is due, then queues the next one. */
class AutoAttendanceWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val uid = Prefs.loadSite()?.userid ?: return Result.success()
        if (MoodleAPI.token.isEmpty() || !AutoAttendance.current().master) return Result.success()
        val now = System.currentTimeMillis()
        val list = AutoAttendance.currentJobs().toMutableList()
        for (i in list.indices) {
            val j = list[i]
            if (j.state != "pending") continue
            if (now > j.to + AutoAttendance.GRACE) { list[i] = j.copy(state = "failed", msg = (j.msg ?: "Window passed") + " (gave up)"); continue }
            if (j.runAt > now) continue
            val r = try { AutoAttSubmitter.submit(uid, j) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { AutoSubmitResult(false, "Error: ${e.message}") }
            list[i] = when {
                r.ok -> j.copy(state = "done", msg = r.msg)
                r.fatal -> j.copy(state = "failed", msg = r.msg)
                else -> j.copy(msg = r.msg, runAt = System.currentTimeMillis() + AutoAttendance.RETRY)   // try again shortly
            }
        }
        AutoAttendance.putJobs(list)
        AutoAttScheduler.schedule(applicationContext, fromWorker = true)
        return Result.success()
    }
}

/** Once a day: look for new sessions on the attendance pages of the ticked subjects */
class AutoAttendancePlanWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val uid = Prefs.loadSite()?.userid ?: return Result.success()
        if (MoodleAPI.token.isEmpty()) return Result.success()
        tryOrNull { AutoAttendance.refreshAndPlan(uid, force = true) }
        return Result.success()
    }
}

/** Presses "Submit attendance" (status Present) like the iOS server did, using the app's own web session. */
object AutoAttSubmitter {
    private class Page(val url: String, val text: String)
    private class Link(val href: String, val at: Int)

    private fun decode(s: String) = s.replace("&amp;", "&").replace(Regex("&#0*38;"), "&").replace("&quot;", "\"").replace(Regex("&#0*39;"), "'")
    private fun resolve(base: String, rel: String) = java.net.URL(java.net.URL(base), rel).toString()

    /** GET (redirects followed). Null when the site sent us to the login page. */
    private suspend fun get(url: String): Page? = withContext(Dispatchers.IO) {
        MoodleAPI.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.request.url.encodedPath.contains("/login/")) null else Page(r.request.url.toString(), r.body?.string() ?: "")
        }
    }

    private fun submitLinks(html: String): List<Link> =
        Regex("href=\"([^\"]*attendance\\.php\\?[^\"]*sessid=\\d+[^\"]*)\"", RegexOption.IGNORE_CASE).findAll(html)
            .map { Link(decode(it.groupValues[1]), it.range.first) }.toList()

    private suspend fun attendancePage(uid: Int, url: String): Page? {
        for (view in listOf<String?>(null, "4")) {
            val u = if (view == null) url else withView(url, view)
            var page = get(u)
            if (page == null) {
                // no web session: ask the site for a one-time sign-in link (respects Moodle's 6-minute limit)
                val al = MoodleAPI.autologin(u, uid)
                if (al != u) page = get(al)
            }
            if (page == null) return null
            if (submitLinks(page.text).isNotEmpty() || view != null) return page
        }
        return null
    }

    suspend fun submit(uid: Int, j: AutoJob): AutoSubmitResult {
        val page = attendancePage(uid, j.url) ?: return AutoSubmitResult(false, "Couldn't open the attendance page (open the app once to sign in again)")
        val links = submitLinks(page.text)
        if (links.isEmpty()) return AutoSubmitResult(false, "No \"Submit attendance\" link yet (not open, already taken, or not self-submission)")

        // several sessions on the page: take the one whose row shows the class day
        val cal = Calendar.getInstance().apply { timeInMillis = j.from }
        val mon = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[cal.get(Calendar.MONTH)]
        val dayRe = Regex("\\b${cal.get(Calendar.DAY_OF_MONTH)}\\s*$mon", RegexOption.IGNORE_CASE)
        var pick = links[0]
        for (l in links) {
            val rs = page.text.lastIndexOf("<tr", l.at)
            val re = page.text.indexOf("</tr>", l.at)
            if (rs >= 0 && re > rs && dayRe.containsMatchIn(page.text.substring(rs, re).replace(Regex("<[^>]+>"), " "))) { pick = l; break }
        }

        val formPage = get(resolve(page.url, pick.href)) ?: return AutoSubmitResult(false, "Couldn't open the submit form")
        val f = Regex("<form[^>]*action=\"([^\"]*attendance\\.php[^\"]*)\"[^>]*>([\\s\\S]*?)</form>", RegexOption.IGNORE_CASE).find(formPage.text)
            ?: return AutoSubmitResult(false, "Submit form not found")
        val action = resolve(formPage.url, decode(f.groupValues[1]))
        val inner = f.groupValues[2]
        if (Regex("name=\"studentpassword\"", RegexOption.IGNORE_CASE).containsMatchIn(inner))
            return AutoSubmitResult(false, "This session needs a password; auto-submit can't do that", fatal = true)

        val body = FormBody.Builder()
        var status: String? = null
        var firstRadio: String? = null
        for (m in Regex("<input\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(inner)) {
            val t = m.value
            fun attr(n: String) = Regex("\\b$n=\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)
            val type = (attr("type") ?: "text").lowercase()
            val name = attr("name") ?: continue
            val value = decode(attr("value") ?: "")
            when {
                type == "hidden" -> body.add(name, value)
                type == "submit" -> body.add(name, value.ifEmpty { "Submit" })
                type == "radio" && name == "status" -> {
                    if (firstRadio == null) firstRadio = value
                    val id = attr("id")
                    var label = ""
                    if (id != null) Regex("<label[^>]*for=\"$id\"[^>]*>([\\s\\S]*?)</label>", RegexOption.IGNORE_CASE).find(inner)?.let { label = it.groupValues[1] }
                    if (label.isEmpty()) label = inner.substring(m.range.last + 1, minOf(inner.length, m.range.last + 121))
                    if (status == null && Regex("present", RegexOption.IGNORE_CASE).containsMatchIn(label.replace(Regex("<[^>]+>"), " "))) status = value
                }
            }
        }
        val chosen = status ?: firstRadio ?: return AutoSubmitResult(false, "No status options on the form")
        body.add("status", chosen)

        val code = withContext(Dispatchers.IO) {
            MoodleAPI.client.newCall(Request.Builder().url(action).post(body.build()).build()).execute().use { it.code }
        }
        if (code >= 400) return AutoSubmitResult(false, "Site answered $code")

        // verify: the link for this session should be gone
        val sess = Regex("sessid=(\\d+)").find(pick.href)?.groupValues?.get(1)
        val after = try { attendancePage(uid, j.url) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (sess != null && after != null && submitLinks(after.text).any { it.href.contains("sessid=$sess") })
            return AutoSubmitResult(false, "Sent, but the site still shows the Submit link")
        return AutoSubmitResult(true, "Submitted at " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
    }
}
