@file:OptIn(ExperimentalMaterial3Api::class)

package com.afiq.italeem

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

// MARK: - Attendance model

enum class AttKind(val label: String) {
    PRESENT("Present"), LATE("Late"), EXCUSED("Excused"), ABSENT("Absent"), ONLINE("Online"), PENDING("Not taken"), OTHER("Other");

    val color: Color
        get() = when (this) {
            PRESENT -> Tone.green
            LATE -> Tone.amber
            EXCUSED -> Tone.blue
            ABSENT -> Tone.red
            ONLINE -> Tone.blue
            PENDING, OTHER -> Theme.muted
        }

    companion object {
        fun from(status: String): AttKind {
            val t = status.lowercase().trim()
            if (t.isEmpty() || t == "?" || t.contains("not taken") || t.contains("unknown")) return PENDING
            if (t.contains("absent") || t == "a") return ABSENT
            if (t.contains("excus") || t == "e") return EXCUSED
            if (t.contains("late") || t == "l") return LATE
            if (t.contains("present") || t == "p") return PRESENT
            return OTHER
        }
    }
}

class AttRecord(
    val date: String, val time: String, val desc: String, val status: String,
    val points: String, val remarks: String, val kind: AttKind
)

// MARK: - Own marks on sessions (cancelled / holiday / disputed / online), synced via Google Drive (iTaleem-sync.json)

enum class AttMark(val label: String, val icon: ImageVector) {
    CANCELLED("Cancelled", Ionicons.Filled.Cancel),
    HOLIDAY("Holiday", Ionicons.Filled.WbSunny),
    DISPUTED("Disputed", Ionicons.Filled.Feedback),
    ONLINE("Online", Ionicons.Filled.Videocam);

    val color: Color
        get() = when (this) {
            CANCELLED -> Theme.muted
            HOLIDAY -> Theme.accent
            DISPUTED -> Tone.amber
            ONLINE -> Tone.blue
        }

    companion object {
        fun of(raw: String?) = values().firstOrNull { it.label == raw || it.name == raw }
    }
}

object AttMarkStore {
    private const val KEY = "attendance.marks"
    private const val UPDATED_KEY = "attendance.marks.updated"

    fun key(moduleId: Int, r: AttRecord): String = "$moduleId|${r.date}|${r.time}|${r.desc}"

    fun load(): Map<String, String> = tryOrNull {
        Prefs.plain.getString(KEY, null)?.let {
            AppJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), it)
        }
    } ?: emptyMap()

    fun save(m: Map<String, String>) {
        Prefs.plain.edit()
            .putString(KEY, AppJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), m))
            .putLong(UPDATED_KEY, System.currentTimeMillis())
            .apply()
        DriveSync.localChanged()
    }

    fun syncSnapshot(): SyncAttMarks? {
        val marks = load()
        val t = Prefs.plain.getLong(UPDATED_KEY, 0L)
        return when {
            t > 0L -> SyncAttMarks(updated = t, marks = marks)
            marks.isNotEmpty() -> SyncAttMarks(updated = 1L, marks = marks)
            else -> null
        }
    }

    fun applySync(s: SyncAttMarks) {
        Prefs.plain.edit()
            .putString(KEY, AppJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), s.marks))
            .putLong(UPDATED_KEY, s.updated)
            .apply()
    }
}

class AttSummary {
    val rows = mutableListOf<Pair<String, String>>()
    var points: String? = null
    val records = mutableListOf<AttRecord>()

    // Maximum possible attendance (what you'd finish on if you attend every remaining session)
    var maxPercent: String? = null      // "96.7%"
    var maxPoints: String? = null       // "58 / 60"
    var total: Int? = null              // total number of sessions in the course
    var taken: Int? = null              // sessions already taken
    var earned: Double? = null          // points over taken sessions (numerator)
    var possible: Double? = null        // points over taken sessions (denominator)
    var sample = ""                     // text around the summary on the page, shown under "Details" when something is missing

    fun count(k: AttKind) = records.count { it.kind == k }

    private fun num(v: Double): String =
        if (v == Math.rint(v)) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

    val maxPercentValue: Double?
        get() = maxPercent?.replace("%", "")?.trim()?.toDoubleOrNull()

    /** Takes the totals (not the session rows) from another copy of the page */
    fun mergeMax(o: AttSummary) {
        if (maxPercent == null) { maxPercent = o.maxPercent; maxPoints = o.maxPoints }
        if (sample.isEmpty()) sample = o.sample
        total = total ?: o.total
        taken = taken ?: o.taken
        earned = earned ?: o.earned
        possible = possible ?: o.possible
    }

