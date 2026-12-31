package com.afiq.italeem

import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

// MARK: - Offline support (full port of the iOS Offline.swift)
//
// Every read-only call to iTa'leem (courses, course contents, assignments, quizzes, forums, alerts, grades ...)
// is saved to disk after it succeeds. A screen then opens in two steps:
//   1. it is filled straight from the saved copy (no waiting, works with no internet)  -> OfflineCache.paint
//   2. the normal online request runs and replaces it as soon as the answer arrives
// If the request fails (no internet, server error) or takes longer than OfflineQuality.waitLimitMs (4 s on a good
// connection, 1.5 s when it has been slow, 1 s when it has been unstable) the saved copy is used instead.
// A late request is not thrown away: when its answer arrives it is saved and every open screen swaps to it at once
// (OfflineCache.freshTick). A small pill at the top says "Offline" or "Website is slow / connection unstable".

/** How a call to MoodleAPI.raw behaves; carried in the coroutine context. */
class OfflineMode(val cacheOnly: Boolean, val background: Boolean, val forceLive: Boolean = false) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<OfflineMode>
}

object OfflineModes {
    /** Answer from the saved copy only and never touch the network (silent when nothing is saved) */
    val CacheOnly = OfflineMode(cacheOnly = true, background = false)
    /** Background job: always ask the site (no saved-copy shortcut, no pill, no fallback) so the copy gets refreshed */
    val Background = OfflineMode(cacheOnly = false, background = true)
    /** Pull-to-refresh: bypass SWR cache and fetch live from the site */
    val ForceLive = OfflineMode(cacheOnly = false, background = false, forceLive = true)
}

/** Thrown in cache-only mode when nothing is saved. It is a cancellation, so a screen's load simply stops quietly. */
class NoSavedCopy : CancellationException("No saved copy")

/** Like tryOrNull, but also treats "nothing saved" as null (for loops where one missing item shouldn't stop the rest) */
inline fun <T> tryOrNullSaved(block: () -> T): T? =
    try { block() } catch (e: NoSavedCopy) { null } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

// MARK: - Connection quality
//
// Every answer from the site is timed. The last few results decide how long the app is willing to wait before it
// shows the saved copy instead:
//   good ........ 4 s
//   slow ........ 1.5 s   (2 of the last 5 answers took 1.5 s or more)
//   unstable .... 1 s     (2 of the last 5 requests failed, or the connection dropped out)
// Results older than 90 seconds are forgotten, so the app tries the normal wait again after a quiet moment.

enum class ConnectionQuality { GOOD, SLOW, UNSTABLE }

object OfflineQuality {
    private class Sample(val at: Long, val seconds: Double, val failed: Boolean)

    private val samples = ArrayList<Sample>()
    private const val SLOW_SECONDS = 1.5
    private const val MEMORY_MS = 90_000L
    private val main = Handler(Looper.getMainLooper())

    /** true while the connection has been slow or unstable lately (drives the pill) */
    var slow by mutableStateOf(false)
        private set

    fun record(seconds: Double, bytes: Int) {
        // a big answer (course contents) is slow because of its size, not because of the connection
        add(Sample(System.currentTimeMillis(), if (bytes > 100_000) minOf(seconds, 1.0) else seconds, false))
    }

    fun recordFailure() = add(Sample(System.currentTimeMillis(), 0.0, true))

    private fun add(s: Sample) {
        synchronized(samples) {
            samples.add(s)
            while (samples.size > 12) samples.removeAt(0)
        }
        publish()
        // forget old results (and hide the pill) once they have expired, even if nothing else is requested
        main.postDelayed({ publish() }, MEMORY_MS + 1000)
    }

    val quality: ConnectionQuality
        get() = synchronized(samples) {
            val now = System.currentTimeMillis()
            val recent = samples.filter { now - it.at < MEMORY_MS }.takeLast(5)
            when {
                recent.count { it.failed } >= 2 -> ConnectionQuality.UNSTABLE
                recent.count { it.seconds >= SLOW_SECONDS } >= 2 -> ConnectionQuality.SLOW
                else -> ConnectionQuality.GOOD
            }
        }

    /** How long a request with a saved copy may take before the saved copy is shown instead */
    val waitLimitMs: Long
        get() = when (quality) {
            ConnectionQuality.GOOD -> 4000L
            ConnectionQuality.SLOW -> 1500L
            ConnectionQuality.UNSTABLE -> 1000L
        }

    private fun publish() {
        val s = quality != ConnectionQuality.GOOD
        if (slow != s) slow = s
    }
}

