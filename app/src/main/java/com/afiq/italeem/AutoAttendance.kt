package com.afiq.italeem

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

// MARK: - Auto attendance (Others > Auto Attendance), port of the iOS AutoAttendance.swift
//
// For subjects whose attendance is self-submitted. The user ticks a subject; the class time is read from the attendance
// page (and can be corrected) and a random 15-minute window inside it is chosen.
// Unlike iOS there is NO server: Android can run the work itself. A job is one class day. WorkManager is armed for
// ONLY the earliest pending job (one-time request with an initial delay, network required), so nothing runs or wakes
// the phone in between. When it fires it submits every job that is due, then arms the next one. Once a day a light
// periodic request re-reads the attendance pages for new sessions, and the app does the same when it opens.
// See AutoAttendanceWorker.kt for the scheduler / workers / submitter.

object AutoAttParse {
    private val months = mapOf("jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12)

    /** "Mon 5Oct 2026" -> local midnight of that day (ms) */
    fun day(s: String): Long? {
        val g = Regex("(\\d{1,2})\\s*([A-Za-z]{3})[A-Za-z]*\\.?\\s*,?\\s*(\\d{4})").find(s)?.groupValues ?: return null
        val d = g[1].toIntOrNull() ?: return null
        val m = months[g[2].lowercase()] ?: return null
        val y = g[3].toIntOrNull() ?: return null
        return Calendar.getInstance().apply { clear(); set(y, m - 1, d, 0, 0, 0) }.timeInMillis
    }

    /** "9AM - 11AM" / "9:30 am - 11:30 am" / "09:00 - 11:00" -> (540, 660), minutes since midnight */
    fun times(s: String): Pair<Int, Int>? {
        val found = mutableListOf<Int>()
        for (g in Regex("(\\d{1,2})(?::(\\d{2}))?\\s*([AaPp])\\.?[Mm]").findAll(s)) {
            val h = g.groupValues[1].toIntOrNull() ?: continue
            val min = g.groupValues[2].toIntOrNull() ?: 0
            found.add((h % 12) * 60 + min + (if (g.groupValues[3].lowercase() == "p") 720 else 0))
        }
        if (found.isEmpty()) for (g in Regex("(\\d{1,2}):(\\d{2})").findAll(s)) {
            val h = g.groupValues[1].toIntOrNull(); val m = g.groupValues[2].toIntOrNull()
            if (h != null && m != null) found.add(h * 60 + m)
        }
        val a = found.firstOrNull() ?: return null
        val b = if (found.size > 1) found[1] else a + 60
        return a to (if (b > a) b else a + 60)
    }

    fun clock(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return "%02d:%02d".format(m / 60, m % 60)
    }
}

@Serializable data class AutoSession(val day: Long, val startMin: Int, val endMin: Int)   // day = local midnight, ms

@Serializable data class AutoAttConfig(
    val id: Int,                 // attendance activity (cmid)
    val courseId: Int,
    val name: String,
    val url: String,
    val enabled: Boolean = false,
    val startMin: Int? = null,   // the user's correction of the class time (null = as found on the page)
    val endMin: Int? = null,
    val windowStart: Int? = null,
    val detStart: Int? = null,   // class time found on the attendance page
    val detEnd: Int? = null,
    val sessions: List<AutoSession> = emptyList(),
    val past: Boolean? = null    // the subject is listed under "past" on the site
)

@Serializable data class AutoAttState(val master: Boolean = false, val configs: List<AutoAttConfig> = emptyList())

/** One class day to submit: runAt is the random moment chosen inside [from, to] */
@Serializable data class AutoJob(
    val key: String, val cmid: Int, val course: String, val url: String,
    val from: Long, val to: Long, val runAt: Long,
    val state: String = "pending",      // pending / done / failed
    val msg: String? = null
)

object AutoAttendance {
    const val WINDOW_MINUTES = 15
    private const val STORE = "autoatt.v1"
    private const val JOBS = "autoatt.jobs.v1"
    const val GRACE = 10 * 60_000L          // keep trying this long after the window ends
    const val RETRY = 2 * 60_000L           // between two tries of one job
    private const val REFRESH_GAP = 30 * 60_000L    // app opened again within this: don't re-read the pages

