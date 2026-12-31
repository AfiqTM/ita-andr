package com.afiq.italeem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// MARK: - Course page header (port of CourseHeader.swift): photo, course code, subject, lecturers

/** "BICS 1306 04 SEM1" -> "BICS 1306" (matches iOS Course.headerCode) */
val Course.headerCode: String get() {
    val base = (shortname ?: fullname).replace("_", " ")
    val t = base.replace(Regex("\\s*\\bSEM\\s*\\d+\\b", RegexOption.IGNORE_CASE), "").trim()
    val short = t.replace(Regex("(?<=\\d{4})\\s+\\d{1,2}$"), "")
    return short.ifEmpty { t.ifEmpty { base } }
}
/** "Section 02" (from "... Section 2 ..." in the full name) */
val Course.sectionLabel: String? get() {
    val m = Regex("section\\s*0*(\\d+)", RegexOption.IGNORE_CASE).find(fullname) ?: return null
    val n = m.groupValues[1].toIntOrNull() ?: return null
    return "Section %02d".format(n)
}
/** "Semester 1" (from "SEM 1" / "SEM1" in fullname or shortname) */
val Course.semesterLabel: String? get() {
    for (s in listOf(fullname, shortname.orEmpty())) {
        val m = Regex("\\bSEM\\s*(\\d+)", RegexOption.IGNORE_CASE).find(s)
        if (m != null && m.groupValues[1].isNotEmpty()) return "Semester ${m.groupValues[1]}"
    }
    return null
}

/** "ASMARANI BINTI AHMAD PUZI 10324" -> "Asmarani Binti Ahmad Puzi" (staff / matric number dropped, words capitalised) */
val Person.displayName: String get() {
    val words = fullname.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
    while (words.isNotEmpty() && words.last().all { it.isDigit() }) words.removeAt(words.lastIndex)
    return words.joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
}

private val Person.roleLabels: List<String> get() =
    roles.orEmpty().map { ((it.shortname ?: "") + " " + (it.name ?: "")).trim().lowercase() }.filter { it.isNotEmpty() }
private val Person.isLecturer: Boolean get() =
    roleLabels.any { key -> listOf("teacher", "lecturer", "instructor", "tutor", "coursecreator", "manager").any { key.contains(it) } }
private val Person.isStudent: Boolean get() =
    roleLabels.any { it.contains("student") }
/** iTa'leem lists its lecturers as "No roles" */
private val Person.hasNoRole: Boolean get() = roleLabels.isEmpty()

@Serializable internal class SavedLecturer(val id: Int, val fullname: String, val small: String? = null, val large: String? = null)
@Serializable internal class ContactCourse(val id: Int = 0, val fullname: String? = null, val shortname: String? = null, val contacts: List<ContactId>? = null)
@Serializable internal class ContactId(val id: Int, val fullname: String? = null)
@Serializable internal class ContactResp(val courses: List<ContactCourse> = emptyList())

/** The lecturers are kept on the phone (per course), so they are in the header from the first frame, with no wait for
 *  the participant list. Once found they are looked up again in the background every 12 hours (matching iOS).
 *  Rule: a teacher / lecturer / instructor / tutor / coursecreator / manager, or any participant with "No roles"
 *  when the list reports student roles (that is how iTa'leem lists its lecturers). Course contacts are always merged in. */
object CourseLecturers {
    private const val REFRESH = 12 * 3600_000L
    private const val KEY = "lecturers3"      // v3: drops empty-list lockout and adds contact fallback
    private val cache = HashMap<Int, List<Person>>()

    fun saved(courseId: Int): List<Person> = cache[courseId] ?: tryOrNull {
        Prefs.plain.getString("$KEY.$courseId", null)
            ?.let { AppJson.decodeFromString(ListSerializer(SavedLecturer.serializer()), it) }
            ?.map { Person(it.id, it.fullname, it.small, it.large) }
    }?.also { cache[courseId] = it } ?: emptyList()