// MARK: - Disk store

object OfflineCache {
    /** True while saved data is being shown instead of live data (drives the pill) */
    var showing by mutableStateOf(false)

    /** Bumped when a late answer was saved and it differs from what is on screen: screens re-read the saved copy */
    var freshTick by mutableIntStateOf(0)
        private set

    /** Bumped when the site answers again after saved data was shown: screens reload */
    var backOnlineTick by mutableIntStateOf(0)
        private set

    /** Owns the requests that must outlive a screen (a late answer is still saved) */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var enabled: Boolean
        get() = Prefs.plain.getBoolean("offline.enabled", true)
        set(v) { Prefs.plain.edit().putBoolean("offline.enabled", v).apply() }

    /** May the background download use mobile data? (off = it waits for Wi-Fi) */
    var mobileData: Boolean
        get() = Prefs.plain.getBoolean("offline.mobileData", true)
        set(v) { Prefs.plain.edit().putBoolean("offline.mobileData", v).apply() }

    /** When the last full download finished (ms since 1970, 0 = never) */
    var lastDownload: Long
        get() = Prefs.plain.getLong("offline.lastDownload", 0L)
        set(v) { Prefs.plain.edit().putLong("offline.lastDownload", v).apply() }

    // Reads only. Writes (submit, mark read, star ...), the one-time auto-login key, the change check and the
    // unread counters must always be live.
    private val neverSaved = listOf("autologin", "updates_since", "unread_conversation_counts", "unread_popup_notification_count")