    var state by mutableStateOf(AutoAttState())
        private set
    var jobs by mutableStateOf<List<AutoJob>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var noAttendance by mutableStateOf<List<String>>(emptyList())
        private set
    var failedCourses by mutableStateOf<List<String>>(emptyList())
        private set
    @Volatile private var lastRefresh = 0L
    private var loaded = false

    /** Prefs is only ready after App.onCreate, so the saved data is read on first use */
    private fun ensure() {
        if (loaded) return
        loaded = true
        state = tryOrNull { Prefs.plain.getString(STORE, null)?.let { AppJson.decodeFromString(AutoAttState.serializer(), it) } } ?: AutoAttState()
        jobs = tryOrNull { Prefs.plain.getString(JOBS, null)?.let { AppJson.decodeFromString(ListSerializer(AutoJob.serializer()), it) } } ?: emptyList()
    }

    fun current(): AutoAttState { ensure(); return state }
    fun currentJobs(): List<AutoJob> { ensure(); return jobs }

    private fun put(s: AutoAttState) {
        ensure(); state = s
        tryOrNull { Prefs.plain.edit().putString(STORE, AppJson.encodeToString(AutoAttState.serializer(), s)).apply() }
    }

    @Synchronized fun putJobs(list: List<AutoJob>) {
        ensure(); jobs = list
        tryOrNull { Prefs.plain.edit().putString(JOBS, AppJson.encodeToString(ListSerializer(AutoJob.serializer()), list)).apply() }
    }

    val enabledCount: Int get() { ensure(); return state.configs.count { it.enabled } }
    fun config(id: Int): AutoAttConfig? { ensure(); return state.configs.firstOrNull { it.id == id } }

    // MARK: edits (every change re-plans the local schedule straight away)

    @Synchronized
    fun update(id: Int, change: (AutoAttConfig) -> AutoAttConfig) {
        ensure()
        val list = state.configs.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i >= 0) list[i] = change(list[i])
        put(state.copy(configs = list))
        replan()
    }

    fun setMaster(on: Boolean) { ensure(); put(state.copy(master = on)); replan() }

    fun setEnabled(id: Int, on: Boolean) = update(id) { c ->
        c.copy(enabled = on, windowStart = if (on && c.windowStart == null) randomWindowStart(classTime(c)) else c.windowStart)
    }

    fun shuffleWindow(id: Int) = update(id) { c -> c.copy(windowStart = randomWindowStart(classTime(c))) }

    fun resetTime(id: Int) = update(id) { c ->
        val n = c.copy(startMin = null, endMin = null)
        n.copy(windowStart = randomWindowStart(classTime(n)))
    }

    /** Class time shown for the subject: the user's correction, else the page's, else 9:00-11:00 */
    fun classTime(c: AutoAttConfig): Pair<Int, Int> {
        val s = c.startMin ?: c.detStart ?: 540
        var e = c.endMin ?: c.detEnd ?: (s + 120)
        if (e <= s) e = s + 60
        return s to e
    }

    fun randomWindowStart(t: Pair<Int, Int>): Int {
        val hi = max(t.first, t.second - WINDOW_MINUTES)
        val steps = (hi - t.first) / 5
        return t.first + Random.nextInt(0, max(0, steps) + 1) * 5
    }

    /** The 15 minutes (or the whole class if it is shorter) inside which a random moment is picked */
    fun window(c: AutoAttConfig, s: AutoSession): Pair<Int, Int> {
        val st = c.startMin ?: s.startMin
        var en = c.endMin ?: s.endMin
        if (en <= st) en = st + 60
        val hi = max(st, en - WINDOW_MINUTES)
        val ws = min(max(c.windowStart ?: st, st), hi)
        return ws to min(ws + WINDOW_MINUTES, en)
    }