    private fun save(list: List<Person>, courseId: Int) {
        cache[courseId] = list
        tryOrNull {
            Prefs.plain.edit()
                .putString("$KEY.$courseId", AppJson.encodeToString(ListSerializer(SavedLecturer.serializer()),
                    list.map { SavedLecturer(it.id, it.fullname, it.profileimageurlsmall, it.profileimageurl) }))
                .putLong("$KEY.$courseId.saved", System.currentTimeMillis()).apply()
        }
    }

    /** The website's Participants table: ids of the rows that say "No roles" (or name a teacher role). Used when the
     *  participant web service does not report roles at all. */
    private suspend fun lecturerIdsFromPage(courseId: Int): Set<Int> {
        val html = tryOrNull { MoodleAPI.fetchHTML("${Site.URL}/user/index.php?id=$courseId&perpage=5000", Prefs.loadSite()?.userid ?: 0) } ?: return emptySet()
        val out = linkedSetOf<Int>()
        for (row in Regex("<tr\\b[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE).findAll(html)) {
            val id = Regex("user/view\\.php\\?id=(\\d+)").find(row.value)?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val text = row.value.replace(Regex("<[^>]+>"), " ")
            if (Regex("no\\s+roles?", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                Regex("\\b(teacher|lecturer|manager|instructor|tutor)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) out += id
        }
        return out
    }

    /** Fetches the course metadata (fullname, shortname) if it isn't in local course lists yet. */
    suspend fun fetchCourse(courseId: Int): Course? = tryOrNull {
        val r: ContactResp = MoodleAPI.call("core_course_get_courses_by_field", mapOf("field" to "id", "value" to courseId))
        val c = r.courses.firstOrNull() ?: return@tryOrNull null
        val fn = c.fullname?.takeIf { it.isNotBlank() } ?: return@tryOrNull null
        Course(if (c.id > 0) c.id else courseId, fn, c.shortname)
    }

    /** Returns the new list, or null when nothing needs to change */
    suspend fun load(courseId: Int, current: List<Person>): List<Person>? {
        val last = Prefs.plain.getLong("$KEY.$courseId.saved", 0L)
        val age = System.currentTimeMillis() - last
        if (current.isNotEmpty() && last != 0L && age < REFRESH) return null
        val teachers = mutableListOf<Person>()
        var allPeople: List<Person> = emptyList()
        try {
            allPeople = MoodleAPI.call("core_enrol_get_enrolled_users", mapOf("courseid" to courseId))
            teachers += allPeople.filter { it.isLecturer }
            if (allPeople.any { it.isStudent || it.roleLabels.isNotEmpty() }) {
                // roles are reported: every participant with no role is a lecturer too (matches iOS)
                teachers += allPeople.filter { it.hasNoRole && !it.isLecturer }
            } else if (allPeople.isNotEmpty()) {
                // the web service hides roles for everybody: read them off the website's Participants page instead
                val ids = lecturerIdsFromPage(courseId)
                teachers += allPeople.filter { it.id in ids && !it.isLecturer }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        // the course's own "contacts" (teachers as the site lists them on the course card), always merged in
        try {
            val r: ContactResp = MoodleAPI.call("core_course_get_courses_by_field", mapOf("field" to "id", "value" to courseId))
            val contacts = r.courses.firstOrNull()?.contacts.orEmpty()
            if (contacts.isNotEmpty()) {
                val byId = allPeople.associateBy { it.id }
                val needLookup = mutableListOf<ContactId>()
                for (c in contacts) {
                    if (teachers.any { it.id == c.id }) continue
                    val fromAll = byId[c.id]
                    if (fromAll != null) teachers.add(fromAll)
                    else needLookup.add(c)
                }
                if (needLookup.isNotEmpty()) {
                    val users: List<Person> = tryOrNull {
                        MoodleAPI.call<List<Person>>("core_user_get_users_by_field", mapOf("field" to "id", "values" to needLookup.map { it.id }))
                    }.orEmpty()
                    val userById = users.associateBy { it.id }
                    for (c in needLookup) {
                        val u = userById[c.id]
                        if (u != null && teachers.none { it.id == u.id }) teachers.add(u)
                        else if (!c.fullname.isNullOrBlank() && teachers.none { it.id == c.id }) {
                            teachers.add(Person(c.id, c.fullname))
                        }
                    }
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        val fresh = teachers.distinctBy { it.id }
        if (fresh.isEmpty()) return null
        save(fresh, courseId)
        return if (fresh.map { it.id } != current.map { it.id } || fresh.map { it.fullname } != current.map { it.fullname }) fresh else null
    }
}

/** The course photo behind the whole top of the page (status bar, back button, tab row and header). It moves up 1:1 with
 *  the list, fades into the page colour as it goes, and has no hard edge at the bottom (same as the iOS CourseBackdrop). */
@Composable
fun CourseBackdrop(scrollDp: Float, visible: Float, modifier: Modifier = Modifier) {
    val t = ThemeStore.theme
    val height = 560f
    val sat = ColorMatrix().apply { setToSaturation(t.coverSaturation) }
    val fade = (1f - scrollDp / 520f).coerceIn(0f, 1f) * visible
    if (fade <= 0f) return
    Box(modifier.fillMaxWidth().height(height.dp)
        .graphicsLayer { translationY = -scrollDp.coerceIn(0f, height) * density; alpha = fade; compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(
                0f to Color.Black, 0.38f to Color.Black, 0.62f to Color.Black.copy(alpha = 0.6f),
                0.82f to Color.Black.copy(alpha = 0.2f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }) {
        Image(painterResource(if (t.light) R.drawable.course_header_light else R.drawable.course_header), null,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(sat))
        // Dark scrim so the tab row and header text stay readable over the bright photo (dark themes only).
        // Tune the two alpha values: higher = darker.
        if (!t.light) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.32f), 1f to Color.Black.copy(alpha = 0.25f))))
        }
        t.coverTint?.let { tint ->
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF000000 or tint).copy(alpha = 0.35f), blendMode = BlendMode.Multiply) })
        }
    }
}

/** "BICS 2306", the subject line and the lecturers. Sits on the backdrop (no background of its own). */
@Composable
fun CourseHeader(course: Course?, courseId: Int, fallbackTitle: String, go: Go) {
    var lecturers by remember(courseId) { mutableStateOf(CourseLecturers.saved(courseId)) }
    LaunchedEffect(courseId) { CourseLecturers.load(courseId, lecturers)?.let { lecturers = it } }
    val c = course ?: Course(courseId, fallbackTitle)
    val rest = listOfNotNull(c.sectionLabel, c.semesterLabel).joinToString("  \u2022  ")
    val subject = c.subjectName.takeIf { it.isNotEmpty() && it != c.headerCode } ?: ""
    val code = c.headerCode
    val gradient = androidx.compose.ui.text.AnnotatedString(code, listOf(androidx.compose.ui.text.AnnotatedString.Range(
        androidx.compose.ui.text.SpanStyle(brush = Brush.linearGradient(listOf(Theme.txt, Theme.accent.copy(alpha = 0.85f)))), 0, code.length)))

    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 56.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T(code, Theme.txt, 38, FontWeight.Bold, maxLines = 2, rich = gradient)
        if (subject.isNotEmpty()) {
            // "Subject \u2022 Section 04 \u2022 Semester 1" on one line when it fits, otherwise the subject, then the section and
            // semester on the next line (a line never starts or ends with a loose dot)
            val oneLine = subject + (if (rest.isEmpty()) "" else "  \u2022  $rest")
            var wrap by remember(oneLine) { mutableStateOf(false) }
            if (!wrap) T(oneLine, Theme.txt, 16, maxLines = 1, onLayout = { if (it.hasVisualOverflow) wrap = true })
            else Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                T(subject, Theme.txt, 16)
                if (rest.isNotEmpty()) T(rest, Theme.txt, 16)
            }
        }
        lecturers.forEach { p ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GroupAvatar(p, 30.dp)
                T(p.displayName, Theme.txt.copy(alpha = 0.9f), 14)
            }
        }
    }
}