    private const val MEM_MAX = 120
    const val SWR_TTL_MS = 45_000L
    private val memCache = object : LinkedHashMap<String, Pair<String, Long>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Long>>?): Boolean = size > MEM_MAX
    }

    fun isMemCacheable(fn: String) = fn.contains("_get_") && neverSaved.none { fn.contains(it) }

    fun memGet(key: String): Pair<String, Long>? = synchronized(memCache) { memCache[key] }

    /** Saves an answer in memory. Returns true when it differs from the previous in-memory copy. */
    fun memPut(key: String, text: String): Boolean = synchronized(memCache) {
        val old = memCache[key]?.first
        memCache[key] = text to System.currentTimeMillis()
        old != text
    }

    fun isCacheable(fn: String) = enabled && isMemCacheable(fn)

    fun key(fn: String, params: Map<String, Any?>) = fn + params.toString()

    private val dir: File get() = File(Prefs.appContext.filesDir, "offline").apply { mkdirs() }

    private fun file(key: String): File {
        val d = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return File(dir, d.joinToString("") { "%02x".format(it) })
    }

    /** Saves an answer. Returns true when it differs from the copy that was saved before (or there was none). */
    fun store(fn: String, params: Map<String, Any?>, text: String): Boolean {
        if (!isMemCacheable(fn)) return false
        val k = key(fn, params)
        val memChanged = memPut(k, text)
        if (!enabled) return memChanged
        return tryOrNull {
            val f = file(k)
            val old = if (f.exists()) f.readText() else null
            if (old == text) { f.setLastModified(System.currentTimeMillis()); false }   // unchanged: just note it was checked now
            else { f.writeText(text); true }
        } ?: memChanged
    }

    fun fallback(fn: String, params: Map<String, Any?>): String? {
        if (!isMemCacheable(fn)) return null
        val k = key(fn, params)
        memGet(k)?.let { return it.first }
        if (!enabled) return null
        return tryOrNull {
            file(k).takeIf { it.exists() }?.let { f ->
                val text = f.readText()
                synchronized(memCache) { memCache[k] = text to f.lastModified() }
                text
            }
        }
    }

    fun has(fn: String, params: Map<String, Any?>): Boolean {
        if (!isMemCacheable(fn)) return false
        val k = key(fn, params)
        if (memGet(k) != null) return true
        return enabled && (tryOrNull { file(k).exists() } ?: false)
    }

    /** When the saved answer was last written or confirmed unchanged (ms), null when nothing is saved */
    fun savedAt(fn: String, params: Map<String, Any?>): Long? =
        tryOrNull { file(key(fn, params)).takeIf { it.exists() }?.lastModified() }

    fun ageMs(fn: String, params: Map<String, Any?>): Long? = savedAt(fn, params)?.let { System.currentTimeMillis() - it }

    /** Space used by the saved data ("944 KB"), empty when nothing is saved */
    fun sizeText(): String {
        val b = tryOrNull { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } } ?: 0L
        return if (b <= 0) "" else Formatter.formatShortFileSize(Prefs.appContext, b)
    }

    fun clear() {
        synchronized(memCache) { memCache.clear() }
        tryOrNull { dir.deleteRecursively() }
        showing = false
        // nothing is saved any more: the next account / switching it on again downloads straight away
        Prefs.plain.edit().remove("offline.nextDownload").remove("offline.lastDownload").apply()
    }

    // ---- saved-copy-first ----

    /** Runs `body` once against the saved copy only (memory or disk, instant, silent when nothing is saved), so a screen
     *  can show last time's data first. Call the real load right after it. */
    suspend fun paint(body: suspend () -> Unit) {
        try {
            withContext(OfflineModes.CacheOnly) { body() }
        } catch (e: NoSavedCopy) { /* nothing saved yet: the real load follows */ }
    }

    // ---- requests that are still on their way ----
    // One network request per saved answer at a time: a screen asking again while the first one is still on its way
    // joins it instead of sending another one. The request lives in appScope, so leaving a screen doesn't throw it away.

    private val inflight = HashMap<String, Deferred<String>>()
    private val stale = HashSet<String>()

    fun join(key: String, run: suspend () -> String): Deferred<String> = synchronized(inflight) {
        inflight[key] ?: appScope.async {
            try { run() } finally { synchronized(inflight) { inflight.remove(key) } }
        }.also { inflight[key] = it }
    }

    /** The saved copy was shown for this request because the site was too slow: when the answer comes, tell the screens */
    fun markStale(key: String) { synchronized(stale) { stale.add(key) } }

    /** A live answer arrived and was saved. */
    fun live(fn: String, params: Map<String, Any?>, text: String) {
        val changed = store(fn, params, text)
        val wasStale = synchronized(stale) { stale.remove(key(fn, params)) }
        if (wasStale) {
            if (showing) showing = false
            if (changed) announceFresh()
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var pending = false

    /** Several answers arriving together send one message */
    private fun announceFresh() {
        main.post {
            if (pending) return@post
            pending = true
            main.postDelayed({ pending = false; freshTick++ }, 100)
        }
    }

    /** The site answered in time while saved data was on screen: screens reload */
    fun markOnline() {
        if (showing) { showing = false; backOnlineTick++ }
    }
}

/**
 * Put this where a screen used to have `LaunchedEffect(key) { load() }`.
 * Saved copy first (instant), then the real load; when a slow answer lands later the screen swaps to it, and when the
 * site is back after saved data was shown the screen reloads.
 */
@Composable
fun SavedFirstEffect(key: Any?, load: suspend () -> Unit) {
    val cur by rememberUpdatedState(load)
    val fresh0 = remember { OfflineCache.freshTick }
    val online0 = remember { OfflineCache.backOnlineTick }
    LaunchedEffect(key) { OfflineCache.paint { cur() }; cur() }
    LaunchedEffect(OfflineCache.freshTick) { if (OfflineCache.freshTick != fresh0) OfflineCache.paint { cur() } }
    LaunchedEffect(OfflineCache.backOnlineTick) { if (OfflineCache.backOnlineTick != online0) cur() }
}

// MARK: - Background download
//
// What is downloaded, and when (nothing is fetched twice for the same reason):
//   One download about every 3 days (random 2.5-3.5 days when the app is open, plus a 3-day WorkManager job).
//   course lists, notifications, assignments (+ every submission status), quizzes (+ your attempts), grades,
//   every forum of every course (announcements first) with its newest posts ... downloaded
//   course contents ..... a cheap "did anything change?" check first (core_course_get_updates_since); the full
//                         contents are only downloaded when it says yes. If the site doesn't support that check they
//                         are downloaded when older than 2 days. A copy older than 7 days is replaced either way.

object OfflinePrefetch {
    @Volatile private var running = false

    /** true while a download is running (for the Offline support screen) */
    var active by mutableStateOf(false)
        private set
    var progress by mutableStateOf("")
        private set

    private const val NEXT = "offline.nextDownload"
    private const val H = 3_600_000L
    private const val LIST_MAX_AGE = 58 * H
    private const val FRESH_AGE = 10 * 60_000L
    private const val NO_CHECK_AGE = 48 * H
    private const val SAFETY_AGE = 7 * 24 * H

    @Volatile private var updatesSupported = true

    /** Online, and on Wi-Fi unless the user allowed mobile data */
    val canDownload: Boolean get() = OfflineNet.online && (OfflineCache.mobileData || !OfflineNet.metered)

    private fun due() = System.currentTimeMillis() >= Prefs.plain.getLong(NEXT, 0L)
    private fun scheduleNext() {
        val gap = 60 * H + (Math.random() * 24 * H).toLong()
        Prefs.plain.edit().putLong(NEXT, System.currentTimeMillis() + gap).apply()
    }

    // The saved answer to a call, without touching the network
    private suspend inline fun <reified T> saved(fn: String, p: Map<String, Any?>): T? = try {
        withContext(OfflineModes.CacheOnly) { MoodleAPI.call<T>(fn, p) }
    } catch (e: NoSavedCopy) { null } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    // Asks the site (background mode: no saved-copy shortcut). The answer is saved by MoodleAPI.
    private suspend inline fun <reified T> live(fn: String, p: Map<String, Any?>): T? = try {
        MoodleAPI.call<T>(fn, p)
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    private suspend fun quiet(fn: String, p: Map<String, Any?>) {
        try { MoodleAPI.raw(fn, p) } catch (e: CancellationException) { throw e } catch (e: Exception) { }
    }

    /** Course list: the saved copy while it is younger than 58 hours, otherwise downloaded again */
    private suspend fun courses(cls: String): CourseList? {
        val fn = "core_course_get_enrolled_courses_by_timeline_classification"
        val p = mapOf<String, Any?>("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname")
        val a = OfflineCache.ageMs(fn, p)
        if (a != null && a < LIST_MAX_AGE) saved<CourseList>(fn, p)?.let { return it }
        live<CourseList>(fn, p)?.let { return it }
        return saved<CourseList>(fn, p)
    }

    /** true = something changed in the course, false = nothing, null = couldn't tell */
    private suspend fun changed(id: Int, sinceMs: Long): Boolean? {
        if (!updatesSupported) return null
        return try {
            // 2 minutes of margin for differences between the phone's and the server's clock
            val txt = MoodleAPI.raw("core_course_get_updates_since", mapOf("courseid" to id, "since" to (sinceMs / 1000 - 120)))
            val inst = JSONObject(txt).optJSONArray("instances") ?: return null
            inst.length() > 0
        } catch (e: CancellationException) { throw e }
        catch (e: APIError) { updatesSupported = false; null }   // the site doesn't offer it: fall back to the age rule
        catch (e: Exception) { null }                            // network trouble: just fall back this time
    }

    /** Course contents, downloaded only when needed (see the table above) */
    private suspend fun contents(id: Int): List<CourseSection>? {
        val fn = "core_course_get_contents"
        val p = mapOf<String, Any?>("courseid" to id)
        suspend fun download(): List<CourseSection>? = live<List<CourseSection>>(fn, p) ?: saved<List<CourseSection>>(fn, p)
        suspend fun keep(): List<CourseSection>? = saved<List<CourseSection>>(fn, p) ?: download()
        val copy = OfflineCache.savedAt(fn, p) ?: return download()
        val age = System.currentTimeMillis() - copy
        if (age < FRESH_AGE) return keep()
        if (age >= SAFETY_AGE) return download()
        return when (changed(id, copy)) {
            true -> download()
            false -> keep()
            null -> if (age >= NO_CHECK_AGE) download() else keep()
        }
    }

    /** Quietly downloads what the app needs so it is there next time with no internet. */
    suspend fun run(uid: Int, force: Boolean = false) {
        if (!OfflineCache.enabled || !canDownload || uid <= 0 || running) return
        if (!force && !due()) return
        running = true; active = true; progress = ""
        scheduleNext()
        try {
            withContext(OfflineModes.Background) { download(uid) }
            OfflineCache.lastDownload = System.currentTimeMillis()
        } finally {
            running = false; active = false; progress = ""
        }
    }

    private suspend fun download(uid: Int) {
        val ids = LinkedHashSet<Int>()
        val ordered = ArrayList<Int>()   // in-progress then past: the same order the Assignments tab asks in (so its saved copy is found)
        for (cls in listOf("inprogress", "past", "future", "all", "favourites", "hidden")) {
            progress = "Course lists"
            val r = courses(cls) ?: continue
            if (cls == "inprogress" || cls == "past" || cls == "future") {
                for (c in r.courses) {
                    ids.add(c.id)
                    if (cls != "future" && c.id !in ordered) ordered.add(c.id)
                }
            }
        }
        progress = "Alerts"
        quiet("message_popup_get_popup_notifications", mapOf("useridto" to uid))

        // Assignments: the list and each one's submission status, so the Assignments tab and every assignment
        // screen open (and take a queued submission) with no internet
        if (ordered.isNotEmpty()) {
            progress = "Assignments"
            live<AssignResp>("mod_assign_get_assignments", mapOf("courseids" to ordered))?.let { assignmentStatuses(it, uid) }
        }

        // 4 courses at a time
        val list = ids.toList()
        var done = 0
        for (chunk in list.chunked(4)) {
            progress = "Courses ${done + 1}-${done + chunk.size} of ${list.size}"
            coroutineScope { chunk.map { id -> async { course(id, uid) } }.awaitAll() }
            done += chunk.size
        }
    }

    /** The submission status of every assignment (4 at a time), saved under the same request the screens make */
    private suspend fun assignmentStatuses(r: AssignResp, uid: Int) {
        val ids = r.courses.flatMap { c -> c.assignments.map { it.id } }
        for (chunk in ids.chunked(4)) {
            coroutineScope {
                chunk.map { aid -> async { quiet("mod_assign_get_submission_status", mapOf("assignid" to aid, "userid" to uid)) } }.awaitAll()
            }
        }
    }

    /** One course: contents, files, grades, assignments, quizzes, and every forum with its newest posts.
     *  The requests are identical to the ones the screens make, so the screens find them saved. */
    private suspend fun course(id: Int, uid: Int) {
        val secs = contents(id)
        OfflineFileStore.syncCourse(secs ?: emptyList())   // "Download course files" (off by default; own Wi-Fi/mobile rule)
        val mods = (secs ?: emptyList()).flatMap { it.modules }

        quiet("gradereport_user_get_grade_items", mapOf("courseid" to id, "userid" to uid))

        // The assignment screen asks for its own course's assignments (settings, due date, lecturer's files)
        if (mods.any { it.modname == "assign" }) quiet("mod_assign_get_assignments", mapOf("courseids" to listOf(id)))

        // Quizzes: info + your attempts (the quiz screen shows them with no internet)
        if (mods.any { it.modname == "quiz" }) {
            live<QuizResp>("mod_quiz_get_quizzes_by_courses", mapOf("courseids" to listOf(id)))?.let { q ->
                for (z in q.quizzes) quiet("mod_quiz_get_user_attempts",
                    mapOf("quizid" to z.id, "userid" to uid, "status" to "all", "includepreviews" to 0))
            }
        }

        // Forums: every forum's discussion list; the announcements forum (named announce/news) gets 20 discussions'
        // posts, other forums the newest 5
        for (m in mods.filter { it.modname == "forum" && it.instance != null }) {
            val d = live<DiscResp>("mod_forum_get_forum_discussions", mapOf("forumid" to m.instance!!, "perpage" to 50)) ?: continue
            val n = m.name.lowercase().let { it.contains("announce") || it.contains("news") }
            for (disc in d.discussions.take(if (n) 20 else 5)) {
                quiet("mod_forum_get_discussion_posts", mapOf("discussionid" to disc.discussion))
            }
        }
    }
}

// MARK: - UI

/** Small pill at the top of the app while saved data is being shown, or the connection is slow / unstable (matches iOS OfflineBanner 1:1) */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) {
    val offline = !OfflineNet.onlineState
    val show = OfflineCache.showing || (OfflineCache.enabled && OfflineQuality.slow)
    if (!show) return
    val text = if (offline) "Offline \u00B7 showing saved data" else "Slow connection \u00B7 saved data first"
    Box(modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(Theme.surface2)
                .border(1.dp, Theme.line, CircleShape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
                val u = size.width / 24f
                val st = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.1f * u,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                val col = Theme.muted
                drawArc(col, 225f, 90f, false, androidx.compose.ui.geometry.Offset(1f * u, 4f * u), androidx.compose.ui.geometry.Size(22f * u, 22f * u), style = st)
                drawArc(col, 225f, 90f, false, androidx.compose.ui.geometry.Offset(5.5f * u, 8.5f * u), androidx.compose.ui.geometry.Size(13f * u, 13f * u), style = st)
                drawCircle(col, 1.5f * u, androidx.compose.ui.geometry.Offset(12f * u, 18.5f * u))
                if (offline) {
                    drawLine(col, androidx.compose.ui.geometry.Offset(3.5f * u, 3.5f * u), androidx.compose.ui.geometry.Offset(20.5f * u, 20.5f * u), 2.1f * u, androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            T(text, Theme.muted, 11, FontWeight.SemiBold)
        }
    }
}