    private fun at(day: Long, minutes: Int): Long =
        Calendar.getInstance().apply { timeInMillis = day; set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60) }.timeInMillis

    // MARK: finding the subjects and their class times

    suspend fun loadSubjects(courses: List<Course>, uid: Int, interactive: Boolean) {
        ensure()
        if (uid <= 0) return
        loading = true
        try {
            // current + upcoming subjects, then past ones too (a lecturer may have put a subject under "past" by mistake)
            val list = courses.map { it to false }.toMutableList()
            val have = courses.map { it.id }.toMutableSet()
            val past = tryOrNull {
                MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification",
                    mapOf("classification" to "past", "limit" to 0, "offset" to 0, "sort" to "fullname")).courses
            } ?: emptyList()
            for (c in past) if (have.add(c.id)) list.add(c to true)

            val seen = mutableSetOf<Int>()
            val noAtt = mutableListOf<String>()
            val failed = mutableListOf<String>()
            var configs = state.configs
            for ((course, isPast) in list) {
                if (!course.isSectionCourse) continue       // subjects without "Section" are skipped
                val secs = try {
                    MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to course.id))
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                if (secs == null) { failed.add(course.subjectName); continue }
                val mods = secs.flatMap { it.modules }.filter { it.modname == "attendance" && it.uservisible != false }
                if (mods.isEmpty()) noAtt.add(course.subjectName)
                for (m in mods) {
                    seen.add(m.id)
                    val name = if (mods.size > 1) course.subjectName + " \u00B7 " + m.name else course.subjectName
                    val i = configs.indexOfFirst { it.id == m.id }
                    configs = if (i >= 0) configs.toMutableList().also {
                        it[i] = it[i].copy(name = name, url = m.url ?: it[i].url, past = isPast)
                    } else configs + AutoAttConfig(m.id, course.id, name, m.url ?: "", past = isPast)
                }
            }
            noAttendance = noAtt; failedCourses = failed
            if (seen.isNotEmpty()) configs = configs.filter { it.id in seen || it.enabled }
            put(state.copy(configs = configs.sortedBy { it.name.lowercase() }))
            // class times: ticked subjects, and (when the screen is opened) the current ones; past ones only if ticked
            for (c in state.configs.toList()) {
                if (c.id in seen && (c.enabled || (c.past != true && (c.detStart == null || interactive)))) readPage(c.id, uid, interactive)
            }
            replan()
        } finally { loading = false }
    }

    /** Reads the attendance page: the most common class time, and the sessions still to come */
    suspend fun readPage(id: Int, uid: Int, interactive: Boolean) {
        val c = config(id) ?: return
        var summary: AttSummary? = null
        for (v in listOf("5", "4")) {
            val html = MoodleAPI.fetchHTML(withView(c.url, v), uid, allowAutologin = interactive) ?: break
            val s = parseAttendance(html)
            if (s.records.isNotEmpty()) { summary = s; break }
        }
        val s = summary ?: return
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val sessions = mutableListOf<AutoSession>()
        val tally = mutableMapOf<Pair<Int, Int>, Int>()
        for (r in s.records) {
            val t = AutoAttParse.times(r.time.ifEmpty { r.date }) ?: continue
            tally[t] = (tally[t] ?: 0) + 1
            if (r.kind != AttKind.PENDING) continue
            val d = AutoAttParse.day(r.date) ?: continue
            if (d >= today) sessions.add(AutoSession(d, t.first, t.second))
        }
        val common = tally.maxByOrNull { it.value }?.key
        update(id) { c0 ->
            val n = c0.copy(sessions = sessions, detStart = common?.first ?: c0.detStart, detEnd = common?.second ?: c0.detEnd)
            if (n.enabled && n.windowStart == null) n.copy(windowStart = randomWindowStart(classTime(n))) else n
        }
    }

    /**
     * Turns the ticked subjects into jobs (one per upcoming class whose window is not over), keeping the random moment
     * already chosen for a class unless its window changed, then arms WorkManager for the earliest one.
     * Nothing is scheduled when the master switch is off or nothing is ticked.
     */
    @Synchronized
    fun replan() {
        ensure()
        val now = System.currentTimeMillis()
        val out = mutableListOf<AutoJob>()
        if (state.master) {
            val old = jobs.associateBy { it.key }
            for (c in state.configs) {
                if (!c.enabled) continue
                for (s in c.sessions) {
                    val w = window(c, s)
                    val from = at(s.day, w.first); val to = at(s.day, w.second)
                    if (to + GRACE <= now) continue            // already over
                    val key = "${c.id}-${s.day}"
                    val o = old[key]
                    out.add(if (o != null && o.from == from && o.to == to) o.copy(course = c.name, url = c.url)
                        else AutoJob(key, c.id, c.name, c.url, from, to, from + (Random.nextDouble() * (to - from)).toLong()))
                }
            }
        }
        // finished jobs stay visible for 3 days
        val keep = out.map { it.key }.toSet()
        for (o in jobs) if (o.key !in keep && o.state != "pending" && o.to > now - 3 * 86_400_000L) out.add(o)
        putJobs(out.sortedBy { it.from })
        AutoAttScheduler.schedule(Prefs.appContext)
    }

    /** App opened (or the daily light refresh): keep the sessions up to date and re-plan */
    suspend fun refreshAndPlan(uid: Int, force: Boolean = false) {
        ensure()
        if (!state.master || uid <= 0) return
        if (!force && System.currentTimeMillis() - lastRefresh < REFRESH_GAP) return
        lastRefresh = System.currentTimeMillis()
        for (c in state.configs.filter { it.enabled }) readPage(c.id, uid, false)
        replan()
    }

    /** App start: make sure WorkManager matches the saved plan (and drop windows that are over) */
    fun resume() { replan() }

    /** Sign out: nothing may be submitted for the next person */
    fun reset(ctx: android.content.Context) {
        AutoAttScheduler.cancelAll(ctx)
        put(AutoAttState()); putJobs(emptyList())
        noAttendance = emptyList(); failedCourses = emptyList()
    }
}