    /** If the page doesn't state the maximum, work it out: max = points earned + remaining sessions x points per session */
    fun fillMax() {
        if (earned == null || possible == null) {
            var e = 0.0; var p = 0.0; var n = 0
            for (r in records) {
                if (r.kind == AttKind.PENDING) continue
                val parts = r.points.split("/").map { it.trim().toDoubleOrNull() }
                val a = parts.getOrNull(0); val b = parts.getOrNull(1)
                if (parts.size == 2 && a != null && b != null) { e += a; p += b; n++ }
            }
            if (n > 0) { earned = e; possible = p; taken = taken ?: n }
        }
        val total = total; val taken = taken; val e = earned; val p = possible
        if (maxPercent != null || total == null || taken == null || taken <= 0 || total < taken ||
            e == null || p == null || p <= 0) return
        val per = p / taken
        val maxPts = e + (total - taken) * per
        val allPts = total * per
        maxPoints = "${num(maxPts)} / ${num(allPts)}"
        maxPercent = String.format(Locale.US, "%.1f%%", maxPts / allPts * 100)
    }

    /** How many of the remaining sessions can still be missed while the final result stays at or above the limit.
     *  Negative = even perfect attendance from now on can't reach the limit. null = not enough data. */
    fun absencesLeft(limit: Double = LIMIT_PERCENT): Int? {
        val total = total ?: return null
        if (total <= 0) return null
        var ratio: Double? = null
        maxPoints?.let { mp ->
            val parts = mp.split("/").map { it.trim().toDoubleOrNull() }
            val a = parts.getOrNull(0); val b = parts.getOrNull(1)
            if (parts.size == 2 && a != null && b != null && b > 0) ratio = a / b
        }
        if (ratio == null) maxPercentValue?.let { ratio = it / 100 }
        val r = ratio ?: return null
        val slack = (r - limit / 100) * total.toDouble()      // sessions' worth of points above the limit
        if (slack < -1e-6) return -1
        var k = floor(slack + 1e-6).toInt()
        val taken = taken
        if (taken != null && total >= taken) k = min(k, total - taken)
        return k
    }

    companion object { const val LIMIT_PERCENT = 80.0 }
}

// MARK: - Parsing the website's attendance page

private fun groups(pattern: String, s: String, opts: Set<RegexOption> = setOf(RegexOption.IGNORE_CASE)): List<List<String>> =
    Regex(pattern, opts).findAll(s).map { it.groupValues.drop(1) }.toList()

private fun strip(s: String): String =
    s.replace(Regex("<[^>]+>"), " ").decodedEntities.replace(Regex("\\s+"), " ").trim()

private val yearRe = Regex("\\b(19|20)\\d{2}\\b")
private fun hasYear(s: String) = yearRe.containsMatchIn(s)

// "Mon 5Oct 2026 9AM - 11AM" -> ("Mon 5Oct 2026", "9AM - 11AM")
private fun splitDate(s: String): Pair<String, String> {
    val m = Regex("\\d{1,2}(:\\d{2})?\\s*[AaPp][Mm]|\\d{1,2}:\\d{2}").find(s)
    if (m != null) {
        val d = s.substring(0, m.range.first).trim()
        val t = s.substring(m.range.first).trim()
        return if (d.isEmpty()) s to "" else d to t
    }
    return s to ""
}