object AutoAttendanceSummary {
    fun subtitle(): String {
        val n = AutoAttendance.enabledCount
        return if (AutoAttendance.current().master) "On \u00B7 $n subject${if (n == 1) "" else "s"}" else "Off"
    }
}

// MARK: - Screen

private fun Modifier.topLine(): Modifier = drawBehind {
    drawLine(Theme.line, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
}

@Composable
fun AutoAttendanceScreen(back: () -> Unit) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    var open by remember { mutableStateOf<Int?>(null) }
    var showPast by remember { mutableStateOf(false) }
    val st = AutoAttendance.current()

    suspend fun reload() {
        CourseCatalog.loadIfNeeded()
        AutoAttendance.loadSubjects(CourseCatalog.courses, uid, true)
    }
    LaunchedEffect(uid) { reload() }

    DetailScaffold("Auto Attendance", back) { pad ->
        Refreshable(onRefresh = { reload() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("Auto attendance", Theme.txt, 15, FontWeight.SemiBold, Modifier.weight(1f))
                        IosToggle(st.master) { AutoAttendance.setMaster(it) }
                    }
                    T("Submits your attendance for you in subjects where you have to press \"Submit attendance\" yourself. " +
                        "It happens at a random moment inside a 15-minute window you choose. Off by default.", Theme.muted, 12)
                    if (st.master) T("Runs on this phone, no server. The phone is woken once per class, only when a submission is due, so it uses almost no battery. " +
                        "Android may delay it a few minutes; the app keeps trying for 10 minutes after the window.", Theme.muted, 12)
                }
                if (st.master) {
                    val current = st.configs.filter { it.past != true }
                    val past = st.configs.filter { it.past == true }
                    Column(Modifier.fillMaxWidth().glowCard()) {
                        T("SUBJECTS", Theme.muted, 12, modifier = Modifier.padding(16.dp))
                        if (st.configs.isEmpty()) {
                            if (AutoAttendance.loading) Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() }
                            else T("No \"Section\" subject with an attendance activity was found.", Theme.muted, 14, modifier = Modifier.padding(16.dp))
                        }
                        current.forEach { AutoAttRow(it, open == it.id) { v -> open = v } }
                        if (past.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().clickable { showPast = !showPast }.topLine().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                T("Past subjects (${past.size})", Theme.accent, 14, FontWeight.SemiBold, Modifier.weight(1f))
                                Icon(if (showPast) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
                            }
                            if (showPast) past.forEach { AutoAttRow(it, open == it.id) { v -> open = v } }
                        }
                        if (AutoAttendance.loading && st.configs.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(12.dp), Alignment.Center) { Spinner() }
                        val no = AutoAttendance.noAttendance; val failed = AutoAttendance.failedCourses
                        if (no.isNotEmpty() || failed.isNotEmpty()) Column(Modifier.fillMaxWidth().topLine().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (no.isNotEmpty()) T("No attendance activity: " + no.joinToString(", "), Theme.muted, 11)
                            if (failed.isNotEmpty()) T("Couldn't load (pull down to retry): " + failed.joinToString(", "), Theme.muted, 11)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoAttRow(c: AutoAttConfig, expanded: Boolean, setOpen: (Int?) -> Unit) {
    val t = AutoAttendance.classTime(c)
    var sub = AutoAttParse.clock(t.first) + " - " + AutoAttParse.clock(t.second)
    if (c.enabled) sub += " \u00B7 ${c.sessions.size} upcoming"
    Column(Modifier.fillMaxWidth().topLine().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().clickable { if (c.enabled) setOpen(if (expanded) null else c.id) }) {
            Icon(if (c.enabled) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null,
                tint = if (c.enabled) Theme.accent else Theme.muted,
                modifier = Modifier.size(26.dp).clickable { AutoAttendance.setEnabled(c.id, !c.enabled); if (!c.enabled) setOpen(c.id) })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(c.name, Theme.txt, 15, FontWeight.SemiBold)
                T(sub, Theme.muted, 12)
            }
            if (c.enabled) Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Theme.muted, modifier = Modifier.size(18.dp))
        }
        if (c.enabled && expanded) AutoAttDetails(c)
    }
}

@Composable
private fun TimeButton(minutes: Int, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    androidx.compose.material3.Text(AutoAttParse.clock(minutes), color = Theme.accent, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Theme.surface2)
            .clickable { TimePickerDialog(ctx, { _, h, m -> onPick(h * 60 + m) }, minutes / 60 % 24, minutes % 60, true).show() }
            .padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
private fun AutoAttDetails(c: AutoAttConfig) {
    val t = AutoAttendance.classTime(c)
    val w = AutoAttendance.window(c, c.sessions.firstOrNull() ?: AutoSession(0, t.first, t.second))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T(if (c.detStart == null) "CLASS TIME (not found on the page, set it yourself)" else "CLASS TIME (from the attendance page)", Theme.muted, 12)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("From", Theme.txt)
            TimeButton(t.first) { v -> AutoAttendance.update(c.id) { it.copy(startMin = v, endMin = max(it.endMin ?: t.second, v + 5)) } }
            T("To", Theme.txt, modifier = Modifier.padding(start = 10.dp))
            TimeButton(t.second) { v -> AutoAttendance.update(c.id) { it.copy(endMin = v) } }
        }
        if (c.startMin != null || c.endMin != null) T("Use the time from the page", Theme.accent, 12, FontWeight.SemiBold,
            Modifier.clickable { AutoAttendance.resetTime(c.id) })
        T("SUBMITS AT A RANDOM MOMENT BETWEEN", Theme.muted, 12)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T("Window starts", Theme.txt)
            TimeButton(w.first) { v -> AutoAttendance.update(c.id) { it.copy(windowStart = v) } }
            Icon(Icons.Filled.Shuffle, "Shuffle", tint = Theme.accent, modifier = Modifier.padding(start = 6.dp).size(22.dp).clickable { AutoAttendance.shuffleWindow(c.id) })
        }
        T("${AutoAttParse.clock(w.first)} - ${AutoAttParse.clock(w.second)}", Theme.accent, 20, FontWeight.Bold)
        val mine = AutoAttendance.jobs.filter { it.cmid == c.id }
        if (mine.isNotEmpty()) AutoAttJobList(mine)
    }
}

@Composable
private fun AutoAttJobList(list: List<AutoJob>) {
    val fmt = remember { java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale.getDefault()) }
    val finished = list.filter { it.state != "pending" }.takeLast(2)
    val upcoming = list.filter { it.state == "pending" }
    val next = upcoming.take(5)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T("SCHEDULE", Theme.muted, 12)
        (finished + next).forEach { j ->
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T(fmt.format(java.util.Date(j.runAt)), Theme.txt, 12)
                    if (!j.msg.isNullOrEmpty()) T(j.msg, Theme.muted, 11)
                }
                StatusPill(if (j.state == "done") "Submitted" else if (j.state == "failed") "Failed" else "Scheduled",
                    if (j.state == "done") Tone.green else if (j.state == "failed") Tone.red else Tone.amber)
            }
        }
        if (upcoming.size > next.size) T("+ ${upcoming.size - next.size} more later in the semester", Theme.muted, 11)
    }
}