fun parseAttendance(html: String): AttSummary {
    val cleaned = html.replace(Regex("<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
    val text = strip(cleaned)
    val sum = AttSummary()
    val si = text.indexOf("sessions", ignoreCase = true)
    if (si >= 0) sum.sample = text.substring(maxOf(0, si - 80), minOf(text.length, si + 420))

    for (g in groups("(?<![Pp]ossible\\s)(Percentage[^%\\d]{0,60}?)([\\d.]+)\\s*%", text).take(3)) {
        val label = g[0].trim { it == ':' || it == ' ' || it.isWhitespace() }
        sum.rows.add(label to (g[1] + "%"))
    }
    groups("Points[^\\d]{0,60}?([\\d.]+)\\s*/\\s*([\\d.]+)", text).firstOrNull()?.let {
        sum.points = "${it[0]} / ${it[1]} points"
    }
    groups("Taken sessions[\\s:]*(\\d+)", text).firstOrNull()?.let { sum.taken = it[0].toIntOrNull() }
    groups("Total number of sessions[\\s:]*(\\d+)", text).firstOrNull()?.let { sum.total = it[0].toIntOrNull() }
    groups("Points over taken sessions[\\s:]*([\\d.]+)\\s*/\\s*([\\d.]+)", text).firstOrNull()?.let {
        sum.earned = it[0].toDoubleOrNull(); sum.possible = it[1].toDoubleOrNull()
    }
    groups("Maximum possible points[\\s:]*([\\d.]+)\\s*/\\s*([\\d.]+)", text).firstOrNull()?.let {
        sum.maxPoints = "${it[0]} / ${it[1]}"
    }
    groups("Maximum possible percentage[\\s:]*([\\d.]+)\\s*%", text).firstOrNull()?.let {
        sum.maxPercent = it[0] + "%"
    }

    // Session table: columns are found from the header row (Date / Description / Status / Points / Remarks);
    // if there is no usable header the cells are recognised by their content instead.
    val pointsRe = Regex("^[\\d.]+\\s*/\\s*[\\d.]+$")
    for (table in groups("<table[^>]*>([\\s\\S]*?)</table>", cleaned)) {
        var map = mutableMapOf<String, Int>()
        for (tr in groups("<tr[^>]*>([\\s\\S]*?)</tr>", table[0])) {
            val rawCells = groups("<t([dh])[^>]*>([\\s\\S]*?)</t[dh]>", tr[0])
            val cells = rawCells.map { strip(it[1]) }
            if (cells.isEmpty()) continue

            if (rawCells.all { it[0].lowercase() == "h" }) {
                map = mutableMapOf()
                for ((i, c) in cells.withIndex()) {
                    val l = c.lowercase()
                    if (map["date"] == null && (l.contains("date") || l == "time")) map["date"] = i
                    else if (l.contains("description")) map["desc"] = i
                    else if (l.contains("status")) map["status"] = i
                    else if (l.contains("point")) map["points"] = i
                    else if (l.contains("remark")) map["remarks"] = i
                }
                continue
            }

            val dIdx = map["date"] ?: cells.indexOfFirst { hasYear(it) }.takeIf { it >= 0 }
            if (cells.size < 3 || dIdx == null || dIdx >= cells.size || !hasYear(cells[dIdx])) continue

            fun cell(k: String): String {
                val i = map[k] ?: return ""
                return if (i < cells.size) cells[i] else ""
            }
            var status = cell("status")
            if (map["status"] == null) {
                status = cells.firstOrNull {
                    !hasYear(it) && it.isNotEmpty() && AttKind.from(it) != AttKind.PENDING && AttKind.from(it) != AttKind.OTHER
                } ?: ""
                if (status.isEmpty() && cells.contains("?")) status = "?"
            }
            var points = cell("points")
            if (map["points"] == null) points = cells.firstOrNull { pointsRe.matches(it) } ?: ""
            val (d, t) = splitDate(cells[dIdx])
            sum.records.add(AttRecord(d, t, cell("desc"), status, points, cell("remarks"), AttKind.from(status)))
        }
    }

    // No percentage on the page: work one out from the sessions
    if (sum.rows.isEmpty() && sum.records.isNotEmpty()) {
        val attended = sum.count(AttKind.PRESENT) + sum.count(AttKind.LATE) + sum.count(AttKind.EXCUSED)
        val taken = attended + sum.count(AttKind.ABSENT)
        if (taken > 0) sum.rows.add("Attended (calculated)" to String.format(Locale.US, "%.1f%%", attended * 100.0 / taken))
    }
    return sum
}

/** The same attendance page URL with a different `view=` value (null = the page's default view). */
fun withView(url: String, view: String?): String {
    val u = Uri.parse(url)
    val b = u.buildUpon().clearQuery()
    for (n in u.queryParameterNames) if (n != "view") for (v in u.getQueryParameters(n)) b.appendQueryParameter(n, v)
    if (view != null) b.appendQueryParameter("view", view)
    return b.build().toString()
}

// MARK: - Widget data (written by the app, read by the home-screen widget)

@Serializable data class AttendanceItem(val id: Int, val name: String, val percent: Double)
@Serializable data class AttendanceSnapshot(val items: List<AttendanceItem>, val updated: Long) {
    companion object {
        val sample = AttendanceSnapshot(listOf(
            AttendanceItem(1, "Digital Embedded Systems", 90.0),
            AttendanceItem(2, "Software Engineering", 96.7),
            AttendanceItem(3, "Computer Networks", 85.0)
        ), System.currentTimeMillis())
    }
}

fun formatPercent(p: Double): String {
    val r = (p * 10).roundToInt() / 10.0
    return if (r == Math.rint(r)) "${r.toInt()}%" else String.format(Locale.US, "%.1f%%", r)
}

object AttendanceStore {
    private fun file(): File = File(Prefs.appContext.filesDir, "attendance.json")

    suspend fun save(s: AttendanceSnapshot) {
        tryOrNull { file().writeText(AppJson.encodeToString(AttendanceSnapshot.serializer(), s)) }
        com.afiq.italeem.widget.AttendanceWidget.refreshAll()
    }

    fun load(): AttendanceSnapshot? = tryOrNull {
        val f = file()
        if (f.exists()) AppJson.decodeFromString(AttendanceSnapshot.serializer(), f.readText()) else null
    }

    suspend fun clear() {
        tryOrNull { file().delete() }
        com.afiq.italeem.widget.AttendanceWidget.refreshAll()
    }
}

// MARK: - Background sync: maximum possible attendance of every in-progress subject, handed to the widget

object AttendanceSync {
    private val running = AtomicBoolean(false)
    @Volatile private var lastRun = 0L

    /** "Digital Embedded Systems (INFO 3411) Sec 1" -> "Digital Embedded Systems" */
    private fun cleanName(s: String): String {
        var t = s.replace(Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]"), "")
        t = t.replace(Regex("\\s+"), " ")
        t = t.trim { it in " -\u2013\u2014:," }
        return t.ifEmpty { s }
    }

    // 1) Token only (no cookies, no auto-login key): the same call the official app uses.
    private suspend fun tokenMaxPercent(m: Module, courseId: Int, uid: Int): Double? {
        val h = MoodleAPI.attendanceMobileContent(m.id, courseId, uid) ?: return null
        val s = parseAttendance(h)
        s.fillMax()
        return s.maxPercentValue
    }

    // 2) Fallback: the website page, using only the existing web session. Background sync must NEVER request an
    //    auto-login key (allowAutologin = false), otherwise it uses up Moodle's one-key-per-6-minutes allowance.
    private suspend fun webMaxPercent(m: Module, uid: Int): Double? {
        val base = m.url?.takeIf { it.isNotEmpty() } ?: return null
        var merged: AttSummary? = null
        for (v in listOf("4", "5", null)) {
            val html = MoodleAPI.fetchHTML(withView(base, v), uid, allowAutologin = false)
            if (html == null) {
                if (merged == null) return null   // not signed in on the web: don't keep trying
                continue
            }
            val p = parseAttendance(html)
            if (merged == null) merged = p else merged.mergeMax(p)
            merged.fillMax()
            merged.maxPercentValue?.let { return it }
        }
        return null
    }

    /** Refreshes the widget data. Skips if it ran in the last 10 minutes unless `force`. */
    suspend fun refresh(userid: Int, force: Boolean = false) {
        if (userid <= 0) return
        if (!force && System.currentTimeMillis() - lastRun < 600_000) return
        if (!running.compareAndSet(false, true)) return
        try {
            suspend fun fetchCourses(cls: String): List<Course> =
                MoodleAPI.call<CourseList>("core_course_get_enrolled_courses_by_timeline_classification",
                    mapOf("classification" to cls, "limit" to 0, "offset" to 0, "sort" to "fullname")).courses

            // Subjects being taken now (falls back to every enrolled course if the site has no course dates)
            var courses: List<Course> = emptyList()
            try {
                courses = fetchCourses("inprogress")
                if (courses.isEmpty()) courses = fetchCourses("all")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { return }   // offline / signed out: keep whatever the widget already has

            // Attendance activities of each course
            val found: List<Pair<Course, Module>> = coroutineScope {
                courses.map { c ->
                    async {
                        val secs = tryOrNull { MoodleAPI.call<List<CourseSection>>("core_course_get_contents", mapOf("courseid" to c.id)) }
                        (secs ?: emptyList()).flatMap { it.modules }
                            .filter { it.modname == "attendance" && it.uservisible != false }
                            .map { c to it }
                    }
                }.awaitAll().flatten()
            }

            // Pass 1 (parallel): token only
            val percent = mutableMapOf<Int, Double>()
            coroutineScope {
                found.map { (c, m) -> async { m.id to tokenMaxPercent(m, c.id, userid) } }.awaitAll()
            }.forEach { (id, p) -> if (p != null) percent[id] = p }
            // Pass 2 (one at a time): website page using the existing web session only (never requests a key)
            for ((_, m) in found) if (percent[m.id] == null) webMaxPercent(m, userid)?.let { percent[m.id] = it }

            // Keep the last known value for anything that couldn't be read this time
            val old = (AttendanceStore.load()?.items ?: emptyList()).associate { it.id to it.percent }
            val perCourse = found.groupingBy { it.first.id }.eachCount()

            val items = mutableListOf<AttendanceItem>()
            for ((c, m) in found) {
                val p = percent[m.id] ?: old[m.id] ?: continue   // subject with attendance but no readable data: left out
                var name = cleanName(c.fullname.decodedEntities)
                if ((perCourse[c.id] ?: 1) > 1) name += " \u00B7 " + m.name
                items.add(AttendanceItem(m.id, name, p))
            }
            items.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

            AttendanceStore.save(AttendanceSnapshot(items, System.currentTimeMillis()))
            lastRun = System.currentTimeMillis()
        } finally {
            running.set(false)
        }
    }
}

// MARK: - Attendance screen (read-only)

// MARK: - Background attendance self-submit (tries silent POST first, falls back to WebView if password/choices needed)

private sealed class AttSubmitResult {
    data object Done : AttSubmitResult()
    data class NeedsYou(val reason: String) : AttSubmitResult()
    data class Failed(val reason: String) : AttSubmitResult()
}

private object AttendanceBackgroundSubmit {
    suspend fun submit(url: String, userid: Int): AttSubmitResult {
        val html = MoodleAPI.fetchHTML(url, userid) ?: return AttSubmitResult.Failed("Couldn't open session.")
        val formRe = Regex("""<form[^>]*action="([^"]*attendance\.php[^"]*)"[^>]*>([\s\S]*?)</form>""", RegexOption.IGNORE_CASE)
        val fm = formRe.find(html) ?: return AttSubmitResult.NeedsYou("Nothing to submit on that page.")
        val actionRaw = fm.groupValues[1].decodedEntities
        val action = runCatching { java.net.URI(url).resolve(actionRaw).toString() }.getOrDefault(actionRaw)
        val inner = fm.groupValues[2]
        if (!inner.contains("""name="status"""", ignoreCase = true)) return AttSubmitResult.NeedsYou("No status form found.")
        if (inner.contains("""name="studentpassword"""", ignoreCase = true)) return AttSubmitResult.NeedsYou("This session needs a password.")

        val inputRe = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
        val attr = { tag: String, n: String ->
            Regex("""\b$n="([^"]*)"""", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.decodedEntities
        }
        val fields = mutableListOf<Pair<String, String>>()
        val radios = mutableListOf<Pair<String, String>>() // value to label
        for (m in inputRe.findAll(inner)) {
            val tag = m.value
            val type = attr(tag, "type")?.lowercase().orEmpty()
            val name = attr(tag, "name").orEmpty()
            val value = attr(tag, "value").orEmpty()
            if (name.isEmpty()) continue
            when (type) {
                "hidden" -> fields.add(name to value)
                "radio" -> if (name == "status") {
                    val id = attr(tag, "id")
                    val label = if (id != null) {
                        Regex("""<label[^>]*for="${Regex.escape(id)}"[^>]*>([\s\S]*?)</label>""", RegexOption.IGNORE_CASE)
                            .find(inner)?.groupValues?.get(1)?.replace(Regex("<[^>]+>"), " ")?.decodedEntities.orEmpty()
                    } else ""
                    radios.add(value to label)
                }
            }
        }
        val present = radios.firstOrNull { it.second.contains("present", ignoreCase = true) }
            ?: radios.singleOrNull()
            ?: return AttSubmitResult.NeedsYou("Please choose your attendance status.")

        val bodyBuilder = FormBody.Builder()
        fields.forEach { (k, v) -> bodyBuilder.add(k, v) }
        bodyBuilder.add("status", present.first)

        val err = withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder().url(action).post(bodyBuilder.build()).build()
                MoodleAPI.client.newCall(req).execute().use { resp ->
                    if (resp.code >= 400) return@withContext "Site answered HTTP ${resp.code}."
                    if (resp.request.url.encodedPath.contains("/login/")) return@withContext "You're signed out. Sign in and retry."
                }
                null
            } catch (e: Exception) {
                e.message ?: "Couldn't send attendance."
            }
        }
        if (err != null) return AttSubmitResult.Failed(err)

        val after = MoodleAPI.fetchHTML(url, userid, allowAutologin = false)
        if (after != null && formRe.containsMatchIn(after) && after.contains("""name="status"""", ignoreCase = true)) {
            return AttSubmitResult.Failed("Sent, but the site still shows the form.")
        }
        return AttSubmitResult.Done
    }
}

private object AttendanceCache {
    data class CachedAtt(val summary: AttSummary, val submitLinks: List<Pair<String, String>>)
    private val map = HashMap<Int, CachedAtt>()
    fun get(cmid: Int): CachedAtt? = synchronized(map) { map[cmid] }
    fun put(cmid: Int, summary: AttSummary, submitLinks: List<Pair<String, String>>) = synchronized(map) {
        map[cmid] = CachedAtt(summary, submitLinks)
    }
}

@Composable
fun AttendanceScreen(
    cmid: Int, courseId: Int, name: String, url: String,
    onBack: () -> Unit, openWeb: (String, String) -> Unit
) {
    val app = LocalApp.current
    val uid = app.site?.userid ?: 0
    val scope = rememberCoroutineScope()
    val cached = remember(cmid) { AttendanceCache.get(cmid) }
    var summary by remember(cmid) { mutableStateOf<AttSummary?>(cached?.summary) }
    var note by remember(cmid) { mutableStateOf<String?>(if (cached != null) null else "Loading attendance...") }
    var loading by remember(cmid) { mutableStateOf(cached == null) }
    var debugText by remember { mutableStateOf("") }
    var showDebug by remember { mutableStateOf(false) }
    var kindFilter by remember { mutableStateOf<AttKind?>(null) }
    var reversed by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf(AttMarkStore.load()) }
    var submitLinks by remember(cmid) { mutableStateOf<List<Pair<String, String>>>(cached?.submitLinks ?: emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    fun showToast(msg: String, ok: Boolean) {
        toast = msg to ok
        scope.launch {
            delay(2600L)
            if (toast?.first == msg) toast = null
        }
    }

    fun parseSubmitLinks(html: String, base: String): List<Pair<String, String>> {
        val re = Regex("""<a\b[^>]*href="([^"]*attendance\.php\?[^"]*sessid=\d+[^"]*)"[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        for (m in re.findAll(html)) {
            val href = m.groupValues[1].replace("&amp;", "&").replace("&#38;", "&")
            val abs = runCatching { java.net.URI(base).resolve(href).toString() }.getOrDefault(href)
            if (!seen.add(abs)) continue
            val label = m.groupValues[2].replace(Regex("<[^>]+>"), " ").decodedEntities.trim().ifEmpty { "Submit attendance" }
            out.add(abs to label)
        }
        return out
    }

    LaunchedEffect(DriveSync.appliedTick) { marks = AttMarkStore.load() }

    fun setMark(key: String, mark: AttMark?) {
        val next = marks.toMutableMap()
        if (mark != null) next[key] = mark.label else next.remove(key)
        marks = next
        AttMarkStore.save(next)
    }

    suspend fun loadSummary() {
        try {
            if (url.isEmpty()) { note = null; return }
            val html = MoodleAPI.fetchHTML(withView(url, "4"), uid)   // 4 = all sessions
            if (html == null) {
                val wait = MoodleAPI.autologinWait
                note = "Couldn't load your attendance." + if (wait > 0)
                    " Auto sign-in is on cooldown (about ${wait / 60 + 1} min). Pull down to refresh after that."
                else " Open any page in the Website tab to sign in, then pull down here to refresh."
                debugText = DebugLog.text()
                return
            }
            val s = parseAttendance(html)
            val links = parseSubmitLinks(html, withView(url, "4"))
            submitLinks = links
            if (s.rows.isEmpty() && s.records.isEmpty()) {
                note = "No attendance data found on the page."
                debugText = DebugLog.text()
                return
            }
            // Fetch fallback views in parallel so missing totals don't stall sequentially.
            if (s.maxPercent == null || s.total == null) {
                coroutineScope {
                    val mobileDeferred = async { MoodleAPI.attendanceMobileContent(cmid, courseId, uid) }
                    val v5Deferred = async { MoodleAPI.fetchHTML(withView(url, "5"), uid) }
                    val mobile = mobileDeferred.await()
                    val v5 = v5Deferred.await()
                    mobile?.let { s.mergeMax(parseAttendance(it)) }
                    if (s.maxPercent == null || s.total == null) v5?.let { s.mergeMax(parseAttendance(it)) }
                    if (s.maxPercent == null || s.total == null) {
                        MoodleAPI.fetchHTML(withView(url, null), uid)?.let { s.mergeMax(parseAttendance(it)) }
                    }
                }
            }
            s.fillMax()
            summary = s
            note = null
            AttendanceCache.put(cmid, s, links)
            debugText = if (s.maxPercent == null)
                "Max possible not found. total=${s.total} taken=${s.taken} earned=${s.earned} possible=${s.possible}\n" +
                    DebugLog.text() + "\nPage text: " + s.sample
            else ""
        } finally { loading = false }
    }

    LaunchedEffect(Unit) { loadSummary() }

    DetailScaffold(name, onBack) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Refreshable(onRefresh = { loadSummary() }, modifier = Modifier.fillMaxSize()) {
                val s = summary
                val shown = (s?.records ?: emptyList()).filter { kindFilter == null || it.kind == kindFilter }
                    .let { if (reversed) it.reversed() else it }
                LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (submitLinks.isNotEmpty()) item {
                    Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        submitLinks.forEach { (linkUrl, linkLabel) ->
                            AccentButton(
                                text = if (sending) "Submitting\u2026" else linkLabel,
                                enabled = !sending,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                scope.launch {
                                    sending = true
                                    when (val res = AttendanceBackgroundSubmit.submit(linkUrl, uid)) {
                                        is AttSubmitResult.Done -> {
                                            showToast("Attendance submitted", true)
                                            loadSummary()
                                        }
                                        is AttSubmitResult.NeedsYou -> {
                                            showToast(res.reason, false)
                                            openWeb(linkUrl, "Submit attendance")
                                        }
                                        is AttSubmitResult.Failed -> showToast(res.reason, false)
                                    }
                                    sending = false
                                }
                            }
                        }
                    }
                }
                if (s?.maxPercent != null) item { MaxCard(s) }
                item { SummaryCard(s, note) }
                if (s != null && s.records.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                @Composable fun tab(label: String, on: Boolean, click: () -> Unit) =
                                    T(label, if (on) Theme.accent else Theme.txt, 15,
                                        FontWeight.Medium,
                                        Modifier.clickable(onClick = click).padding(vertical = 4.dp))
                                tab("All ${s.records.size}", kindFilter == null) { kindFilter = null }
                                for (k in AttKind.values()) {
                                    val n = s.count(k)
                                    if (n > 0) tab("${k.label} $n", kindFilter == k) { kindFilter = k }
                                }
                            }
                            Icon(
                                Ionicons.Filled.SwapVert, "Reverse order", tint = Theme.muted,
                                modifier = Modifier.size(20.dp).clickable { reversed = !reversed }
                            )
                        }
                    }
                    item {
                        Column(Modifier.fillMaxWidth().glowCard()) {
                            shown.forEachIndexed { idx, r ->
                                val k = AttMarkStore.key(cmid, r)
                                RecordRow(
                                    r = r,
                                    mark = AttMark.of(marks[k]),
                                    showLine = idx < shown.lastIndex,
                                    onMark = { m -> setMark(k, m) }
                                )
                            }
                            if (shown.isEmpty()) T("No sessions with this status.", Theme.muted, modifier = Modifier.padding(14.dp))
                        }
                    }
                }
                if (loading && summary == null) item { CardSkeleton(3) }
                if (debugText.isNotEmpty()) item {
                    Column {
                        T(if (showDebug) "Details \u25BE" else "Details \u25B8", Theme.muted,
                            modifier = Modifier.clickable { showDebug = !showDebug }.padding(vertical = 4.dp))
                        if (showDebug) SelectionContainer { T(debugText, Theme.muted, 11, mono = true) }
                    }
                }
                item {
                    T("Open full report on website", Theme.accent, 15,
                        modifier = Modifier.clickable { openWeb(url.ifEmpty { Site.URL }, name) }.padding(vertical = 4.dp))
                }
            }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = toast != null,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it },
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it },
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(vertical = 6.dp)
            ) {
                val pair = toast
                if (pair != null) {
                    val (msg, ok) = pair
                    val col = if (ok) Tone.green else Tone.amber
                    Box(Modifier.fillMaxWidth(), Alignment.Center) {
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(Theme.surface2)
                                .border(1.dp, Theme.line, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                if (ok) Ionicons.Filled.CheckCircle else Ionicons.Filled.Warning,
                                contentDescription = null,
                                tint = col,
                                modifier = Modifier.size(13.dp)
                            )
                            T(msg, col, 11, FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaxCard(s: AttSummary) {
    val pct = s.maxPercent ?: return
    Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T("MAXIMUM POSSIBLE ATTENDANCE", Theme.muted, 12)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(pct, Theme.accent, 34, FontWeight.Bold)
            T("if you attend every remaining session", Theme.txt, 15, modifier = Modifier.padding(bottom = 6.dp))
        }
        pct.replace("%", "").toDoubleOrNull()?.let {
            LinearProgressIndicator(progress = { (it / 100).toFloat().coerceIn(0f, 1f) }, color = Theme.accent,
                trackColor = Theme.line, modifier = Modifier.fillMaxWidth())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            s.maxPoints?.let { T("$it points", Theme.muted, 12) }
            val t = s.total; val k = s.taken
            if (t != null && k != null) T("$k of $t sessions taken", Theme.muted, 12)
        }
        s.absencesLeft()?.let { AbsenceRow(it, s) }
    }
}

// How many absences are left before the final attendance would fall below 80%
@Composable
private fun AbsenceRow(k: Int, s: AttSummary) {
    val limit = AttSummary.LIMIT_PERCENT.toInt()
    val color = if (k < 0) Tone.red else if (k == 0) Tone.amber else Tone.green
    val t = s.total; val tk = s.taken
    val remaining = if (t != null && tk != null) maxOf(0, t - tk) else null
    val title: String
    val detail: String
    if (k < 0) {
        title = "Below $limit% even with full attendance"
        detail = "The most you can reach is ${s.maxPercent ?: "-"}."
    } else if (k == 0) {
        title = "No absences to spare"
        detail = "Your next absence takes you below $limit%."
    } else {
        title = "$k absence${if (k == 1) "" else "s"} available"
        detail = "Miss more than that and you drop below $limit%" + (remaining?.let { " ($it sessions left)." } ?: ".")
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.12f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        T(if (k < 0) "!" else "$k", color, 28, FontWeight.Bold, Modifier.widthIn(min = 34.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(title, Theme.txt, 15, FontWeight.SemiBold)
            T(detail, Theme.muted, 12)
        }
    }
}

@Composable
private fun SummaryCard(s: AttSummary?, note: String?) {
    Column(Modifier.fillMaxWidth().glowCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        T("ATTENDANCE", Theme.muted, 12)
        if (s != null) {
            s.rows.forEachIndexed { i, r ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        T(r.second, Theme.accent, if (i == 0) 34 else 20, FontWeight.Bold)
                        T(r.first, Theme.txt, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    if (i == 0) r.second.replace("%", "").toDoubleOrNull()?.let {
                        LinearProgressIndicator(progress = { (it / 100).toFloat().coerceIn(0f, 1f) },
                            color = Theme.accent, trackColor = Theme.line, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            s.points?.let { T(it, Theme.muted, 12) }
            if (s.records.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (k in AttKind.values()) {
                        val n = s.count(k)
                        if (n > 0) StatusPill("${k.label} $n", k.color)
                    }
                }
            }
        } else if (note != null) {
            T(note, Theme.muted)
        }
    }
}

@Composable
private fun RecordRow(
    r: AttRecord,
    mark: AttMark? = null,
    showLine: Boolean = true,
    onMark: (AttMark?) -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().then(if (showLine) Modifier.bottomLine() else Modifier).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            T(r.date, Theme.txt, 15, FontWeight.Medium)
            if (r.time.isNotEmpty()) T(r.time, Theme.accent, 12)
            if (r.desc.isNotEmpty()) T(r.desc, Theme.muted, 12)
            if (r.remarks.isNotEmpty()) T(r.remarks, Theme.muted, 12, italic = true)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(if (r.status.isEmpty() || r.status == "?") AttKind.PENDING.label else r.status, r.kind.color)
            Box {
                if (mark != null) {
                    val col = mark.color
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .drawBehind {
                                val sw = 1.dp.toPx()
                                drawRoundRect(
                                    color = col.copy(alpha = 0.7f),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                    style = Stroke(width = sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
                                )
                            }
                            .clickable { menuOpen = true }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(mark.icon, null, tint = col, modifier = Modifier.size(12.dp))
                        T(mark.label, col, 11, FontWeight.SemiBold)
                    }
                } else {
                    Row(
                        Modifier.clip(CircleShape).clickable { menuOpen = true }.padding(start = 6.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Ionicons.Filled.LocalOffer, null, tint = Theme.muted, modifier = Modifier.size(11.dp))
                        T("Mark", Theme.muted, 11)
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    AttMark.values().forEach { m ->
                        DropdownMenuItem(
                            text = { T(m.label, Theme.txt, 14) },
                            leadingIcon = {
                                Icon(if (mark == m) Ionicons.Filled.Check else m.icon, null, tint = if (mark == m) Theme.accent else m.color, modifier = Modifier.size(18.dp))
                            },
                            onClick = { menuOpen = false; onMark(m) }
                        )
                    }
                    if (mark != null) {
                        DropdownMenuItem(
                            text = { T("Clear mark", Tone.red, 14) },
                            leadingIcon = { Icon(Ionicons.Filled.Delete, null, tint = Tone.red, modifier = Modifier.size(18.dp)) },
                            onClick = { menuOpen = false; onMark(null) }
                        )
                    }
                }
            }
            if (r.points.isNotEmpty()) T(r.points, Theme.muted, 12)
        }
    }
}
